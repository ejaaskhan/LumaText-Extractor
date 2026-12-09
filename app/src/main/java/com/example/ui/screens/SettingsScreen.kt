package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.settings.AppSettings
import com.example.data.settings.OcrLanguage
import com.example.ui.theme.AmberReticle
import com.example.ui.theme.CoralError
import com.example.ui.theme.LumaCyan
import com.example.ui.theme.MintSuccess
import com.example.ui.theme.ObsidianBg
import com.example.util.PermissionStatusSnapshot
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: AppSettings,
    isBubbleRunning: Boolean,
    bengaliModelReady: Boolean,
    permissions: PermissionStatusSnapshot,
    onToggleBubble: (Boolean) -> Unit,
    onToggleBubbleAfterRestart: (Boolean) -> Unit,
    onBubbleSizeChange: (Int) -> Unit,
    onBubbleOpacityChange: (Float) -> Unit,
    onToggleAutoCopy: (Boolean) -> Unit,
    onToggleFloatingResult: (Boolean) -> Unit,
    onSelectLanguage: (OcrLanguage) -> Unit,
    onImportBengaliData: () -> Unit,
    onToggleSaveHistory: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestScreenCapture: () -> Unit,
    onOpenAppSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearDialog by remember { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item(key = "title") {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Customize floating bubble, on-device OCR, and Android 13 permissions",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Section 1: Floating Bubble
            item(key = "bubble_section") {
                SettingsCard(title = "Floating Bubble") {
                    SettingSwitchRow(
                        title = "Bubble Enabled",
                        subtitle = "Keep the draggable capture trigger visible above all apps",
                        checked = isBubbleRunning || settings.bubbleEnabled,
                        onCheckedChange = onToggleBubble,
                        testTag = "settings_bubble_enabled_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSwitchRow(
                        title = "Enable After Restart",
                        subtitle = "Automatically restore the floating bubble when your phone reboots",
                        checked = settings.bubbleEnabledAfterRestart,
                        onCheckedChange = onToggleBubbleAfterRestart,
                        testTag = "settings_bubble_restart_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Live Bubble Preview + Size & Opacity Sliders
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(82.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(ObsidianBg)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(settings.bubbleSizeDp.dp)
                                    .alpha(settings.bubbleOpacity)
                                    .clip(CircleShape)
                                    .background(ObsidianBg)
                                    .border(2.5.dp, LumaCyan, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CropFree,
                                    contentDescription = "Bubble size and opacity preview",
                                    tint = LumaCyan,
                                    modifier = Modifier.size((settings.bubbleSizeDp * 0.48f).dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Bubble Size", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${settings.bubbleSizeDp} dp",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LumaCyan
                                )
                            }
                            Slider(
                                value = settings.bubbleSizeDp.toFloat(),
                                onValueChange = { onBubbleSizeChange(it.roundToInt()) },
                                valueRange = 44f..76f,
                                colors = SliderDefaults.colors(
                                    thumbColor = LumaCyan,
                                    activeTrackColor = LumaCyan
                                ),
                                modifier = Modifier.testTag("settings_bubble_size_slider")
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Bubble Opacity", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${(settings.bubbleOpacity * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = LumaCyan
                                )
                            }
                            Slider(
                                value = settings.bubbleOpacity,
                                onValueChange = onBubbleOpacityChange,
                                valueRange = 0.35f..1.0f,
                                colors = SliderDefaults.colors(
                                    thumbColor = LumaCyan,
                                    activeTrackColor = LumaCyan
                                ),
                                modifier = Modifier.testTag("settings_bubble_opacity_slider")
                            )
                        }
                    }
                }
            }

            // Section 2: OCR & Output Behavior
            item(key = "ocr_section") {
                SettingsCard(title = "OCR & Extraction") {
                    SettingSwitchRow(
                        title = "Auto Copy",
                        subtitle = "Copy extracted text to clipboard automatically with a confirmation toast",
                        checked = settings.autoCopy,
                        onCheckedChange = onToggleAutoCopy,
                        testTag = "settings_auto_copy_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingSwitchRow(
                        title = "Floating Result Window",
                        subtitle = "Show extracted text in a compact overlay window above your current app",
                        checked = settings.showFloatingResult,
                        onCheckedChange = onToggleFloatingResult,
                        testTag = "settings_floating_result_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Translate,
                                contentDescription = "OCR language",
                                tint = LumaCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "OCR Language (100% On-Device)",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OcrLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = settings.ocrLanguage == lang,
                                    onClick = { onSelectLanguage(lang) },
                                    label = {
                                        Text("${lang.displayName} (${lang.engineLabel})")
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = LumaCyan.copy(alpha = 0.18f),
                                        selectedLabelColor = LumaCyan
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("settings_lang_${lang.name.lowercase()}")
                                )
                            }
                        }

                        // Offline Bengali Tesseract model status & local import
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (bengaliModelReady) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                                    contentDescription = "Bengali OCR model status",
                                    tint = if (bengaliModelReady) MintSuccess else AmberReticle,
                                    modifier = Modifier.size(20.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (bengaliModelReady) {
                                            "Bengali Tesseract Model Ready"
                                        } else {
                                            "Bengali Model (ben.traineddata) Not Imported"
                                        },
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "Import ben.traineddata locally from device storage for offline Bengali OCR.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = onImportBengaliData,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("settings_import_bengali_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.FileOpen,
                                        contentDescription = "Import ben.traineddata",
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Import")
                                }
                            }
                        }
                    }
                }
            }

            // Section 3: History & Storage
            item(key = "history_section") {
                SettingsCard(title = "History & Storage") {
                    SettingSwitchRow(
                        title = "Save History",
                        subtitle = "Store each extraction locally with date, time, and language in Room DB",
                        checked = settings.saveHistory,
                        onCheckedChange = onToggleSaveHistory,
                        testTag = "settings_save_history_switch"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(
                        onClick = { showClearDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_clear_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteForever,
                            contentDescription = "Clear history",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Clear History")
                    }
                }
            }

            // Section 4: Android 13 Permissions
            item(key = "permissions_section") {
                SettingsCard(title = "Permissions (Android 13)") {
                    PermissionStatusRow(
                        title = "Draw Over Other Apps",
                        granted = permissions.overlayGranted,
                        deniedNote = "Floating bubble & floating result window disabled.",
                        onClick = onRequestOverlayPermission
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PermissionStatusRow(
                        title = "Notifications (POST_NOTIFICATIONS)",
                        granted = permissions.notificationsGranted,
                        deniedNote = "Foreground service indicator & stability reduced on Android 13.",
                        onClick = onRequestNotificationPermission
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PermissionStatusRow(
                        title = "Screen Capture (MediaProjection)",
                        granted = permissions.screenCaptureReady,
                        deniedNote = "Tap Authorize to keep instant screen capture ready.",
                        onClick = onRequestScreenCapture
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    OutlinedButton(
                        onClick = onOpenAppSettings,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("settings_open_android_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Open Android App Settings",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Android App Settings")
                    }
                }
            }

            // Section 5: About & App Version
            item(key = "about_section") {
                SettingsCard(title = "About") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = "App version",
                                tint = LumaCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text("App Version", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "100% Offline · Zero Internet Permission · Android 13 Optimized",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = LumaCyan.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelMedium,
                                color = LumaCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            item(key = "bottom_space") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Saved History?") },
            text = { Text("All saved extractions in your local Room database will be deleted.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearHistory()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = CoralError)
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = title.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = LumaCyan
            )
            content()
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianBg,
                checkedTrackColor = LumaCyan
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    deniedNote: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
            contentDescription = title,
            tint = if (granted) MintSuccess else AmberReticle,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall)
            Text(
                text = if (granted) "Active & ready" else deniedNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!granted) {
            TextButton(onClick = onClick) {
                Text("Grant")
            }
        }
    }
}
