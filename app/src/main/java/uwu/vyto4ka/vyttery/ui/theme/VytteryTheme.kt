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
        windowScrim = Color(0xFF0E1115),
        cardSurface = Color(0xFF171B21),
        cardElevatedSurface = Color(0xFF1E232B),
        hairlineBorder = Color(0x338E99A8),
        textMuted = Color(0xAD9AA4B2),
        chargingAccent = Color(0xFF7CE3BC),
        chargingContainer = Color(0x295BD5A8)
    )
}

// Calm instrument-grade fallback tonal schemes
val FallbackDarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF9ECAFF),
    onPrimary = Color(0xFF003258),
    primaryContainer = Color(0xFF1A4975),
    onPrimaryContainer = Color(0xFFD1E4FF),
    secondary = Color(0xFFBAC8DB),
    onSecondary = Color(0xFF253140),
    secondaryContainer = Color(0xFF3B4858),
    onSecondaryContainer = Color(0xFFD6E4F7),
    background = Color(0xFF0E1115),
    onBackground = Color(0xFFE1E2E8),
    surface = Color(0xFF0E1115),
    onSurface = Color(0xFFE1E2E8),
    surfaceVariant = Color(0xFF42474E),
    onSurfaceVariant = Color(0xFFC2C7CF),
    surfaceContainerLow = Color(0xFF171B21),
    surfaceContainer = Color(0xFF1C2026),
    surfaceContainerHigh = Color(0xFF262A31),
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
    secondaryContainer = Color(0xFFDDE6F3),
    onSecondaryContainer = Color(0xFF0E1D2A),
    background = Color(0xFFFFFFFF),
    onBackground = Color(0xFF161A1E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161A1E),
    surfaceVariant = Color(0xFFE1E6EE),
    onSurfaceVariant = Color(0xFF444A52),
    surfaceContainerLow = Color(0xFFF5F7FA),
    surfaceContainer = Color(0xFFEEF1F6),
    surfaceContainerHigh = Color(0xFFE6EAF0),
    outline = Color(0xFF72777F),
    outlineVariant = Color(0xFFC5CBD4)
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
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val baseScheme = if (useDynamicColor) {
        runCatching {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }.getOrElse {
            if (darkTheme) FallbackDarkScheme else FallbackLightScheme
        }
    } else {
        if (darkTheme) FallbackDarkScheme else FallbackLightScheme
    }

    // Solid dark / pure white app background as requested, while preserving Material You accents & card containers
    val appBg = if (darkTheme) Color(0xFF0E1115) else Color(0xFFFFFFFF)
    val colorScheme = baseScheme.copy(
        background = appBg,
        surface = appBg
    )

    val cardFill = if (darkTheme) {
        colorScheme.surfaceContainerLow.copy(alpha = 1f)
    } else {
        Color(0xFFF5F7FA)
    }
    val cardElevated = if (darkTheme) {
        colorScheme.surfaceContainer.copy(alpha = 1f)
    } else {
        Color(0xFFEEF2F7)
    }

    val extended = VytteryExtendedColors(
        windowScrim = appBg,
        cardSurface = cardFill,
        cardElevatedSurface = cardElevated,
        hairlineBorder = colorScheme.outlineVariant.copy(alpha = if (darkTheme) 0.28f else 0.45f),
        textMuted = colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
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
