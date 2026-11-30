package uwu.vyto4ka.vyttery.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.domain.model.CycleSummary
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.ui.components.AppDrainCardList
import uwu.vyto4ka.vyttery.ui.components.CalmSegmentedTabs
import uwu.vyto4ka.vyttery.ui.components.GlassCard
import uwu.vyto4ka.vyttery.ui.components.InteractiveDischargeChartCard
import uwu.vyto4ka.vyttery.ui.components.SystemDrainCardList
import uwu.vyto4ka.vyttery.ui.icons.VytteryIcons
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors
import uwu.vyto4ka.vyttery.ui.util.DurationFormatters
import uwu.vyto4ka.vyttery.ui.viewmodel.DashboardUiState
import uwu.vyto4ka.vyttery.ui.viewmodel.HistoryUiState

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onBack: () -> Unit,
    onOpenCycleDetail: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current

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
            item(key = "header") {
                ScreenTopBar(
                    title = stringResource(R.string.nav_history),
                    onBack = onBack
                )
            }

            // 7-day & 30-day average SoT summary row
            item(key = "averages") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    GlassCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.history_avg_7d),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = DurationFormatters.formatHoursMinutes(state.avgSot7dMs, context),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    GlassCard(
                        modifier = Modifier.weight(1f),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(16.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.history_avg_30d),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = DurationFormatters.formatHoursMinutes(state.avgSot30dMs, context),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (state.cycles.isEmpty()) {
                item(key = "empty") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.history_empty_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.history_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(items = state.cycles, key = { it.id }) { cycle ->
                    ArchivedCycleCard(
                        cycle = cycle,
                        onClick = { onOpenCycleDetail(cycle.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ArchivedCycleCard(
    cycle: CycleSummary,
    onClick: () -> Unit
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = DurationFormatters.formatCycleDateRange(cycle.startEpochMs, cycle.endEpochMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (cycle.totalTopUpPercent > 0) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(ext.chargingContainer)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.badge_top_up_short, cycle.totalTopUpPercent),
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.chargingAccent
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = DurationFormatters.formatHoursMinutes(cycle.screenOnTimeMs, context),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(
                            R.string.history_cycle_levels,
                            cycle.startLevel,
                            cycle.currentLevel,
                            cycle.totalDischargedPercent
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                val totalDur = DurationFormatters.formatHoursMinutes(cycle.totalActiveSessionDurationMs, context)
                Text(
                    text = "${stringResource(R.string.widget_label_total)} $totalDur · " +
                        stringResource(R.string.hero_deep_sleep, cycle.deepSleepSharePercent),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = VytteryIcons.ChevronRight,
                contentDescription = null,
                tint = ext.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun CycleDetailScreen(
    state: DashboardUiState?,
    onBack: () -> Unit,
    onSelectSlot: (Int?) -> Unit,
    onSetPercentMode: (PercentMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current
    var activeTabIndex by rememberSaveable { mutableIntStateOf(0) }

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
            item(key = "header") {
                ScreenTopBar(
                    title = stringResource(R.string.history_detail_title),
                    onBack = onBack
                )
            }

            val cycle = state?.cycle
            if (cycle != null) {
                item(key = "summary") {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 24.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Text(
                            text = DurationFormatters.formatCycleDateRange(cycle.startEpochMs, cycle.endEpochMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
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
                            Text(
                                text = "${cycle.startLevel}% → ${cycle.currentLevel}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                item(key = "chart") {
                    InteractiveDischargeChartCard(
                        cycleStartEpochMs = cycle.startEpochMs,
                        cycleEndOrNowEpochMs = cycle.endEpochMs ?: state.nowEpochMs,
                        startLevel = cycle.startLevel,
                        currentLevel = cycle.currentLevel,
                        points = state.points,
                        chargeSegments = state.chargeSegments,
                        slots = state.slots,
                        selectedSlotIndex = state.selectedSlotIndex,
                        onSelectSlot = onSelectSlot
                    )
                }

                item(key = "tabs") {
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
                    }
                }

                item(key = "list") {
                    if (activeTabIndex == 0) {
                        AppDrainCardList(items = state.appItems)
                    } else {
                        SystemDrainCardList(
                            items = state.systemItems,
                            accuracy = state.statsAccuracy,
                            onOpenPrecisionSetup = {}
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ScreenTopBar(
    title: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = VytteryIcons.ArrowBack,
                contentDescription = stringResource(R.string.nav_back),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
