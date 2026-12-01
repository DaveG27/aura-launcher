package com.daveg.aura

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormat
import java.util.Date

/**
 * The customisation panel. It slides in over the right of the home screen, which stays
 * visible behind it and redraws live as each setting changes.
 */
class SettingsActivity : Activity(), SharedPreferences.OnSharedPreferenceChangeListener {
    private lateinit var st: Store
    private lateinit var look: Look
    private lateinit var catCol: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var listScroll: ScrollView
    private val catViews = ArrayList<TextView>()
    private var current = -1
    private val names = listOf("Appearance", "Cards", "Wallpaper", "Clock & header", "Rows", "Apps", "Behaviour", "System")

    // ------------------------------------------------------------------ items

    abstract inner class Item(val title: String) {
        var valueView: TextView? = null
        var subView: TextView? = null
        var rowView: View? = null
        open val arrows = false
        open fun value(): String = ""
        open fun sub(): String? = null
        open fun click() {}
        open fun step(d: Int) {}
        open fun swatch(): Int? = null

        fun refresh() {
            val v = valueView ?: return
            val focused = rowView?.isFocused == true
            v.text = if (arrows && focused) "‹   ${value()}   ›" else value()
            v.setTextColor(swatch() ?: 0xCCFFFFFF.toInt())
            subView?.let { s ->
                val t = sub()
                s.text = t ?: ""
                s.visibility = if (t.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    inner class Header(t: String) : Item(t)

    inner class Toggle(t: String, private val key: String, private val note: String? = null) : Item(t) {
        override fun value() = if (st.b(key)) "On" else "Off"
        override fun sub() = note
        override fun click() { st.put(key, !st.b(key)); refresh() }
        override fun swatch(): Int? = if (st.b(key)) look.accent else null
    }

    inner class Slider(
        t: String, private val key: String, private val min: Int, private val max: Int,
        private val inc: Int, private val fmt: (Int) -> String
    ) : Item(t) {
        override val arrows = true
        override fun value() = fmt(st.i(key))
        override fun step(d: Int) { st.put(key, (st.i(key) + d * inc).coerceIn(min, max)); refresh() }
    }

    inner class Choice(t: String, private val key: String, private val opts: List<Pair<Any, String>>, private val note: String? = null) : Item(t) {
        override val arrows = true
        private fun cur(): Int {
            val v: Any = if (opts[0].first is Int) st.i(key) else st.s(key)
            return opts.indexOfFirst { it.first == v }.coerceAtLeast(0)
        }
        override fun value() = opts[cur()].second
        override fun sub() = note
        override fun step(d: Int) {
            val n = (cur() + d + opts.size) % opts.size
            st.put(key, opts[n].first)
            refresh()
        }
        override fun click() = step(1)
    }

    inner class ColorItem(t: String, private val key: String) : Item(t) {
        override fun value() = "●  #" + Integer.toHexString(st.i(key) and 0xFFFFFF).uppercase().padStart(6, '0')
        override fun swatch(): Int = st.i(key) or 0xFF000000.toInt()
        override fun click() {
            Ui.colorPicker(this@SettingsActivity, title, st.i(key)) { c -> st.put(key, c); refresh() }
        }
    }

    inner class Action(t: String, private val subFn: (() -> String?)? = null, private val run: () -> Unit) : Item(t) {
        override fun sub() = subFn?.invoke()
        override fun value() = "›"
        override fun click() = run()
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        st = Store(this)
        Usage.init(this)
        look = Look(this, st)
        if (Apps.list.isEmpty()) try { Apps.load(applicationContext) } catch (e: Exception) { }

        val root = FrameLayout(this)
        val pw = (look.screenW * 0.62f).toInt()
        val edge = View(this)
        edge.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0x00000000, 0x80000000.toInt()))
        root.addView(edge, FrameLayout.LayoutParams(look.dp(80), -1, Gravity.END).apply { rightMargin = pw })

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xEB0C0C14.toInt(), 0xF80C0C14.toInt())
            )
            setPadding(look.dp(28), look.dp(34), look.dp(24), 0)
            clipChildren = false
            clipToPadding = false
        }
        root.addView(panel, FrameLayout.LayoutParams(pw, -1, Gravity.END))

        catCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        catCol.addView(Ui.tv(this, look, 30f, Color.WHITE, true).apply { text = "Customise" })
        catCol.addView(Ui.tv(this, look, 13f, 0x99FFFFFF.toInt()).apply { text = "Changes apply live" },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = look.dp(4); bottomMargin = look.dp(22) })
        names.forEachIndexed { i, n ->
            val t = Ui.tv(this, look, 18f)
            t.text = n
            t.id = View.generateViewId()
            t.setPadding(look.dp(16), look.dp(12), look.dp(16), look.dp(12))
            Ui.focusRow(t, look, look.dpf(12f)) { f -> if (f) show(i) }
            t.setOnClickListener { focusList() }
            t.setOnKeyListener { _, code, ev ->
                if (code == KeyEvent.KEYCODE_DPAD_RIGHT && ev.action == KeyEvent.ACTION_DOWN) { focusList(); true } else false
            }
            catViews.add(t)
            catCol.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = look.dp(4) })
        }
        panel.addView(catCol, LinearLayout.LayoutParams((pw * 0.3f).toInt(), -1))

        listScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(look.dp(30))
            clipToPadding = false
        }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(look.dp(18), look.dp(4), look.dp(8), look.dp(60))
            clipChildren = false
            clipToPadding = false
        }
        listScroll.addView(list)
        panel.addView(listScroll, LinearLayout.LayoutParams(0, -1, 1f))
        setContentView(root)

        show(0)
        catViews[0].post { catViews[0].requestFocus() }
        if (look.animMs > 0) {
            panel.translationX = look.dpf(90f)
            panel.alpha = 0f
            panel.animate().translationX(0f).alpha(1f).setDuration(260).start()
        }
        st.sp.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onResume() {
        super.onResume()
        if (current >= 0) reshow()
    }

    override fun onDestroy() {
        st.sp.unregisterOnSharedPreferenceChangeListener(this)
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        // These change how the panel itself looks.
        if (key == K.ACCENT || key == K.FONT || key == K.TEXT_SCALE || key == K.ANIM) {
            look = Look(this, st)
            for ((i, c) in catViews.withIndex()) c.setTextColor(if (i == current) look.accent else Color.WHITE)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val f = currentFocus
        if (f != null && f.parent === list && current >= 0) catViews[current].requestFocus()
        else finish()
    }

    // ------------------------------------------------------------------ building

    private fun focusList() {
        for (i in 0 until list.childCount) {
            val c = list.getChildAt(i)
            if (c.isFocusable) { c.requestFocus(); return }
        }
    }

    private fun show(i: Int, force: Boolean = false) {
        if (i == current && !force) return
        current = i
        for ((k, c) in catViews.withIndex()) c.setTextColor(if (k == i) look.accent else Color.WHITE)
        list.removeAllViews()
        for (item in itemsFor(i)) list.addView(viewFor(item))
        if (!force) listScroll.scrollTo(0, 0)
    }

    private fun reshow() {
        val f = currentFocus
        val idx = if (f != null && f.parent === list) list.indexOfChild(f) else -1
        show(current, true)
        if (idx >= 0) list.post { list.getChildAt(minOf(idx, list.childCount - 1))?.requestFocus() }
    }

    private fun viewFor(item: Item): View {
        if (item is Header) {
            return Ui.tv(this, look, 13f, 0x8CFFFFFF.toInt(), true).apply {
                text = item.title.uppercase()
                letterSpacing = 0.12f
                setPadding(look.dp(16), look.dp(20), 0, look.dp(8))
            }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(look.dp(16), look.dp(13), look.dp(18), look.dp(13))
        }
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(Ui.tv(this, look, 17f).apply { text = item.title })
        val s = Ui.tv(this, look, 13f, 0x8CFFFFFF.toInt()).apply { setPadding(0, look.dp(3), 0, 0) }
        texts.addView(s)
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        val v = Ui.tv(this, look, 16f, 0xCCFFFFFF.toInt()).apply { gravity = Gravity.END }
        row.addView(v, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = look.dp(16) })
        item.subView = s
        item.valueView = v
        item.rowView = row
        Ui.focusRow(row, look, look.dpf(14f)) { item.refresh() }
        item.refresh()
        row.nextFocusLeftId = catViews[current].id
        row.setOnClickListener { item.click() }
        row.setOnKeyListener { _, code, ev ->
            if (item.arrows && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                if (ev.action == KeyEvent.ACTION_DOWN) item.step(if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                true
            } else false
        }
        return row
    }

    private val fonts = listOf(
        "sans-serif" to "Modern", "sans-serif-light" to "Light", "sans-serif-medium" to "Medium",
        "sans-serif-condensed" to "Condensed", "serif" to "Serif", "monospace" to "Mono", "casual" to "Casual"
    )

    private fun itemsFor(i: Int): List<Item> = when (i) {
        0 -> listOf(
            Header("Colour & type"),
            ColorItem("Accent colour", K.ACCENT),
            Choice("Font", K.FONT, fonts),
            Slider("Text size", K.TEXT_SCALE, 80, 140, 5) { "$it%" },
            Header("Layout & motion"),
            Slider("Screen edge margin", K.MARGIN, 0, 12, 1) { "$it%" },
            Choice("Animations", K.ANIM, listOf("off" to "Off", "fast" to "Snappy", "normal" to "Smooth", "relaxed" to "Relaxed"))
        )
        1 -> listOf(
            Header("Default look"),
            Choice("Card style", K.CARD_STYLE, Cards.STYLES, "Rows can override this"),
            Choice("Card size", K.CARD_SIZE, Cards.SIZES.mapIndexed { n, s -> n to s }),
            Choice("App names", K.LABELS, listOf("always" to "Always", "focus" to "When focused", "never" to "Never")),
            Slider("Corner roundness", K.RADIUS, 0, 40, 2) { "$it" },
            Slider("Spacing", K.SPACING, 4, 48, 2) { "$it" },
            Header("Focus"),
            Choice("Focus effect", K.FOCUS_FX, listOf(
                "glow_border" to "Glow + border", "border" to "Border", "glow" to "Glow",
                "lift" to "Lift", "zoom" to "Zoom only"
            )),
            Slider("Focus zoom", K.ZOOM, 100, 130, 1) { "$it%" },
            Slider("Border width", K.BORDER_W, 1, 8, 1) { "$it" },
            Slider("Dim cards that aren't focused", K.DIM_UNFOCUSED, 0, 70, 5) { "$it%" },
            Toggle("Shadows & glow", K.SHADOWS, "Turn off for extra speed on older sticks")
        )
        2 -> listOf(
            Choice("Wallpaper", K.WALL_TYPE, listOf("gradient" to "Living gradient", "solid" to "Solid colour", "image" to "Picture")),
            Header("Living gradient"),
            Choice("Palette", K.WALL_PRESET, Presets.ALL),
            Toggle("Animate", K.WALL_ANIMATE, "Slowly drifting light"),
            Slider("Motion speed", K.WALL_SPEED, 1, 10, 1) { "$it" },
            Header("Solid colour"),
            ColorItem("Colour", K.WALL_COLOR),
            Header("Picture"),
            Action("Choose a picture on this device", { "Uses the device's file picker" }) { pickImage() },
            Action("Use a picture from a web link", { "Paste or type an image address" }) { urlImage() },
            Slider("Blur", K.WALL_BLUR, 0, 20, 1) { if (it == 0) "Off" else "$it" },
            Header("Finish"),
            Slider("Darken", K.WALL_DIM, 0, 90, 5) { "$it%" },
            Toggle("Vignette", K.WALL_VIGNETTE, "Darker edges for a cinematic look")
        )
        3 -> listOf(
            Header("Clock"),
            Toggle("Show clock", K.CLOCK),
            Toggle("24-hour", K.CLOCK_24),
            Toggle("Seconds", K.CLOCK_SECONDS),
            Slider("Clock size", K.CLOCK_SIZE, 28, 120, 4) { "$it" },
            Choice("Clock font", K.CLOCK_FONT, listOf(
                "sans-serif-thin" to "Thin", "sans-serif-light" to "Light", "ui" to "Same as text",
                "sans-serif-condensed" to "Condensed", "serif" to "Serif", "monospace" to "Mono"
            )),
            Choice("Position", K.CLOCK_POS, listOf("left" to "Left", "center" to "Centre", "right" to "Right")),
            Header("Date & greeting"),
            Toggle("Show date", K.DATE),
            Choice("Date style", K.DATE_STYLE, listOf(
                "long" to "Monday 1 December", "short" to "Mon 1 Dec", "numeric" to "01/12/2026", "us" to "Monday, December 1"
            )),
            Toggle("Greeting", K.GREETING, "Good morning / afternoon / evening"),
            Action("Your name", { st.s(K.NAME).ifEmpty { "Not set" } }) {
                Ui.input(this, "Your name", st.s(K.NAME), "Shown in the greeting") { n -> st.put(K.NAME, n); reshow() }
            },
            Header("Quick buttons"),
            Toggle("Show quick buttons", K.QUICK, "Top corner shortcuts"),
            Toggle("Wi‑Fi button", K.QUICK_WIFI),
            Toggle("Settings button", K.QUICK_SYS)
        )
        4 -> {
            val l = mutableListOf<Item>(
                Toggle("Row titles", K.ROW_TITLES),
                Slider("Row title size", K.ROW_TITLE_SIZE, 14, 36, 1) { "$it" },
                Toggle("“Add apps” tile on custom rows", K.ADD_TILE),
                Header("Your rows · top to bottom")
            )
            for (r in st.rows()) {
                l.add(Action(r.title, { RowsUi.describe(r) }) { RowsUi.rowMenu(this, st, r.id) { reshow() } })
            }
            l.add(Action("Add a custom row", { "Pick exactly which apps go in it" }) { RowsUi.addCustom(this, st) { reshow() } })
            l.add(Action("Add a smart row", { "Recently used, most used, all apps, TV apps…" }) { RowsUi.addSmart(this, st) { reshow() } })
            l
        }
        5 -> listOf(
            Choice("Sort “All apps” by", K.SORT, listOf("az" to "Name (A–Z)", "used" to "Most used", "new" to "Newest installed")),
            Toggle("Show phone / sideloaded apps", K.SHOW_MOBILE, "Apps that weren't made for TV"),
            Slider("Recent & most-used rows", K.RECENT_COUNT, 4, 30, 1) { "$it apps" },
            Header("Tidy up"),
            Action("Hidden apps", { "${st.hidden().size} hidden from smart rows" }) {
                Ui.appPicker(this, "Hide apps", RowsUi.sortedApps(st), st.hidden(), { RowsUi.labelOf(st, it) }) { sel ->
                    st.setHidden(sel); reshow()
                }
            },
            Action("Reset custom app names", { "${st.labels().size} renamed" }) {
                Ui.confirm(this, "Reset app names?", "Every app goes back to its original name.", "Reset") {
                    st.put(K.CUSTOM_LABELS, "{}"); reshow()
                }
            }
        )
        6 -> listOf(
            Header("Start-up"),
            Action("Open an app on start-up", {
                val p = st.s(K.STARTUP_APP)
                if (p.isEmpty()) "None — stays on Aura" else RowsUi.labelOf(st, p)
            }) { pickStartup() },
            Header("Home button"),
            Action("Set up Home button", {
                if (HomeSetup.guardEnabled(this) && st.b(K.HOME_OVERRIDE)) "Done ✓ — Home opens Aura"
                else "Guided setup — makes the Home button open Aura (Fire TV)"
            }) { HomeSetup.start(this) { reshow() } },
            Toggle("Home button override", K.HOME_OVERRIDE, "Returns to Aura whenever the stock home screen opens"),
            Action("Make Aura the home app", { "Google TV / Android TV boxes: choose Aura here" }) { openIntent(Settings.ACTION_HOME_SETTINGS) },
            Action("Accessibility settings", { if (guardEnabled()) "Aura home button: on ✓" else "Aura home button: off" }) {
                openIntent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            },
            Header("Updates"),
            Toggle("Check for updates automatically", K.AUTO_UPDATE)
        )
        else -> listOf(
            Action("Check for updates", { "Installed: build ${BuildConfig.VERSION_CODE}" }) { Updater.check(this, false) },
            Header("Your setup"),
            Action("Back up settings", { "Saves rows, names and every setting" }) { backup() },
            Action("Restore backup", {
                val f = backupFile()
                if (f.exists()) "Last backup " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(f.lastModified()))
                else "No backup yet"
            }) { restore() },
            Action("Reset everything", { "Back to the original look and rows" }) {
                Ui.confirm(this, "Reset everything?", "All rows, names and settings will be reset.", "Reset") {
                    st.sp.edit().clear().apply()
                    look = Look(this, st)
                    reshow()
                }
            },
            Header("About"),
            Action("Aura Launcher", { "Version ${BuildConfig.VERSION_NAME} · made for big screens" }) { }
        )
    }

    // ------------------------------------------------------------------ actions

    private fun openIntent(action: String) {
        try { startActivity(Intent(action)) } catch (e: Exception) { Ui.toast(this, "Not available on this device") }
    }

    private fun guardEnabled(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains("$packageName/")
    }

    private fun pickStartup() {
        val apps = RowsUi.sortedApps(st)
        val names = listOf("None") + apps.map { RowsUi.labelOf(st, it.pkg) }
        val cur = st.s(K.STARTUP_APP)
        val ci = if (cur.isEmpty()) 0 else apps.indexOfFirst { it.pkg == cur } + 1
        Ui.menu(this, "Open on start-up", names, ci) { n ->
            st.put(K.STARTUP_APP, if (n == 0) "" else apps[n - 1].pkg)
            reshow()
        }
    }

    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_IMG)
        } catch (e: Exception) {
            Ui.toast(this, "This device has no file picker — use a web link instead")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_IMG && resultCode == RESULT_OK) {
            val u = data?.data ?: return
            saveWallpaper { contentResolver.openInputStream(u) }
        }
    }

    private fun urlImage() {
        Ui.input(this, "Picture web link", "", "https://…") { u ->
            if (u.isNotEmpty()) saveWallpaper {
                val c = URL(u).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "Aura-Launcher")
                c.connectTimeout = 15000
                c.readTimeout = 30000
                c.inputStream
            }
        }
    }

    private fun saveWallpaper(open: () -> InputStream?) {
        Ui.toast(this, "Loading picture…")
        Thread {
            try {
                val f = File(filesDir, "wallpaper.img")
                val inp = open() ?: throw IOException("couldn't read it")
                inp.use { s -> FileOutputStream(f).use { out -> s.copyTo(out) } }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.path, o)
                if (o.outWidth <= 0) throw IOException("that isn't a picture")
                runOnUiThread {
                    st.put(K.WALL_IMAGE, f.path)
                    st.put(K.WALL_TYPE, "image")
                    st.put(K.WALL_VER, st.i(K.WALL_VER) + 1)
                    reshow()
                    Ui.toast(this, "Wallpaper set")
                }
            } catch (e: Exception) {
                runOnUiThread { Ui.toast(this, "Couldn't load the picture: ${e.message}") }
            }
        }.start()
    }

    private fun backupFile() = File(getExternalFilesDir(null) ?: filesDir, "aura-backup.json")

    private fun backup() {
        try {
            backupFile().writeText(st.backup())
            Ui.toast(this, "Backed up to ${backupFile().path}")
            reshow()
        } catch (e: Exception) { Ui.toast(this, "Backup failed: ${e.message}") }
    }

    private fun restore() {
        val f = backupFile()
        if (!f.exists()) { Ui.toast(this, "No backup found yet"); return }
        Ui.confirm(this, "Restore backup?", "Your current setup will be replaced.", "Restore") {
            val ok = try { st.restore(f.readText()) } catch (e: Exception) { false }
            if (ok) { look = Look(this, st); reshow(); Ui.toast(this, "Restored") }
            else Ui.toast(this, "That backup file is damaged")
        }
    }

    companion object {
        private const val REQ_IMG = 41
    }
}
