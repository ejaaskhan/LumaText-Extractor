package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.ExtractionEntity
import com.example.data.settings.AppSettings
import com.example.ui.theme.AmberReticle
import com.example.ui.theme.LumaCyan
import com.example.ui.theme.MintSuccess
import com.example.ui.theme.ObsidianBg
import com.example.util.ClipboardAndShareHelper
import com.example.util.PermissionStatusSnapshot

@Composable
fun HomeScreen(
    settings: AppSettings,
    isBubbleRunning: Boolean,
    recentHistory: List<ExtractionEntity>,
    permissions: PermissionStatusSnapshot,
    captureDenied: Boolean,
    onToggleBubble: () -> Unit,
    onCaptureNow: () -> Unit,
    onPickImage: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestScreenCapture: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenHistoryItem: (Long) -> Unit,
    onSeeAllHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Top App Identity Header
            item(key = "header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Offline Screen OCR · ${settings.ocrLanguage.displayName} (${settings.ocrLanguage.engineLabel})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MintSuccess.copy(alpha = 0.14f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = "100 percent offline",
                                tint = MintSuccess,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "OFFLINE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MintSuccess
                            )
                        }
                    }
                }
            }

            // Luminous Hero Action Card with Start Bubble + Quick Capture
            item(key = "hero") {
                HeroBubbleControlCard(
                    isBubbleRunning = isBubbleRunning,
                    onToggleBubble = onToggleBubble,
                    onCaptureNow = onCaptureNow,
                    onPickImage = onPickImage
                )
            }

            // Android 13 Permissions Setup & Denied-State Guidance
            item(key = "permissions") {
                AnimatedVisibility(visible = !permissions.allCoreGranted || captureDenied) {
                    PermissionsSetupCard(
                        permissions = permissions,
                        captureDenied = captureDenied,
                        onRequestOverlayPermission = onRequestOverlayPermission,
                        onRequestNotificationPermission = onRequestNotificationPermission,
                        onRequestScreenCapture = onRequestScreenCapture,
                        onOpenAppSettings = onOpenAppSettings
                    )
                }
            }

            // How to Use (3 Steps)
            item(key = "how_to_use") {
                HowToUseSection()
            }

            // Recent History Header
            item(key = "recent_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = "Recent history",
                            tint = LumaCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Recent History",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    if (recentHistory.isNotEmpty()) {
                        TextButton(
                            onClick = onSeeAllHistory,
                            modifier = Modifier.testTag("home_see_all_history_button")
                        ) {
                            Text("See All")
                            Spacer(modifier = Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = "See all history",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            if (recentHistory.isEmpty()) {
                item(key = "recent_empty") {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant,
                                RoundedCornerShape(20.dp)
                            )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .background(LumaCyan.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CropFree,
                                    contentDescription = "No extractions yet",
                                    tint = LumaCyan
                                )
                            }
                            Text(
                                text = "No extractions yet",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Start the floating bubble or tap Scan Image to extract formatted text in under 2 seconds.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(recentHistory, key = { it.id }) { item ->
                    RecentHistoryCard(
                        item = item,
                        onClick = { onOpenHistoryItem(item.id) },
                        onCopy = { ClipboardAndShareHelper.copyText(context, item.text) }
                    )
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun HeroBubbleControlCard(
    isBubbleRunning: Boolean,
    onToggleBubble: () -> Unit,
    onCaptureNow: () -> Unit,
    onPickImage: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = if (isBubbleRunning) LumaCyan.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline,
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_hero_scanner_1796800020660),
                contentDescription = "LumaText optical viewfinder backdrop",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(24.dp))
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                ObsidianBg.copy(alpha = 0.94f),
                                ObsidianBg.copy(alpha = 0.80f),
                                ObsidianBg.copy(alpha = 0.55f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Live Bubble Status Indicator
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (isBubbleRunning) MintSuccess.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.08f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isBubbleRunning) MintSuccess else AmberReticle)
                        )
                        Text(
                            text = if (isBubbleRunning) {
                                stringResource(R.string.bubble_active_status)
                            } else {
                                stringResource(R.string.bubble_inactive_status)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isBubbleRunning) MintSuccess else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Extract Text From Any Screen",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "PowerToys-style layout reconstruction with ML Kit v2 & Tesseract OCR.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Primary Large Start/Stop Bubble CTA
                Button(
                    onClick = onToggleBubble,
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isBubbleRunning) MaterialTheme.colorScheme.errorContainer else LumaCyan,
                        contentColor = if (isBubbleRunning) MaterialTheme.colorScheme.onErrorContainer else ObsidianBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_bubble_button")
                ) {
                    Icon(
                        imageVector = if (isBubbleRunning) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                        contentDescription = if (isBubbleRunning) "Stop bubble" else "Start bubble",
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isBubbleRunning) {
                            stringResource(R.string.bubble_stop)
                        } else {
                            stringResource(R.string.bubble_start)
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                }

                // Secondary Quick Actions: Capture Screen & Scan Image
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onCaptureNow,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("capture_now_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CropFree,
                            contentDescription = stringResource(R.string.action_capture_now),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_capture_now))
                    }

                    OutlinedButton(
                        onClick = onPickImage,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("pick_image_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ImageSearch,
                            contentDescription = stringResource(R.string.action_pick_image),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_pick_image))
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsSetupCard(
    permissions: PermissionStatusSnapshot,
    captureDenied: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestScreenCapture: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, AmberReticle.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = "Permissions required",
                    tint = AmberReticle,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Android 13 Permissions Setup",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Grant these local permissions so the floating bubble and screen capture stay instant.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            PermissionItemRow(
                icon = Icons.Filled.Layers,
                title = stringResource(R.string.perm_overlay_title),
                description = if (permissions.overlayGranted) {
                    stringResource(R.string.perm_overlay_desc)
                } else {
                    stringResource(R.string.perm_overlay_denied)
                },
                granted = permissions.overlayGranted,
                buttonLabel = "Allow",
                testTag = "perm_overlay_button",
                onAction = onRequestOverlayPermission
            )

            PermissionItemRow(
                icon = Icons.Filled.NotificationsActive,
                title = stringResource(R.string.perm_notif_title),
                description = if (permissions.notificationsGranted) {
                    stringResource(R.string.perm_notif_desc)
                } else {
                    stringResource(R.string.perm_notif_denied)
                },
                granted = permissions.notificationsGranted,
                buttonLabel = "Allow",
                testTag = "perm_notifications_button",
                onAction = onRequestNotificationPermission
            )

            PermissionItemRow(
                icon = Icons.Filled.CropFree,
                title = stringResource(R.string.perm_capture_title),
                description = if (captureDenied && !permissions.screenCaptureReady) {
                    stringResource(R.string.perm_capture_denied)
                } else {
                    stringResource(R.string.perm_capture_desc)
                },
                granted = permissions.screenCaptureReady,
                buttonLabel = "Authorize",
                testTag = "perm_capture_button",
                onAction = onRequestScreenCapture
            )

            PermissionItemRow(
                icon = Icons.Filled.Security,
                title = stringResource(R.string.perm_fgs_title),
                description = stringResource(R.string.perm_fgs_desc),
                granted = permissions.foregroundServiceReady,
                buttonLabel = "Ready",
                testTag = "perm_fgs_status",
                onAction = onOpenAppSettings
            )

            OutlinedButton(
                onClick = onOpenAppSettings,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("perm_open_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.action_open_settings),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_open_settings))
            }
        }
    }
}

