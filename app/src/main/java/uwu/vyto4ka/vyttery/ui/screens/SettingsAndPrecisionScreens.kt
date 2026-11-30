package uwu.vyto4ka.vyttery.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.data.collector.EnhancedStatsProvider
import uwu.vyto4ka.vyttery.domain.model.AppLanguage
import uwu.vyto4ka.vyttery.domain.model.PercentMode
import uwu.vyto4ka.vyttery.domain.model.TopUpBehavior
import uwu.vyto4ka.vyttery.domain.model.UserSettings
import uwu.vyto4ka.vyttery.ui.components.CalmSegmentedTabs
import uwu.vyto4ka.vyttery.ui.components.GlassCard
import uwu.vyto4ka.vyttery.ui.icons.VytteryIcons
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors
import uwu.vyto4ka.vyttery.ui.viewmodel.PrecisionAccessUiState
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: UserSettings,
    precisionStatus: PrecisionAccessUiState,
    onBack: () -> Unit,
    onSetThreshold: (Int) -> Unit,
    onSetTopUpBehavior: (TopUpBehavior) -> Unit,
    onSetPercentMode: (PercentMode) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onOpenPrecisionSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current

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
                    title = stringResource(R.string.nav_settings),
                    onBack = onBack
                )
            }

            // Section 1: Cycle & Charging
            item(key = "cycle_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_section_session),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.settings_reset_threshold),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${settings.resetThresholdPercent}%",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = stringResource(
                                R.string.settings_reset_threshold_desc,
                                settings.resetThresholdPercent
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        Slider(
                            value = settings.resetThresholdPercent.toFloat(),
                            onValueChange = { onSetThreshold(it.roundToInt()) },
                            valueRange = 80f..100f
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 12.dp),
                            thickness = 1.dp,
                            color = ext.hairlineBorder
                        )

                        Text(
                            text = stringResource(R.string.settings_top_up_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        RadioOptionRow(
                            label = stringResource(R.string.settings_top_up_pause),
                            selected = settings.topUpBehavior == TopUpBehavior.PAUSE_AND_CONTINUE,
                            onClick = { onSetTopUpBehavior(TopUpBehavior.PAUSE_AND_CONTINUE) }
                        )
                        RadioOptionRow(
                            label = stringResource(R.string.settings_top_up_reset),
                            selected = settings.topUpBehavior == TopUpBehavior.RESET_ON_ANY_CHARGE,
                            onClick = { onSetTopUpBehavior(TopUpBehavior.RESET_ON_ANY_CHARGE) }
                        )
                    }
                }
            }

            // Section 2: Display & Language
            item(key = "display_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_section_display),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_default_percent),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        CalmSegmentedTabs(
                            options = listOf(
                                stringResource(R.string.mode_real_percent),
                                stringResource(R.string.mode_share_100)
                            ),
                            selectedIndex = if (settings.percentMode == PercentMode.REAL_BATTERY) 0 else 1,
                            onSelect = { idx ->
                                onSetPercentMode(
                                    if (idx == 0) PercentMode.REAL_BATTERY else PercentMode.SHARE_100
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 16.dp),
                            thickness = 1.dp,
                            color = ext.hairlineBorder
                        )

                        Text(
                            text = stringResource(R.string.settings_language),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        val langs = listOf(AppLanguage.SYSTEM, AppLanguage.RU, AppLanguage.EN)
                        CalmSegmentedTabs(
                            options = listOf(
                                stringResource(R.string.lang_system),
                                stringResource(R.string.lang_ru),
                                stringResource(R.string.lang_en)
                            ),
                            selectedIndex = langs.indexOf(settings.language).coerceAtLeast(0),
                            onSelect = { onSetLanguage(langs[it]) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Section 3: Extended BATTERY_STATS Precision
            item(key = "precision_section") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_section_precision),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    GlassCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onOpenPrecisionSheet),
                        cornerRadius = 20.dp,
                        contentPadding = PaddingValues(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.precision_sheet_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                val sub = when (precisionStatus.activeSource) {
                                    EnhancedStatsProvider.AccessSource.SHIZUKU ->
                                        stringResource(R.string.precision_shizuku_connected)
                                    EnhancedStatsProvider.AccessSource.ADB_PERMISSION,
                                    EnhancedStatsProvider.AccessSource.ROOT ->
                                        stringResource(R.string.accuracy_precise_badge)
                                    EnhancedStatsProvider.AccessSource.NONE ->
                                        stringResource(R.string.accuracy_estimated_banner)
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (precisionStatus.activeSource != EnhancedStatsProvider.AccessSource.NONE) {
                                        ext.chargingAccent
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Icon(
                                imageVector = VytteryIcons.ChevronRight,
                                contentDescription = null,
                                tint = ext.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrecisionAccessBottomSheet(
    status: PrecisionAccessUiState,
    onDismiss: () -> Unit,
    onConnectShizuku: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        PrecisionAccessContent(
            status = status,
            onConnectShizuku = onConnectShizuku,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp)
        )
    }
}

@Composable
fun PrecisionAccessContent(
    status: PrecisionAccessUiState,
    onConnectShizuku: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.precision_sheet_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )

        Text(
            text = stringResource(R.string.precision_sheet_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // 1-Tap Shizuku Button
        val shizukuLabel = when {
            status.shizukuGranted -> stringResource(R.string.precision_shizuku_connected)
            status.shizukuAlive -> stringResource(R.string.precision_shizuku_connect)
            else -> stringResource(R.string.precision_shizuku_not_running)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (status.shizukuAlive && !status.shizukuGranted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                )
                .clickable(enabled = status.shizukuAlive && !status.shizukuGranted) {
                    onConnectShizuku()
                }
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (status.shizukuGranted) {
                Icon(
                    imageVector = VytteryIcons.Check,
                    contentDescription = null,
                    tint = ext.chargingAccent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = shizukuLabel,
                style = MaterialTheme.typography.labelLarge,
                color = if (status.shizukuAlive && !status.shizukuGranted) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }

        // One-time ADB Command Box
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.precision_adb_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (status.adbBatteryStatsGranted) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = VytteryIcons.Check,
                            contentDescription = null,
                            tint = ext.chargingAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.precision_adb_connected),
                            style = MaterialTheme.typography.labelMedium,
                            color = ext.chargingAccent
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                    .border(1.dp, ext.hairlineBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    text = status.adbCommand,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("ADB", status.adbCommand))
                        Toast.makeText(context, R.string.copied_toast, Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = VytteryIcons.Copy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_copy_command),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
        }
    }
}
