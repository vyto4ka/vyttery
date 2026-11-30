package uwu.vyto4ka.vyttery.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import uwu.vyto4ka.vyttery.R
import uwu.vyto4ka.vyttery.ui.icons.VytteryIcons
import uwu.vyto4ka.vyttery.ui.theme.LocalVytteryColors

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    borderColor: Color? = null,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val ext = LocalVytteryColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = if (elevated) ext.cardElevatedSurface else ext.cardSurface,
        border = BorderStroke(1.dp, borderColor ?: ext.hairlineBorder),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

/**
 * Signature product detail (07-ui-unslop): live status capsule with indicator dot,
 * calm label, and optional muted-green top-up badge (+Δ%).
 */
@Composable
fun StatusSignatureRow(
    isChargingPaused: Boolean,
    isPartialStart: Boolean,
    topUpPercent: Int,
    modifier: Modifier = Modifier
) {
    val ext = LocalVytteryColors.current
    val dotColor = if (isChargingPaused) ext.chargingAccent else MaterialTheme.colorScheme.primary
    val statusText = when {
        isChargingPaused -> stringResource(R.string.status_paused_charging)
        isPartialStart -> stringResource(R.string.status_partial_cycle)
        else -> stringResource(R.string.status_discharging)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                .border(1.dp, ext.hairlineBorder, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = statusText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (topUpPercent > 0) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(ext.chargingContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.badge_top_up, topUpPercent),
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.chargingAccent
                )
            }
        }
    }
}

@Composable
fun CalmSegmentedTabs(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val ext = LocalVytteryColors.current
    val height = if (compact) 32.dp else 40.dp
    val corner = if (compact) 10.dp else 12.dp

    Row(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(corner))
            .background(ext.cardSurface)
            .border(1.dp, ext.hairlineBorder, RoundedCornerShape(corner))
            .padding(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        options.forEachIndexed { index, title ->
            val selected = index == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    Color.Transparent
                },
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "tabBg"
            )
            val fg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "tabFg"
            )

            Box(
                modifier = Modifier
                    .let { if (compact) it else it.weight(1f) }
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(corner - 2.dp))
                    .background(bg)
                    .clickable { onSelect(index) }
                    .padding(horizontal = if (compact) 10.dp else 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun PermissionSetupCard(
    hasUsageStats: Boolean,
    isIgnoringBatteryOpt: Boolean,
    onGrantUsageStats: () -> Unit,
    onGrantBatteryOpt: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (hasUsageStats && isIgnoringBatteryOpt) return

    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        Text(
            text = stringResource(R.string.perm_card_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (!hasUsageStats) {
            PermissionRowItem(
                title = stringResource(R.string.perm_usage_title),
                subtitle = stringResource(R.string.perm_usage_desc),
                granted = false,
                onClick = onGrantUsageStats
            )
        }
        if (!hasUsageStats && !isIgnoringBatteryOpt) {
            Spacer(modifier = Modifier.height(12.dp))
        }
        if (!isIgnoringBatteryOpt) {
            PermissionRowItem(
                title = stringResource(R.string.perm_battery_opt_title),
                subtitle = stringResource(R.string.perm_battery_opt_desc),
                granted = false,
                onClick = onGrantBatteryOpt
            )
        }
    }
}

@Composable
private fun PermissionRowItem(
    title: String,
    subtitle: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        if (granted) {
            Icon(
                imageVector = VytteryIcons.Check,
                contentDescription = null,
                tint = LocalVytteryColors.current.chargingAccent,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.action_grant),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    }
}
