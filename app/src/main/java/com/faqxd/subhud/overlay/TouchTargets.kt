package com.faqxd.subhud.overlay

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup

/**
 * Larger touch areas for the small controls of [container], without
 * changing how anything looks: a touch that lands on the container's own
 * blank space (its padding, the gaps between controls, text that takes no
 * touches) within [minSizePx] around one of [targets] goes to the nearest
 * such target, as if it had landed on its edge. A touch on a view is that
 * view's as always, so the larger areas never take one from another
 * control. Hidden and disabled targets are left out.
 *
 * Feed it the container's touches from its touch listener ([onTouch]);
 * the touches it doesn't take are the listener's own (say, to drag the
 * window). Main thread only.
 */
class TouchTargets(
    private val container: ViewGroup,
    private val targets: List<View>,
    private val minSizePx: Int,
) {

    private val touchSlop = ViewConfiguration.get(container.context).scaledTouchSlop
    private val bounds = Rect()
    // The target the touch going on now goes to; null while there is none.
    private var routed: View? = null

    /**
     * Pass [event], in the container's coordinates, to the target it went
     * down near. False if it went down near none: the caller has it then.
     */
    fun onTouch(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) routed = nearest(event.x, event.y)
        val target = routed ?: return false
        boundsOf(target)
        // Near the target, the touch is on its edge; away from it, where it
        // is, so that the target lets go of it as it would of its own.
        val (reachX, reachY) = reach(bounds)
        val near = !bounds.isEmpty &&
            event.x >= bounds.left - reachX - touchSlop && event.x < bounds.right + reachX + touchSlop &&
            event.y >= bounds.top - reachY - touchSlop && event.y < bounds.bottom + reachY + touchSlop
        val x = if (near) event.x.coerceIn(bounds.left.toFloat(), bounds.right - 1f) else event.x
        val y = if (near) event.y.coerceIn(bounds.top.toFloat(), bounds.bottom - 1f) else event.y
        val forwarded = MotionEvent.obtain(event)
        forwarded.setLocation(x - bounds.left, y - bounds.top)
        target.dispatchTouchEvent(forwarded)
        forwarded.recycle()
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) routed = null
        return true
    }

    /** The target whose larger area holds ([x], [y]) and that is closest to it; null if none. */
    private fun nearest(x: Float, y: Float): View? {
        var best: View? = null
        var bestDistance = Float.MAX_VALUE
        for (target in targets) {
            if (!target.isShown || !target.isEnabled || target.width == 0 || target.height == 0) continue
            boundsOf(target)
            val (reachX, reachY) = reach(bounds)
            val dx = maxOf(bounds.left - x, 0f, x - bounds.right)
            val dy = maxOf(bounds.top - y, 0f, y - bounds.bottom)
            if (dx > reachX || dy > reachY) continue
            val distance = dx * dx + dy * dy
            if (distance < bestDistance) {
                best = target
                bestDistance = distance
            }
        }
        return best
    }

    /** How far beyond its sides a touch on a target of [rect] counts, across and down, to make it [minSizePx]. */
    private fun reach(rect: Rect): Pair<Int, Int> =
        ((minSizePx - rect.width()) / 2).coerceAtLeast(0) to ((minSizePx - rect.height()) / 2).coerceAtLeast(0)

    /** Put [target]'s bounds, in the container's coordinates, into [bounds]. */
    private fun boundsOf(target: View) {
        bounds.set(0, 0, target.width, target.height)
        container.offsetDescendantRectToMyCoords(target, bounds)
    }
}
