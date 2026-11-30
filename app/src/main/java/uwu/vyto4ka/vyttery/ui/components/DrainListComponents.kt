package uwu.vyto4ka.vyttery.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.domain.model.AppDrainItem
import uwu.vyto4ka.vyttery.domain.model.StatsAccuracy
import uwu.vyto4ka.vyttery.domain.model.SystemCategoryType
import uwu.vyto4ka.vyttery.domain.model.SystemDrainItem
import uwu.vyto4ka.vyttery.ui.icons.VytteryIcons
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors
import uwu.vyto4ka.vyttery.ui.util.DurationFormatters
import kotlin.math.roundToInt

@Composable
fun AppDrainCardList(
    items: List<AppDrainItem>,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(0.dp)
    ) {
        if (items.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(
                    text = stringResource(R.string.apps_empty_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.apps_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@GlassCard
        }

        val maxPct = (items.maxOfOrNull { it.displayPercent } ?: 1f).coerceAtLeast(1f)

        items.forEachIndexed { index, item ->
            val subtitle = when {
                item.screenTimeMs >= 15_000L && item.backgroundTimeMs >= 60_000L ->
                    stringResource(
                        R.string.app_row_screen_and_bg,
                        DurationFormatters.formatCompactDuration(item.screenTimeMs, context),
                        DurationFormatters.formatCompactDuration(item.backgroundTimeMs, context)
                    )
                item.screenTimeMs >= 15_000L ->
                    stringResource(
                        R.string.app_row_screen_only,
                        DurationFormatters.formatCompactDuration(item.screenTimeMs, context)
                    )
                else ->
                    stringResource(
                        R.string.app_row_bg_only,
                        DurationFormatters.formatCompactDuration(item.backgroundTimeMs, context)
                    )
            }

            val iconBitmap = remember(item.packageName) {
                loadAppIconImageBitmap(context, item.packageName)
            }

            DrainMetricRow(
                leading = {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (iconBitmap != null) {
                            Image(
                                bitmap = iconBitmap,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                        } else {
                            Icon(
                                imageVector = VytteryIcons.AppCube,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                title = item.label,
                subtitle = subtitle,
                barFraction = (item.displayPercent / maxPct).coerceIn(0.04f, 1f),
                percentText = DurationFormatters.formatPercentValue(item.displayPercent),
                mahText = if (item.estimatedMah >= 1f) "${item.estimatedMah.roundToInt()} mAh" else null
            )

            if (index < items.lastIndex) {
                HorizontalDivider(
                    modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                    thickness = 1.dp,
                    color = ext.hairlineBorder
                )
            }
        }
    }
}

@Composable
fun SystemDrainCardList(
    items: List<SystemDrainItem>,
    accuracy: StatsAccuracy,
    onOpenPrecisionSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val context = LocalContext.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Calm accuracy banner when BATTERY_STATS is not connected yet
        if (accuracy != StatsAccuracy.PRECISE_SYSTEM) {
            val bannerText = if (accuracy == StatsAccuracy.ESTIMATED_SHIZUKU_OFFLINE) {
                stringResource(R.string.accuracy_shizuku_offline_banner)
            } else {
                stringResource(R.string.accuracy_estimated_banner)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ext.cardSurface)
                    .border(1.dp, ext.hairlineBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = bannerText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer)
                        .clickable(onClick = onOpenPrecisionSetup)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_improve_accuracy),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(0.dp)
        ) {
            val maxPct = (items.maxOfOrNull { it.displayPercent } ?: 1f).coerceAtLeast(1f)
            items.forEachIndexed { index, item ->
                val (labelRes, iconVec) = systemCategoryMeta(item.category)
                val subtitle = if (item.category == SystemCategoryType.IDLE_DEEP_SLEEP && item.secondaryRatioPercent != null) {
                    stringResource(
                        R.string.sys_row_sleep_ratio,
                        DurationFormatters.formatCompactDuration(item.activeDurationMs, context),
                        item.secondaryRatioPercent
                    )
                } else {
                    stringResource(
                        R.string.sys_row_active_time,
                        DurationFormatters.formatCompactDuration(item.activeDurationMs, context)
                    )
                }

                DrainMetricRow(
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = iconVec,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    title = stringResource(labelRes),
                    subtitle = subtitle,
                    barFraction = (item.displayPercent / maxPct).coerceIn(0.04f, 1f),
                    percentText = DurationFormatters.formatPercentValue(item.displayPercent),
                    mahText = if (item.estimatedMah >= 1f) "${item.estimatedMah.roundToInt()} mAh" else null
                )

                if (index < items.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                        thickness = 1.dp,
                        color = ext.hairlineBorder
                    )
                }
            }
        }
    }
}

@Composable
private fun DrainMetricRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String,
    barFraction: Float,
    percentText: String,
    mahText: String?
) {
    val ext = LocalVytteryColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        leading()
        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(barFraction)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.width(64.dp),
            horizontalAlignment = Alignment.End
        ) {
            Text(
                text = percentText,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End
            )
            if (mahText != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = mahText,
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textMuted,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

private fun systemCategoryMeta(category: SystemCategoryType): Pair<Int, ImageVector> =
    when (category) {
        SystemCategoryType.SCREEN -> R.string.sys_cat_screen to VytteryIcons.Screen
        SystemCategoryType.MOBILE_NETWORK -> R.string.sys_cat_mobile to VytteryIcons.Cellular
        SystemCategoryType.WIFI -> R.string.sys_cat_wifi to VytteryIcons.Wifi
        SystemCategoryType.CPU_OS -> R.string.sys_cat_cpu_os to VytteryIcons.Cpu
        SystemCategoryType.IDLE_DEEP_SLEEP -> R.string.sys_cat_idle_sleep to VytteryIcons.DeepSleep
        SystemCategoryType.BLUETOOTH -> R.string.sys_cat_bluetooth to VytteryIcons.Bluetooth
        SystemCategoryType.HOTSPOT -> R.string.sys_cat_hotspot to VytteryIcons.Wifi
    }

private fun loadAppIconImageBitmap(context: android.content.Context, packageName: String): ImageBitmap? {
    return runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        val px = 72
        val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, px, px)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}
