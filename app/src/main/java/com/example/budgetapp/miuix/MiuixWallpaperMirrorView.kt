package com.example.budgetapp.miuix

import android.content.Context
import android.graphics.Canvas
import android.view.View
import com.example.budgetapp.R

/**
 * Draws a pixel-aligned mirror of the live Miuix wallpaper host's background, so Haze can sample the
 * real wallpaper (not just the scrolling XML content) when blurring the top bar in custom-wallpaper mode.
 */
class MiuixWallpaperMirrorView(context: Context) : View(context) {
    private val myLoc = IntArray(2)
    private val hostLoc = IntArray(2)

    override fun onDraw(canvas: Canvas) {
        val root = rootView ?: return
        val host = root.findViewWithTag<View>("miuix_wallpaper_host")
            ?: root.findViewById<View>(R.id.root_layout)
            ?: return
        val bg = host.background ?: return
        if (host.width <= 0 || host.height <= 0) return
        getLocationInWindow(myLoc)
        host.getLocationInWindow(hostLoc)
        val save = canvas.save()
        canvas.translate((hostLoc[0] - myLoc[0]).toFloat(), (hostLoc[1] - myLoc[1]).toFloat())
        bg.setBounds(0, 0, host.width, host.height)
        bg.draw(canvas)
        canvas.restoreToCount(save)
    }
}
