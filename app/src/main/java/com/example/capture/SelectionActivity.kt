package com.example.capture

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.LumaTextApp
import com.example.MainActivity
import com.example.R
import com.example.data.settings.OcrLanguage
import com.example.ocr.OcrOutcome
import com.example.service.FloatingBubbleService
import com.example.ui.theme.AmberReticle
import com.example.ui.theme.LumaCyan
import com.example.ui.theme.LumaTextTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.util.ClipboardAndShareHelper
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class DragMode {
    NONE,
    DRAW_NEW,
    MOVE,
    RESIZE_TL,
    RESIZE_TR,
    RESIZE_BL,
    RESIZE_BR,
    RESIZE_LEFT,
    RESIZE_RIGHT,
    RESIZE_TOP,
    RESIZE_BOTTOM
}

/**
 * Full-screen PowerToys-style region selector displaying the captured screenshot.
 * Supports drawing, corner/edge resizing, moving, full-screen capture, language selection,
 * and immediate offline OCR on the cropped region.
 */
class SelectionActivity : ComponentActivity() {

    private var activeBitmapState = mutableStateOf<Bitmap?>(null)
    private var startedFromAppState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (!refreshFromHolder(intent)) {
            ScreenCaptureHolder.setBubbleVisible(true)
            Toast.makeText(this, "No screenshot available to extract.", Toast.LENGTH_SHORT).show()
            finishToPreviousApp()
            return
        }

