package com.daveg.aura

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

object Presets {
    val ALL = listOf(
        "aurora" to "Aurora", "sunset" to "Sunset", "ocean" to "Ocean", "midnight" to "Midnight",
        "forest" to "Forest", "ember" to "Ember", "rose" to "Rose gold", "neon" to "Neon", "graphite" to "Graphite"
    )

    private fun c(vararg v: Long) = IntArray(v.size) { v[it].toInt() }

    /** [0] is the base colour, [1..3] are the drifting light blobs. */
    fun colors(id: String): IntArray = when (id) {
        "sunset" -> c(0xFF140A12, 0xFFE8505B, 0xFFF9A03F, 0xFF6A2C70)
        "ocean" -> c(0xFF050D18, 0xFF0F6E9E, 0xFF14B8A6, 0xFF1E3A8A)
        "midnight" -> c(0xFF04040A, 0xFF1E1B4B, 0xFF312E81, 0xFF0F172A)
        "forest" -> c(0xFF06100A, 0xFF166534, 0xFF4D7C0F, 0xFF064E3B)
        "ember" -> c(0xFF0F0604, 0xFFB91C1C, 0xFFEA580C, 0xFF7C2D12)
        "rose" -> c(0xFF120A0E, 0xFFBE7C8C, 0xFFE8B4A0, 0xFF6D3A5A)
        "neon" -> c(0xFF07040F, 0xFFFF2E93, 0xFF00E5FF, 0xFF7C3AED)
        "graphite" -> c(0xFF0B0B0E, 0xFF3F3F46, 0xFF52525B, 0xFF27272A)
        else -> c(0xFF060A14, 0xFF16A085, 0xFF6D3FD1, 0xFF0E4D80)
    }
}

/** Full-screen wallpaper: a living gradient, a solid colour, or a (blurred) photo, with dimming and vignette. */
class Backdrop(ctx: Context) : View(ctx) {
    var paused = false
        set(v) { field = v; if (!v) invalidate() }

    private var type = "gradient"
    private var cols = Presets.colors("aurora")
    private var animate = true
    private var speed = 3
    private var solid = Color.BLACK
    private var dim = 0f
    private var vignette = true
    private var imgPath = ""
    private var blur = 0
    private var ver = 0

    private var bmp: Bitmap? = null
    private var bmpKey = ""
    private val blobs = arrayOfNulls<RadialGradient>(3)
    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val vigPaint = Paint()
    private val m = Matrix()
    private val dst = RectF()

    fun configure(st: Store) {
        type = st.s(K.WALL_TYPE)
        val nc = Presets.colors(st.s(K.WALL_PRESET))
        if (!nc.contentEquals(cols)) { cols = nc; blobs.fill(null) }
        animate = st.b(K.WALL_ANIMATE)
        speed = st.i(K.WALL_SPEED)
        solid = st.i(K.WALL_COLOR) or 0xFF000000.toInt()
        dim = st.i(K.WALL_DIM) / 100f
        vignette = st.b(K.WALL_VIGNETTE)
        imgPath = st.s(K.WALL_IMAGE)
        blur = st.i(K.WALL_BLUR)
        ver = st.i(K.WALL_VER)
        loadImageIfNeeded()
        invalidate()
    }

