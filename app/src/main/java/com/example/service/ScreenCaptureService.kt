package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.LumaTextApp
import com.example.MainActivity
import com.example.R
import com.example.capture.CapturePermissionActivity
import com.example.capture.FrameValidator
import com.example.capture.ScreenCaptureHolder
import com.example.capture.SelectionActivity
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Foreground service with foregroundServiceType="mediaProjection" that reliably captures a crisp
 * full-resolution screenshot on the very first attempt:
 * - Waits cleanly for system consent dialog dismissal or bubble hide.
 * - Filters out uncomposited all-black/empty initial SurfaceFlinger buffers.
 * - Nudges SurfaceFlinger with a 1x1 transparent compositor tick when capturing static screens.
 * - Uses per-session IDs and cancels all timers cleanly to eliminate cross-capture races.
 */
class ScreenCaptureService : Service() {

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private val isCapturing = AtomicBoolean(false)
    private val captureSessionId = AtomicInteger(0)

    private var pendingStartRunnable: Runnable? = null
    private var nudgeRunnable1: Runnable? = null
    private var nudgeRunnable2: Runnable? = null
    private var fallbackAcceptRunnable: Runnable? = null
    private var timeoutRunnable: Runnable? = null
    private var nudgeRemoveRunnable: Runnable? = null
    private var compositorNudgeView: View? = null

