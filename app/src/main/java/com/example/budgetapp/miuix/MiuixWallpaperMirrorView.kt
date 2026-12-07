package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.view.ViewTreeObserver
import com.example.budgetapp.R

/**
 * Draws a pixel-aligned mirror of the live Miuix wallpaper host's background ONLY inside the top
 * blur strip when Haze blur is active, and re-aligns automatically on pre-draw if its window
 * coordinates move (e.g. during ViewPager2 horizontal page swipes) so the wallpaper never shifts.
 */
class MiuixWallpaperMirrorView(context: Context) : View(context) {
    private val myLoc = IntArray(2)
    private val hostLoc = IntArray(2)
    private var lastDx = Int.MIN_VALUE
    private var lastDy = Int.MIN_VALUE

    var mirrorEnabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (mirrorEnabled && isAttachedToWindow && visibility == VISIBLE) {
            val host = findHost()
            if (host != null) {
                getLocationInWindow(myLoc)
                host.getLocationInWindow(hostLoc)
                val dx = hostLoc[0] - myLoc[0]
                val dy = hostLoc[1] - myLoc[1]
                if (dx != lastDx || dy != lastDy) {
                    invalidate()
                }
            }
        }
        true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(preDrawListener)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        super.onDetachedFromWindow()
    }

    private fun findHost(): View? {
        val root = rootView ?: return null
        return root.findViewWithTag<View>("miuix_wallpaper_host")
            ?: root.findViewById<View>(R.id.root_layout)
    }

    override fun onDraw(canvas: Canvas) {
        if (!mirrorEnabled) return
        val host = findHost() ?: return
        val bg = host.background ?: return
        if (host.width <= 0 || host.height <= 0) return
        getLocationInWindow(myLoc)
        host.getLocationInWindow(hostLoc)
        val dx = hostLoc[0] - myLoc[0]
        val dy = hostLoc[1] - myLoc[1]
        lastDx = dx
        lastDy = dy
        val save = canvas.save()
        canvas.translate(dx.toFloat(), dy.toFloat())
        bg.setBounds(0, 0, host.width, host.height)
        bg.draw(canvas)
        canvas.restoreToCount(save)
    }
}
