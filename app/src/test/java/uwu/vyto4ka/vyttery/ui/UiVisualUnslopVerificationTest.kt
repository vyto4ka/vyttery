package uwu.vyto4ka.vyttery.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import uwu.vyto4ka.vyttery.data.collector.EnhancedStatsProvider
import uwu.vyto4ka.vyttery.data.repository.VytteryRepository
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.AppDrainItem
import uwu.vyto4ka.vyttery.domain.model.BatteryPoint
import uwu.vyto4ka.vyttery.domain.model.ChargeSegment
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.domain.model.LiveChargingTelemetry
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.domain.model.RawAppUsageSlice
import uwu.vyto4ka.vyttery.domain.model.StatsAccuracy
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import uwu.vyto4ka.vyttery.domain.model.SystemDrainItem
import uwu.vyto4ka.vyttery.domain.model.UserSettings
import uwu.vyto4ka.vyttery.ui.components.SystemDrainCardList
import uwu.vyto4ka.vyttery.ui.screens.DashboardScreen
import uwu.vyto4ka.vyttery.ui.screens.HistoryScreen
import uwu.vyto4ka.vyttery.ui.screens.PrecisionAccessContent
import uwu.vyto4ka.vyttery.ui.screens.SettingsScreen
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors
import uwu.vyto4ka.vyttery.ui.theme.VytteryTheme
import uwu.vyto4ka.vyttery.ui.viewmodel.DashboardUiState
import uwu.vyto4ka.vyttery.ui.viewmodel.HistoryUiState
import uwu.vyto4ka.vyttery.ui.viewmodel.PrecisionAccessUiState
import uwu.vyto4ka.vyttery.widget.VytteryAppWidgetProvider
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ru-rRU-w412dp-h920dp-xxhdpi")
class UiVisualUnslopVerificationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outDir = File("build/outputs/roborazzi")

    private fun sampleDashboardState(
        charging: Boolean = false,
        selectedSlot: Int? = null
    ): DashboardUiState {
        val t0 = 1_732_950_000_000L // 08:20
        val now = t0 + 11 * 3_600_000L + 18 * 60_000L // ~19:38
        val points = listOf(
            BatteryPoint(t0, 100, false, true, -380, 290),
            BatteryPoint(t0 + 2 * 3_600_000L, 84, false, true, -420, 310),
            BatteryPoint(t0 + 4 * 3_600_000L, 66, false, false, -80, 295),
            BatteryPoint(t0 + 6 * 3_600_000L, 46, false, true, -460, 315),
            BatteryPoint(t0 + 7 * 3_600_000L, 35, true, false, 2900, 345),
            BatteryPoint(t0 + 7 * 3_600_000L + 28 * 60_000L, 55, false, true, -390, 335),
            BatteryPoint(t0 + 9 * 3_600_000L, 48, false, true, -410, 310),
            BatteryPoint(now, if (charging) 62 else 41, charging, true, if (charging) 3120 else -390, 318)
        )
        val segments = buildList {
            add(
                ChargeSegment(
                    id = 1L,
                    cycleId = 1L,
                    startEpochMs = t0 + 7 * 3_600_000L,
                    endEpochMs = t0 + 7 * 3_600_000L + 28 * 60_000L,
                    startLevel = 35,
                    endLevel = 55,
                    peakCurrentMa = 3200,
                    avgPowerWatts = 13.2f
                )
            )
            if (charging) {
                add(
                    ChargeSegment(
                        id = 2L,
                        cycleId = 1L,
                        startEpochMs = t0 + 9 * 3_600_000L,
                        endEpochMs = null,
                        startLevel = 41,
                        endLevel = 62,
                        peakCurrentMa = 3120,
                        avgPowerWatts = 13.4f
                    )
                )
            }
        }
        val cycle = CycleSummary(
            id = 1L,
            startEpochMs = t0,
            endEpochMs = null,
            startLevel = 100,
            currentLevel = if (charging) 62 else 41,
            lastDischargingLevel = 41,
            isPartialStart = false,
            isPausedOnCharger = charging,
            screenOnTimeMs = (4 * 60 + 18) * 60_000L,
            screenOffTimeMs = (6 * 60 + 32) * 60_000L,
            deepSleepTimeMs = (5 * 60 + 48) * 60_000L,
            totalDischargedPercent = 79,
            totalTopUpPercent = 20,
            topUpCount = 1,
            dischargedMah = 3680f
        )
        val slots = SlotAndDrainCalculator.buildTimeSlots(
            cycleStartEpochMs = t0,
            cycleEndOrNowEpochMs = now,
            startLevel = 100,
            points = points,
            chargeSegments = segments
        )
        val apps = listOf(
            AppDrainItem("org.telegram.messenger", "Telegram", false, 98 * 60_000L, 24 * 60_000L, 1120f, 24.0f),
            AppDrainItem("com.google.android.youtube", "YouTube", false, 74 * 60_000L, 8 * 60_000L, 940f, 20.1f),
            AppDrainItem("com.android.chrome", "Chrome", false, 52 * 60_000L, 0L, 620f, 13.3f),
            AppDrainItem("com.spotify.music", "Spotify", false, 12 * 60_000L, 85 * 60_000L, 410f, 8.8f)
        )
        val systems = listOf(
            SystemDrainItem(SystemCategoryType.SCREEN, 258 * 60_000L, null, 1480f, 31.8f),
            SystemDrainItem(SystemCategoryType.MOBILE_NETWORK, 195 * 60_000L, null, 860f, 18.5f),
            SystemDrainItem(SystemCategoryType.CPU_OS, 142 * 60_000L, null, 580f, 12.4f),
            SystemDrainItem(SystemCategoryType.WIFI, 210 * 60_000L, null, 410f, 8.8f),
            SystemDrainItem(SystemCategoryType.IDLE_DEEP_SLEEP, 392 * 60_000L, 89, 350f, 7.5f)
        )
        val live = if (charging) {
            LiveChargingTelemetry(
                level = 62,
                currentMa = 3120,
                powerWatts = 13.4f,
                voltageVolts = 4.29f,
                temperatureCelsius = 33.4f,
                gainedPercent = 21,
                connectedSinceEpochMs = now - 14 * 60_000L
            )
        } else {
            null
        }
        return DashboardUiState(
            cycle = cycle,
            points = points,
            chargeSegments = segments,
            slots = slots,
            selectedSlotIndex = selectedSlot,
            appItems = apps,
            systemItems = systems,
            liveCharging = live,
            statsAccuracy = StatsAccuracy.ESTIMATED,
            settings = UserSettings(percentMode = PercentMode.REAL_BATTERY),
            hasUsageStatsAccess = true,
            isIgnoringBatteryOpt = true,
            nowEpochMs = now
        )
    }

    @Test
    fun renderAllComposeScreensForUnslopAudit() {
        outDir.mkdirs()

        // 1. Discharging Dashboard (Solid Dark background)
        composeRule.setContent {
            VytteryTheme(darkTheme = true, useDynamicColor = false) {
                DashboardScreen(
                    state = sampleDashboardState(charging = false, selectedSlot = null),
                    onSelectSlot = {},
                    onSetPercentMode = {},
                    onToggleSystemApps = {},
                    onResetSession = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenPrecisionSetup = {},
                    onGrantUsageStats = {},
                    onGrantBatteryOpt = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage(File(outDir, "01_dashboard_discharging_dark.png"))
    }

    @Test
    fun renderChargingAndSlotSelectedLightScreen() {
        outDir.mkdirs()
        composeRule.setContent {
            VytteryTheme(darkTheme = false, useDynamicColor = false) {
                DashboardScreen(
                    state = sampleDashboardState(charging = true, selectedSlot = 2),
                    onSelectSlot = {},
                    onSetPercentMode = {},
                    onToggleSystemApps = {},
                    onResetSession = {},
                    onOpenHistory = {},
                    onOpenSettings = {},
                    onOpenPrecisionSetup = {},
                    onGrantUsageStats = {},
                    onGrantBatteryOpt = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage(File(outDir, "02_dashboard_charging_slot_light.png"))
    }

    @Test
    fun renderSystemBreakdownAndPrecisionSheetDark() {
        outDir.mkdirs()
        val state = sampleDashboardState()
        val precision = PrecisionAccessUiState(
            shizukuAlive = true,
            shizukuGranted = false,
            adbBatteryStatsGranted = false,
            activeSource = EnhancedStatsProvider.AccessSource.NONE,
            adbCommand = EnhancedStatsProvider.buildAdbGrantCommand("uwu.vyto4ka.vyttery")
        )
        composeRule.setContent {
            VytteryTheme(darkTheme = true, useDynamicColor = false) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(LocalVytteryColors.current.windowScrim)
                        .padding(20.dp)
                ) {
                    SystemDrainCardList(
                        items = state.systemItems,
                        accuracy = StatsAccuracy.ESTIMATED,
                        onOpenPrecisionSetup = {}
                    )
                    Box(
                        modifier = Modifier
                            .padding(top = 20.dp)
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainer,
                                androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
                            )
                            .padding(20.dp)
                    ) {
                        PrecisionAccessContent(
                            status = precision,
                            onConnectShizuku = {},
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
        composeRule.onRoot().captureRoboImage(File(outDir, "03_system_and_precision_dark.png"))
    }

    @Test
    fun renderHistoryAndSettingsScreens() {
        outDir.mkdirs()
        val t0 = 1_732_950_000_000L
        val history = HistoryUiState(
            avgSot7dMs = (6 * 60 + 24) * 60_000L,
            avgSot30dMs = (6 * 60 + 8) * 60_000L,
            cycles = listOf(
                CycleSummary(10, t0 - 28 * 3_600_000L, t0 - 4 * 3_600_000L, 100, 14, 14, false, false, (6 * 60 + 42) * 60_000L, 17 * 3_600_000L, 15 * 3_600_000L, 86, 0, 0, 4120f),
                CycleSummary(9, t0 - 56 * 3_600_000L, t0 - 30 * 3_600_000L, 100, 22, 22, false, false, (5 * 60 + 55) * 60_000L, 19 * 3_600_000L, 17 * 3_600_000L, 93, 15, 1, 4410f),
                CycleSummary(8, t0 - 82 * 3_600_000L, t0 - 58 * 3_600_000L, 80, 18, 18, false, false, (4 * 60 + 48) * 60_000L, 16 * 3_600_000L, 14 * 3_600_000L, 62, 0, 0, 2980f)
            )
        )
        composeRule.setContent {
            VytteryTheme(darkTheme = true, useDynamicColor = false) {
                HistoryScreen(
                    state = history,
                    onBack = {},
                    onOpenCycleDetail = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage(File(outDir, "04_history_dark.png"))
    }

    @Test
    fun renderSettingsScreenDark() {
        outDir.mkdirs()
        val precision = PrecisionAccessUiState(
            shizukuAlive = true,
            shizukuGranted = true,
            adbBatteryStatsGranted = false,
            activeSource = EnhancedStatsProvider.AccessSource.SHIZUKU,
            adbCommand = EnhancedStatsProvider.buildAdbGrantCommand("uwu.vyto4ka.vyttery")
        )
        composeRule.setContent {
            VytteryTheme(darkTheme = true, useDynamicColor = false) {
                SettingsScreen(
                    settings = UserSettings(resetThresholdPercent = 99),
                    precisionStatus = precision,
                    onBack = {},
                    onSetThreshold = {},
                    onSetTopUpBehavior = {},
                    onSetPercentMode = {},
                    onSetLanguage = {},
                    onOpenPrecisionSheet = {}
                )
            }
        }
        composeRule.onRoot().captureRoboImage(File(outDir, "05_settings_dark.png"))
    }

    @Test
    fun renderAdaptiveDuckBatteryLauncherIcon() {
        outDir.mkdirs()
        val context: Context = ApplicationProvider.getApplicationContext()
        val bg = context.getDrawable(uwu.vyto4ka.vyttery.R.drawable.ic_launcher_background)!!
        val fg = context.getDrawable(uwu.vyto4ka.vyttery.R.drawable.ic_launcher_foreground)!!

        // Adaptive icon: 108dp full layer, visible mask is middle 72dp (inset 18dp = 1/6 on each side)
        val maskPx = 512
        val fullLayerPx = (maskPx * 108f / 72f).toInt()
        val offsetPx = (fullLayerPx - maskPx) / 2

        val bmp = Bitmap.createBitmap(maskPx, maskPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val clipPath = android.graphics.Path().apply {
            addRoundRect(
                android.graphics.RectF(0f, 0f, maskPx.toFloat(), maskPx.toFloat()),
                maskPx * 0.28f,
                maskPx * 0.28f,
                android.graphics.Path.Direction.CW
            )
        }
        canvas.clipPath(clipPath)
        canvas.save()
        canvas.translate(-offsetPx.toFloat(), -offsetPx.toFloat())
        bg.setBounds(0, 0, fullLayerPx, fullLayerPx)
        bg.draw(canvas)
        fg.setBounds(0, 0, fullLayerPx, fullLayerPx)
        fg.draw(canvas)
        canvas.restore()

        val iconFile = File(outDir, "00_launcher_icon_duck_battery.png")
        FileOutputStream(iconFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        assertTrue(iconFile.exists())
    }

    @Test
    @Config(sdk = [34], qualifiers = "ru-rRU-night-xxhdpi")
    fun renderAllWidgetSizesShowcaseSheet() {
        outDir.mkdirs()
        val context: Context = ApplicationProvider.getApplicationContext()
        val dash = sampleDashboardState()
        val bundle = VytteryRepository.CycleBundle(
            cycle = dash.cycle!!,
            points = dash.points,
            chargeSegments = dash.chargeSegments,
            appSlices = listOf(
                RawAppUsageSlice(0, "org.telegram.messenger", "Telegram", false, false, 98 * 60_000L, 0L, 1120f),
                RawAppUsageSlice(0, "com.google.android.youtube", "YouTube", false, false, 74 * 60_000L, 0L, 940f),
                RawAppUsageSlice(0, "com.android.chrome", "Chrome", false, false, 52 * 60_000L, 0L, 620f)
            ),
            systemSlices = emptyList()
        )

        val density = context.resources.displayMetrics.density
        fun dp(v: Float): Int = (v * density).toInt()

        val specs = listOf(
            Triple("1x1", SizeF(82f, 82f), null),
            Triple("1x2", SizeF(86f, 180f), null),
            Triple("2x1_narrow", SizeF(146f, 76f), null),
            Triple("2x1", SizeF(186f, 88f), null),
            Triple("4x1", SizeF(360f, 88f), null),
            Triple("2x2", SizeF(186f, 186f), null),
            Triple("4x2", SizeF(360f, 186f), null),
            Triple("4x3", SizeF(360f, 286f), null),
            Triple(
                "charge",
                SizeF(260f, 132f),
                LiveChargingTelemetry(62, 3120, 13.4f, 4.29f, 33.4f, 21, dash.nowEpochMs - 600_000L)
            )
        )

        val sheetW = dp(400f)
        val sheetH = dp(1620f)
        val sheetBmp = Bitmap.createBitmap(sheetW, sheetH, Bitmap.Config.ARGB_8888)
        val sheetCanvas = Canvas(sheetBmp)
        sheetCanvas.drawColor(0xFF141D29.toInt())

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9AA8BC.toInt()
            textSize = dp(11f).toFloat()
        }

        var cursorY = dp(20f)
        for ((tag, sizeDp, chargingOverride) in specs) {
            val rv = VytteryAppWidgetProvider.buildSingleSizeRemoteViews(
                context = context,
                sizeDp = sizeDp,
                bundle = if (chargingOverride != null) bundle.copy(cycle = bundle.cycle.copy(isPausedOnCharger = true)) else bundle,
                settings = dash.settings,
                liveCharging = chargingOverride,
                topApps = dash.appItems.take(3),
                referenceNowEpochMs = dash.nowEpochMs
            )
            val host = FrameLayout(context)
            val view = rv.apply(context, host)
            val wPx = dp(sizeDp.width)
            val hPx = dp(sizeDp.height)
            view.measure(
                View.MeasureSpec.makeMeasureSpec(wPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(hPx, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, wPx, hPx)

            val topUpBadge = view.findViewById<android.widget.TextView>(uwu.vyto4ka.vyttery.R.id.widget_topup_badge)
            if (topUpBadge != null && topUpBadge.visibility == View.VISIBLE) {
                assertTrue(
                    "Top-up badge wrapped onto multiple lines on $tag (lineCount=${topUpBadge.lineCount})",
                    topUpBadge.lineCount <= 1
                )
            }

            sheetCanvas.drawText(tag, dp(20f).toFloat(), cursorY.toFloat(), labelPaint)
            cursorY += dp(6f)
            sheetCanvas.save()
            sheetCanvas.translate(dp(20f).toFloat(), cursorY.toFloat())
            view.draw(sheetCanvas)
            sheetCanvas.restore()
            cursorY += hPx + dp(20f)
        }

        FileOutputStream(File(outDir, "06_widgets_all_sizes.png")).use { out ->
            sheetBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        assertTrue(File(outDir, "06_widgets_all_sizes.png").exists())
    }
}
