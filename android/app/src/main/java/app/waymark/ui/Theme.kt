package app.waymark.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Murin brand & semantic palette: Highland Pine, Linen Field Paper, Burnished Brass,
 * and Charcoal Ink — designed for outdoor legibility in sunlight and calm clarity at night.
 */
object MurinPalette {
    val PineDeep = Color(0xFF17332A)
    val PineContour = Color(0xFF21463A)
    val PinePrimary = Color(0xFF1C3D32)
    val SageMist = Color(0xFFD5E6DD)
    val SageLight = Color(0xFF96CBB0)

    val OchreGold = Color(0xFFDFA85A)
    val OchreDeep = Color(0xFF9A641F)
    val SandWarm = Color(0xFFF3E2C6)

    val Parchment = Color(0xFFF3EFE6)
    val LinenBg = Color(0xFFF4F0E6)
    val ChalkSurface = Color(0xFFFAF8F2)
    val StoneContainer = Color(0xFFEDE8DC)
    val StoneHigh = Color(0xFFE4DEC9)
    val HairlineLight = Color(0xFFD6CFC0)

    val InkCharcoal = Color(0xFF1A201D)
    val InkSlate = Color(0xFF535E58)

    val NightBg = Color(0xFF111614)
    val NightSurface = Color(0xFF181F1C)
    val NightContainer = Color(0xFF202925)
    val NightHigh = Color(0xFF28332E)
    val HairlineDark = Color(0xFF2E3A35)
    val ChalkMist = Color(0xFFEDE9DF)
    val MistMuted = Color(0xFFA0ABA5)

    val SignalRedLight = Color(0xFFC0382B)
    val SignalRedDark = Color(0xFFE4695D)
}

@Immutable
data class MurinColors(
    val record: Color,
    val onRecord: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val hairline: Color,
    val floatingSurface: Color,
    val brandDeep: Color = MurinPalette.PineDeep,
    val brandGold: Color = MurinPalette.OchreGold,
    val brandParchment: Color = MurinPalette.Parchment,
)

private val LightMurinColors = MurinColors(
    record = MurinPalette.SignalRedLight,
    onRecord = Color.White,
    warningContainer = Color(0xFFF6DFB8),
    onWarningContainer = Color(0xFF5C3404),
    hairline = MurinPalette.HairlineLight,
    floatingSurface = MurinPalette.ChalkSurface.copy(alpha = 0.96f),
)

private val DarkMurinColors = MurinColors(
    record = MurinPalette.SignalRedDark,
    onRecord = Color(0xFF2B0805),
    warningContainer = Color(0xFF473110),
    onWarningContainer = Color(0xFFF5D49B),
    hairline = MurinPalette.HairlineDark,
    floatingSurface = MurinPalette.NightSurface.copy(alpha = 0.95f),
)

private val LocalMurinColors = staticCompositionLocalOf { LightMurinColors }

private val LightScheme = lightColorScheme(
    primary = MurinPalette.PinePrimary,
    onPrimary = MurinPalette.Parchment,
    primaryContainer = MurinPalette.SageMist,
    onPrimaryContainer = Color(0xFF0E241C),
    secondary = MurinPalette.OchreDeep,
    onSecondary = Color.White,
    secondaryContainer = MurinPalette.SandWarm,
    onSecondaryContainer = Color(0xFF331E04),
    tertiary = Color(0xFF3F5963),
    onTertiary = Color.White,
    background = MurinPalette.LinenBg,
    onBackground = MurinPalette.InkCharcoal,
    surface = MurinPalette.ChalkSurface,
    onSurface = MurinPalette.InkCharcoal,
    surfaceVariant = MurinPalette.StoneContainer,
    onSurfaceVariant = MurinPalette.InkSlate,
    surfaceContainerLowest = Color(0xFFFFFDF8),
    surfaceContainerLow = Color(0xFFF6F2E9),
    surfaceContainer = MurinPalette.StoneContainer,
    surfaceContainerHigh = Color(0xFFE7E1D3),
    surfaceContainerHighest = MurinPalette.StoneHigh,
    outline = Color(0xFF7D8781),
    outlineVariant = MurinPalette.HairlineLight,
    error = Color(0xFFB52E24),
    onError = Color.White,
)

private val DarkScheme = darkColorScheme(
    primary = MurinPalette.SageLight,
    onPrimary = Color(0xFF0A261B),
    primaryContainer = Color(0xFF1C3C31),
    onPrimaryContainer = MurinPalette.SageMist,
    secondary = MurinPalette.OchreGold,
    onSecondary = Color(0xFF301D04),
    secondaryContainer = Color(0xFF4B3312),
    onSecondaryContainer = Color(0xFFF8DFB8),
    tertiary = Color(0xFF9EC0CD),
    onTertiary = Color(0xFF102A33),
    background = MurinPalette.NightBg,
    onBackground = MurinPalette.ChalkMist,
    surface = MurinPalette.NightSurface,
    onSurface = MurinPalette.ChalkMist,
    surfaceVariant = MurinPalette.NightHigh,
    onSurfaceVariant = MurinPalette.MistMuted,
    surfaceContainerLowest = Color(0xFF0D1210),
    surfaceContainerLow = Color(0xFF161D1A),
    surfaceContainer = MurinPalette.NightContainer,
    surfaceContainerHigh = MurinPalette.NightHigh,
    surfaceContainerHighest = Color(0xFF313D38),
    outline = Color(0xFF6B7871),
    outlineVariant = MurinPalette.HairlineDark,
    error = Color(0xFFF28B82),
    onError = Color(0xFF4B110B),
)

private val MurinTypography = Typography(
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 24.sp, letterSpacing = (-0.15).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = 0.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.15.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.35.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, lineHeight = 14.sp, letterSpacing = 0.6.sp),
)

private val MurinShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

object MurinTheme {
    val colors: MurinColors
        @Composable @ReadOnlyComposable get() = LocalMurinColors.current

    val hairlineBorder: BorderStroke
        @Composable @ReadOnlyComposable get() = BorderStroke(1.dp, LocalMurinColors.current.hairline)

    /** Tabular numeric style for live GPS readouts, distances, and heights. */
    val metricValue: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontFeatureSettings = "tnum",
        )

    /** Crisp monospace tabular style for OS National Grid references & coordinates. */
    val gridMono: TextStyle
        @Composable @ReadOnlyComposable get() = MaterialTheme.typography.labelLarge.copy(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp,
            fontFeatureSettings = "tnum",
        )

    val PanelShape = RoundedCornerShape(22.dp)
    val CardShape = RoundedCornerShape(18.dp)
    val PillShape = RoundedCornerShape(28.dp)
    val BadgeShape = RoundedCornerShape(12.dp)
}

@Composable
fun MurinTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    CompositionLocalProvider(LocalMurinColors provides if (dark) DarkMurinColors else LightMurinColors) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = MurinTypography,
            shapes = MurinShapes,
            content = content,
        )
    }
}
