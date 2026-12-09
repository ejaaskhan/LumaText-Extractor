package com.example.capture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.service.ScreenCaptureService

/**
 * Transparent activity that handles the Android system MediaProjection consent dialog
 * cleanly from either the floating bubble or the main app setup flow.
 */
class CapturePermissionActivity : ComponentActivity() {

    private var triggerImmediateCapture: Boolean = true

    private val projectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            ScreenCaptureHolder.setCapturePermissionDenied(false)
            ScreenCaptureService.startWithProjection(
                context = this,
                resultCode = result.resultCode,
                data = data,
                captureImmediately = triggerImmediateCapture
            )
        } else {
            ScreenCaptureHolder.setCapturePermissionDenied(true)
            ScreenCaptureHolder.setBubbleVisible(true)
            Toast.makeText(
                this,
                "Screen capture permission was cancelled",
                Toast.LENGTH_SHORT
            ).show()
        }
        finishAndRemoveTask()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        triggerImmediateCapture = intent.getBooleanExtra(EXTRA_CAPTURE_IMMEDIATELY, true)
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projectionLauncher.launch(manager.createScreenCaptureIntent())
    }

    companion object {
        const val EXTRA_CAPTURE_IMMEDIATELY = "extra_capture_immediately"

        fun createIntent(context: Context, captureImmediately: Boolean): Intent {
            return Intent(context, CapturePermissionActivity::class.java).apply {
                putExtra(EXTRA_CAPTURE_IMMEDIATELY, captureImmediately)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
        }
    }
}
