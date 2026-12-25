package io.github.aacero.strata.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object StrataColors {
    val Background = Color(0xFF0D1117)
    val Surface = Color(0xFF161B22)
    val SurfaceVariant = Color(0xFF21262D)
    val Border = Color(0xFF30363D)
    val Selection = Color(0xFF1F3A5F)

    val TextPrimary = Color(0xFFE6EDF3)
    val TextSecondary = Color(0xFFC9D1D9)
    val TextMuted = Color(0xFF8B949E)
    val TextSubtle = Color(0xFF6E7681)

    val Cyan = Color(0xFF39C5CF)
    val Blue = Color(0xFF58A6FF)
    val BlueDark = Color(0xFF1F6FEB)
    val Green = Color(0xFF3FB950)
    val Amber = Color(0xFFD29922)
    val Red = Color(0xFFF85149)
    val Purple = Color(0xFFA371F7)

    fun pctColor(pct: Double, warn: Double = 75.0, crit: Double = 90.0): Color = when {
        pct >= crit -> Red
        pct >= warn -> Amber
        else -> Green
    }

    fun tempColor(tempC: Double?): Color = when {
        tempC == null -> TextMuted
        tempC >= 85.0 -> Red
        tempC >= 72.0 -> Amber
        else -> Green
    }
}

private val StrataDarkScheme = darkColorScheme(
    primary = StrataColors.Cyan,
    onPrimary = StrataColors.Background,
    secondary = StrataColors.Blue,
    onSecondary = StrataColors.Background,
    tertiary = StrataColors.Purple,
    background = StrataColors.Background,
    onBackground = StrataColors.TextPrimary,
    surface = StrataColors.Surface,
    onSurface = StrataColors.TextPrimary,
    surfaceVariant = StrataColors.SurfaceVariant,
    onSurfaceVariant = StrataColors.TextMuted,
    outline = StrataColors.Border,
    error = StrataColors.Red,
    onError = Color.White,
)

private val StrataTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        color = StrataColors.TextPrimary,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
        color = StrataColors.TextMuted,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = StrataColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = StrataColors.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
        color = StrataColors.TextMuted,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
        color = StrataColors.TextSubtle,
    ),
)

val MonoMetric = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 12.sp,
    lineHeight = 16.sp,
    fontFeatureSettings = "tnum",
    color = StrataColors.TextPrimary,
)

val MonoMetricBold = MonoMetric.copy(fontWeight = FontWeight.Bold)

@Composable
fun StrataTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StrataDarkScheme,
        typography = StrataTypography,
        content = content,
    )
}
