package com.daveg.aura

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import java.util.concurrent.ConcurrentHashMap

class AppEntry(
    val pkg: String,
    val cls: String,
    val sysLabel: String,
    val isTv: Boolean,
    val installed: Long
) {
    var icon: Drawable? = null
    var banner: Drawable? = null
    var color: Int = 0xFF2A2A3A.toInt()
}

/** Finds every launchable app (TV and phone apps), with hi-res icons, banners and a brand colour. */
object Apps {
    @Volatile var list: List<AppEntry> = emptyList()
    private val cache = ConcurrentHashMap<String, AppEntry>()

    fun get(pkg: String): AppEntry? = cache[pkg]

    fun invalidate(pkg: String?) {
        if (pkg == null) cache.clear() else cache.remove(pkg)
    }

    fun load(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val found = LinkedHashMap<String, Pair<ActivityInfo, Boolean>>()

        val tv = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        for (ri in pm.queryIntentActivities(tv, 0)) {
            val ai = ri.activityInfo ?: continue
            if (ai.packageName == ctx.packageName) continue
            if (!found.containsKey(ai.packageName)) found[ai.packageName] = ai to true
        }
        val phone = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        for (ri in pm.queryIntentActivities(phone, 0)) {
            val ai = ri.activityInfo ?: continue
            if (ai.packageName == ctx.packageName) continue
            if (!found.containsKey(ai.packageName)) found[ai.packageName] = ai to false
        }

        val out = ArrayList<AppEntry>()
        for ((pkg, pair) in found) {
            val ai = pair.first
            val old = cache[pkg]
            if (old != null && old.cls == ai.name) { out.add(old); continue }
            val label = try { ai.loadLabel(pm).toString() } catch (e: Exception) { pkg }
            val installed = try { pm.getPackageInfo(pkg, 0).firstInstallTime } catch (e: Exception) { 0L }
            val e = AppEntry(pkg, ai.name, label, pair.second, installed)
            e.banner = try { ai.loadBanner(pm) ?: ai.applicationInfo.loadBanner(pm) } catch (x: Throwable) { null }
            e.icon = hiResIcon(pm, ai)
            e.color = dominant(e.banner ?: e.icon)
            cache[pkg] = e
            out.add(e)
        }
        cache.keys.retainAll(found.keys)
        list = out
        return out
    }

    private fun hiResIcon(pm: PackageManager, ai: ActivityInfo): Drawable? {
        try {
            val res = pm.getResourcesForApplication(ai.applicationInfo)
            val id = ai.iconResource
            if (id != 0) {
                val d = res.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
                if (d != null) return d
            }
        } catch (t: Throwable) { }
        return try { ai.loadIcon(pm) } catch (t: Throwable) { null }
    }

    /** A rich, slightly deepened version of the image's most vivid colour, used for card backgrounds. */
    fun dominant(d: Drawable?): Int {
        val fallback = 0xFF2A2A3A.toInt()
        if (d == null) return fallback
        return try {
            val n = 24
            val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val old = Rect(d.bounds)
            d.setBounds(0, 0, n, n)
            d.draw(c)
            d.bounds = old
            var r = 0f; var g = 0f; var b = 0f; var w = 0f
            val hsv = FloatArray(3)
            for (y in 0 until n) for (x in 0 until n) {
                val p = bmp.getPixel(x, y)
                if (Color.alpha(p) < 128) continue
                Color.colorToHSV(p, hsv)
                val weight = 0.15f + hsv[1] * hsv[2] * 4f
                r += Color.red(p) * weight; g += Color.green(p) * weight; b += Color.blue(p) * weight; w += weight
            }
            bmp.recycle()
            if (w <= 0f) return fallback
            val avg = Color.rgb((r / w).toInt(), (g / w).toInt(), (b / w).toInt())
            Color.colorToHSV(avg, hsv)
            hsv[1] = minOf(hsv[1] * 1.15f, 0.85f)
            hsv[2] = hsv[2].coerceIn(0.28f, 0.6f)
            Color.HSVToColor(hsv)
        } catch (t: Throwable) { fallback }
    }
}