    private fun loadImageIfNeeded() {
        if (type != "image" || imgPath.isEmpty() || width == 0 || height == 0) return
        val key = "$imgPath|$blur|$ver|${width}x$height"
        if (key == bmpKey) return
        bmpKey = key
        val w = width; val h = height; val p = imgPath; val b = blur
        Thread {
            val out = try { decode(p, w, h, b) } catch (t: Throwable) { null }
            post { if (bmpKey == key) { bmp = out; invalidate() } }
        }.start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        blobs.fill(null)
        vigPaint.shader = RadialGradient(
            w / 2f, h * 0.45f, max(w, h) * 0.75f,
            intArrayOf(0x00000000, 0x00000000, 0xB0000000.toInt()),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
        loadImageIfNeeded()
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        when (type) {
            "solid" -> c.drawColor(solid)
            "image" -> {
                val b = bmp
                if (b != null) { dst.set(0f, 0f, w, h); c.drawBitmap(b, null, dst, bmpPaint) }
                else drawGradient(c, w, h, false)
            }
            else -> drawGradient(c, w, h, animate)
        }
        if (dim > 0f) c.drawColor(Color.argb((dim * 255).toInt(), 0, 0, 0))
        if (vignette) c.drawRect(0f, 0f, w, h, vigPaint)
        if (type == "gradient" && animate && !paused) postInvalidateDelayed(40)
    }

    private fun drawGradient(c: Canvas, w: Float, h: Float, moving: Boolean) {
        c.drawColor(cols[0])
        val t = if (moving) SystemClock.uptimeMillis() / 1000f * (0.03f + speed * 0.025f) else 0f
        val r = max(w, h) * 0.7f
        val bx = floatArrayOf(0.15f, 0.88f, 0.55f)
        val by = floatArrayOf(0.12f, 0.32f, 0.98f)
        for (i in 0 until 3) {
            val col = cols[i + 1]
            val sh = blobs[i] ?: RadialGradient(
                0f, 0f, r,
                intArrayOf(Ui.withAlpha(col, 0xD0), Ui.withAlpha(col, 0x50), Ui.withAlpha(col, 0)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
            ).also { blobs[i] = it }
            val x = w * bx[i] + sin(t + i * 2.1f) * w * 0.16f
            val y = h * by[i] + cos(t * 0.8f + i * 1.3f) * h * 0.18f
            m.setTranslate(x, y)
            sh.setLocalMatrix(m)
            blobPaint.shader = sh
            c.drawRect(0f, 0f, w, h, blobPaint)
        }
    }

    companion object {
        fun decode(path: String, w: Int, h: Int, blur: Int): Bitmap? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, o)
            if (o.outWidth <= 0 || o.outHeight <= 0) return null
            var s = 1
            while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2
            val src = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
            val sr = src.width.toFloat() / src.height
            val tr = w.toFloat() / h
            val cw: Int
            val ch: Int
            if (sr > tr) { ch = src.height; cw = (src.height * tr).toInt().coerceAtMost(src.width) }
            else { cw = src.width; ch = (src.width / tr).toInt().coerceAtMost(src.height) }
            val cropped = Bitmap.createBitmap(src, (src.width - cw) / 2, (src.height - ch) / 2, cw, ch)
            val f = if (blur <= 0) 1 else 1 + blur
            val out = Bitmap.createScaledBitmap(cropped, max(8, w / f), max(8, h / f), true)
            return if (blur > 0) boxBlur(out, 2) else out
        }

        private fun boxBlur(b: Bitmap, passes: Int): Bitmap {
            val w = b.width
            val h = b.height
            val px = IntArray(w * h)
            val tmp = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h)
            fun avg(a: Int, c: Int, d: Int): Int {
                val r = (((a shr 16) and 0xFF) + ((c shr 16) and 0xFF) + ((d shr 16) and 0xFF)) / 3
                val g = (((a shr 8) and 0xFF) + ((c shr 8) and 0xFF) + ((d shr 8) and 0xFF)) / 3
                val bl = ((a and 0xFF) + (c and 0xFF) + (d and 0xFF)) / 3
                return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
            }
            repeat(passes) {
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        tmp[row + x] = avg(px[row + maxOf(x - 1, 0)], px[row + x], px[row + minOf(x + 1, w - 1)])
                    }
                }
                for (y in 0 until h) {
                    val up = maxOf(y - 1, 0) * w
                    val dn = minOf(y + 1, h - 1) * w
                    val row = y * w
                    for (x in 0 until w) px[row + x] = avg(tmp[up + x], tmp[row + x], tmp[dn + x])
                }
            }
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            out.setPixels(px, 0, w, 0, 0, w, h)
            return out
        }
    }
}
