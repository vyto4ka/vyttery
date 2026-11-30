package uwu.vyto4ka.vyttery.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import uwu.vyto4ka.vyttery.MainActivity
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.data.repository.VytteryRepository
import uwu.vyto4ka.vyttery.domain.engine.SlotAndDrainCalculator
import uwu.vyto4ka.vyttery.domain.model.AppDrainItem
import uwu.vyto4ka.vyttery.domain.model.LiveChargingTelemetry
import uwu.vyto4ka.vyttery.domain.model.UserSettings
import uwu.vyto4ka.vyttery.ui.util.DurationFormatters
import kotlin.math.roundToInt

class VytteryAppWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pendingResult = goAsync()
        VytteryRepository.appScope.launch {
            try {
                renderWidgetsInternal(context.applicationContext, appWidgetManager, appWidgetIds)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        val pendingResult = goAsync()
        VytteryRepository.appScope.launch {
            try {
                renderWidgetsInternal(
                    context.applicationContext,
                    appWidgetManager,
                    intArrayOf(appWidgetId)
                )
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {

        fun updateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext)
            val ids = manager.getAppWidgetIds(ComponentName(appContext, VytteryAppWidgetProvider::class.java))
            if (ids.isEmpty()) return
            VytteryRepository.appScope.launch {
                renderWidgetsInternal(appContext, manager, ids)
            }
        }

        suspend fun renderWidgetsInternal(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
        ) {
            if (appWidgetIds.isEmpty()) return
            val repo = VytteryRepository.getInstance(context)
            var bundle = repo.activeCycleBundleFlow.first()
            if (bundle == null) {
                repo.recordTelemetryTick(forceAppSliceRefresh = true)
                bundle = repo.activeCycleBundleFlow.first() ?: return
            }
            val settings = repo.settingsRepository.getSettingsSnapshot()
            val liveCharging = repo.liveChargingFlow.value ?: run {
                val hw = repo.telemetryCollector.readHardwareSnapshot()
                if (hw.isCharging) {
                    val activeSeg = bundle.chargeSegments.lastOrNull { it.endEpochMs == null }
                    LiveChargingTelemetry(
                        level = hw.level,
                        currentMa = kotlin.math.abs(hw.signedCurrentMa),
                        powerWatts = hw.powerWatts,
                        voltageVolts = hw.voltageVolts,
                        temperatureCelsius = hw.temperatureCelsius,
                        gainedPercent = ((hw.level - (activeSeg?.startLevel ?: hw.level))).coerceAtLeast(0),
                        connectedSinceEpochMs = activeSeg?.startEpochMs ?: hw.epochMs
                    )
                } else {
                    null
                }
            }

            val topApps = SlotAndDrainCalculator.calculateAppDrain(
                slices = bundle.appSlices,
                selectedSlotIndex = null,
                targetDischargedPercent = bundle.cycle.totalDischargedPercent,
                percentMode = settings.percentMode,
                showSystemApps = settings.showSystemApps
            ).take(3)

            for (widgetId in appWidgetIds) {
                val options = appWidgetManager.getAppWidgetOptions(widgetId)
                val remoteViews = buildResponsiveRemoteViews(
                    context = context,
                    options = options,
                    bundle = bundle,
                    settings = settings,
                    liveCharging = liveCharging,
                    topApps = topApps
                )
                appWidgetManager.updateAppWidget(widgetId, remoteViews)
            }
        }

        @Suppress("DEPRECATION")
        fun buildResponsiveRemoteViews(
            context: Context,
            options: Bundle?,
            bundle: VytteryRepository.CycleBundle,
            settings: UserSettings,
            liveCharging: LiveChargingTelemetry?,
            topApps: List<AppDrainItem>
        ): RemoteViews {
            val reportedSizes: List<SizeF> = options
                ?.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                ?.filter { it.width > 0f && it.height > 0f }
                .orEmpty()

            if (reportedSizes.isNotEmpty()) {
                // Cap to 4 distinct sizes to keep Binder parcel light on foldables
                val distinctSizes = reportedSizes.distinctBy {
                    (it.width.roundToInt() / 8) to (it.height.roundToInt() / 8)
                }.take(4)

                val viewMap = LinkedHashMap<SizeF, RemoteViews>(distinctSizes.size)
                for (size in distinctSizes) {
                    viewMap[size] = buildSingleSizeRemoteViews(
                        context = context,
                        sizeDp = size,
                        bundle = bundle,
                        settings = settings,
                        liveCharging = liveCharging,
                        topApps = topApps
                    )
                }
                return RemoteViews(viewMap)
            }

            val minW = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 160)?.toFloat() ?: 160f
            val minH = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 84)?.toFloat() ?: 84f
            return buildSingleSizeRemoteViews(
                context = context,
                sizeDp = SizeF(minW, minH),
                bundle = bundle,
                settings = settings,
                liveCharging = liveCharging,
                topApps = topApps
            )
        }

        fun buildSingleSizeRemoteViews(
            context: Context,
            sizeDp: SizeF,
            bundle: VytteryRepository.CycleBundle,
            @Suppress("UNUSED_PARAMETER") settings: UserSettings,
            liveCharging: LiveChargingTelemetry?,
            topApps: List<AppDrainItem>,
            referenceNowEpochMs: Long = System.currentTimeMillis()
        ): RemoteViews {
            val tier = WidgetSizeClassifier.classify(sizeDp)
            val isNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES

            val accentColor = context.getColor(
                if (isNight) android.R.color.system_accent1_200 else android.R.color.system_accent1_600
            )
            val neutralTrack = ColorUtils.setAlphaComponent(
                context.getColor(
                    if (isNight) android.R.color.system_neutral1_200 else android.R.color.system_neutral1_500
                ),
                if (isNight) 46 else 52
            )
            val topUpColor = if (isNight) 0xFF7CE3BC.toInt() else 0xFF146C4E.toInt()

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Charging mode override on widget
            if (liveCharging != null || bundle.cycle.isPausedOnCharger) {
                val level = liveCharging?.level ?: bundle.cycle.currentLevel
                val currentMa = liveCharging?.currentMa ?: 0
                val watts = liveCharging?.powerWatts ?: 0f
                val tempC = liveCharging?.temperatureCelsius ?: 28f
                val gained = liveCharging?.gainedPercent ?: 0

                val rv = when (tier) {
                    WidgetLayoutTier.TILE_1X1 -> {
                        RemoteViews(context.packageName, R.layout.widget_charging_1x1).apply {
                            setTextViewText(R.id.widget_level_value, "$level%")
                            setTextViewText(R.id.widget_current_ma, "${currentMa}mA")
                            val ring = WidgetChartRenderer.renderRingGauge(
                                sizePx = 144,
                                levelPercent = level,
                                accentColor = topUpColor,
                                trackColor = neutralTrack
                            )
                            setImageViewBitmap(R.id.widget_ring_image, ring)
                        }
                    }

                    WidgetLayoutTier.NARROW_1X2,
                    WidgetLayoutTier.COMPACT_2X1 -> {
                        RemoteViews(context.packageName, R.layout.widget_charging_compact).apply {
                            setTextViewText(R.id.widget_level_value, "$level%")
                            val meta = if (watts >= 0.5f) {
                                context.getString(R.string.charging_current_ma, currentMa) +
                                    " · " + context.getString(R.string.charging_power_w, watts)
                            } else {
                                context.getString(R.string.charging_current_ma, currentMa)
                            }
                            setTextViewText(R.id.widget_charging_meta, meta)
                        }
                    }

                    else -> {
                        RemoteViews(context.packageName, R.layout.widget_charging_expanded).apply {
                            setTextViewText(R.id.widget_level_value, "$level%")
                            setTextViewText(
                                R.id.widget_current_ma,
                                context.getString(R.string.charging_current_ma, currentMa)
                            )
                            val sotPaused = DurationFormatters.formatHoursMinutes(bundle.cycle.screenOnTimeMs, context)
                            val meta = buildString {
                                if (watts >= 0.5f) {
                                    append(context.getString(R.string.charging_power_w, watts))
                                    append(" · ")
                                }
                                append(context.getString(R.string.charging_temp_c, tempC))
                                append(" · ")
                                append(context.getString(R.string.widget_label_sot))
                                append(' ')
                                append(sotPaused)
                            }
                            setTextViewText(R.id.widget_charging_meta, meta)
                            if (gained > 0) {
                                setViewVisibility(R.id.widget_gained_badge, View.VISIBLE)
                                setTextViewText(
                                    R.id.widget_gained_badge,
                                    context.getString(R.string.badge_top_up_short, gained)
                                )
                            } else {
                                setViewVisibility(R.id.widget_gained_badge, View.GONE)
                            }
                        }
                    }
                }
                rv.setOnClickPendingIntent(android.R.id.background, pendingIntent)
                return rv
            }

            // Discharging mode layouts across 1x1..4x3
            val cycle = bundle.cycle
            val sotText = DurationFormatters.formatHoursMinutes(cycle.screenOnTimeMs, context)
            val totalText = DurationFormatters.formatCompactDuration(cycle.totalActiveSessionDurationMs, context)
            val rateText = DurationFormatters.formatRatePerHour(cycle.activeDrainRatePerHour, context)
            val levelText = "${cycle.currentLevel}%"
            val chartEndMs = cycle.endEpochMs
                ?: maxOf(
                    bundle.points.maxOfOrNull { it.epochMs } ?: cycle.startEpochMs,
                    referenceNowEpochMs,
                    cycle.startEpochMs + 60_000L
                )

            fun bindTopUpBadge(rv: RemoteViews) {
                if (cycle.totalTopUpPercent > 0) {
                    rv.setViewVisibility(R.id.widget_topup_badge, View.VISIBLE)
                    rv.setTextViewText(
                        R.id.widget_topup_badge,
                        context.getString(R.string.badge_top_up_short, cycle.totalTopUpPercent)
                    )
                } else {
                    rv.setViewVisibility(R.id.widget_topup_badge, View.GONE)
                }
            }

            val rv = when (tier) {
                WidgetLayoutTier.TILE_1X1 -> {
                    RemoteViews(context.packageName, R.layout.widget_1x1).apply {
                        setTextViewText(R.id.widget_level_value, levelText)
                        val ring = WidgetChartRenderer.renderRingGauge(
                            sizePx = 144,
                            levelPercent = cycle.currentLevel,
                            accentColor = accentColor,
                            trackColor = neutralTrack
                        )
                        setImageViewBitmap(R.id.widget_ring_image, ring)
                    }
                }

                WidgetLayoutTier.NARROW_1X2 -> {
                    RemoteViews(context.packageName, R.layout.widget_1x2).apply {
                        setTextViewText(R.id.widget_level_value, levelText)
                        setTextViewText(R.id.widget_sot_value, sotText)
                        setTextViewText(R.id.widget_total_value, totalText)
                    }
                }

                WidgetLayoutTier.COMPACT_2X1 -> {
                    RemoteViews(context.packageName, R.layout.widget_2x1).apply {
                        setTextViewText(R.id.widget_sot_value, sotText)
                        setTextViewText(R.id.widget_level_value, levelText)
                        setTextViewText(
                            R.id.widget_total_value,
                            "${context.getString(R.string.widget_label_total)} $totalText"
                        )
                        bindTopUpBadge(this)
                    }
                }

                WidgetLayoutTier.WIDE_BAR_4X1 -> {
                    RemoteViews(context.packageName, R.layout.widget_4x1).apply {
                        setTextViewText(R.id.widget_sot_value, sotText)
                        setTextViewText(R.id.widget_total_value, totalText)
                        setTextViewText(R.id.widget_level_value, levelText)
                        setTextViewText(R.id.widget_rate_value, rateText)
                        bindTopUpBadge(this)
                    }
                }

                WidgetLayoutTier.SQUARE_2X2 -> {
                    RemoteViews(context.packageName, R.layout.widget_2x2).apply {
                        setTextViewText(R.id.widget_sot_value, sotText)
                        setTextViewText(R.id.widget_level_value, levelText)
                        setTextViewText(
                            R.id.widget_total_value,
                            "${context.getString(R.string.widget_label_total)} $totalText"
                        )
                        bindTopUpBadge(this)
                        val chartBmp = WidgetChartRenderer.renderDischargeCurve(
                            widthPx = 240,
                            heightPx = 104,
                            startEpochMs = cycle.startEpochMs,
                            endEpochMs = chartEndMs,
                            startLevel = cycle.startLevel,
                            currentLevel = cycle.currentLevel,
                            points = bundle.points,
                            chargeSegments = bundle.chargeSegments,
                            accentColor = accentColor,
                            topUpColor = topUpColor,
                            gridColor = neutralTrack,
                            showGridLines = false
                        )
                        setImageViewBitmap(R.id.widget_chart_image, chartBmp)
                    }
                }

                WidgetLayoutTier.MEDIUM_4X2 -> {
                    RemoteViews(context.packageName, R.layout.widget_4x2).apply {
                        setTextViewText(R.id.widget_sot_value, sotText)
                        setTextViewText(R.id.widget_level_value, levelText)
                        setTextViewText(R.id.widget_meta_line, "$totalText · $rateText")
                        bindTopUpBadge(this)
                        val chartBmp = WidgetChartRenderer.renderDischargeCurve(
                            widthPx = 360,
                            heightPx = 128,
                            startEpochMs = cycle.startEpochMs,
                            endEpochMs = chartEndMs,
                            startLevel = cycle.startLevel,
                            currentLevel = cycle.currentLevel,
                            points = bundle.points,
                            chargeSegments = bundle.chargeSegments,
                            accentColor = accentColor,
                            topUpColor = topUpColor,
                            gridColor = neutralTrack,
                            showGridLines = true
                        )
                        setImageViewBitmap(R.id.widget_chart_image, chartBmp)
                    }
                }

                WidgetLayoutTier.LARGE_4X3 -> {
                    RemoteViews(context.packageName, R.layout.widget_4x3).apply {
                        setTextViewText(R.id.widget_sot_value, sotText)
                        setTextViewText(R.id.widget_level_value, levelText)
                        setTextViewText(R.id.widget_meta_line, "$totalText · $rateText")
                        bindTopUpBadge(this)
                        val chartBmp = WidgetChartRenderer.renderDischargeCurve(
                            widthPx = 360,
                            heightPx = 136,
                            startEpochMs = cycle.startEpochMs,
                            endEpochMs = chartEndMs,
                            startLevel = cycle.startLevel,
                            currentLevel = cycle.currentLevel,
                            points = bundle.points,
                            chargeSegments = bundle.chargeSegments,
                            accentColor = accentColor,
                            topUpColor = topUpColor,
                            gridColor = neutralTrack,
                            showGridLines = true
                        )
                        setImageViewBitmap(R.id.widget_chart_image, chartBmp)
                        bindTopAppsRows(context, this, topApps)
                    }
                }
            }

            rv.setOnClickPendingIntent(android.R.id.background, pendingIntent)
            return rv
        }

        private fun bindTopAppsRows(
            context: Context,
            rv: RemoteViews,
            topApps: List<AppDrainItem>
        ) {
            val rowIds = intArrayOf(R.id.widget_app_row_1, R.id.widget_app_row_2, R.id.widget_app_row_3)
            val iconIds = intArrayOf(R.id.widget_app_icon_1, R.id.widget_app_icon_2, R.id.widget_app_icon_3)
            val nameIds = intArrayOf(R.id.widget_app_name_1, R.id.widget_app_name_2, R.id.widget_app_name_3)
            val sotIds = intArrayOf(R.id.widget_app_sot_1, R.id.widget_app_sot_2, R.id.widget_app_sot_3)
            val pctIds = intArrayOf(R.id.widget_app_pct_1, R.id.widget_app_pct_2, R.id.widget_app_pct_3)

            if (topApps.isEmpty()) {
                rv.setViewVisibility(R.id.widget_top_apps_container, View.GONE)
                return
            }
            rv.setViewVisibility(R.id.widget_top_apps_container, View.VISIBLE)

            for (i in 0 until 3) {
                val item = topApps.getOrNull(i)
                if (item == null) {
                    rv.setViewVisibility(rowIds[i], View.GONE)
                } else {
                    rv.setViewVisibility(rowIds[i], View.VISIBLE)
                    rv.setTextViewText(nameIds[i], item.label)
                    val activeMs = if (item.screenTimeMs > 0L) item.screenTimeMs else item.backgroundTimeMs
                    rv.setTextViewText(sotIds[i], DurationFormatters.formatCompactDuration(activeMs, context))
                    rv.setTextViewText(pctIds[i], DurationFormatters.formatPercentValue(item.displayPercent))

                    val iconBmp = loadTinyAppIconBitmap(context, item.packageName)
                    if (iconBmp != null) {
                        rv.setImageViewBitmap(iconIds[i], iconBmp)
                    } else {
                        rv.setImageViewResource(iconIds[i], R.drawable.ic_widget_app_placeholder)
                    }
                }
            }
        }

        private fun loadTinyAppIconBitmap(context: Context, packageName: String): Bitmap? {
            return runCatching {
                val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
                if (drawable is BitmapDrawable && drawable.bitmap != null &&
                    drawable.bitmap.width <= 64 && drawable.bitmap.height <= 64
                ) {
                    return@runCatching drawable.bitmap
                }
                val px = 40
                val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                drawable.setBounds(0, 0, px, px)
                drawable.draw(canvas)
                bmp
            }.getOrNull()
        }
    }
}
