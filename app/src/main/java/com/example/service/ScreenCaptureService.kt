package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.LumaTextApp
import com.example.MainActivity
import com.example.R
import com.example.capture.CapturePermissionActivity
import com.example.capture.ScreenCaptureHolder
import com.example.capture.SelectionActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Foreground service with foregroundServiceType="mediaProjection" that captures a crisp
 * full-resolution screenshot using MediaProjection + ImageReader + VirtualDisplay and
 * hands it to SelectionActivity in memory.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isCapturing = AtomicBoolean(false)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                releaseVirtualDisplay()
                mediaProjection = null
                ScreenCaptureHolder.setProjectionActive(false)
                ScreenCaptureHolder.setBubbleVisible(true)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        captureThread = HandlerThread("LumaTextCaptureThread").apply { start() }
        captureHandler = Handler(captureThread!!.looper)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_INIT_PROJECTION -> {
                promoteToMediaProjectionForeground()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                val captureImmediately = intent.getBooleanExtra(EXTRA_CAPTURE_IMMEDIATELY, true)

                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    initProjection(resultCode, resultData)
                    if (captureImmediately) {
                        scheduleScreenCapture()
                    }
                } else {
                    stopSelf()
                }
            }

            ACTION_CAPTURE_NOW -> {
                if (mediaProjection != null) {
                    scheduleScreenCapture()
                } else {
                    startActivity(CapturePermissionActivity.createIntent(this, captureImmediately = true))
                }
            }

            ACTION_STOP -> {
                teardownAll()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun promoteToMediaProjectionForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun initProjection(resultCode: Int, data: Intent) {
        releaseVirtualDisplay()
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()

        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, data)
        if (projection == null) {
            ScreenCaptureHolder.setProjectionActive(false)
            return
        }
        projection.registerCallback(projectionCallback, mainHandler)
        mediaProjection = projection
        ScreenCaptureHolder.setProjectionActive(true)
    }

    private fun scheduleScreenCapture() {
        if (!isCapturing.compareAndSet(false, true)) return

        // Hide the floating bubble briefly so it never occludes text in the screenshot
        ScreenCaptureHolder.setBubbleVisible(false)

        mainHandler.postDelayed({
            performCaptureFrame()
        }, 180L)
    }

    private fun performCaptureFrame() {
        val projection = mediaProjection
        if (projection == null) {
            isCapturing.set(false)
            ScreenCaptureHolder.setBubbleVisible(true)
            startActivity(CapturePermissionActivity.createIntent(this, captureImmediately = true))
            return
        }

        val (width, height, densityDpi) = resolveDisplaySize()
        val handler = captureHandler ?: run {
            isCapturing.set(false)
            ScreenCaptureHolder.setBubbleVisible(true)
            return
        }

        try {
            releaseVirtualDisplay()
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            val frameCaptured = AtomicBoolean(false)

            reader.setOnImageAvailableListener({ imgReader ->
                if (!frameCaptured.compareAndSet(false, true)) return@setOnImageAvailableListener
                val image = try {
                    imgReader.acquireLatestImage()
                } catch (_: Exception) {
                    null
                }
                if (image == null) {
                    frameCaptured.set(false)
                    return@setOnImageAvailableListener
                }

                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val paddedWidth = width + rowPadding / pixelStride

                    val paddedBitmap = Bitmap.createBitmap(
                        paddedWidth,
                        height,
                        Bitmap.Config.ARGB_8888
                    )
                    paddedBitmap.copyPixelsFromBuffer(buffer)

                    val finalBitmap = if (paddedWidth != width) {
                        Bitmap.createBitmap(paddedBitmap, 0, 0, width, height).also {
                            paddedBitmap.recycle()
                        }
                    } else {
                        paddedBitmap
                    }

                    ScreenCaptureHolder.setCapturedBitmap(finalBitmap)
                    mainHandler.post {
                        releaseVirtualDisplay()
                        isCapturing.set(false)
                        launchSelectionScreen()
                    }
                } catch (e: Exception) {
                    mainHandler.post {
                        releaseVirtualDisplay()
                        isCapturing.set(false)
                        ScreenCaptureHolder.setBubbleVisible(true)
                        Toast.makeText(
                            this,
                            "Screen capture error: ${e.localizedMessage ?: "retry"}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } finally {
                    image.close()
                }
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "LumaTextCapture",
                width,
                height,
                densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )

            // Safety timeout if no frame arrives within 2.5s
            mainHandler.postDelayed({
                if (isCapturing.compareAndSet(true, false)) {
                    releaseVirtualDisplay()
                    ScreenCaptureHolder.setBubbleVisible(true)
                }
            }, 2500L)
        } catch (se: SecurityException) {
            // Android 14+ single-use MediaProjection expired; smoothly re-request consent
            releaseVirtualDisplay()
            mediaProjection?.stop()
            mediaProjection = null
            ScreenCaptureHolder.setProjectionActive(false)
            isCapturing.set(false)
            ScreenCaptureHolder.setBubbleVisible(true)
            startActivity(CapturePermissionActivity.createIntent(this, captureImmediately = true))
        } catch (e: Exception) {
            releaseVirtualDisplay()
            isCapturing.set(false)
            ScreenCaptureHolder.setBubbleVisible(true)
            Toast.makeText(this, "Could not capture screen: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchSelectionScreen() {
        val intent = Intent(this, SelectionActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    private fun resolveDisplaySize(): Triple<Int, Int, Int> {
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val densityDpi = resources.displayMetrics.densityDpi
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.maximumWindowMetrics.bounds
            Triple(bounds.width().coerceAtLeast(1), bounds.height().coerceAtLeast(1), densityDpi)
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            Triple(metrics.widthPixels.coerceAtLeast(1), metrics.heightPixels.coerceAtLeast(1), metrics.densityDpi)
        }
    }

    private fun releaseVirtualDisplay() {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null
        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null
    }

    private fun teardownAll() {
        releaseVirtualDisplay()
        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null
        ScreenCaptureHolder.setProjectionActive(false)
        ScreenCaptureHolder.setBubbleVisible(true)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            200,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, LumaTextApp.CHANNEL_CAPTURE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notif_capture_title))
            .setContentText(getString(R.string.notif_capture_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingOpen)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onDestroy() {
        teardownAll()
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 1002
        const val ACTION_INIT_PROJECTION = "com.example.action.INIT_PROJECTION"
        const val ACTION_CAPTURE_NOW = "com.example.action.CAPTURE_NOW"
        const val ACTION_STOP = "com.example.action.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_CAPTURE_IMMEDIATELY = "extra_capture_immediately"

        fun startWithProjection(
            context: Context,
            resultCode: Int,
            data: Intent,
            captureImmediately: Boolean
        ) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_INIT_PROJECTION
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
                putExtra(EXTRA_CAPTURE_IMMEDIATELY, captureImmediately)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun requestCapture(context: Context) {
            if (ScreenCaptureHolder.isProjectionActive.value) {
                val intent = Intent(context, ScreenCaptureService::class.java).apply {
                    action = ACTION_CAPTURE_NOW
                }
                context.startService(intent)
            } else {
                context.startActivity(
                    CapturePermissionActivity.createIntent(context, captureImmediately = true)
                )
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, ScreenCaptureService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
