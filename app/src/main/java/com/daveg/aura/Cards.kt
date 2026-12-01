package com.daveg.aura

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** Builds the app cards in all six styles, with their focus animation. */
object Cards {
    val STYLES = listOf(
        "banner" to "Banner", "tile" to "Tile", "poster" to "Poster",
        "icon" to "Icon", "circle" to "Circle", "compact" to "Compact"
    )
    val SIZES = listOf("Small", "Medium", "Large", "Extra large")

    fun dims(look: Look, style: String, size: Int): Pair<Int, Int> {
        val s = size.coerceIn(0, 3)
        return when (style) {
            "tile" -> intArrayOf(112, 140, 172, 212)[s].let { look.dp(it) to look.dp(it) }
            "icon", "circle" -> intArrayOf(84, 108, 132, 164)[s].let { look.dp(it) to look.dp(it) }
            "poster" -> intArrayOf(112, 140, 170, 210)[s].let { look.dp(it) to look.dp(it * 3 / 2) }
            "compact" -> look.dp(intArrayOf(200, 240, 285, 340)[s]) to look.dp(intArrayOf(56, 64, 74, 86)[s])
            else -> intArrayOf(160, 200, 250, 312)[s].let { look.dp(it) to look.dp(it * 9 / 16) }
        }
    }

    /** Drawables can only live in one view at a time, so every card gets its own copy. */
    fun fresh(d: Drawable?): Drawable? = d?.constantState?.newDrawable()?.mutate() ?: d

