package com.daveg.aura

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Shared, TV-friendly UI pieces: glass dialogs, menus, text input, colour and app pickers. */
object Ui {
    val PALETTE: List<Int> = longArrayOf(
        0xFF8B7CFF, 0xFF5B8CFF, 0xFF2EC5FF, 0xFF1DE9B6, 0xFF4CD964, 0xFFB4E33D,
        0xFFFFD60A, 0xFFFF9F0A, 0xFFFF6B3D, 0xFFFF375F, 0xFFFF4FD8, 0xFFBF5AF2,
        0xFFFFFFFF, 0xFFB0B8C8, 0xFF6E7687, 0xFF2C2C3A, 0xFF101018, 0xFF000000
    ).map { it.toInt() }

    fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    fun tv(ctx: Context, look: Look, sizeSp: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView =
        TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * look.textScale)
            setTextColor(color)
            typeface = if (bold) look.tfBold else look.tf
        }

    fun round(color: Int, radius: Float, strokeW: Int = 0, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            if (strokeW > 0) setStroke(strokeW, strokeColor)
        }

    /** Turns any view into a focusable, clickable row with an accent highlight. */
    fun focusRow(
        v: View, look: Look, radius: Float = look.dpf(12f), idle: Int = Color.TRANSPARENT,
        onFocus: ((Boolean) -> Unit)? = null
    ) {
        v.isFocusable = true
        v.isClickable = true
        val bg = round(idle, radius)
        v.background = bg
        v.setOnFocusChangeListener { _, f ->
            if (f) {
                bg.setColor(withAlpha(look.accent, 0x55))
                bg.setStroke(look.dp(2), look.accent)
            } else {
                bg.setColor(idle)
                bg.setStroke(0, Color.TRANSPARENT)
            }
            val s = if (f) 1.02f else 1f
            v.animate().scaleX(s).scaleY(s).setDuration(look.animMs).start()
            onFocus?.invoke(f)
        }
    }

    fun dialog(
        act: Activity, title: String?, body: View, widthDp: Int = 560,
        cancelable: Boolean = true, bodyHeight: Int = ViewGroup.LayoutParams.WRAP_CONTENT
    ): Dialog {
        val look = Look(act, Store(act))
        val d = Dialog(act)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = round(0xF2141420.toInt(), look.dpf(22f), look.dp(1), 0x26FFFFFF)
            setPadding(look.dp(26), look.dp(22), look.dp(26), look.dp(20))
            clipChildren = false
            clipToPadding = false
        }
        if (title != null) {
            val t = tv(act, look, 22f, Color.WHITE, true)
            t.text = title
            t.maxLines = 2
            t.ellipsize = TextUtils.TruncateAt.END
            panel.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = look.dp(14) })
        }
        panel.addView(body, LinearLayout.LayoutParams(-1, bodyHeight))
        d.setContentView(panel)
        d.setCancelable(cancelable)
        d.window?.let { w ->
            w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            w.setDimAmount(0.65f)
        }
        d.setOnShowListener { d.window?.setLayout(look.dp(widthDp), ViewGroup.LayoutParams.WRAP_CONTENT) }
        return d
    }

    private fun maxListHeight(act: Activity) = (act.resources.displayMetrics.heightPixels * 0.6f).toInt()

    /** A list of choices. [checked] marks the current one. */
    fun menu(act: Activity, title: String?, items: List<String>, checked: Int = -1, onPick: (Int) -> Unit) {
        val look = Look(act, Store(act))
        val list = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(look.dp(4), look.dp(4), look.dp(4), look.dp(4))
            clipToPadding = false
        }
        val sv = ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(list) }
        val h = if (items.size > 8) maxListHeight(act) else ViewGroup.LayoutParams.WRAP_CONTENT
        val d = dialog(act, title, sv, 560, true, h)
        items.forEachIndexed { i, s ->
            val t = tv(act, look, 18f)
            t.text = if (i == checked) "✓   $s" else s
            t.setPadding(look.dp(18), look.dp(14), look.dp(18), look.dp(14))
            focusRow(t, look)
            t.setOnClickListener { d.dismiss(); onPick(i) }
            list.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = look.dp(4) })
        }
        d.show()
        val target = list.getChildAt(if (checked in items.indices) checked else 0)
        target?.post { target.requestFocus() }
    }

    private fun buttons(act: Activity, look: Look, specs: List<Pair<String, () -> Unit>>): LinearLayout {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            clipChildren = false
            clipToPadding = false
        }
        specs.forEachIndexed { i, (label, run) ->
            val primary = i == specs.size - 1
            val b = tv(act, look, 16f, Color.WHITE, primary)
            b.text = label
            b.gravity = Gravity.CENTER
            b.setPadding(look.dp(24), look.dp(12), look.dp(24), look.dp(12))
            focusRow(b, look, look.dpf(26f), if (primary) withAlpha(look.accent, 0x88) else 0x1AFFFFFF)
            b.setOnClickListener { run() }
            row.addView(b, LinearLayout.LayoutParams(-2, -2).apply { if (i > 0) leftMargin = look.dp(12) })
        }
        return row
    }

    fun input(act: Activity, title: String, initial: String, hintText: String = "", onOk: (String) -> Unit) {
        val look = Look(act, Store(act))
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        val et = EditText(act)
        et.setText(initial)
        et.setSelection(initial.length)
        et.setHint(hintText)
        et.setHintTextColor(0x80FFFFFF.toInt())
        et.setTextColor(Color.WHITE)
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f * look.textScale)
        et.typeface = look.tf
        et.setSingleLine(true)
        et.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        et.imeOptions = EditorInfo.IME_ACTION_DONE
        et.background = round(0x1AFFFFFF, look.dpf(12f), look.dp(2), look.accent)
        et.setPadding(look.dp(16), look.dp(14), look.dp(16), look.dp(14))
        box.addView(et, LinearLayout.LayoutParams(-1, -2))
        val d = dialog(act, title, box, 600)
        val submit = { d.dismiss(); onOk(et.text.toString().trim()) }
        et.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_DONE) { submit(); true } else false
        }
        val btns = buttons(act, look, listOf<Pair<String, () -> Unit>>(
            "Cancel" to { d.dismiss() },
            "Save" to { submit() }
        ))
        box.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(18) })
        d.show()
        et.requestFocus()
    }

    fun confirm(act: Activity, title: String, msg: String, yes: String, onYes: () -> Unit) {
        val look = Look(act, Store(act))
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        val m = tv(act, look, 16f, 0xCCFFFFFF.toInt())
        m.text = msg
        box.addView(m)
        val d = dialog(act, title, box, 540)
        val btns = buttons(act, look, listOf<Pair<String, () -> Unit>>(
            "Cancel" to { d.dismiss() },
            yes to { d.dismiss(); onYes() }
        ))
        box.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(22) })
        d.show()
        btns.getChildAt(btns.childCount - 1)?.requestFocus()
    }

    fun colorPicker(act: Activity, title: String, current: Int, onPick: (Int) -> Unit) {
        val look = Look(act, Store(act))
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        val d = dialog(act, title, box, 600)
        var focusTarget: View? = null
        var line: LinearLayout? = null
        val cur = current or 0xFF000000.toInt()
        PALETTE.forEachIndexed { i, c ->
            if (i % 6 == 0) {
                val l = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    clipChildren = false
                    clipToPadding = false
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                box.addView(l, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(if (i > 0) 16 else 6) })
                line = l
            }
            val isCur = c == cur
            val g = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(c)
                setStroke(look.dp(if (isCur) 3 else 1), if (isCur) Color.WHITE else 0x33FFFFFF)
            }
            val sw = View(act)
            sw.background = g
            sw.isFocusable = true
            sw.isClickable = true
            sw.setOnFocusChangeListener { v, f ->
                val s = if (f) 1.25f else 1f
                v.animate().scaleX(s).scaleY(s).setDuration(120).start()
                g.setStroke(look.dp(if (f) 4 else if (isCur) 3 else 1), if (f || isCur) Color.WHITE else 0x33FFFFFF)
            }
            sw.setOnClickListener { d.dismiss(); onPick(c) }
            line?.addView(sw, LinearLayout.LayoutParams(look.dp(54), look.dp(54)).apply { if (i % 6 > 0) leftMargin = look.dp(20) })
            if (isCur || focusTarget == null) focusTarget = sw
        }
        val custom = tv(act, look, 16f)
        custom.text = "Custom colour code…"
        custom.gravity = Gravity.CENTER
        custom.setPadding(look.dp(18), look.dp(12), look.dp(18), look.dp(12))
        focusRow(custom, look, look.dpf(24f), 0x1AFFFFFF)
        custom.setOnClickListener {
            d.dismiss()
            val hex = "#" + Integer.toHexString(cur and 0xFFFFFF).uppercase().padStart(6, '0')
            input(act, "Colour code", hex, "#RRGGBB") { s ->
                try {
                    val c = android.graphics.Color.parseColor(if (s.startsWith("#")) s else "#$s")
                    onPick(c or 0xFF000000.toInt())
                } catch (e: Exception) { toast(act, "That isn't a valid colour code") }
            }
        }
        box.addView(custom, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(24) })
        d.show()
        focusTarget?.requestFocus()
    }

    /** Multi-select list of apps with icons. */
    fun appPicker(
        act: Activity, title: String, apps: List<AppEntry>, selected: Set<String>,
        labelOf: (String) -> String, onDone: (Set<String>) -> Unit
    ) {
        val look = Look(act, Store(act))
        val sel = LinkedHashSet(selected)
        val list = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(look.dp(4), look.dp(4), look.dp(4), look.dp(4))
            clipToPadding = false
        }
        val sv = ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(list) }
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        box.addView(sv, LinearLayout.LayoutParams(-1, if (apps.size > 6) maxListHeight(act) else -2))
        val d = dialog(act, title, box, 640)
        val ordered = apps.sortedWith(compareBy<AppEntry>({ it.pkg !in selected }, { labelOf(it.pkg).lowercase() }))
        for (a in ordered) {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(look.dp(14), look.dp(10), look.dp(14), look.dp(10))
            }
            val ic = ImageView(act)
            ic.setImageDrawable(Cards.fresh(a.icon))
            row.addView(ic, LinearLayout.LayoutParams(look.dp(40), look.dp(40)))
            val name = tv(act, look, 17f)
            name.text = labelOf(a.pkg)
            name.maxLines = 1
            name.ellipsize = TextUtils.TruncateAt.END
            row.addView(name, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = look.dp(16) })
            val check = tv(act, look, 20f, Color.WHITE, true)
            check.text = if (a.pkg in sel) "✓" else ""
            check.gravity = Gravity.END
            row.addView(check, LinearLayout.LayoutParams(look.dp(36), -2))
            focusRow(row, look)
            row.setOnClickListener {
                if (!sel.remove(a.pkg)) sel.add(a.pkg)
                check.text = if (a.pkg in sel) "✓" else ""
            }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = look.dp(2) })
        }
        val btns = buttons(act, look, listOf<Pair<String, () -> Unit>>(
            "Cancel" to { d.dismiss() },
            "Done" to { d.dismiss(); onDone(sel) }
        ))
        box.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = look.dp(16) })
        d.show()
        list.getChildAt(0)?.requestFocus()
    }
}