        setContent {
            LumaTextTheme {
                val currentBitmap = activeBitmapState.value
                val startedFromApp = startedFromAppState.value
                if (currentBitmap != null && !currentBitmap.isRecycled) {
                    RegionSelectionScreen(
                        screenshot = currentBitmap,
                        onCancel = { finishAndRestoreBubble() },
                        onOpenSettingsForBengali = {
                            ScreenCaptureHolder.setBubbleVisible(true)
                            val intent = Intent(this, MainActivity::class.java).apply {
                                putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_SETTINGS)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            startActivity(intent)
                            finishAndRemoveTask()
                        },
                        onExtractionFinished = { payload, autoCopyEnabled, showFloating ->
                            ScreenCaptureHolder.setLatestPayload(payload)
                            ScreenCaptureHolder.setBubbleVisible(true)

                            when {
                                showFloating && Settings.canDrawOverlays(this) -> {
                                    // Show compact result overlay directly above the source app
                                    FloatingBubbleService.showFloatingResult(
                                        context = this,
                                        text = payload.text,
                                        language = payload.language.displayName,
                                        durationMs = payload.durationMs,
                                        historyId = payload.historyId ?: -1L
                                    )
                                    finishToPreviousApp()
                                }

                                autoCopyEnabled && !startedFromApp -> {
                                    // Text is already copied with toast; return immediately to the source app
                                    finishToPreviousApp()
                                }

                                else -> {
                                    val intent = Intent(this, MainActivity::class.java).apply {
                                        putExtra(MainActivity.EXTRA_DESTINATION, MainActivity.DEST_RESULT)
                                        putExtra(MainActivity.EXTRA_HISTORY_ID, payload.historyId ?: -1L)
                                        putExtra(MainActivity.EXTRA_RETURN_TO_SOURCE_ON_COPY, !startedFromApp)
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                    }
                                    startActivity(intent)
                                    finishAndRemoveTask()
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!refreshFromHolder(intent)) {
            finishAndRestoreBubble()
        }
    }

    private fun refreshFromHolder(intent: Intent?): Boolean {
        val bitmap = ScreenCaptureHolder.getCapturedBitmap() ?: return false
        activeBitmapState.value = bitmap
        startedFromAppState.value = intent?.getBooleanExtra(EXTRA_STARTED_FROM_APP, false) ?: false
        return true
    }

    private fun finishAndRestoreBubble() {
        ScreenCaptureHolder.setBubbleVisible(true)
        finishToPreviousApp()
    }

    private fun finishToPreviousApp() {
        finishAndRemoveTask()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        ScreenCaptureHolder.setBubbleVisible(true)
        super.onDestroy()
    }

    companion object {
        const val EXTRA_STARTED_FROM_APP = "extra_started_from_app"
    }
}

@Composable
private fun RegionSelectionScreen(
    screenshot: Bitmap,
    onCancel: () -> Unit,
    onOpenSettingsForBengali: () -> Unit,
    onExtractionFinished: (ExtractionPayload, Boolean, Boolean) -> Unit
) {
    val app = LumaTextApp.instance
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val imageBitmap = remember(screenshot) { screenshot.asImageBitmap() }

    var selectedLanguage by remember { mutableStateOf(OcrLanguage.ENGLISH) }
    var autoCopy by remember { mutableStateOf(true) }
    var saveHistory by remember { mutableStateOf(true) }
    var showFloatingResult by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val current = app.settingsRepository.getCurrentSettings()
        selectedLanguage = current.ocrLanguage
        autoCopy = current.autoCopy
        saveHistory = current.saveHistory
        showFloatingResult = current.showFloatingResult
    }

    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val imageBounds = remember(containerSize, screenshot.width, screenshot.height) {
        computeFitImageBounds(
            containerW = containerSize.width.toFloat(),
            containerH = containerSize.height.toFloat(),
            bitmapW = screenshot.width.toFloat(),
            bitmapH = screenshot.height.toFloat()
        )
    }

    // Active selection rectangle in container coordinates
    var selectionRect by remember { mutableStateOf<Rect?>(null) }
    var dragMode by remember { mutableStateOf(DragMode.NONE) }
    var dragOrigin by remember { mutableStateOf(Offset.Zero) }
    var isExtracting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var showMissingBengaliDialog by remember { mutableStateOf(false) }

    // Default helpful centered selection frame on first layout
    LaunchedEffect(imageBounds) {
        if (selectionRect == null && imageBounds.width > 40f && imageBounds.height > 40f) {
            val insetX = imageBounds.width * 0.12f
            val insetY = imageBounds.height * 0.28f
            selectionRect = Rect(
                left = imageBounds.left + insetX,
                top = imageBounds.top + insetY,
                right = imageBounds.right - insetX,
                bottom = imageBounds.bottom - insetY
            )
        }
    }

    BackHandler(enabled = !isExtracting) {
        onCancel()
    }

    val handleHitSlopPx = with(density) { 26.dp.toPx() }
    val minBoxSizePx = with(density) { 40.dp.toPx() }

    fun runExtraction(useFullImage: Boolean) {
        if (isExtracting) return
        val activeRect = if (useFullImage) imageBounds else (selectionRect ?: imageBounds)
        isExtracting = true
        statusMessage = null

        scope.launch {
            val cropped = withContext(Dispatchers.Default) {
                cropBitmapToSelection(
                    source = screenshot,
                    imageBounds = imageBounds,
                    selection = activeRect
                )
            }
            val outcome = app.ocrManager.recognize(cropped, selectedLanguage)
            if (cropped !== screenshot && !cropped.isRecycled) {
                cropped.recycle()
            }

            when (outcome) {
                is OcrOutcome.Success -> {
                    val savedId = if (saveHistory) {
                        app.historyRepository.insert(
                            text = outcome.text,
                            language = outcome.language.displayName,
                            durationMs = outcome.durationMs
                        )
                    } else {
                        null
                    }
                    if (autoCopy) {
                        ClipboardAndShareHelper.copyText(
                            context = app,
                            text = outcome.text,
                            showToast = true
                        )
                    }
                    isExtracting = false
                    onExtractionFinished(
                        ExtractionPayload(
                            historyId = savedId,
                            text = outcome.text,
                            language = outcome.language,
                            durationMs = outcome.durationMs,
                            canRetryFullImage = true
                        ),
                        autoCopy,
                        showFloatingResult
                    )
                }

                is OcrOutcome.Empty -> {
                    isExtracting = false
                    statusMessage = "No text detected in this area. Try widening your selection or tap Full Screen."
                }

                is OcrOutcome.MissingBengaliData -> {
                    isExtracting = false
                    showMissingBengaliDialog = true
                }

                is OcrOutcome.Error -> {
                    isExtracting = false
                    statusMessage = outcome.message
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF05070B))
            .onSizeChanged { containerSize = it }
    ) {
        // Full captured screenshot
        Image(
            bitmap = imageBitmap,
            contentDescription = "Captured screen ready for text selection",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit
        )

        // Interactive dim scrim + precision draggable/resizable viewfinder canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imageBounds, isExtracting) {
                    if (isExtracting || imageBounds.width <= 0f || imageBounds.height <= 0f) return@pointerInput
                    detectDragGestures(
                        onDragStart = { startOffset ->
                            val current = selectionRect
                            dragOrigin = clampToBounds(startOffset, imageBounds)
                            dragMode = if (current == null) {
                                DragMode.DRAW_NEW
                            } else {
                                detectHitMode(startOffset, current, handleHitSlopPx)
                            }
                            if (dragMode == DragMode.DRAW_NEW) {
                                selectionRect = Rect(dragOrigin, dragOrigin)
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val current = selectionRect ?: return@detectDragGestures
                            selectionRect = when (dragMode) {
                                DragMode.DRAW_NEW -> {
                                    val pos = clampToBounds(change.position, imageBounds)
                                    Rect(
                                        left = min(dragOrigin.x, pos.x),
                                        top = min(dragOrigin.y, pos.y),
                                        right = max(dragOrigin.x, pos.x),
                                        bottom = max(dragOrigin.y, pos.y)
                                    )
                                }

                                DragMode.MOVE -> {
                                    val dx = dragAmount.x.coerceIn(
                                        imageBounds.left - current.left,
                                        imageBounds.right - current.right
                                    )
                                    val dy = dragAmount.y.coerceIn(
                                        imageBounds.top - current.top,
                                        imageBounds.bottom - current.bottom
                                    )
                                    current.translate(dx, dy)
                                }

                                DragMode.RESIZE_TL -> current.copy(
                                    left = (current.left + dragAmount.x)
                                        .coerceIn(imageBounds.left, current.right - minBoxSizePx),
                                    top = (current.top + dragAmount.y)
                                        .coerceIn(imageBounds.top, current.bottom - minBoxSizePx)
                                )

                                DragMode.RESIZE_TR -> current.copy(
                                    right = (current.right + dragAmount.x)
                                        .coerceIn(current.left + minBoxSizePx, imageBounds.right),
                                    top = (current.top + dragAmount.y)
                                        .coerceIn(imageBounds.top, current.bottom - minBoxSizePx)
                                )

                                DragMode.RESIZE_BL -> current.copy(
                                    left = (current.left + dragAmount.x)
                                        .coerceIn(imageBounds.left, current.right - minBoxSizePx),
                                    bottom = (current.bottom + dragAmount.y)
                                        .coerceIn(current.top + minBoxSizePx, imageBounds.bottom)
                                )

                                DragMode.RESIZE_BR -> current.copy(
                                    right = (current.right + dragAmount.x)
                                        .coerceIn(current.left + minBoxSizePx, imageBounds.right),
                                    bottom = (current.bottom + dragAmount.y)
                                        .coerceIn(current.top + minBoxSizePx, imageBounds.bottom)
                                )

                                DragMode.RESIZE_LEFT -> current.copy(
                                    left = (current.left + dragAmount.x)
                                        .coerceIn(imageBounds.left, current.right - minBoxSizePx)
                                )

                                DragMode.RESIZE_RIGHT -> current.copy(
                                    right = (current.right + dragAmount.x)
                                        .coerceIn(current.left + minBoxSizePx, imageBounds.right)
                                )

                                DragMode.RESIZE_TOP -> current.copy(
                                    top = (current.top + dragAmount.y)
                                        .coerceIn(imageBounds.top, current.bottom - minBoxSizePx)
                                )

                                DragMode.RESIZE_BOTTOM -> current.copy(
                                    bottom = (current.bottom + dragAmount.y)
                                        .coerceIn(current.top + minBoxSizePx, imageBounds.bottom)
                                )

                                DragMode.NONE -> current
                            }
                        },
                        onDragEnd = {
                            val current = selectionRect
                            if (current != null && (current.width < minBoxSizePx || current.height < minBoxSizePx)) {
                                // Ensure minimum usable box if user accidentally tapped
                                val cx = current.center.x
                                val cy = current.center.y
                                val half = minBoxSizePx * 0.75f
                                selectionRect = Rect(
                                    left = (cx - half).coerceIn(imageBounds.left, imageBounds.right - minBoxSizePx),
                                    top = (cy - half).coerceIn(imageBounds.top, imageBounds.bottom - minBoxSizePx),
                                    right = (cx + half).coerceIn(imageBounds.left + minBoxSizePx, imageBounds.right),
                                    bottom = (cy + half).coerceIn(imageBounds.top + minBoxSizePx, imageBounds.bottom)
                                )
                            }
                            dragMode = DragMode.NONE
                        },
                        onDragCancel = { dragMode = DragMode.NONE }
                    )
                }
        ) {
            val scrimColor = Color(0xB305070B)
            val rect = selectionRect

            if (rect == null || rect.width <= 1f || rect.height <= 1f) {
                drawRect(color = scrimColor, size = size)
            } else {
                // Draw 4 surrounding dimmed scrim regions so the selected region stays crystal clear
                drawRect(color = scrimColor, topLeft = Offset.Zero, size = Size(size.width, rect.top.coerceAtLeast(0f)))
                drawRect(
                    color = scrimColor,
                    topLeft = Offset(0f, rect.bottom),
                    size = Size(size.width, (size.height - rect.bottom).coerceAtLeast(0f))
                )
                drawRect(
                    color = scrimColor,
                    topLeft = Offset(0f, rect.top),
                    size = Size(rect.left.coerceAtLeast(0f), rect.height)
                )
                drawRect(
                    color = scrimColor,
                    topLeft = Offset(rect.right, rect.top),
                    size = Size((size.width - rect.right).coerceAtLeast(0f), rect.height)
                )

                // Subtle 3x3 precision viewfinder grid inside selection
                val gridColor = LumaCyan.copy(alpha = 0.22f)
                for (i in 1..2) {
                    val x = rect.left + rect.width * (i / 3f)
                    val y = rect.top + rect.height * (i / 3f)
                    drawLine(gridColor, Offset(x, rect.top), Offset(x, rect.bottom), strokeWidth = 1.dp.toPx())
                    drawLine(gridColor, Offset(rect.left, y), Offset(rect.right, y), strokeWidth = 1.dp.toPx())
                }

                // Luminous cyan frame border
                drawRect(
                    color = LumaCyan,
                    topLeft = rect.topLeft,
                    size = rect.size,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )

                // Four prominent corner L-brackets
                val leg = min(24.dp.toPx(), min(rect.width, rect.height) * 0.35f)
                val bracketStroke = 4.dp.toPx()
                // TL
                drawLine(LumaCyan, Offset(rect.left, rect.top + leg), Offset(rect.left, rect.top), bracketStroke, StrokeCap.Round)
                drawLine(LumaCyan, Offset(rect.left, rect.top), Offset(rect.left + leg, rect.top), bracketStroke, StrokeCap.Round)
                // TR
                drawLine(LumaCyan, Offset(rect.right - leg, rect.top), Offset(rect.right, rect.top), bracketStroke, StrokeCap.Round)
                drawLine(LumaCyan, Offset(rect.right, rect.top), Offset(rect.right, rect.top + leg), bracketStroke, StrokeCap.Round)
                // BL
                drawLine(LumaCyan, Offset(rect.left, rect.bottom - leg), Offset(rect.left, rect.bottom), bracketStroke, StrokeCap.Round)
                drawLine(LumaCyan, Offset(rect.left, rect.bottom), Offset(rect.left + leg, rect.bottom), bracketStroke, StrokeCap.Round)
                // BR
                drawLine(LumaCyan, Offset(rect.right - leg, rect.bottom), Offset(rect.right, rect.bottom), bracketStroke, StrokeCap.Round)
                drawLine(LumaCyan, Offset(rect.right, rect.bottom), Offset(rect.right, rect.bottom - leg), bracketStroke, StrokeCap.Round)

                // Four warm-amber edge midpoint resize pills
                val pillHalf = 10.dp.toPx()
                val pillStroke = 3.5.dp.toPx()
                drawLine(AmberReticle, Offset(rect.center.x - pillHalf, rect.top), Offset(rect.center.x + pillHalf, rect.top), pillStroke, StrokeCap.Round)
                drawLine(AmberReticle, Offset(rect.center.x - pillHalf, rect.bottom), Offset(rect.center.x + pillHalf, rect.bottom), pillStroke, StrokeCap.Round)
                drawLine(AmberReticle, Offset(rect.left, rect.center.y - pillHalf), Offset(rect.left, rect.center.y + pillHalf), pillStroke, StrokeCap.Round)
                drawLine(AmberReticle, Offset(rect.right, rect.center.y - pillHalf), Offset(rect.right, rect.center.y + pillHalf), pillStroke, StrokeCap.Round)
            }
        }

        // Top HUD: instructions + Language selector
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            shape = RoundedCornerShape(20.dp),
            color = ObsidianSurface.copy(alpha = 0.92f),
            tonalElevation = 6.dp
        ) {
            Row(
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f), RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.CropFree,
                    contentDescription = "Region selector",
                    tint = LumaCyan,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Drag to select",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                OcrLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = selectedLanguage == lang,
                        onClick = {
                            selectedLanguage = lang
                            scope.launch { app.settingsRepository.setOcrLanguage(lang) }
                        },
                        label = {
                            Text(
                                text = lang.displayName,
                                style = MaterialTheme.typography.labelMedium
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = LumaCyan.copy(alpha = 0.2f),
                            selectedLabelColor = LumaCyan
                        ),
                        modifier = Modifier.testTag("selection_lang_${lang.name.lowercase()}")
                    )
                }
            }
        }

        // Status banner for empty/error feedback
        statusMessage?.let { msg ->
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 100.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Bottom Frosted Action Dock: Cancel | Full Screen | Extract Text
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            shape = RoundedCornerShape(22.dp),
            color = ObsidianSurface.copy(alpha = 0.95f),
            tonalElevation = 10.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("selection_cancel_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_cancel))
                }

                OutlinedButton(
                    onClick = {
                        selectionRect = imageBounds
                        runExtraction(useFullImage = true)
                    },
                    enabled = !isExtracting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .height(50.dp)
                        .testTag("selection_fullscreen_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Fullscreen,
                        contentDescription = stringResource(R.string.action_full_screen),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Full")
                }

                Button(
                    onClick = { runExtraction(useFullImage = false) },
                    enabled = !isExtracting && selectionRect != null,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LumaCyan,
                        contentColor = ObsidianBg
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("selection_extract_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DocumentScanner,
                        contentDescription = stringResource(R.string.action_extract_text),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_extract_text))
                }
            }
        }

        // Optical OCR Loading Overlay
        if (isExtracting) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xB8080B12)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = ObsidianSurface,
                    tonalElevation = 12.dp
                ) {
                    Column(
                        modifier = Modifier
                            .border(1.dp, LumaCyan.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                            .padding(horizontal = 28.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(LumaCyan.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = LumaCyan,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Text(
                            text = "Extracting ${selectedLanguage.displayName} text...",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "On-device ${selectedLanguage.engineLabel} · Preserving layout",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (showMissingBengaliDialog) {
            AlertDialog(
                onDismissRequest = { showMissingBengaliDialog = false },
                title = { Text("Bengali Offline Model Needed") },
                text = {
                    Text(
                        "Tesseract Bengali OCR runs 100% offline using ben.traineddata. " +
                            "Open Settings to import your local ben.traineddata file, or switch to English (ML Kit v2)."
                    )
                },
                confirmButton = {
                    Button(onClick = {
                        showMissingBengaliDialog = false
                        onOpenSettingsForBengali()
                    }) {
                        Text("Open Settings")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showMissingBengaliDialog = false
                        selectedLanguage = OcrLanguage.ENGLISH
                    }) {
                        Text("Use English")
                    }
                }
            )
        }
    }
}

private fun computeFitImageBounds(
    containerW: Float,
    containerH: Float,
    bitmapW: Float,
    bitmapH: Float
): Rect {
    if (containerW <= 0f || containerH <= 0f || bitmapW <= 0f || bitmapH <= 0f) return Rect.Zero
    val scale = min(containerW / bitmapW, containerH / bitmapH)
    val drawnW = bitmapW * scale
    val drawnH = bitmapH * scale
    val left = (containerW - drawnW) * 0.5f
    val top = (containerH - drawnH) * 0.5f
    return Rect(left, top, left + drawnW, top + drawnH)
}

private fun clampToBounds(offset: Offset, bounds: Rect): Offset {
    return Offset(
        x = offset.x.coerceIn(bounds.left, bounds.right),
        y = offset.y.coerceIn(bounds.top, bounds.bottom)
    )
}

private fun detectHitMode(point: Offset, rect: Rect, slop: Float): DragMode {
    fun near(ax: Float, ay: Float): Boolean = abs(point.x - ax) <= slop && abs(point.y - ay) <= slop

    if (near(rect.left, rect.top)) return DragMode.RESIZE_TL
    if (near(rect.right, rect.top)) return DragMode.RESIZE_TR
    if (near(rect.left, rect.bottom)) return DragMode.RESIZE_BL
    if (near(rect.right, rect.bottom)) return DragMode.RESIZE_BR

    val withinY = point.y in (rect.top - slop)..(rect.bottom + slop)
    val withinX = point.x in (rect.left - slop)..(rect.right + slop)

    if (abs(point.x - rect.left) <= slop && withinY) return DragMode.RESIZE_LEFT
    if (abs(point.x - rect.right) <= slop && withinY) return DragMode.RESIZE_RIGHT
    if (abs(point.y - rect.top) <= slop && withinX) return DragMode.RESIZE_TOP
    if (abs(point.y - rect.bottom) <= slop && withinX) return DragMode.RESIZE_BOTTOM

    if (rect.contains(point)) return DragMode.MOVE
    return DragMode.DRAW_NEW
}

private fun cropBitmapToSelection(
    source: Bitmap,
    imageBounds: Rect,
    selection: Rect
): Bitmap {
    if (imageBounds.width <= 1f || imageBounds.height <= 1f) return source
    val normLeft = ((selection.left - imageBounds.left) / imageBounds.width).coerceIn(0f, 1f)
    val normTop = ((selection.top - imageBounds.top) / imageBounds.height).coerceIn(0f, 1f)
    val normRight = ((selection.right - imageBounds.left) / imageBounds.width).coerceIn(0f, 1f)
    val normBottom = ((selection.bottom - imageBounds.top) / imageBounds.height).coerceIn(0f, 1f)

    val x = (normLeft * source.width).roundToInt().coerceIn(0, source.width - 1)
    val y = (normTop * source.height).roundToInt().coerceIn(0, source.height - 1)
    val right = (normRight * source.width).roundToInt().coerceIn(x + 1, source.width)
    val bottom = (normBottom * source.height).roundToInt().coerceIn(y + 1, source.height)
    val width = (right - x).coerceAtLeast(1)
    val height = (bottom - y).coerceAtLeast(1)

    if (x == 0 && y == 0 && width == source.width && height == source.height) {
        return source
    }
    return Bitmap.createBitmap(source, x, y, width, height)
}
