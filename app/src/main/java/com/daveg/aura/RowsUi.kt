package com.daveg.aura

import android.app.Activity

/** Row editing menus, shared by the home screen and the settings panel. */
object RowsUi {
    val TYPES = linkedMapOf(
        "custom" to "Custom",
        "recent" to "Recently used",
        "most" to "Most used",
        "all" to "All apps",
        "tv" to "TV apps",
        "mobile" to "Phone & sideloaded apps"
    )
    val LABELS = listOf("" to "Use default", "always" to "Always", "focus" to "When focused", "never" to "Never")

    fun labelOf(st: Store, pkg: String): String = st.labels()[pkg] ?: Apps.get(pkg)?.sysLabel ?: pkg

    fun sortedApps(st: Store): List<AppEntry> {
        val names = st.labels()
        return Apps.list.sortedBy { (names[it.pkg] ?: it.sysLabel).lowercase() }
    }

    fun describe(r: RowCfg): String {
        val style = Cards.STYLES.firstOrNull { it.first == r.style }?.second ?: "Default style"
        val size = if (r.size in 0..3) Cards.SIZES[r.size] else "default size"
        val what = if (r.isCustom) "${r.apps.size} apps" else TYPES[r.type] ?: r.type
        val layout = if (r.layout == "grid") "Grid" else "Row"
        return (if (r.visible) "" else "Hidden · ") + "$what · $style · $size · $layout"
    }

    fun rowMenu(act: Activity, st: Store, id: String, done: () -> Unit) {
        val r = st.rows().find { it.id == id } ?: return
        fun edit(f: (RowCfg) -> Unit) {
            st.editRows { rs -> rs.find { it.id == id }?.let(f) }
            done()
        }
        val opts = ArrayList<Pair<String, () -> Unit>>()
        opts.add("Rename" to {
            Ui.input(act, "Rename row", r.title, "") { n -> if (n.isNotEmpty()) edit { it.title = n } }
        })
        opts.add("Card style" to {
            val cur = if (r.style.isEmpty()) 0 else Cards.STYLES.indexOfFirst { it.first == r.style } + 1
            Ui.menu(act, "Card style", listOf("Use default") + Cards.STYLES.map { it.second }, cur) { i ->
                edit { it.style = if (i == 0) "" else Cards.STYLES[i - 1].first }
            }
        })
        opts.add("Card size" to {
            Ui.menu(act, "Card size", listOf("Use default") + Cards.SIZES, r.size + 1) { i -> edit { it.size = i - 1 } }
        })
        opts.add("Layout" to {
            Ui.menu(act, "Layout", listOf("Single scrolling row", "Grid that wraps"), if (r.layout == "grid") 1 else 0) { i ->
                edit { it.layout = if (i == 1) "grid" else "row" }
            }
        })
        opts.add("App names" to {
            val cur = LABELS.indexOfFirst { it.first == r.labels }.coerceAtLeast(0)
            Ui.menu(act, "Show app names", LABELS.map { it.second }, cur) { i -> edit { it.labels = LABELS[i].first } }
        })
        if (r.isCustom) opts.add("Choose apps…" to {
            Ui.appPicker(act, r.title, sortedApps(st), r.apps.toSet(), { labelOf(st, it) }) { sel ->
                edit { row ->
                    row.apps.retainAll(sel)
                    for (p in sel) if (p !in row.apps) row.apps.add(p)
                }
            }
        })
        opts.add("Move row up" to {
            st.editRows { rs ->
                val i = rs.indexOfFirst { it.id == id }
                if (i > 0) rs.add(i - 1, rs.removeAt(i))
            }
            done()
        })
        opts.add("Move row down" to {
            st.editRows { rs ->
                val i = rs.indexOfFirst { it.id == id }
                if (i >= 0 && i < rs.size - 1) rs.add(i + 1, rs.removeAt(i))
            }
            done()
        })
        opts.add((if (r.visible) "Hide row" else "Show row") to { edit { it.visible = !it.visible } })
        opts.add("Delete row" to {
            Ui.confirm(act, "Delete “${r.title}”?", "The apps stay installed — only this row goes.", "Delete") {
                st.editRows { rs -> rs.removeAll { it.id == id } }
                done()
            }
        })
        Ui.menu(act, r.title, opts.map { it.first }) { opts[it].second() }
    }

    fun addCustom(act: Activity, st: Store, firstApp: String? = null, done: () -> Unit) {
        Ui.input(act, "New row name", "", "e.g. Sport, Movies, Kids") { n ->
            if (n.isNotEmpty()) {
                st.editRows { rs ->
                    val row = RowCfg(Store.newId(), "custom", n)
                    if (firstApp != null) row.apps.add(firstApp)
                    rs.add(row)
                }
                done()
            }
        }
    }

    fun addSmart(act: Activity, st: Store, done: () -> Unit) {
        val types = TYPES.keys.filter { it != "custom" }
        Ui.menu(act, "Add a smart row", types.map { TYPES[it] ?: it }) { i ->
            val t = types[i]
            st.editRows { rs ->
                val row = RowCfg(Store.newId(), t, TYPES[t] ?: t)
                if (t == "all" || t == "tv" || t == "mobile") { row.layout = "grid"; row.size = 0 }
                else { row.style = "tile" }
                rs.add(row)
            }
            done()
        }
    }
}
