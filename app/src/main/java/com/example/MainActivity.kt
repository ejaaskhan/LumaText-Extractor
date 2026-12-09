package com.example

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.capture.CapturePermissionActivity
import com.example.capture.SelectionActivity
import com.example.service.FloatingBubbleService
import com.example.service.ScreenCaptureService
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.LumaCyan
import com.example.ui.theme.LumaTextTheme
import com.example.ui.viewmodel.MainViewModel
import com.example.util.PermissionHelper
import com.example.util.PermissionStatusSnapshot
import kotlinx.coroutines.flow.MutableStateFlow

private data class NavDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private data class PendingNavigationRequest(
    val destination: String,
    val historyId: Long,
    val returnToSourceOnCopy: Boolean = false,
    val nonce: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val pendingNavigation = MutableStateFlow<PendingNavigationRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleNavigationIntent(intent)

        setContent {
            LumaTextTheme {
                LumaTextRootApp(
                    viewModel = viewModel,
                    pendingNavigationFlow = pendingNavigation,
                    onConsumeNavigation = { pendingNavigation.value = null },
                    onReturnToPreviousApp = { moveTaskToBack(true) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNavigationIntent(intent)
    }

    private fun handleNavigationIntent(intent: Intent?) {
        val dest = intent?.getStringExtra(EXTRA_DESTINATION) ?: return
        val historyId = intent.getLongExtra(EXTRA_HISTORY_ID, -1L)
        val returnToSource = intent.getBooleanExtra(EXTRA_RETURN_TO_SOURCE_ON_COPY, false)
        pendingNavigation.value = PendingNavigationRequest(
            destination = dest,
            historyId = historyId,
            returnToSourceOnCopy = returnToSource
        )
    }

    companion object {
        const val ROUTE_HOME = "home"
        const val ROUTE_HISTORY = "history"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_RESULT = "result"
        const val ROUTE_RESULT_PATTERN = "result/{historyId}"

        const val EXTRA_DESTINATION = "extra_destination"
        const val EXTRA_HISTORY_ID = "extra_history_id"
        const val EXTRA_RETURN_TO_SOURCE_ON_COPY = "extra_return_to_source_on_copy"

        const val DEST_HOME = "dest_home"
        const val DEST_SETTINGS = "dest_settings"
        const val DEST_RESULT = "dest_result"
    }
}

@Composable
private fun LumaTextRootApp(
    viewModel: MainViewModel,
    pendingNavigationFlow: MutableStateFlow<PendingNavigationRequest?>,
    onConsumeNavigation: () -> Unit,
    onReturnToPreviousApp: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val recentHistory by viewModel.recentHistory.collectAsStateWithLifecycle()
    val filteredHistory by viewModel.filteredHistory.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isBubbleRunning by viewModel.isBubbleRunning.collectAsStateWithLifecycle()
    val isProjectionActive by viewModel.isProjectionActive.collectAsStateWithLifecycle()
    val captureDenied by viewModel.capturePermissionDenied.collectAsStateWithLifecycle()
    val bengaliModelReady by viewModel.bengaliModelReady.collectAsStateWithLifecycle()
    val resultState by viewModel.resultState.collectAsStateWithLifecycle()
    val pendingNav by pendingNavigationFlow.collectAsStateWithLifecycle()

    var permissionTick by remember { mutableIntStateOf(0) }
    var firstLaunchNotificationAsked by remember { mutableStateOf(false) }
    var returnToSourceOnCopy by remember { mutableStateOf(false) }

    // Re-check overlay & notification permissions every time user returns from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionTick++
                viewModel.refreshBengaliModelStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionTick++
        if (!granted) {
            Toast.makeText(
                context,
                "Notification permission denied. Android 13 requires it for persistent bubble reliability.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    // Request POST_NOTIFICATIONS at runtime on Android 13+ on first launch
    LaunchedEffect(Unit) {
        if (!firstLaunchNotificationAsked &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !PermissionHelper.hasNotificationPermission(context)
        ) {
            firstLaunchNotificationAsked = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Zero-permission Android Photo Picker for scanning local screenshots/images
    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.loadImageUriForSelection(uri) {
                val intent = Intent(context, SelectionActivity::class.java).apply {
                    putExtra(SelectionActivity.EXTRA_STARTED_FROM_APP, true)
                }
                context.startActivity(intent)
            }
        }
    }

    // SAF Document Picker for importing offline Tesseract ben.traineddata
    val bengaliModelPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBengaliTrainedData(uri)
        }
    }

    val permissionsSnapshot = remember(permissionTick, isProjectionActive) {
        val overlay = PermissionHelper.hasOverlayPermission(context)
        val notif = PermissionHelper.hasNotificationPermission(context)
        PermissionStatusSnapshot(
            overlayGranted = overlay,
            notificationsGranted = notif,
            screenCaptureReady = isProjectionActive,
            foregroundServiceReady = notif
        )
    }

    // Handle external navigation intents (from Floating Bubble long-press menu or SelectionActivity)
    LaunchedEffect(pendingNav) {
        val req = pendingNav ?: return@LaunchedEffect
        when (req.destination) {
            MainActivity.DEST_HOME -> {
                navController.navigate(MainActivity.ROUTE_HOME) {
                    launchSingleTop = true
                }
            }

            MainActivity.DEST_SETTINGS -> {
                navController.navigate(MainActivity.ROUTE_SETTINGS) {
                    launchSingleTop = true
                }
            }

            MainActivity.DEST_RESULT -> {
                returnToSourceOnCopy = req.returnToSourceOnCopy
                viewModel.openResultById(req.historyId)
                navController.navigate("${MainActivity.ROUTE_RESULT}/${req.historyId}") {
                    launchSingleTop = true
                }
            }
        }
        onConsumeNavigation()
    }

    fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!PermissionHelper.hasNotificationPermission(context)) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                PermissionHelper.openNotificationSettings(context)
            }
        }
    }

    fun toggleBubble(enable: Boolean) {
        if (enable) {
            if (!PermissionHelper.hasOverlayPermission(context)) {
                Toast.makeText(
                    context,
                    "Enable 'Draw over other apps' first to display the floating bubble",
                    Toast.LENGTH_LONG
                ).show()
                PermissionHelper.openOverlaySettings(context)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !PermissionHelper.hasNotificationPermission(context)
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        viewModel.setBubbleEnabled(enable)
    }

    val navItems = remember {
        listOf(
            NavDestination(
                route = MainActivity.ROUTE_HOME,
                labelRes = R.string.nav_home,
                selectedIcon = Icons.Filled.Home,
                unselectedIcon = Icons.Outlined.Home
            ),
            NavDestination(
                route = MainActivity.ROUTE_HISTORY,
                labelRes = R.string.nav_history,
                selectedIcon = Icons.Filled.History,
                unselectedIcon = Icons.Outlined.History
            ),
            NavDestination(
                route = MainActivity.ROUTE_SETTINGS,
                labelRes = R.string.nav_settings,
                selectedIcon = Icons.Filled.Settings,
                unselectedIcon = Icons.Outlined.Settings
            )
        )
    }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTopLevelNav = currentRoute in setOf(
        MainActivity.ROUTE_HOME,
        MainActivity.ROUTE_HISTORY,
        MainActivity.ROUTE_SETTINGS
    )

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            val label = stringResource(item.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = LumaCyan,
                                    selectedTextColor = LumaCyan,
                                    indicatorColor = LumaCyan.copy(alpha = 0.14f)
                                ),
                                modifier = Modifier.testTag("nav_${item.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        navItems.forEach { item ->
                            val selected = currentRoute == item.route
                            val label = stringResource(item.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = LumaCyan,
                                    selectedTextColor = LumaCyan,
                                    indicatorColor = LumaCyan.copy(alpha = 0.14f)
                                )
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = MainActivity.ROUTE_HOME,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    composable(MainActivity.ROUTE_HOME) {
                        HomeScreen(
                            settings = settings,
                            isBubbleRunning = isBubbleRunning,
                            recentHistory = recentHistory,
                            permissions = permissionsSnapshot,
                            captureDenied = captureDenied,
                            onToggleBubble = { toggleBubble(!isBubbleRunning) },
                            onCaptureNow = { ScreenCaptureService.requestCapture(context) },
                            onPickImage = {
                                imagePickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onRequestOverlayPermission = { PermissionHelper.openOverlaySettings(context) },
                            onRequestNotificationPermission = { requestNotifications() },
                            onRequestScreenCapture = {
                                context.startActivity(
                                    CapturePermissionActivity.createIntent(
                                        context = context,
                                        captureImmediately = false
                                    )
                                )
                            },
                            onOpenAppSettings = { PermissionHelper.openAppDetailsSettings(context) },
                            onOpenHistoryItem = { id ->
                                viewModel.openResultById(id)
                                navController.navigate("${MainActivity.ROUTE_RESULT}/$id")
                            },
                            onSeeAllHistory = { navigateTopLevel(MainActivity.ROUTE_HISTORY) },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable(MainActivity.ROUTE_HISTORY) {
                        HistoryScreen(
                            historyItems = filteredHistory,
                            searchQuery = searchQuery,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onOpenItem = { id ->
                                viewModel.openResultById(id)
                                navController.navigate("${MainActivity.ROUTE_RESULT}/$id")
                            },
                            onDeleteItem = viewModel::deleteHistoryItem,
                            onClearAll = viewModel::clearAllHistory,
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable(MainActivity.ROUTE_SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            isBubbleRunning = isBubbleRunning,
                            bengaliModelReady = bengaliModelReady,
                            permissions = permissionsSnapshot,
                            onToggleBubble = { enable -> toggleBubble(enable) },
                            onToggleBubbleAfterRestart = viewModel::setBubbleAfterRestart,
                            onBubbleSizeChange = viewModel::setBubbleSizeDp,
                            onBubbleOpacityChange = viewModel::setBubbleOpacity,
                            onToggleAutoCopy = viewModel::setAutoCopy,
                            onToggleFloatingResult = viewModel::setShowFloatingResult,
                            onSelectLanguage = viewModel::setOcrLanguage,
                            onImportBengaliData = {
                                bengaliModelPicker.launch(arrayOf("*/*"))
                            },
                            onToggleSaveHistory = viewModel::setSaveHistory,
                            onClearHistory = viewModel::clearAllHistory,
                            onRequestOverlayPermission = { PermissionHelper.openOverlaySettings(context) },
                            onRequestNotificationPermission = { requestNotifications() },
                            onRequestScreenCapture = {
                                context.startActivity(
                                    CapturePermissionActivity.createIntent(
                                        context = context,
                                        captureImmediately = false
                                    )
                                )
                            },
                            onOpenAppSettings = { PermissionHelper.openAppDetailsSettings(context) },
                            modifier = Modifier.statusBarsPadding()
                        )
                    }

                    composable(
                        route = MainActivity.ROUTE_RESULT_PATTERN,
                        arguments = listOf(
                            navArgument("historyId") {
                                type = NavType.LongType
                                defaultValue = -1L
                            }
                        )
                    ) { entry ->
                        val argId = entry.arguments?.getLong("historyId") ?: -1L
                        LaunchedEffect(argId) {
                            if (resultState.text.isEmpty()) {
                                viewModel.openResultById(argId)
                            }
                        }
                        ResultScreen(
                            state = resultState,
                            onBack = {
                                returnToSourceOnCopy = false
                                navController.popBackStack()
                            },
                            onTextChange = viewModel::updateResultText,
                            onToggleEdit = viewModel::toggleEditMode,
                            onSave = viewModel::saveCurrentResult,
                            onRetryFullImage = viewModel::retryWithFullImage,
                            onPopOutFloatingWindow = {
                                if (!Settings.canDrawOverlays(context)) {
                                    Toast.makeText(
                                        context,
                                        "Allow 'Draw over other apps' to open the floating result window",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    PermissionHelper.openOverlaySettings(context)
                                } else {
                                    FloatingBubbleService.showFloatingResult(
                                        context = context,
                                        text = resultState.text,
                                        language = resultState.language.displayName,
                                        durationMs = resultState.durationMs,
                                        historyId = resultState.historyId ?: -1L
                                    )
                                }
                            },
                            onAfterCopy = {
                                if (returnToSourceOnCopy) {
                                    returnToSourceOnCopy = false
                                    navController.popBackStack()
                                    onReturnToPreviousApp()
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
