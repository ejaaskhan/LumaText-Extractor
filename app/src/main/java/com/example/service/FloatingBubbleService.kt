package com.example.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.LumaTextApp
import com.example.MainActivity
import com.example.R
import com.example.capture.ScreenCaptureHolder
import com.example.data.settings.AppSettings
import com.example.util.ClipboardAndShareHelper
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Persistent foreground service hosting:
 * 1. The draggable circular floating bubble (tap to extract, long press for quick menu).
 * 2. The optional compact Floating Result Window overlay so users can view/copy/edit
 *    extracted text directly over any app.
 */
class FloatingBubbleService : Service() {

    private lateinit var windowManager: WindowManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var bubbleView: FloatingBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var menuView: View? = null
    private var resultWindowView: View? = null
    private var resultWindowParams: WindowManager.LayoutParams? = null

    private var currentSettings = AppSettings()

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Re-affirm bubble visibility after lock/unlock cycles
            if (Settings.canDrawOverlays(this@FloatingBubbleService)) {
                if (bubbleView == null) {
                    attachBubble()
                } else {
                    bubbleView?.visibility = View.VISIBLE
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        promoteToForeground()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            this,
            unlockReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        ScreenCaptureHolder.onBubbleVisibilityChange = { visible ->
            mainHandler.post {
                if (!visible) dismissLongPressMenu()
                bubbleView?.visibility = if (visible) View.VISIBLE else View.INVISIBLE
            }
        }

        if (Settings.canDrawOverlays(this)) {
            attachBubble()
            ScreenCaptureHolder.setBubbleRunning(true)
        } else {
            ScreenCaptureHolder.setBubbleRunning(false)
            stopSelf()
            return
        }

        observeSettings()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                serviceScope.launch {
                    LumaTextApp.instance.settingsRepository.setBubbleEnabled(false)
                }
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_CAPTURE -> {
                dismissLongPressMenu()
                ScreenCaptureService.requestCapture(this)
            }

            ACTION_SHOW_FLOATING_RESULT -> {
                val text = intent.getStringExtra(EXTRA_RESULT_TEXT).orEmpty()
                val language = intent.getStringExtra(EXTRA_RESULT_LANGUAGE) ?: "English"
                val durationMs = intent.getLongExtra(EXTRA_RESULT_DURATION_MS, 0L)
                val historyId = intent.getLongExtra(EXTRA_RESULT_HISTORY_ID, -1L)
                if (text.isNotEmpty() && Settings.canDrawOverlays(this)) {
                    showFloatingResultWindow(text, language, durationMs, historyId)
                }
            }

            ACTION_DISMISS_FLOATING_RESULT -> {
                dismissFloatingResultWindow()
            }

            else -> {
                if (bubbleView == null && Settings.canDrawOverlays(this)) {
                    attachBubble()
                }
                bubbleView?.visibility = View.VISIBLE
                ScreenCaptureHolder.setBubbleRunning(true)
            }
        }
        return START_STICKY
    }

    private fun promoteToForeground() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun observeSettings() {
        serviceScope.launch {
            LumaTextApp.instance.settingsRepository.settingsFlow.collectLatest { settings ->
                currentSettings = settings
                applyBubbleAppearance(settings)
            }
        }
    }

    private fun applyBubbleAppearance(settings: AppSettings) {
        val view = bubbleView ?: return
        val params = bubbleParams ?: return
        val sizePx = dpToPx(settings.bubbleSizeDp)
        view.alpha = settings.bubbleOpacity
        if (params.width != sizePx || params.height != sizePx) {
            params.width = sizePx
            params.height = sizePx
            try {
                windowManager.updateViewLayout(view, params)
            } catch (_: Exception) {
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachBubble() {
        if (bubbleView != null || !Settings.canDrawOverlays(this)) return

        val sizePx = dpToPx(currentSettings.bubbleSizeDp)
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels

        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = screenWidth - sizePx - dpToPx(14)
            y = (screenHeight * 0.36f).roundToInt()
        }

        val view = FloatingBubbleView(this).apply {
            contentDescription = "LumaText floating capture bubble"
            alpha = currentSettings.bubbleOpacity
        }

        val touchSlopPx = dpToPx(12).toFloat()
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false
        var longPressTriggered = false

        val longPressRunnable = Runnable {
            longPressTriggered = true
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            showLongPressMenu()
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    longPressTriggered = false
                    v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90L).start()
                    mainHandler.postDelayed(longPressRunnable, 460L)
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - initialTouchX
                    val dy = event.rawY - initialTouchY
                    if (!moved && (abs(dx) > touchSlopPx || abs(dy) > touchSlopPx)) {
                        moved = true
                        mainHandler.removeCallbacks(longPressRunnable)
                        dismissLongPressMenu()
                    }
                    if (moved) {
                        val metrics = resources.displayMetrics
                        val maxX = (metrics.widthPixels - params.width).coerceAtLeast(0)
                        val maxY = (metrics.heightPixels - params.height).coerceAtLeast(0)
                        params.x = (initialX + dx.roundToInt()).coerceIn(0, maxX)
                        params.y = (initialY + dy.roundToInt()).coerceIn(dpToPx(24), maxY)
                        try {
                            windowManager.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    v.animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
                    if (!moved && !longPressTriggered && event.actionMasked == MotionEvent.ACTION_UP) {
                        dismissLongPressMenu()
                        ScreenCaptureService.requestCapture(this)
                    }
                    true
                }

                else -> false
            }
        }

        try {
            windowManager.addView(view, params)
            bubbleView = view
            bubbleParams = params
        } catch (_: Exception) {
        }
    }

    private fun showLongPressMenu() {
        dismissLongPressMenu()
        val bParams = bubbleParams ?: return

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(8)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5111724"))
                cornerRadius = dpToPx(18).toFloat()
                setStroke(dpToPx(1), Color.parseColor("#38E8FF"))
            }
            elevation = dpToPx(12).toFloat()
        }

