package com.example.budgetapp.miuix.record

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.example.budgetapp.miuix.MiuixViewStyler
import com.example.budgetapp.miuix.MiuixWallpaperGlass

@Composable
internal fun RecordWallpaperBackdrop(modifier: Modifier, cornerRadiusDp: Float = 0f) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            View(context).apply {
                background = MiuixWallpaperGlass.createUniformGlassDrawable(
                    this, MiuixViewStyler.resolvePalette(context), cornerRadiusDp,
                    drawBorder = cornerRadiusDp > 0f
                )
            }
        }
    )
}

internal val LocalRecordWallpaper = compositionLocalOf { false }

