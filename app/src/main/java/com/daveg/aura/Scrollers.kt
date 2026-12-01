package com.daveg.aura

import android.content.Context
import android.graphics.Rect
import android.view.KeyEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import kotlin.math.max

/**
 * Vertical scroller that keeps the focused row pinned just below the header and glides to it,
 * instead of ScrollView's default "scroll the minimum amount" jump.
 */
class FocusScrollView(ctx: Context) : ScrollView(ctx) {
    var anchorFor: ((View) -> View)? = null
    var topGap = 0

    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect?): Int = 0

    // Let the normal focus search handle D-pad up/down; we do the scrolling ourselves.
    override fun executeKeyEvent(event: KeyEvent): Boolean = false

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        if (focused != null) post { align(focused) }
    }

    private fun isDescendant(v: View): Boolean {
        var p = v.parent
        while (p != null) {
            if (p === this) return true
            p = p.parent
        }
        return false
    }

    fun align(v: View) {
        val a = anchorFor?.invoke(v) ?: v
        if (!a.isAttachedToWindow || !isDescendant(a)) return
        val content = getChildAt(0) ?: return
        val r = Rect()
        a.getDrawingRect(r)
        offsetDescendantRectToMyCoords(a, r)
        val maxScroll = max(0, content.height - (height - paddingTop - paddingBottom))
        val target = (r.top - paddingTop - topGap).coerceIn(0, maxScroll)
        if (target != scrollY) smoothScrollTo(0, target)
    }
}

/** Horizontal row that keeps a comfortable gap between the focused card and the screen edge. */
class Strip(ctx: Context, private val edge: Int) : HorizontalScrollView(ctx) {
    override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect?): Int {
        if (rect != null) { rect.left -= edge; rect.right += edge }
        return super.computeScrollDeltaToGetChildRectOnScreen(rect)
    }
}
