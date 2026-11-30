package uwu.vyto4ka.vyttery

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import rikka.shizuku.Shizuku
import uwu.vyto4ka.vyttery.service.BatteryTrackerService
import uwu.vyto4ka.vyttery.ui.screens.CycleDetailScreen
import uwu.vyto4ka.vyttery.ui.screens.DashboardScreen
import uwu.vyto4ka.vyttery.ui.screens.HistoryScreen
import uwu.vyto4ka.vyttery.ui.screens.PrecisionAccessBottomSheet
import uwu.vyto4ka.vyttery.ui.screens.SettingsScreen
import uwu.vyto4ka.vyttery.ui.theme.VytteryTheme
import uwu.vyto4ka.vyttery.ui.viewmodel.VytteryViewModel
import java.util.function.Consumer

class MainActivity : AppCompatActivity() {

    private val viewModel: VytteryViewModel by viewModels()
    private val blurEnabledState = mutableStateOf(true)

    private val blurListener = Consumer<Boolean> { enabled ->
        blurEnabledState.value = enabled
        window.setBackgroundBlurRadius(if (enabled) 56 else 0)
    }

    private val shizukuPermListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            viewModel.refreshNow()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setupWindowWallpaperBlur()
        runCatching { Shizuku.addRequestPermissionResultListener(shizukuPermListener) }
        BatteryTrackerService.startOrRefresh(this, forceRefresh = true)

        setContent {
            val isBlurActive by blurEnabledState
            VytteryTheme(
                useDynamicColor = true,
                windowBlurActive = isBlurActive
            ) {
                val navController = rememberNavController()
                val dashboardState by viewModel.dashboardState.collectAsState()
                val historyState by viewModel.historyState.collectAsState()
                var showPrecisionSheet by rememberSaveable { mutableStateOf(false) }

                // Request notification permission once on Android 13+ so silent live status can show if desired
                val notifPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { _ -> }

                LaunchedEffect(Unit) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = "dashboard",
                    enterTransition = { fadeIn(animationSpec = tween(180)) },
                    exitTransition = { fadeOut(animationSpec = tween(180)) }
                ) {
                    composable("dashboard") {
                        DashboardScreen(
                            state = dashboardState,
                            onSelectSlot = viewModel::selectTimeSlot,
                            onSetPercentMode = viewModel::setPercentMode,
                            onToggleSystemApps = viewModel::setShowSystemApps,
                            onResetSession = viewModel::resetSessionManually,
                            onOpenHistory = { navController.navigate("history") },
                            onOpenSettings = { navController.navigate("settings") },
                            onOpenPrecisionSetup = { showPrecisionSheet = true },
                            onGrantUsageStats = { openUsageAccessSettings() },
                            onGrantBatteryOpt = { requestIgnoreBatteryOptimizations() }
                        )
                    }

                    composable("history") {
                        HistoryScreen(
                            state = historyState,
                            onBack = { navController.popBackStack() },
                            onOpenCycleDetail = { cycleId ->
                                navController.navigate("detail/$cycleId")
                            }
                        )
                    }

                    composable(
                        route = "detail/{cycleId}",
                        arguments = listOf(navArgument("cycleId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val cycleId = backStackEntry.arguments?.getLong("cycleId") ?: 0L
                        val detailSlotFlow = remember(cycleId) { MutableStateFlow<Int?>(null) }
                        val detailFlow = remember(cycleId) {
                            viewModel.observeHistoricalCycleDetail(cycleId, detailSlotFlow)
                        }
                        val detailState by detailFlow.collectAsState(initial = null)

                        CycleDetailScreen(
                            state = detailState,
                            onBack = { navController.popBackStack() },
                            onSelectSlot = { detailSlotFlow.value = it },
                            onSetPercentMode = viewModel::setPercentMode
                        )
                    }

                    composable("settings") {
                        val precisionStatus = remember(dashboardState.statsAccuracy, showPrecisionSheet) {
                            viewModel.getPrecisionAccessStatus()
                        }
                        SettingsScreen(
                            settings = dashboardState.settings,
                            precisionStatus = precisionStatus,
                            onBack = { navController.popBackStack() },
                            onSetThreshold = viewModel::setResetThresholdPercent,
                            onSetTopUpBehavior = viewModel::setTopUpBehavior,
                            onSetPercentMode = viewModel::setPercentMode,
                            onSetLanguage = viewModel::setAppLanguage,
                            onOpenPrecisionSheet = { showPrecisionSheet = true }
                        )
                    }
                }

                if (showPrecisionSheet) {
                    val precisionStatus = viewModel.getPrecisionAccessStatus()
                    PrecisionAccessBottomSheet(
                        status = precisionStatus,
                        onDismiss = { showPrecisionSheet = false },
                        onConnectShizuku = {
                            viewModel.requestShizukuAccess()
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshNow()
    }

    override fun onDestroy() {
        runCatching { windowManager.removeCrossWindowBlurEnabledListener(blurListener) }
        runCatching { Shizuku.removeRequestPermissionResultListener(shizukuPermListener) }
        super.onDestroy()
    }

    private fun setupWindowWallpaperBlur() {
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        runCatching {
            val supported = windowManager.isCrossWindowBlurEnabled
            blurEnabledState.value = supported
            window.setBackgroundBlurRadius(if (supported) 56 else 0)
            windowManager.addCrossWindowBlurEnabledListener(blurListener)
        }.onFailure {
            blurEnabledState.value = false
        }
    }

    private fun openUsageAccessSettings() {
        val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:$packageName")
        }
        runCatching { startActivity(intent) }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }
}