@Composable
private fun PermissionItemRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (granted) Icons.Filled.CheckCircle else icon,
            contentDescription = title,
            tint = if (granted) MintSuccess else AmberReticle,
            modifier = Modifier.size(22.dp)
        )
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
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (granted) {
            Text(
                text = "GRANTED",
                style = MaterialTheme.typography.labelSmall,
                color = MintSuccess
            )
        } else {
            FilledTonalButton(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier
                    .height(40.dp)
                    .testTag(testTag)
            ) {
                Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun HowToUseSection() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.how_to_use_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        val steps = listOf(
            Triple("01", stringResource(R.string.how_step_1_title), stringResource(R.string.how_step_1_desc)),
            Triple("02", stringResource(R.string.how_step_2_title), stringResource(R.string.how_step_2_desc)),
            Triple("03", stringResource(R.string.how_step_3_title), stringResource(R.string.how_step_3_desc))
        )
        steps.forEach { (num, title, desc) ->
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(LumaCyan.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = num,
                            style = MaterialTheme.typography.labelMedium,
                            color = LumaCyan
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentHistoryCard(
    item: ExtractionEntity,
    onClick: () -> Unit,
    onCopy: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("recent_history_item_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = LumaCyan.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = item.language,
                            style = MaterialTheme.typography.labelSmall,
                            color = LumaCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = ClipboardAndShareHelper.formatDateTime(item.timestampMillis),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onCopy,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ContentCopy,
                    contentDescription = "Copy extracted text",
                    tint = LumaCyan
                )
            }
        }
    }
}
