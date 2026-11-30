package uwu.vyto4ka.vyttery.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

@Immutable
data class VytteryExtendedColors(
    val windowScrim: Color,
    val cardSurface: Color,
    val cardElevatedSurface: Color,
    val hairlineBorder: Color,
    val textMuted: Color,
    val chargingAccent: Color,
    val chargingContainer: Color
)

val LocalVytteryColors = staticCompositionLocalOf {
    VytteryExtendedColors(
        windowScrim = Color(0xD9111418),
        cardSurface = Color(0xBF1A1F26),
        cardElevatedSurface = Color(0xCC222831),
        hairlineBorder = Color(0x338E99A8),
        textMuted = Color(0xAD9AA4B2),
        chargingAccent = Color(0xFF7CE3BC),
        chargingContainer = Color(0x295BD5A8)
    )
}

// Calm instrument-grade fallback tonal schemes (used only if dynamic color is disabled in test env)
val FallbackDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9ECAFF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF1A4975),
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFBAC8DB),
    onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3B4858),
    onSecondaryContainer = Color(0xFFD6E4F7),
    background = Color(0xFF101418),
    onBackground = Color(0xFFE1E2E8),
    surface = Color(0xFF101418),
    onSurface = Color(0xFFE1E2E8),
    surfaceVariant = Color(0xFF42474E),
    onSurfaceVariant = Color(0xFFC2C7CF),
    surfaceContainerLow = Color(0xFF181C20),
    surfaceContainer = Color(0xFF1C2024),
    surfaceContainerHigh = Color(0xFF272A2F),
    outline = Color(0xFF8C9199),
    outlineVariant = Color(0xFF42474E)
)

val FallbackLightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF1B6098),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD3E4FF),
    onPrimaryContainer = Color(0xFF001C38),
    secondary = Color(0xFF515F70),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD5E3F7),
    onSecondaryContainer = Color(0xFF0E1D2A),
    background = Color(0xFFF7F9FC),
    onBackground = Color(0xFF181C20),
    surface = Color(0xFFF7F9FC),
    onSurface = Color(0xFF181C20),
    surfaceVariant = Color(0xFFDEE3EB),
    onSurfaceVariant = Color(0xFF42474E),
    surfaceContainerLow = Color(0xFFF1F4F9),
    surfaceContainer = Color(0xFFEBEEF3),
    surfaceContainerHigh = Color(0xFFE5E8EE),
    outline = Color(0xFF72777F),
    outlineVariant = Color(0xFFC2C7CF)
)

val VytteryTypography = Typography(
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 42.sp,
        lineHeight = 48.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum"
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontFeatureSettings = "tnum"
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum"
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum"
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum"
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

@Composable
fun VytteryTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    useDynamicColor: Boolean = true,
    windowBlurActive: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = if (useDynamicColor) {
        runCatching {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }.getOrElse {
            if (darkTheme) FallbackDarkScheme else FallbackLightScheme
        }
    } else {
        if (darkTheme) FallbackDarkScheme else FallbackLightScheme
    }

    // Fixed translucent Material You tint when cross-window blur is active; higher opacity fallback if disabled
    val windowAlpha = when {
        windowBlurActive && darkTheme -> 0.80f
        windowBlurActive && !darkTheme -> 0.84f
        else -> 0.96f
    }
    val cardAlpha = if (windowBlurActive) 0.72f else 0.94f
    val elevatedAlpha = if (windowBlurActive) 0.84f else 0.98f

    val extended = VytteryExtendedColors(
        windowScrim = colorScheme.surface.copy(alpha = windowAlpha),
        cardSurface = colorScheme.surfaceContainerLow.copy(alpha = cardAlpha),
        cardElevatedSurface = colorScheme.surfaceContainer.copy(alpha = elevatedAlpha),
        hairlineBorder = colorScheme.outlineVariant.copy(alpha = if (darkTheme) 0.30f else 0.42f),
        textMuted = colorScheme.onSurfaceVariant.copy(alpha = 0.70f),
        chargingAccent = if (darkTheme) Color(0xFF7CE3BC) else Color(0xFF146C4E),
        chargingContainer = if (darkTheme) Color(0x295BD5A8) else Color(0x1F1B6B4F)
    )

    CompositionLocalProvider(LocalVytteryColors provides extended) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VytteryTypography,
            content = content
        )
    }
}