        container.addView(
            createMenuItem(getString(R.string.bubble_menu_hide), Color.parseColor("#FF6B7A")) {
                dismissLongPressMenu()
                serviceScope.launch {
                    LumaTextApp.instance.settingsRepository.setBubbleEnabled(false)
                }
                stopSelf()
            }
        )
        container.addView(
            createMenuItem(getString(R.string.bubble_menu_open_app), Color.parseColor("#F1F5FB")) {
                dismissLongPressMenu()
                openMainApp(destination = MainActivity.DEST_HOME)
            }
        )
        container.addView(
            createMenuItem(getString(R.string.bubble_menu_settings), Color.parseColor("#38E8FF")) {
                dismissLongPressMenu()
                openMainApp(destination = MainActivity.DEST_SETTINGS)
            }
        )

        val menuWidth = dpToPx(168)
        val screenW = resources.displayMetrics.widthPixels
        val placeLeft = bParams.x > screenW / 2
        val targetX = if (placeLeft) {
            (bParams.x - menuWidth - dpToPx(10)).coerceAtLeast(dpToPx(12))
        } else {
            (bParams.x + bParams.width + dpToPx(10)).coerceAtMost(screenW - menuWidth - dpToPx(12))
        }

        val menuParams = WindowManager.LayoutParams(
            menuWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = targetX
            y = bParams.y.coerceAtLeast(dpToPx(48))
        }

