package com.daveg.aura

import android.app.Activity
import android.app.ActivityOptions
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max

class MainActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var st: Store
    private lateinit var look: Look
    private lateinit var root: FrameLayout
    private lateinit var backdrop: Backdrop
    private lateinit var scrim: View
    private lateinit var scroll: FocusScrollView
    private lateinit var content: LinearLayout
    private lateinit var header: FrameLayout
    private lateinit var hint: TextView
    private var clockView: TextView? = null
    private var dateView: TextView? = null
    private var greetView: TextView? = null

    private val ui = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var apps: List<AppEntry> = emptyList()
    private var loaded = false
    /** rowId to package while an app is being moved. */
    private var moving: Pair<String, String>? = null

    private val rebuildTask = Runnable { rebuild() }
    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            ui.postDelayed(this, 1000L - System.currentTimeMillis() % 1000L)
        }
    }

    private val pkgReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            Apps.invalidate(i.data?.schemeSpecificPart)
            reloadApps()
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        st = Store(this)
        Usage.init(this)
        look = Look(this, st)

        root = FrameLayout(this)
        backdrop = Backdrop(this)
        root.addView(backdrop, FrameLayout.LayoutParams(-1, -1))

        scroll = FocusScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(look.dp(56))
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = true
            anchorFor = { v -> anchorOf(v) }
            topGap = look.dp(2)
        }
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        scroll.addView(content, FrameLayout.LayoutParams(-1, -2))
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        scrim = View(this)
        root.addView(scrim, FrameLayout.LayoutParams(-1, look.dp(200), Gravity.TOP))

        header = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        root.addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        hint = Ui.tv(this, look, 16f).apply {
            visibility = View.GONE
            gravity = Gravity.CENTER
        }
        root.addView(hint, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = look.dp(36)
        })

        header.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val hh = bottom - top
            scroll.post {
                if (scroll.paddingTop != hh) scroll.setPadding(0, hh, 0, look.dp(64))
                val lp = scrim.layoutParams
                val want = hh + look.dp(40)
                if (lp.height != want) { lp.height = want; scrim.layoutParams = lp }
            }
        }

        setContentView(root)

        st.sp.registerOnSharedPreferenceChangeListener(this)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(pkgReceiver, f, Context.RECEIVER_EXPORTED)
        else registerReceiver(pkgReceiver, f)

        backdrop.configure(st)
        buildHeader()
        reloadApps()
        maybeLaunchStartupApp()
        HomeSetup.ensure(this)
        maybeOfferHomeSetup()
        if (st.b(K.AUTO_UPDATE)) ui.postDelayed({ if (!isFinishing) Updater.check(this, true) }, 12000)
    }

    override fun onStart() {
        super.onStart()
        backdrop.paused = false
        ui.removeCallbacks(tick)
        ui.post(tick)
    }

    override fun onStop() {
        super.onStop()
        backdrop.paused = true
        ui.removeCallbacks(tick)
    }

    override fun onResume() {
        super.onResume()
        if (loaded) rebuild()
    }

    override fun onDestroy() {
        st.sp.unregisterOnSharedPreferenceChangeListener(this)
        try { unregisterReceiver(pkgReceiver) } catch (e: Exception) { }
        worker.shutdown()
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Home pressed while already home: glide back to the top.
        if (moving != null) stopMove()
        goTop()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (moving != null) { stopMove(); return }
        if (scroll.scrollY > 0) goTop()
        // A launcher never closes itself.
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        ui.removeCallbacks(rebuildTask)
        ui.postDelayed(rebuildTask, 70)
    }

    // ------------------------------------------------------------------ apps & rows

    private fun reloadApps() {
        worker.execute {
            val l = try { Apps.load(applicationContext) } catch (e: Exception) { emptyList() }
            ui.post {
                if (isFinishing) return@post
                apps = l
                loaded = true
                rebuild()
            }
        }
    }

    private fun seedRowsIfNeeded() {
        if (st.rows().isNotEmpty()) return
        val popular = listOf(
            "com.netflix.ninja", "com.netflix.mediaclient", "com.google.android.youtube.tv",
            "com.amazon.avod", "com.amazon.avod.thirdpartyclient", "com.disney.disneyplus",
            "bbc.iplayer.android", "com.bskyb.skygo", "com.nowtv.player", "air.ITVMobilePlayer",
            "com.plexapp.android", "org.xbmc.kodi", "com.spotify.tv.android",
            "com.google.android.youtube.tvmusic", "com.apple.atve.amazon.appletv", "tv.twitch.android.app"
        )
        val favs = popular.filter { p -> apps.any { it.pkg == p } }.toMutableList()
        for (a in apps) {
            if (favs.size >= 8) break
            if (a.isTv && a.pkg !in favs) favs.add(a.pkg)
        }
        val fav = RowCfg(Store.newId(), "custom", "Favourites").apply {
            this.apps.addAll(favs.take(8)); style = "banner"; size = 2
        }
        val recent = RowCfg(Store.newId(), "recent", "Recently used").apply { style = "tile"; size = 1 }
        val all = RowCfg(Store.newId(), "all", "All apps").apply { layout = "grid"; style = "banner"; size = 0 }
        st.saveRows(listOf(fav, recent, all))
    }

    private fun displayLabel(a: AppEntry, labels: Map<String, String>) = labels[a.pkg] ?: a.sysLabel

    private fun sortApps(list: List<AppEntry>, labels: Map<String, String>): List<AppEntry> = when (st.s(K.SORT)) {
        "used" -> list.sortedWith(compareBy<AppEntry>({ -Usage.count(it.pkg) }, { displayLabel(it, labels).lowercase() }))
        "new" -> list.sortedByDescending { it.installed }
        else -> list.sortedBy { displayLabel(it, labels).lowercase() }
    }

    private fun resolve(row: RowCfg, visible: List<AppEntry>, labels: Map<String, String>): List<AppEntry> {
        val n = st.i(K.RECENT_COUNT)
        return when (row.type) {
            "custom" -> row.apps.mapNotNull { Apps.get(it) }
            "recent" -> visible.filter { Usage.last(it.pkg) > 0 }.sortedByDescending { Usage.last(it.pkg) }.take(n)
            "most" -> visible.filter { Usage.count(it.pkg) > 0 }.sortedByDescending { Usage.count(it.pkg) }.take(n)
            "tv" -> sortApps(visible.filter { it.isTv }, labels)
            "mobile" -> sortApps(visible.filter { !it.isTv }, labels)
            else -> sortApps(visible, labels)
        }
    }

    // ------------------------------------------------------------------ building the screen

    private fun rebuild() {
        ui.removeCallbacks(rebuildTask)
        if (isFinishing) return
        if (loaded) seedRowsIfNeeded()
        look = Look(this, st)
        val focusTag = currentFocus?.tag as? String

        backdrop.configure(st)
        buildHeader()
        content.removeAllViews()
        if (!loaded) return

        val pad = look.marginX
        val hidden = st.hidden()
        val labels = st.labels()
        val showMobile = st.b(K.SHOW_MOBILE)
        val visible = apps.filter { it.pkg !in hidden && (showMobile || it.isTv) }

        for (row in st.rows()) {
            if (!row.visible) continue
            val items = resolve(row, visible, labels)
            if (items.isEmpty() && !row.isCustom) continue
            val style = row.style.ifEmpty { st.s(K.CARD_STYLE) }
            val size = if (row.size >= 0) row.size else st.i(K.CARD_SIZE)
            val labelMode = row.labels.ifEmpty { look.labels }
            val grid = row.layout == "grid"

            val block = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                clipChildren = false
                clipToPadding = false
                tag = (if (grid) "row:grid:" else "row:row:") + row.id
            }
            if (st.b(K.ROW_TITLES)) {
                val t = Ui.tv(this, look, st.i(K.ROW_TITLE_SIZE).toFloat(), 0xE6FFFFFF.toInt(), true)
                t.text = row.title
                t.setShadowLayer(10f, 0f, 2f, 0x99000000.toInt())
                t.setPadding(pad, look.dp(14), pad, 0)
                block.addView(t)
            }

            val cards = ArrayList<View>()
            for (a in items) cards.add(makeCard(row, a, style, size, labelMode, labels))
            if (row.isCustom && (st.b(K.ADD_TILE) || items.isEmpty())) {
                val add = Cards.add(this, look, style, size)
                add.tag = "add:" + row.id
                add.setOnClickListener { editRowApps(row.id) }
                add.setOnLongClickListener { RowsUi.rowMenu(this, st, row.id) {}; true }
                cards.add(add)
            }

            val cardH = Cards.dims(look, style, size).second
            val vpad = (cardH * (look.zoom - 1f) / 2f).toInt() + look.dp(14)
            if (grid) {
                val cw = Cards.dims(look, style, size).first
                val avail = look.screenW - 2 * pad
                val cols = max(1, (avail + look.spacing) / (cw + look.spacing))
                val g = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    clipChildren = false
                    clipToPadding = false
                    setPadding(pad, vpad, pad, vpad / 2)
                }
                var line: LinearLayout? = null
                for ((i, c) in cards.withIndex()) {
                    if (i % cols == 0) {
                        val l = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            clipChildren = false
                            clipToPadding = false
                            tag = "gl"
                        }
                        g.addView(l, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = look.spacing })
                        line = l
                    }
                    line?.addView(c, LinearLayout.LayoutParams(-2, -2).apply { if (i % cols > 0) leftMargin = look.spacing })
                }
                block.addView(g, LinearLayout.LayoutParams(-1, -2))
            } else {
                val strip = Strip(this, pad + look.dp(24)).apply {
                    isHorizontalScrollBarEnabled = false
                    overScrollMode = View.OVER_SCROLL_NEVER
                    clipChildren = false
                    clipToPadding = false
                }
                val lane = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    clipChildren = false
                    clipToPadding = false
                    setPadding(pad, vpad, pad, vpad)
                }
                for ((i, c) in cards.withIndex()) {
                    lane.addView(c, LinearLayout.LayoutParams(-2, -2).apply { if (i > 0) leftMargin = look.spacing })
                }
                strip.addView(lane)
                block.addView(strip, LinearLayout.LayoutParams(-1, -2))
            }
            content.addView(block, LinearLayout.LayoutParams(-1, -2))
        }

        if (content.childCount == 0) {
            val msg = Ui.tv(this, look, 20f, 0xCCFFFFFF.toInt())
            msg.text = "Nothing to show yet.\nPress here to add rows and apps."
            msg.gravity = Gravity.CENTER
            msg.setPadding(look.dp(30), look.dp(24), look.dp(30), look.dp(24))
            msg.tag = "empty"
            Ui.focusRow(msg, look, look.dpf(20f), 0x22FFFFFF)
            msg.setOnClickListener { openSettings() }
            content.addView(msg, LinearLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = look.dp(60)
            })
        }

        ui.post {
            val target = (focusTag?.let { root.findViewWithTag<View>(it) }) ?: firstCard()
            target?.requestFocus()
        }
    }

    private fun makeCard(row: RowCfg, a: AppEntry, style: String, size: Int, labelMode: String, labels: Map<String, String>): View {
        val c = Cards.app(this, look, a, displayLabel(a, labels), style, size, labelMode)
        c.tag = "c:${row.id}:${a.pkg}"
        c.setOnClickListener { v -> if (moving == null) launch(a, v) }
        c.setOnLongClickListener { if (moving == null) appMenu(row.id, a); true }
        c.setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_MENU) {
                if (ev.action == KeyEvent.ACTION_UP && moving == null) appMenu(row.id, a)
                true
            } else false
        }
        return c
    }

    /** For a normal row we keep the whole row (title included) in view; for grids, the focused line. */
    private fun anchorOf(v: View): View {
        var p: View? = v
        var line: View? = null
        while (p != null && p !== content) {
            val t = p.tag
            if (t == "gl") line = p
            if (t is String && t.startsWith("row:")) {
                val l = line
                if (l != null) {
                    val g = l.parent as? ViewGroup
                    if (g != null && g.indexOfChild(l) > 0) return l
                }
                return p
            }
            p = p.parent as? View
        }
        return v
    }

    private fun firstCard(): View? {
        fun find(v: View): View? {
            val t = v.tag
            if (v.isFocusable && t is String && (t.startsWith("c:") || t.startsWith("add:") || t == "empty")) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) { val r = find(v.getChildAt(i)); if (r != null) return r }
            return null
        }
        return find(content)
    }

    private fun goTop() {
        scroll.smoothScrollTo(0, 0)
        firstCard()?.requestFocus()
    }

    // ------------------------------------------------------------------ header

    private fun shadow(t: TextView) = t.setShadowLayer(14f, 0f, 2f, 0x99000000.toInt())

    private fun buildHeader() {
        header.removeAllViews()
        clockView = null; dateView = null; greetView = null
        val pos = st.s(K.CLOCK_POS)
        header.setPadding(look.marginX, look.dp(26), look.marginX, look.dp(8))

        val block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = when (pos) { "center" -> Gravity.CENTER_HORIZONTAL; "right" -> Gravity.END; else -> Gravity.START }
        }
        if (st.b(K.GREETING)) {
            greetView = Ui.tv(this, look, 18f, 0xD9FFFFFF.toInt()).also { shadow(it); block.addView(it) }
        }
        if (st.b(K.CLOCK)) {
            clockView = Ui.tv(this, look, st.i(K.CLOCK_SIZE).toFloat()).also {
                it.typeface = look.clockTf
                it.letterSpacing = -0.02f
                it.includeFontPadding = false
                shadow(it)
                block.addView(it)
            }
        }
        if (st.b(K.DATE)) {
            dateView = Ui.tv(this, look, 18f, 0xD9FFFFFF.toInt()).also { shadow(it); block.addView(it) }
        }
        val bg = when (pos) {
            "center" -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            "right" -> Gravity.TOP or Gravity.END
            else -> Gravity.TOP or Gravity.START
        }
        header.addView(block, FrameLayout.LayoutParams(-2, -2, bg))

        if (st.b(K.QUICK)) {
            val pills = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
            }
            fun pill(id: String, label: String, run: () -> Unit) {
                val t = Ui.tv(this, look, 15f)
                t.text = label
                t.tag = "q:$id"
                t.setPadding(look.dp(18), look.dp(10), look.dp(18), look.dp(10))
                Ui.focusRow(t, look, look.dpf(30f), 0x2EFFFFFF)
                t.setOnClickListener { run() }
                pills.addView(t, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = look.dp(10) })
            }
            if (st.b(K.QUICK_WIFI)) pill("wifi", "Wi‑Fi") { openSys(Settings.ACTION_WIFI_SETTINGS) }
            if (st.b(K.QUICK_SYS)) pill("sys", "Settings") { openSys(Settings.ACTION_SETTINGS) }
            pill("aura", "Customise") { openSettings() }
            val g = if (pos == "right") Gravity.TOP or Gravity.START else Gravity.TOP or Gravity.END
            header.addView(pills, FrameLayout.LayoutParams(-2, -2, g))
        }
        scrim.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x99000000.toInt(), 0x00000000)
        )
        updateClock()
    }

    private fun updateClock() {
        val now = Date()
        val loc = Locale.getDefault()
        clockView?.let {
            val sec = st.b(K.CLOCK_SECONDS)
            val p = if (st.b(K.CLOCK_24)) (if (sec) "HH:mm:ss" else "HH:mm") else (if (sec) "h:mm:ss a" else "h:mm a")
            it.text = SimpleDateFormat(p, loc).format(now)
        }
        dateView?.let {
            val p = when (st.s(K.DATE_STYLE)) {
                "short" -> "EEE d MMM"
                "numeric" -> "dd/MM/yyyy"
                "us" -> "EEEE, MMMM d"
                else -> "EEEE d MMMM"
            }
            it.text = SimpleDateFormat(p, loc).format(now)
        }
        greetView?.let {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            val g = when {
                h < 5 -> "Good night"
                h < 12 -> "Good morning"
                h < 18 -> "Good afternoon"
                else -> "Good evening"
            }
            val name = st.s(K.NAME)
            it.text = if (name.isEmpty()) g else "$g, $name"
        }
    }

    // ------------------------------------------------------------------ actions

    private fun launch(a: AppEntry, from: View?) {
        val opts = if (from != null && look.animMs > 0)
            ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.width, from.height).toBundle() else null
        val i = Intent(Intent.ACTION_MAIN)
            .setClassName(a.pkg, a.cls)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(i, opts)
            Usage.record(a.pkg)
        } catch (e: Exception) {
            val alt = packageManager.getLeanbackLaunchIntentForPackage(a.pkg) ?: packageManager.getLaunchIntentForPackage(a.pkg)
            try {
                if (alt == null) throw IllegalStateException()
                startActivity(alt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                Usage.record(a.pkg)
            } catch (x: Exception) {
                Ui.toast(this, "Couldn't open ${a.sysLabel}")
            }
        }
    }

    private fun openSettings() = startActivity(Intent(this, SettingsActivity::class.java))

    private fun openSys(action: String) {
        try { startActivity(Intent(action)) } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (x: Exception) { Ui.toast(this, "Not available on this device") }
        }
    }

    private fun openIntent(i: Intent) {
        try { startActivity(i) } catch (e: Exception) { Ui.toast(this, "Not available on this device") }
    }

    private fun editRowApps(rowId: String) {
        val row = st.rows().find { it.id == rowId } ?: return
        Ui.appPicker(this, "Apps in ${row.title}", RowsUi.sortedApps(st), row.apps.toSet(), { RowsUi.labelOf(st, it) }) { sel ->
            st.editRows { rs ->
                rs.find { it.id == rowId }?.let { r ->
                    r.apps.retainAll(sel)
                    for (p in sel) if (p !in r.apps) r.apps.add(p)
                }
            }
        }
    }

    private fun appMenu(rowId: String, a: AppEntry) {
        val row = st.rows().find { it.id == rowId } ?: return
        val label = st.labels()[a.pkg] ?: a.sysLabel
        val isHidden = a.pkg in st.hidden()
        val acts = ArrayList<Pair<String, () -> Unit>>()
        acts.add("Open" to { launch(a, null) })
        if (row.isCustom) {
            acts.add("Move" to { startMove(row.id, a.pkg) })
            acts.add("Remove from ${row.title}" to {
                st.editRows { rs -> rs.find { it.id == rowId }?.apps?.remove(a.pkg) }
            })
        }
        acts.add("Add to a row…" to { addToRow(a, label) })
        acts.add("Rename" to {
            Ui.input(this, "Rename app", label, a.sysLabel) { n ->
                st.setLabel(a.pkg, if (n.isEmpty() || n == a.sysLabel) null else n)
            }
        })
        acts.add((if (isHidden) "Unhide app" else "Hide from smart rows") to {
            val h = st.hidden()
            if (isHidden) h.remove(a.pkg) else h.add(a.pkg)
            st.setHidden(h)
        })
        acts.add("Row options…" to { RowsUi.rowMenu(this, st, rowId) {} })
        acts.add("App info" to {
            openIntent(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.pkg)))
        })
        acts.add("Uninstall" to { openIntent(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + a.pkg))) })
        acts.add("Customise Aura" to { openSettings() })
        Ui.menu(this, label, acts.map { it.first }) { acts[it].second() }
    }

    private fun addToRow(a: AppEntry, label: String) {
        val customs = st.rows().filter { it.isCustom }
        val names = customs.map { (if (a.pkg in it.apps) "✓   " else "") + it.title } + "New row…"
        Ui.menu(this, "Add $label to…", names) { i ->
            if (i == customs.size) {
                RowsUi.addCustom(this, st, a.pkg) {}
            } else {
                val id = customs[i].id
                st.editRows { rs -> rs.find { it.id == id }?.let { r -> if (a.pkg !in r.apps) r.apps.add(a.pkg) } }
            }
        }
    }

    // ------------------------------------------------------------------ move mode

    private fun startMove(rowId: String, pkg: String) {
        moving = rowId to pkg
        val name = st.labels()[pkg] ?: Apps.get(pkg)?.sysLabel ?: pkg
        hint.text = "Moving $name   ◀ ▶ reorder   ▲ ▼ change row   OK to finish"
        hint.background = Ui.round(Ui.withAlpha(look.accent, 0xE6), look.dpf(30f))
        hint.setPadding(look.dp(26), look.dp(14), look.dp(26), look.dp(14))
        hint.visibility = View.VISIBLE
        hint.alpha = 0f
        hint.animate().alpha(1f).setDuration(200).start()
    }

    private fun stopMove() {
        moving = null
        hint.animate().alpha(0f).setDuration(200).withEndAction { hint.visibility = View.GONE }.start()
    }

    private fun shift(d: Int) {
        val mv = moving ?: return
        st.editRows { rs ->
            val r = rs.find { it.id == mv.first } ?: return@editRows
            val i = r.apps.indexOf(mv.second)
            val j = i + d
            if (i >= 0 && j >= 0 && j < r.apps.size) {
                r.apps[i] = r.apps[j]
                r.apps[j] = mv.second
            }
        }
    }

    private fun changeRow(d: Int) {
        val mv = moving ?: return
        val rows = st.rows()
        val customs = rows.filter { it.isCustom && it.visible }
        val ci = customs.indexOfFirst { it.id == mv.first }
        val ti = ci + d
        if (ci < 0 || ti < 0 || ti >= customs.size) return
        val from = customs[ci]
        val to = customs[ti]
        val idx = from.apps.indexOf(mv.second).coerceAtLeast(0)
        from.apps.remove(mv.second)
        if (mv.second !in to.apps) to.apps.add(minOf(idx, to.apps.size), mv.second)
        st.saveRows(rows)
        moving = to.id to mv.second
        // Focus follows the card into its new row after the rebuild.
        val tag = "c:${to.id}:${mv.second}"
        ui.postDelayed({ root.findViewWithTag<View>(tag)?.requestFocus() }, 160)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (moving != null) {
            val code = event.keyCode
            val handled = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT ||
                code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ||
                code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
                code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_BUTTON_A
            if (handled) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    when (code) {
                        KeyEvent.KEYCODE_DPAD_LEFT -> shift(-1)
                        KeyEvent.KEYCODE_DPAD_RIGHT -> shift(1)
                        KeyEvent.KEYCODE_DPAD_UP -> changeRow(-1)
                        KeyEvent.KEYCODE_DPAD_DOWN -> changeRow(1)
                        else -> { if (event.repeatCount == 0) stopMove() }
                    }
                }
                return true
            }
        } else if (event.keyCode == KeyEvent.KEYCODE_MENU && event.action == KeyEvent.ACTION_UP) {
            val f = currentFocus
            val t = f?.tag as? String
            if (t == null || !t.startsWith("c:")) { openSettings(); return true }
        }
        return super.dispatchKeyEvent(event)
    }

    /** First run on a Fire TV: offer the guided Home button setup once. */
    private fun maybeOfferHomeSetup() {
        if (!HomeSetup.isFireTv(this) || HomeSetup.guardEnabled(this)) return
        if (Usage.sp.getBoolean("home_offered", false)) return
        Usage.sp.edit().putBoolean("home_offered", true).apply()
        ui.postDelayed({
            if (isFinishing) return@postDelayed
            Ui.confirm(
                this, "Make the Home button open Aura?",
                "On Fire TV, Amazon's home screen normally comes back when you press Home. " +
                    "A quick one-time setup fixes that. You can also do it later from Customise → Behaviour.",
                "Set it up"
            ) { HomeSetup.start(this) }
        }, 2500)
    }

    // ------------------------------------------------------------------ start-up app

    private fun maybeLaunchStartupApp() {
        val pkg = st.s(K.STARTUP_APP)
        if (pkg.isEmpty()) return
        if (SystemClock.elapsedRealtime() > 10 * 60_000L) return
        val bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val last = Usage.sp.getLong("boot_at", 0L)
        if (abs(bootAt - last) < 60_000L) return
        Usage.sp.edit().putLong("boot_at", bootAt).apply()
        val i = packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: packageManager.getLaunchIntentForPackage(pkg) ?: return
        ui.postDelayed({
            try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
        }, 1500)
    }
}
