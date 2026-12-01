package com.daveg.aura

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** All preference keys. */
object K {
    const val ACCENT = "accent"
    const val FONT = "font"
    const val CLOCK_FONT = "clock_font"
    const val TEXT_SCALE = "text_scale"
    const val MARGIN = "margin"
    const val ANIM = "anim"

    const val CARD_STYLE = "card_style"
    const val CARD_SIZE = "card_size"
    const val RADIUS = "radius"
    const val SPACING = "spacing"
    const val ZOOM = "zoom"
    const val FOCUS_FX = "focus_fx"
    const val BORDER_W = "border_w"
    const val DIM_UNFOCUSED = "dim_unfocused"
    const val LABELS = "labels"
    const val SHADOWS = "shadows"

    const val ROW_TITLES = "row_titles"
    const val ROW_TITLE_SIZE = "row_title_size"
    const val ADD_TILE = "add_tile"

    const val WALL_TYPE = "wall_type"
    const val WALL_PRESET = "wall_preset"
    const val WALL_ANIMATE = "wall_animate"
    const val WALL_SPEED = "wall_speed"
    const val WALL_COLOR = "wall_color"
    const val WALL_IMAGE = "wall_image"
    const val WALL_VER = "wall_ver"
    const val WALL_BLUR = "wall_blur"
    const val WALL_DIM = "wall_dim"
    const val WALL_VIGNETTE = "wall_vignette"

    const val CLOCK = "clock"
    const val CLOCK_24 = "clock_24"
    const val CLOCK_SECONDS = "clock_seconds"
    const val CLOCK_SIZE = "clock_size"
    const val CLOCK_POS = "clock_pos"
    const val DATE = "date"
    const val DATE_STYLE = "date_style"
    const val GREETING = "greeting"
    const val NAME = "name"
    const val QUICK = "quick"
    const val QUICK_WIFI = "quick_wifi"
    const val QUICK_SYS = "quick_sys"

    const val SORT = "sort"
    const val SHOW_MOBILE = "show_mobile"
    const val HIDDEN = "hidden"
    const val CUSTOM_LABELS = "custom_labels"
    const val RECENT_COUNT = "recent_count"

    const val STARTUP_APP = "startup_app"
    const val HOME_OVERRIDE = "home_override"
    const val AUTO_UPDATE = "auto_update"

    const val ROWS = "rows"
}

/** One row on the home screen. */
class RowCfg(var id: String, var type: String, var title: String) {
    var style = ""        // "" = use the global default
    var size = -1         // -1 = use the global default
    var layout = "row"    // row | grid
    var labels = ""       // "" = use the global default
    var visible = true
    val apps = mutableListOf<String>()

    val isCustom get() = type == "custom"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("type", type).put("title", title)
        .put("style", style).put("size", size).put("layout", layout)
        .put("labels", labels).put("visible", visible)
        .put("apps", JSONArray(apps))

    companion object {
        fun from(o: JSONObject): RowCfg {
            val r = RowCfg(o.optString("id"), o.optString("type", "custom"), o.optString("title"))
            r.style = o.optString("style", "")
            r.size = o.optInt("size", -1)
            r.layout = o.optString("layout", "row")
            r.labels = o.optString("labels", "")
            r.visible = o.optBoolean("visible", true)
            val a = o.optJSONArray("apps")
            if (a != null) for (i in 0 until a.length()) r.apps.add(a.optString(i))
            return r
        }
    }
}

class Store(ctx: Context) {
    val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("aura", Context.MODE_PRIVATE)

    fun i(k: String): Int = sp.getInt(k, D[k] as? Int ?: 0)
    fun b(k: String): Boolean = sp.getBoolean(k, D[k] as? Boolean ?: false)
    fun s(k: String): String = sp.getString(k, D[k] as? String ?: "") ?: ""

    fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) {
            is Int -> e.putInt(k, v)
            is Boolean -> e.putBoolean(k, v)
            is String -> e.putString(k, v)
            is Long -> e.putLong(k, v)
            is Float -> e.putFloat(k, v)
        }
        e.apply()
    }

    // ---- hidden apps & custom names ----
    fun hidden(): MutableSet<String> {
        val a = try { JSONArray(s(K.HIDDEN)) } catch (e: Exception) { JSONArray() }
        val out = LinkedHashSet<String>()
        for (i in 0 until a.length()) out.add(a.optString(i))
        return out
    }

    fun setHidden(set: Set<String>) = put(K.HIDDEN, JSONArray(set.toList()).toString())

    fun labels(): MutableMap<String, String> {
        val o = try { JSONObject(s(K.CUSTOM_LABELS)) } catch (e: Exception) { JSONObject() }
        val m = HashMap<String, String>()
        for (k in o.keys()) m[k] = o.optString(k)
        return m
    }

    fun setLabel(pkg: String, name: String?) {
        val m = labels()
        if (name.isNullOrEmpty()) m.remove(pkg) else m[pkg] = name
        put(K.CUSTOM_LABELS, JSONObject(m as Map<*, *>).toString())
    }

    // ---- rows ----
    fun rows(): MutableList<RowCfg> {
        val raw = s(K.ROWS)
        if (raw.isEmpty()) return mutableListOf()
        return try {
            val a = JSONArray(raw)
            MutableList(a.length()) { RowCfg.from(a.getJSONObject(it)) }
        } catch (e: Exception) { mutableListOf() }
    }

    fun saveRows(rows: List<RowCfg>) {
        val a = JSONArray()
        for (r in rows) a.put(r.toJson())
        put(K.ROWS, a.toString())
    }

    fun editRows(f: (MutableList<RowCfg>) -> Unit) {
        val r = rows()
        f(r)
        saveRows(r)
    }

    // ---- backup ----
    fun backup(): String {
        val o = JSONObject()
        for ((k, v) in sp.all) {
            val e = JSONObject()
            when (v) {
                is Int -> e.put("t", "i").put("v", v)
                is Boolean -> e.put("t", "b").put("v", v)
                is String -> e.put("t", "s").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                else -> continue
            }
            o.put(k, e)
        }
        return JSONObject().put("app", "aura").put("version", 1).put("prefs", o).toString(2)
    }

    fun restore(json: String): Boolean {
        val p = JSONObject(json).optJSONObject("prefs") ?: return false
        val e = sp.edit().clear()
        for (k in p.keys()) {
            val x = p.getJSONObject(k)
            when (x.optString("t")) {
                "i" -> e.putInt(k, x.getInt("v"))
                "b" -> e.putBoolean(k, x.getBoolean("v"))
                "s" -> e.putString(k, x.getString("v"))
                "l" -> e.putLong(k, x.getLong("v"))
                "f" -> e.putFloat(k, x.getDouble("v").toFloat())
            }
        }
        e.apply()
        return true
    }

    companion object {
        fun newId(): String = "r" + System.nanoTime().toString(36)

        val D: Map<String, Any> = mapOf(
            K.ACCENT to 0xFF8B7CFF.toInt(),
            K.FONT to "sans-serif",
            K.CLOCK_FONT to "sans-serif-thin",
            K.TEXT_SCALE to 100,
            K.MARGIN to 5,
            K.ANIM to "normal",

            K.CARD_STYLE to "banner",
            K.CARD_SIZE to 1,
            K.RADIUS to 14,
            K.SPACING to 20,
            K.ZOOM to 112,
            K.FOCUS_FX to "glow_border",
            K.BORDER_W to 3,
            K.DIM_UNFOCUSED to 15,
            K.LABELS to "focus",
            K.SHADOWS to true,

            K.ROW_TITLES to true,
            K.ROW_TITLE_SIZE to 20,
            K.ADD_TILE to true,

            K.WALL_TYPE to "gradient",
            K.WALL_PRESET to "aurora",
            K.WALL_ANIMATE to true,
            K.WALL_SPEED to 3,
            K.WALL_COLOR to 0xFF101018.toInt(),
            K.WALL_IMAGE to "",
            K.WALL_VER to 0,
            K.WALL_BLUR to 0,
            K.WALL_DIM to 25,
            K.WALL_VIGNETTE to true,

            K.CLOCK to true,
            K.CLOCK_24 to true,
            K.CLOCK_SECONDS to false,
            K.CLOCK_SIZE to 64,
            K.CLOCK_POS to "left",
            K.DATE to true,
            K.DATE_STYLE to "long",
            K.GREETING to true,
            K.NAME to "",
            K.QUICK to true,
            K.QUICK_WIFI to true,
            K.QUICK_SYS to true,

            K.SORT to "az",
            K.SHOW_MOBILE to true,
            K.HIDDEN to "[]",
            K.CUSTOM_LABELS to "{}",
            K.RECENT_COUNT to 10,

            K.STARTUP_APP to "",
            K.HOME_OVERRIDE to false,
            K.AUTO_UPDATE to true,

            K.ROWS to ""
        )
    }
}

/** Launch history, kept apart from settings so it never triggers a redraw or ends up in backups. */
object Usage {
    lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        if (!::sp.isInitialized) sp = ctx.applicationContext.getSharedPreferences("aura_usage", Context.MODE_PRIVATE)
    }

    fun record(pkg: String) {
        if (!::sp.isInitialized) return
        sp.edit().putInt("c_$pkg", count(pkg) + 1).putLong("t_$pkg", System.currentTimeMillis()).apply()
    }

    fun count(pkg: String): Int = if (::sp.isInitialized) sp.getInt("c_$pkg", 0) else 0
    fun last(pkg: String): Long = if (::sp.isInitialized) sp.getLong("t_$pkg", 0L) else 0L
}