        container.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                dismissLongPressMenu()
                true
            } else {
                false
            }
        }

        try {
            windowManager.addView(container, menuParams)
            menuView = container
        } catch (_: Exception) {
        }
    }

    private fun createMenuItem(label: String, textColor: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            val hPad = dpToPx(14)
            val vPad = dpToPx(12)
            setPadding(hPad, vPad, hPad, vPad)
            minHeight = dpToPx(48)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    private fun dismissLongPressMenu() {
        val view = menuView ?: return
        menuView = null
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showFloatingResultWindow(
        extractedText: String,
        language: String,
        durationMs: Long,
        historyId: Long
    ) {
        dismissFloatingResultWindow()
        dismissLongPressMenu()

        val metrics = resources.displayMetrics
        val windowW = (metrics.widthPixels * 0.88f).roundToInt().coerceAtMost(dpToPx(420))

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(14)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FA0E1420"))
                cornerRadius = dpToPx(22).toFloat()
                setStroke(dpToPx(1), Color.parseColor("#38E8FF"))
            }
            elevation = dpToPx(16).toFloat()
        }

        // Draggable Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dpToPx(10))
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(
            TextView(this).apply {
                text = "LumaText Result"
                setTextColor(Color.parseColor("#F1F5FB"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = Typeface.DEFAULT_BOLD
            }
        )
        titleCol.addView(
            TextView(this).apply {
                text = if (durationMs > 0L) "$language · ${durationMs}ms · Offline" else "$language · Offline"
                setTextColor(Color.parseColor("#38E8FF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                typeface = Typeface.MONOSPACE
            }
        )
        header.addView(titleCol)

        val openFullBtn = createChipButton("Full", Color.parseColor("#182538"), Color.parseColor("#38E8FF")) {
            dismissFloatingResultWindow()
            openMainApp(destination = MainActivity.DEST_RESULT, historyId = historyId)
        }
        header.addView(openFullBtn)

        val closeBtn = createChipButton("✕", Color.parseColor("#2A1620"), Color.parseColor("#FF6B7A")) {
            dismissFloatingResultWindow()
        }.apply {
            (layoutParams as? LinearLayout.LayoutParams)?.marginStart = dpToPx(6)
        }
        header.addView(closeBtn)
        root.addView(header)

        // Editable Text Body
        val editText = EditText(this).apply {
            setText(extractedText)
            setTextColor(Color.parseColor("#F1F5FB"))
            setHintTextColor(Color.parseColor("#6B7B94"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.MONOSPACE
            gravity = Gravity.TOP or Gravity.START
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            val p = dpToPx(10)
            setPadding(p, p, p, p)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FF151D2C"))
                cornerRadius = dpToPx(14).toFloat()
                setStroke(dpToPx(1), Color.parseColor("#2B3852"))
            }
            minLines = 4
            maxLines = 9
        }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpToPx(190)
            )
            addView(editText)
        }
        root.addView(scroll)

        // Bottom Action Bar
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpToPx(10), 0, 0)
        }
        actions.addView(
            createActionButton("Copy", Color.parseColor("#38E8FF"), Color.parseColor("#002026"), 1f) {
                ClipboardAndShareHelper.copyText(this, editText.text.toString())
                dismissFloatingResultWindow()
            }
        )
        actions.addView(
            createActionButton("Flat", Color.parseColor("#1A2436"), Color.parseColor("#F1F5FB"), 1f) {
                ClipboardAndShareHelper.copyWithoutLineBreaks(this, editText.text.toString())
                dismissFloatingResultWindow()
            }
        )
        actions.addView(
            createActionButton("Share", Color.parseColor("#1A2436"), Color.parseColor("#FFB547"), 1f) {
                ClipboardAndShareHelper.shareText(this, editText.text.toString())
            }
        )
        root.addView(actions)

        val params = WindowManager.LayoutParams(
            windowW,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = 0
            y = dpToPx(90)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }

        // Allow dragging the floating result window by its header
        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = startX + (event.rawX - downX).roundToInt()
                    params.y = (startY + (event.rawY - downY).roundToInt()).coerceAtLeast(dpToPx(24))
                    try {
                        windowManager.updateViewLayout(root, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(root, params)
            resultWindowView = root
            resultWindowParams = params
        } catch (_: Exception) {
        }
    }

    private fun createChipButton(label: String, bgColor: Int, fgColor: Int, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            val h = dpToPx(12)
            val v = dpToPx(8)
            setPadding(h, v, h, v)
            minWidth = dpToPx(44)
            minHeight = dpToPx(40)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dpToPx(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dpToPx(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun createActionButton(
        label: String,
        bgColor: Int,
        fgColor: Int,
        weight: Float,
        onClick: () -> Unit
    ): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(fgColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minHeight = dpToPx(44)
            background = GradientDrawable().apply {
                setColor(bgColor)
                cornerRadius = dpToPx(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(44), weight).apply {
                marginEnd = dpToPx(6)
            }
            setOnClickListener { onClick() }
        }
    }

    private fun dismissFloatingResultWindow() {
        val view = resultWindowView ?: return
        resultWindowView = null
        resultWindowParams = null
        try {
            windowManager.removeView(view)
        } catch (_: Exception) {
        }
    }

    private fun openMainApp(destination: String, historyId: Long = -1L) {
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
            if (historyId > 0L) {
                putExtra(MainActivity.EXTRA_HISTORY_ID, historyId)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
    }

    private fun buildNotification(): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val pendingOpen = PendingIntent.getActivity(
            this,
            100,
            openAppIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val captureIntent = Intent(this, FloatingBubbleService::class.java).apply {
            action = ACTION_CAPTURE
        }
        val pendingCapture = PendingIntent.getService(
            this,
            101,
            captureIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = Intent(this, FloatingBubbleService::class.java).apply {
            action = ACTION_STOP
        }
        val pendingStop = PendingIntent.getService(
            this,
            102,
            stopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, LumaTextApp.CHANNEL_BUBBLE)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notif_bubble_title))
            .setContentText(getString(R.string.notif_bubble_text))
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(pendingOpen)
            .addAction(0, getString(R.string.action_capture_now), pendingCapture)
            .addAction(0, getString(R.string.bubble_menu_hide), pendingStop)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).roundToInt()
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(unlockReceiver)
        } catch (_: Exception) {
        }
        ScreenCaptureHolder.onBubbleVisibilityChange = null
        ScreenCaptureHolder.setBubbleRunning(false)
        dismissLongPressMenu()
        dismissFloatingResultWindow()
        bubbleView?.let { view ->
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
            }
        }
        bubbleView = null
        bubbleParams = null
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
        const val ACTION_START = "com.example.action.BUBBLE_START"
        const val ACTION_STOP = "com.example.action.BUBBLE_STOP"
        const val ACTION_CAPTURE = "com.example.action.BUBBLE_CAPTURE"
        const val ACTION_SHOW_FLOATING_RESULT = "com.example.action.SHOW_FLOATING_RESULT"
        const val ACTION_DISMISS_FLOATING_RESULT = "com.example.action.DISMISS_FLOATING_RESULT"

        const val EXTRA_RESULT_TEXT = "extra_result_text"
        const val EXTRA_RESULT_LANGUAGE = "extra_result_language"
        const val EXTRA_RESULT_DURATION_MS = "extra_result_duration_ms"
        const val EXTRA_RESULT_HISTORY_ID = "extra_result_history_id"

        fun start(context: Context) {
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun showFloatingResult(
            context: Context,
            text: String,
            language: String,
            durationMs: Long,
            historyId: Long
        ) {
            val intent = Intent(context, FloatingBubbleService::class.java).apply {
                action = ACTION_SHOW_FLOATING_RESULT
                putExtra(EXTRA_RESULT_TEXT, text)
                putExtra(EXTRA_RESULT_LANGUAGE, language)
                putExtra(EXTRA_RESULT_DURATION_MS, durationMs)
                putExtra(EXTRA_RESULT_HISTORY_ID, historyId)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
