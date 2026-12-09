package com.example.capture

import android.graphics.Bitmap
import com.example.data.settings.OcrLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ExtractionPayload(
    val historyId: Long?,
    val text: String,
    val language: OcrLanguage,
    val durationMs: Long,
    val timestampMillis: Long = System.currentTimeMillis(),
    val canRetryFullImage: Boolean = false
)

/**
 * High-speed in-memory bridge between ScreenCaptureService, FloatingBubbleService,
 * SelectionActivity, and MainActivity (zero disk serialization latency).
 */
object ScreenCaptureHolder {

    @Volatile
    private var capturedBitmap: Bitmap? = null

    private val _isBubbleRunning = MutableStateFlow(false)
    val isBubbleRunning: StateFlow<Boolean> = _isBubbleRunning.asStateFlow()

    private val _isProjectionActive = MutableStateFlow(false)
    val isProjectionActive: StateFlow<Boolean> = _isProjectionActive.asStateFlow()

    private val _capturePermissionDenied = MutableStateFlow(false)
    val capturePermissionDenied: StateFlow<Boolean> = _capturePermissionDenied.asStateFlow()

    private val _latestPayload = MutableStateFlow<ExtractionPayload?>(null)
    val latestPayload: StateFlow<ExtractionPayload?> = _latestPayload.asStateFlow()

    @Volatile
    var onBubbleVisibilityChange: ((Boolean) -> Unit)? = null

    fun setCapturedBitmap(bitmap: Bitmap) {
        val old = capturedBitmap
        capturedBitmap = bitmap
        if (old != null && old !== bitmap && !old.isRecycled) {
            // Keep safe lifecycle; avoid recycling while an ImageBitmap may still draw it
        }
    }

    fun getCapturedBitmap(): Bitmap? {
        val bmp = capturedBitmap
        return if (bmp != null && !bmp.isRecycled) bmp else null
    }

    fun setBubbleRunning(running: Boolean) {
        _isBubbleRunning.value = running
    }

    fun setProjectionActive(active: Boolean) {
        _isProjectionActive.value = active
        if (active) {
            _capturePermissionDenied.value = false
        }
    }

    fun setCapturePermissionDenied(denied: Boolean) {
        _capturePermissionDenied.value = denied
    }

    fun setLatestPayload(payload: ExtractionPayload?) {
        _latestPayload.value = payload
    }

    fun setBubbleVisible(visible: Boolean) {
        onBubbleVisibilityChange?.invoke(visible)
    }
}
