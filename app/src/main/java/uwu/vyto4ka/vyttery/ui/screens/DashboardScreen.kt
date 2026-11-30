package uwu.vyto4ka.vyttery.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.domain.model.LiveChargingTelemetry
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.ui.components.AppDrainCardList
import uwu.vyto4ka.vyttery.ui.components.CalmSegmentedTabs
import uwu.vyto4ka.vyttery.ui.components.GlassCard
import uwu.vyto4ka.vyttery.ui.components.InteractiveDischargeChartCard
import uwu.vyto4ka.vyttery.ui.components.PermissionSetupCard
import uwu.vyto4ka.vyttery.ui.components.StatusSignatureRow
import uwu.vyto4ka.vyttery.ui.components.SystemDrainCardList
import uwu.vyto4ka.vyttery.ui.icons.VytteryIcons
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors
import uwu.vyto4ka.vyttery.ui.util.DurationFormatters
import uwu.vyto4ka.vyttery.ui.viewmodel.DashboardUiState

@Composable
fun DashboardScreen(
    state: DashboardUiState,
    onSelectSlot: (Int?) -> Unit,
    onSetPercentMode: (PercentMode) -> Unit,
    onToggleSystemApps: (Boolean) -> Unit,
    onResetSession: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrecisionSetup: () -> Unit,
    onGrantUsageStats: () -> Unit,
    onGrantBatteryOpt: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current
    var activeTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showResetConfirm by rememberSaveable { mutableStateOf(false) }

    val cycle = state.cycle

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ext.windowScrim)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Calm Top Bar
            item(key = "top_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onOpenHistory) {
                        Icon(
                            imageVector = VytteryIcons.History,
                            contentDescription = stringResource(R.string.nav_history),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = VytteryIcons.Settings,
                            contentDescription = stringResource(R.string.nav_settings),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // 2. Permission Onboarding Card (hidden once granted)
            if (!state.hasUsageStatsAccess || !state.isIgnoringBatteryOpt) {
                item(key = "permissions") {
                    PermissionSetupCard(
                        hasUsageStats = state.hasUsageStatsAccess,
                        isIgnoringBatteryOpt = state.isIgnoringBatteryOpt,
                        onGrantUsageStats = onGrantUsageStats,
                        onGrantBatteryOpt = onGrantBatteryOpt
                    )
                }
            }

            // 3. Live Charging Hero Card (when cable is connected)
            if (state.liveCharging != null) {
                item(key = "charging_hero") {
                    ChargingHeroCard(telemetry = state.liveCharging)
                }
            }

            // 4. Autonomy Hero Card (clean SoT + Signature status pill + Manual Reset)
            if (cycle != null) {
                item(key = "sot_hero") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.liveCharging != null) {
                            Text(
                                text = stringResource(R.string.charging_paused_section_hint),
                                style = MaterialTheme.typography.labelMedium,
                                color = ext.textMuted,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }

                        GlassCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 24.dp,
                            contentPadding = PaddingValues(20.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                StatusSignatureRow(
                                    isChargingPaused = cycle.isPausedOnCharger || state.liveCharging != null,
                                    isPartialStart = cycle.isPartialStart,
                                    topUpPercent = cycle.totalTopUpPercent,
                                    modifier = Modifier.weight(1f)
                                )

                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f))
                                        .clickable { showResetConfirm = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = VytteryIcons.Reset,
                                        contentDescription = stringResource(R.string.action_reset_session),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = stringResource(R.string.hero_screen_time_label),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Spacer(modifier = Modifier.height(4.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = DurationFormatters.formatHoursMinutes(cycle.screenOnTimeMs, context),
                                    style = MaterialTheme.typography.displayMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (state.liveCharging != null) {
                                    Text(
                                        text = "−${cycle.totalDischargedPercent}%",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    Text(
                                        text = "${cycle.currentLevel}%",
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            // Secondary telemetry row on 4dp grid
                            val totalStr = DurationFormatters.formatHoursMinutes(
                                cycle.totalActiveSessionDurationMs,
                                context
                            )
                            val rateStr = DurationFormatters.formatRatePerHour(
                                cycle.activeDrainRatePerHour,
                                context
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.hero_since_charge, totalStr, cycle.startLevel),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = ext.textMuted
                                )
                                Text(
                                    text = stringResource(R.string.hero_active_rate, rateStr),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // 5. Interactive 2-hour Slot Discharge Chart
                item(key = "discharge_chart") {
                    InteractiveDischargeChartCard(
                        cycleStartEpochMs = cycle.startEpochMs,
                        cycleEndOrNowEpochMs = state.nowEpochMs,
                        startLevel = cycle.startLevel,
                        currentLevel = cycle.currentLevel,
                        points = state.points,
                        chargeSegments = state.chargeSegments,
                        slots = state.slots,
                        selectedSlotIndex = state.selectedSlotIndex,
                        onSelectSlot = onSelectSlot
                    )
                }

                // 6. Tabs ("Apps / System") + Percentage Mode & System Filter Controls
                item(key = "tabs_and_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CalmSegmentedTabs(
                            options = listOf(
                                stringResource(R.string.tab_apps),
                                stringResource(R.string.tab_system)
                            ),
                            selectedIndex = activeTabIndex,
                            onSelect = { activeTabIndex = it },
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            CalmSegmentedTabs(
                                options = listOf(
                                    stringResource(R.string.mode_real_percent),
                                    stringResource(R.string.mode_share_100)
                                ),
                                selectedIndex = if (state.settings.percentMode == PercentMode.REAL_BATTERY) 0 else 1,
                                onSelect = { idx ->
                                    onSetPercentMode(
                                        if (idx == 0) PercentMode.REAL_BATTERY else PercentMode.SHARE_100
                                    )
                                },
                                compact = true
                            )

                            if (activeTabIndex == 0) {
                                val sysSelected = state.settings.showSystemApps
                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (sysSelected) {
                                                MaterialTheme.colorScheme.secondaryContainer
                                            } else {
                                                ext.cardSurface
                                            }
                                        )
                                        .border(1.dp, ext.hairlineBorder, RoundedCornerShape(10.dp))
                                        .clickable { onToggleSystemApps(!sysSelected) }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = stringResource(R.string.filter_system_apps),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (sysSelected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 7. Breakdown List
                item(key = "breakdown_list") {
                    if (activeTabIndex == 0) {
                        AppDrainCardList(items = state.appItems)
                    } else {
                        SystemDrainCardList(
                            items = state.systemItems,
                            accuracy = state.statsAccuracy,
                            onOpenPrecisionSetup = onOpenPrecisionSetup
                        )
                    }
                }
            }
        }
    }

    if (showResetConfirm && cycle != null) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = {
                Text(
                    text = stringResource(R.string.dialog_reset_title),
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.dialog_reset_body, cycle.currentLevel),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onResetSession()
                    }
                ) {
                    Text(text = stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun ChargingHeroCard(telemetry: LiveChargingTelemetry) {
    val ext = LocalVytteryColors.current

    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        elevated = true,
        borderColor = ext.chargingAccent.copy(alpha = 0.35f),
        contentPadding = PaddingValues(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = VytteryIcons.Bolt,
                    contentDescription = null,
                    tint = ext.chargingAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.charging_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = ext.chargingAccent
                )
            }

            if (telemetry.gainedPercent > 0) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(ext.chargingContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.charging_gained, telemetry.gainedPercent),
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.chargingAccent
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${telemetry.level}%",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = stringResource(R.string.charging_current_ma, telemetry.currentMa),
                style = MaterialTheme.typography.headlineMedium,
                color = ext.chargingAccent
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.charging_power_w, telemetry.powerWatts),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.bodyMedium,
                color = ext.textMuted
            )
            Text(
                text = stringResource(R.string.charging_temp_c, telemetry.temperatureCelsius),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
