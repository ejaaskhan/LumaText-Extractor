package com.example.capture

import android.graphics.Bitmap

/**
 * Ultra-fast sampled frame validator (< 0.3ms) used by ScreenCaptureService to reject
 * uninitialized / uncomposited all-black or transparent buffers emitted by SurfaceFlinger
 * on the first frame(s) of a newly attached VirtualDisplay.
 */
object FrameValidator {

    private const val GRID_STEPS = 24
    private const val MIN_VISIBLE_CHANNEL = 6
    private const val MIN_VISIBLE_ALPHA = 16

    /**
     * Returns true when every sampled pixel across the frame is completely black or transparent,
     * indicating an uncomposited VirtualDisplay buffer rather than real UI content.
     */
    fun isBlankOrBlack(bitmap: Bitmap): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0 || bitmap.isRecycled) return true
        return isBlankOrBlackGrid(bitmap.width, bitmap.height) { x, y ->
            bitmap.getPixel(x, y)
        }
    }

    internal fun isBlankOrBlackGrid(
        width: Int,
        height: Int,
        pixelAt: (x: Int, y: Int) -> Int
    ): Boolean {
        if (width <= 0 || height <= 0) return true

        val startX = (width * 0.04f).toInt().coerceIn(0, width - 1)
        val endX = (width * 0.96f).toInt().coerceIn(startX, width - 1)
        val startY = (height * 0.04f).toInt().coerceIn(0, height - 1)
        val endY = (height * 0.96f).toInt().coerceIn(startY, height - 1)

        val stepX = ((endX - startX).toFloat() / GRID_STEPS).coerceAtLeast(1f)
        val stepY = ((endY - startY).toFloat() / GRID_STEPS).coerceAtLeast(1f)

        var y = startY.toFloat()
        while (y <= endY) {
            val py = y.toInt().coerceIn(0, height - 1)
            var x = startX.toFloat()
            while (x <= endX) {
                val px = x.toInt().coerceIn(0, width - 1)
                if (isVisibleNonBlackPixel(pixelAt(px, py))) {
                    return false
                }
                x += stepX
            }
            y += stepY
        }
        return true
    }

    internal fun isVisibleNonBlackPixel(argb: Int): Boolean {
        val alpha = (argb ushr 24) and 0xFF
        if (alpha <= MIN_VISIBLE_ALPHA) return false
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return r > MIN_VISIBLE_CHANNEL || g > MIN_VISIBLE_CHANNEL || b > MIN_VISIBLE_CHANNEL
    }
}
