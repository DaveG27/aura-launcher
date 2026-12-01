package com.daveg.aura

import android.content.Context
import android.graphics.Typeface
import android.util.DisplayMetrics

/** A snapshot of every visual setting, resolved to pixels. Rebuilt whenever settings change. */
class Look(ctx: Context, st: Store) {
    private val dm: DisplayMetrics = ctx.resources.displayMetrics

    val accent: Int = st.i(K.ACCENT) or 0xFF000000.toInt()
    val tf: Typeface = Typeface.create(st.s(K.FONT), Typeface.NORMAL)
    val tfBold: Typeface = Typeface.create(st.s(K.FONT), Typeface.BOLD)
    val clockTf: Typeface = st.s(K.CLOCK_FONT).let { if (it == "ui") tf else Typeface.create(it, Typeface.NORMAL) }
    val textScale: Float = st.i(K.TEXT_SCALE) / 100f

    val radius: Float = dpf(st.i(K.RADIUS).toFloat())
    val spacing: Int = dp(st.i(K.SPACING))
    val zoom: Float = st.i(K.ZOOM) / 100f
    val fx: String = st.s(K.FOCUS_FX)
    val borderW: Int = dp(st.i(K.BORDER_W))
    val dim: Float = st.i(K.DIM_UNFOCUSED) / 100f
    val labels: String = st.s(K.LABELS)
    val shadows: Boolean = st.b(K.SHADOWS)

    val animMs: Long = when (st.s(K.ANIM)) {
        "off" -> 0L
        "fast" -> 110L
        "relaxed" -> 340L
        else -> 200L
    }

    val screenW: Int = dm.widthPixels
    val screenH: Int = dm.heightPixels
    val marginX: Int = maxOf(dp(16), (screenW * st.i(K.MARGIN) / 100f).toInt())

    fun dp(v: Int): Int = (v * dm.density + 0.5f).toInt()
    fun dpf(v: Float): Float = v * dm.density
}