    private fun shade(c: Int, f: Float): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(c, hsv)
        hsv[2] = (hsv[2] * f).coerceIn(0f, 1f)
        return Color.HSVToColor(hsv)
    }

    private fun iconView(ctx: Context, app: AppEntry) = ImageView(ctx).apply {
        setImageDrawable(fresh(app.icon))
        scaleType = ImageView.ScaleType.FIT_CENTER
    }

    private fun innerName(ctx: Context, look: Look, label: String, sp: Float): TextView =
        Ui.tv(ctx, look, sp, 0xF2FFFFFF.toInt(), true).apply {
            text = label
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setShadowLayer(6f, 0f, 1f, 0x99000000.toInt())
        }

    fun app(
        ctx: Context, look: Look, app: AppEntry, label: String,
        style: String, size: Int, labelMode: String
    ): LinearLayout {
        val (w, h) = dims(look, style, size)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isFocusable = true
            isClickable = true
            isLongClickable = true
            clipChildren = false
            clipToPadding = false
        }
        val frame = FrameLayout(ctx)
        val bg = GradientDrawable()
        if (style == "circle") bg.shape = GradientDrawable.OVAL
        else bg.cornerRadius = if (style == "compact") minOf(look.radius, h / 2f) else look.radius

        val hasBanner = app.banner != null
        val idle: Int = when {
            style == "icon" -> Color.TRANSPARENT
            style == "compact" -> 0x1FFFFFFF
            style == "banner" && hasBanner -> Color.BLACK
            else -> 0
        }
        if (style == "icon" || style == "compact" || (style == "banner" && hasBanner)) {
            bg.setColor(idle)
        } else {
            bg.orientation = GradientDrawable.Orientation.TL_BR
            bg.setColors(intArrayOf(shade(app.color, 1.35f), shade(app.color, 0.55f)))
        }
        frame.background = bg
        frame.clipToOutline = true

        when (style) {
            "banner" -> if (hasBanner) {
                val iv = ImageView(ctx)
                iv.setImageDrawable(fresh(app.banner))
                iv.scaleType = ImageView.ScaleType.CENTER_CROP
                frame.addView(iv, FrameLayout.LayoutParams(-1, -1))
            } else {
                val s = (h * 0.44f).toInt()
                frame.addView(iconView(ctx, app), FrameLayout.LayoutParams(s, s, Gravity.CENTER).apply { bottomMargin = (h * 0.14f).toInt() })
                frame.addView(innerName(ctx, look, label, 12f), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                    setMargins(look.dp(8), 0, look.dp(8), (h * 0.09f).toInt())
                })
            }
            "tile" -> {
                val s = (w * 0.52f).toInt()
                frame.addView(iconView(ctx, app), FrameLayout.LayoutParams(s, s, Gravity.CENTER))
            }
            "poster" -> {
                val s = (w * 0.56f).toInt()
                frame.addView(iconView(ctx, app), FrameLayout.LayoutParams(s, s, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = (h * 0.22f).toInt() })
                frame.addView(innerName(ctx, look, label, 13f), FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                    setMargins(look.dp(8), 0, look.dp(8), (h * 0.1f).toInt())
                })
            }
            "icon" -> {
                val s = (w * 0.8f).toInt()
                frame.addView(iconView(ctx, app), FrameLayout.LayoutParams(s, s, Gravity.CENTER))
            }
            "circle" -> {
                val s = (w * 0.58f).toInt()
                frame.addView(iconView(ctx, app), FrameLayout.LayoutParams(s, s, Gravity.CENTER))
            }
            "compact" -> {
                val inner = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding((h * 0.22f).toInt(), 0, look.dp(14), 0)
                }
                val s = (h * 0.6f).toInt()
                inner.addView(iconView(ctx, app), LinearLayout.LayoutParams(s, s))
                val t = Ui.tv(ctx, look, 15f, Color.WHITE, true).apply {
                    text = label
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                inner.addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = look.dp(12) })
                frame.addView(inner, FrameLayout.LayoutParams(-1, -1))
            }
        }
        card.addView(frame, LinearLayout.LayoutParams(w, h))

        val showLabel = style != "compact" && labelMode != "never"
        val lbl: TextView? = if (showLabel) Ui.tv(ctx, look, 14f, 0xCCFFFFFF.toInt()).apply {
            text = label
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            setShadowLayer(8f, 0f, 1f, 0xAA000000.toInt())
            alpha = if (labelMode == "focus") 0f else 1f
        } else null
        if (lbl != null) card.addView(lbl, LinearLayout.LayoutParams(w, -2).apply { topMargin = look.dp(10) })

        val canShadow = look.shadows && style != "icon" && style != "compact"
        val baseElev = if (canShadow) look.dpf(3f) else 0f
        frame.elevation = baseElev
        card.alpha = 1f - look.dim
        card.setOnFocusChangeListener { _, f ->
            focus(card, frame, bg, style, idle, lbl, look, labelMode, f, baseElev, canShadow)
        }
        return card
    }

    private fun focus(
        card: View, frame: View, bg: GradientDrawable, style: String, idle: Int, lbl: TextView?,
        look: Look, labelMode: String, f: Boolean, baseElev: Float, canShadow: Boolean
    ) {
        val fx = look.fx
        val s = if (f) look.zoom else 1f
        val lift = if (f && fx == "lift") -look.dpf(10f) else 0f
        card.animate().scaleX(s).scaleY(s).translationY(lift)
            .alpha(if (f) 1f else 1f - look.dim)
            .setDuration(look.animMs).setInterpolator(DecelerateInterpolator(1.6f)).start()
        card.translationZ = if (f) look.dpf(12f) else 0f

        val border = f && (fx == "glow_border" || fx == "border")
        if (border) bg.setStroke(look.borderW, look.accent) else bg.setStroke(0, Color.TRANSPARENT)
        if (style == "icon") bg.setColor(if (f) 0x26FFFFFF else idle)
        if (style == "compact") bg.setColor(if (f) Ui.withAlpha(look.accent, 0xE6) else idle)

        val glow = f && canShadow && (fx == "glow_border" || fx == "glow" || fx == "lift")
        frame.elevation = if (glow) look.dpf(if (fx == "lift") 22f else 16f) else baseElev
        if (Build.VERSION.SDK_INT >= 28) {
            val sc = if (glow && fx != "lift") look.accent else Color.BLACK
            frame.outlineSpotShadowColor = sc
            frame.outlineAmbientShadowColor = sc
        }
        if (lbl != null) {
            lbl.setTextColor(if (f) Color.WHITE else 0xCCFFFFFF.toInt())
            if (labelMode == "focus") lbl.animate().alpha(if (f) 1f else 0f).setDuration(look.animMs).start()
        }
    }

    /** The dashed "+" tile at the end of custom rows. */
    fun add(ctx: Context, look: Look, style: String, size: Int): LinearLayout {
        val (w, h) = dims(look, style, size)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isFocusable = true
            isClickable = true
            clipChildren = false
            clipToPadding = false
        }
        val bg = GradientDrawable().apply {
            if (style == "circle") shape = GradientDrawable.OVAL
            else cornerRadius = if (style == "compact") minOf(look.radius, h / 2f) else look.radius
            setColor(0x14FFFFFF)
            setStroke(look.dp(2), 0x55FFFFFF, look.dpf(8f), look.dpf(6f))
        }
        val frame = FrameLayout(ctx)
        frame.background = bg
        val plus = Ui.tv(ctx, look, 10f, 0xCCFFFFFF.toInt()).apply {
            text = if (style == "compact") "+  Add apps" else "+"
            gravity = Gravity.CENTER
            typeface = look.tf
            setTextSize(TypedValue.COMPLEX_UNIT_PX, if (style == "compact") h * 0.3f else minOf(w, h) * 0.42f)
        }
        frame.addView(plus, FrameLayout.LayoutParams(-1, -1))
        card.addView(frame, LinearLayout.LayoutParams(w, h))
        if (style != "compact") {
            val l = Ui.tv(ctx, look, 14f, 0x99FFFFFF.toInt()).apply { text = "Add apps"; gravity = Gravity.CENTER }
            card.addView(l, LinearLayout.LayoutParams(w, -2).apply { topMargin = look.dp(10) })
        }
        card.alpha = 0.75f
        card.setOnFocusChangeListener { _, f ->
            val s = if (f) look.zoom else 1f
            card.animate().scaleX(s).scaleY(s).alpha(if (f) 1f else 0.75f).setDuration(look.animMs).start()
            card.translationZ = if (f) look.dpf(12f) else 0f
            if (f) bg.setStroke(look.borderW, look.accent) else bg.setStroke(look.dp(2), 0x55FFFFFF, look.dpf(8f), look.dpf(6f))
        }
        return card
    }
}