    @Volatile
    private var fallbackBlackBitmap: Bitmap? = null

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post {
                cancelPendingRunnables()
                removeCompositorNudgeView()
                releaseVirtualDisplay()
                clearFallbackBitmap()
                isCapturing.set(false)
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
                        scheduleScreenCapture(fromFreshPermission = true)
                    }
                } else {
                    stopSelf()
                }
            }

            ACTION_CAPTURE_NOW -> {
                if (mediaProjection != null) {
                    scheduleScreenCapture(fromFreshPermission = false)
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
        cancelPendingRunnables()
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

    private fun scheduleScreenCapture(fromFreshPermission: Boolean) {
        if (!isCapturing.compareAndSet(false, true)) return

        cancelPendingRunnables()
        clearFallbackBitmap()
        val sessionId = captureSessionId.incrementAndGet()

        // Hide the floating bubble so it never occludes text in the captured frame
        ScreenCaptureHolder.setBubbleVisible(false)

        // Allow system consent dialog animation (340ms) or bubble hide (110ms) to fully settle
        val settleDelayMs = if (fromFreshPermission) 340L else 110L
        val startRunnable = Runnable {
            if (sessionId == captureSessionId.get()) {
                performCaptureFrame(sessionId)
            }
        }
        pendingStartRunnable = startRunnable
        mainHandler.postDelayed(startRunnable, settleDelayMs)
    }

    private fun performCaptureFrame(sessionId: Int) {
        val projection = mediaProjection
        if (projection == null) {
            abortCapture(sessionId)
            startActivity(CapturePermissionActivity.createIntent(this, captureImmediately = true))
            return
        }

        val (width, height, densityDpi) = resolveDisplaySize()
        val handler = captureHandler ?: run {
            abortCapture(sessionId)
            return
        }

        try {
            releaseVirtualDisplay()
            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 4)
            imageReader = reader
            val frameAccepted = AtomicBoolean(false)
            val blankFramesSeen = AtomicInteger(0)

            reader.setOnImageAvailableListener({ imgReader ->
                if (sessionId != captureSessionId.get() || frameAccepted.get()) {
                    drainAndDiscardImage(imgReader)
                    return@setOnImageAvailableListener
                }

                val image = try {
                    imgReader.acquireLatestImage()
                } catch (_: Exception) {
                    null
                } ?: return@setOnImageAvailableListener

                val bitmap = try {
                    extractBitmapFromImage(image)
                } catch (e: Exception) {
                    mainHandler.post {
                        if (sessionId == captureSessionId.get() && frameAccepted.compareAndSet(false, true)) {
                            abortCapture(sessionId)
                            Toast.makeText(
                                this,
                                "Screen capture error: ${e.localizedMessage ?: "retry"}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    null
                } finally {
                    try {
                        image.close()
                    } catch (_: Exception) {
                    }
                } ?: return@setOnImageAvailableListener

                if (!FrameValidator.isBlankOrBlack(bitmap)) {
                    // Valid composited frame received!
                    if (frameAccepted.compareAndSet(false, true)) {
                        completeCaptureWithBitmap(sessionId, bitmap)
                    } else if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                } else {
                    // Uncomposited initial black/empty SurfaceFlinger buffer: keep as fallback only,
                    // nudge compositor to force an immediate VSync redraw, and wait for the real frame.
                    storeFallbackBitmap(bitmap)
                    val blankCount = blankFramesSeen.incrementAndGet()
                    if (blankCount == 1 || blankCount == 3) {
                        mainHandler.post {
                            if (sessionId == captureSessionId.get() && !frameAccepted.get()) {
                                triggerCompositorNudge(width, height, densityDpi)
                            }
                        }
                    }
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

            // Proactive compositor nudges ensure static screens emit a real VSync frame promptly
            val nudge1 = Runnable {
                if (sessionId == captureSessionId.get() && !frameAccepted.get()) {
                    triggerCompositorNudge(width, height, densityDpi)
                }
            }
            nudgeRunnable1 = nudge1
            mainHandler.postDelayed(nudge1, 110L)

            val nudge2 = Runnable {
                if (sessionId == captureSessionId.get() && !frameAccepted.get()) {
                    triggerCompositorNudge(width, height, densityDpi)
                }
            }
            nudgeRunnable2 = nudge2
            mainHandler.postDelayed(nudge2, 340L)

            // If after 1.1s every frame is genuinely black (e.g. pure black screen or FLAG_SECURE),
            // deliver the fallback frame gracefully rather than hanging.
            val fallback = Runnable {
                if (sessionId == captureSessionId.get() && !frameAccepted.get()) {
                    val candidate = takeFallbackBitmap()
                    if (candidate != null && frameAccepted.compareAndSet(false, true)) {
                        completeCaptureWithBitmap(sessionId, candidate)
                    }
                }
            }
            fallbackAcceptRunnable = fallback
            mainHandler.postDelayed(fallback, 1100L)

            // Hard safety timeout only if zero frames arrive at all
            val timeout = Runnable {
                if (sessionId == captureSessionId.get() && frameAccepted.compareAndSet(false, true)) {
                    abortCapture(sessionId)
                    Toast.makeText(
                        this,
                        "Screen capture timed out. Please tap the bubble again.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            timeoutRunnable = timeout
            mainHandler.postDelayed(timeout, 2800L)
        } catch (_: SecurityException) {
            // Android 14+ single-use MediaProjection expired; smoothly re-request consent
            cancelPendingRunnables()
            removeCompositorNudgeView()
            releaseVirtualDisplay()
            clearFallbackBitmap()
            mediaProjection?.stop()
            mediaProjection = null
            ScreenCaptureHolder.setProjectionActive(false)
            isCapturing.set(false)
            ScreenCaptureHolder.setBubbleVisible(true)
            startActivity(CapturePermissionActivity.createIntent(this, captureImmediately = true))
        } catch (e: Exception) {
            abortCapture(sessionId)
            Toast.makeText(this, "Could not capture screen: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractBitmapFromImage(image: Image): Bitmap? {
        val imgWidth = image.width
        val imgHeight = image.height
        if (imgWidth <= 0 || imgHeight <= 0) return null

        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        buffer.rewind()

        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        if (pixelStride <= 0 || rowStride < pixelStride * imgWidth) return null

        val rowPadding = rowStride - pixelStride * imgWidth
        val paddedWidth = imgWidth + rowPadding / pixelStride

        val paddedBitmap = Bitmap.createBitmap(
            paddedWidth,
            imgHeight,
            Bitmap.Config.ARGB_8888
        )
        paddedBitmap.copyPixelsFromBuffer(buffer)

        return if (paddedWidth != imgWidth) {
            Bitmap.createBitmap(paddedBitmap, 0, 0, imgWidth, imgHeight).also {
                paddedBitmap.recycle()
            }
        } else {
            paddedBitmap
        }
    }

    private fun drainAndDiscardImage(reader: ImageReader) {
        try {
            reader.acquireLatestImage()?.close()
        } catch (_: Exception) {
        }
    }

    /**
     * Forces SurfaceFlinger to execute an immediate VSync composition pass onto our VirtualDisplay
     * even when the screen underneath is completely static, using a 1x1 invisible pixel view
     * (zero visual impact) or a VirtualDisplay resize tick.
     */
    private fun triggerCompositorNudge(width: Int, height: Int, densityDpi: Int) {
        if (Settings.canDrawOverlays(this)) {
            removeCompositorNudgeView()
            try {
                val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val nudgeView = View(this).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                }
                val params = WindowManager.LayoutParams(
                    1,
                    1,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 0
                    y = 0
                }
                wm.addView(nudgeView, params)
                compositorNudgeView = nudgeView

                val removeTask = Runnable { removeCompositorNudgeView() }
                nudgeRemoveRunnable = removeTask
                mainHandler.postDelayed(removeTask, 40L)
                return
            } catch (_: Exception) {
                removeCompositorNudgeView()
            }
        }

        // Fallback nudge when overlay permission is not granted
        try {
            virtualDisplay?.resize(width, height, densityDpi)
        } catch (_: Exception) {
        }
    }

    private fun removeCompositorNudgeView() {
        nudgeRemoveRunnable?.let { mainHandler.removeCallbacks(it) }
        nudgeRemoveRunnable = null
        val view = compositorNudgeView ?: return
        compositorNudgeView = null
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.removeViewImmediate(view)
        } catch (_: Exception) {
        }
    }

    private fun storeFallbackBitmap(bitmap: Bitmap) {
        synchronized(this) {
            val prev = fallbackBlackBitmap
            fallbackBlackBitmap = bitmap
            if (prev != null && prev !== bitmap && !prev.isRecycled) {
                prev.recycle()
            }
        }
    }

    private fun takeFallbackBitmap(): Bitmap? {
        synchronized(this) {
            val bmp = fallbackBlackBitmap
            fallbackBlackBitmap = null
            return if (bmp != null && !bmp.isRecycled) bmp else null
        }
    }

    private fun clearFallbackBitmap() {
        synchronized(this) {
            val prev = fallbackBlackBitmap
            fallbackBlackBitmap = null
            if (prev != null && !prev.isRecycled) {
                prev.recycle()
            }
        }
    }

    private fun completeCaptureWithBitmap(sessionId: Int, bitmap: Bitmap) {
        ScreenCaptureHolder.setCapturedBitmap(bitmap)
        mainHandler.post {
            if (sessionId != captureSessionId.get()) return@post
            cancelPendingRunnables()
            removeCompositorNudgeView()
            clearFallbackBitmap()
            releaseVirtualDisplay()
            isCapturing.set(false)
            launchSelectionScreen()
        }
    }

    private fun abortCapture(sessionId: Int) {
        if (sessionId != captureSessionId.get()) return
        cancelPendingRunnables()
        removeCompositorNudgeView()
        clearFallbackBitmap()
        releaseVirtualDisplay()
        isCapturing.set(false)
        ScreenCaptureHolder.setBubbleVisible(true)
    }

    private fun cancelPendingRunnables() {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
        nudgeRunnable1?.let { mainHandler.removeCallbacks(it) }
        nudgeRunnable1 = null
        nudgeRunnable2?.let { mainHandler.removeCallbacks(it) }
        nudgeRunnable2 = null
        fallbackAcceptRunnable?.let { mainHandler.removeCallbacks(it) }
        fallbackAcceptRunnable = null
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        nudgeRemoveRunnable?.let { mainHandler.removeCallbacks(it) }
        nudgeRemoveRunnable = null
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
        captureSessionId.incrementAndGet()
        cancelPendingRunnables()
        removeCompositorNudgeView()
        clearFallbackBitmap()
        releaseVirtualDisplay()
        isCapturing.set(false)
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
