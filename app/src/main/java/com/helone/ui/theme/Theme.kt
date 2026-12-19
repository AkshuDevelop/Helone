package com.helone.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.helone.R
import com.helone.data.AccentPalette
import com.helone.data.AppThemeMode

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold)
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold)
)

@Immutable
data class HeloneColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val well: Color,
    val border: Color,
    val borderStrong: Color,
    val topBevel: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val invertedBg: Color,
    val invertedInk: Color,
    val navBg: Color,
    val accent: Color,
    val accentSoft: Color,
    val accentInk: Color,
    val statusOk: Color,
    val statusWarn: Color,
    val statusDanger: Color
)

fun AccentPalette.swatchColor(isDark: Boolean): Color = when (this) {
    AccentPalette.BRASS -> if (isDark) Color(0xFFE5A93B) else Color(0xFFB87D14)
    AccentPalette.ORANGE -> if (isDark) Color(0xFFFF5C1A) else Color(0xFFD64500)
    AccentPalette.EMERALD -> if (isDark) Color(0xFF34D399) else Color(0xFF0D9468)
    AccentPalette.COBALT -> if (isDark) Color(0xFF4D9EFF) else Color(0xFF1D6FE2)
    AccentPalette.MONO -> if (isDark) Color(0xFFF4F5F7) else Color(0xFF121210)
}

fun AccentPalette.inkColor(isDark: Boolean): Color = when (this) {
    AccentPalette.BRASS -> if (isDark) Color(0xFF16171A) else Color(0xFFFFFFFF)
    AccentPalette.ORANGE -> Color(0xFFFFFFFF)
    AccentPalette.EMERALD -> if (isDark) Color(0xFF0B1F17) else Color(0xFFFFFFFF)
    AccentPalette.COBALT -> if (isDark) Color(0xFF0B1626) else Color(0xFFFFFFFF)
    AccentPalette.MONO -> if (isDark) Color(0xFF16171A) else Color(0xFFF4F3EF)
}

fun heloneColorsFor(
    themeMode: AppThemeMode,
    accentPalette: AccentPalette = AccentPalette.BRASS
): HeloneColors {
    val isDark = themeMode != AppThemeMode.LIGHT_WHITE
    val accent = accentPalette.swatchColor(isDark)
    val accentInk = accentPalette.inkColor(isDark)
    val accentSoft = accent.copy(alpha = if (isDark) 0.14f else 0.12f)

    return when (themeMode) {
        AppThemeMode.SYSTEM -> HeloneColors(
            isDark = true,
            canvas = Color(0xFF1B1C1F),
            surface = Color(0xFF25272B),
            well = Color(0xFF2F3137),
            border = Color.White.copy(alpha = 0.09f),
            borderStrong = Color.White.copy(alpha = 0.16f),
            topBevel = Color.White.copy(alpha = 0.06f),
            inkPrimary = Color(0xFFF4F5F7),
            inkSecondary = Color(0xFFB0B3BC),
            inkTertiary = Color(0xFF7E828E),
            invertedBg = Color(0xFFF4F5F7),
            invertedInk = Color(0xFF16171A),
            navBg = Color(0xFF1B1C1F).copy(alpha = 0.94f),
            accent = accent,
            accentSoft = accentSoft,
            accentInk = accentInk,
            statusOk = Color(0xFF34D399),
            statusWarn = Color(0xFFE5A93B),
            statusDanger = Color(0xFFF87171)
        )

        AppThemeMode.AMOLED_BLACK -> HeloneColors(
            isDark = true,
            canvas = Color(0xFF0C0C0B),
            surface = Color(0xFF151513),
            well = Color(0xFF1F1F1C),
            border = Color(0xFFF5F2EB).copy(alpha = 0.09f),
            borderStrong = Color(0xFFF5F2EB).copy(alpha = 0.16f),
            topBevel = Color.White.copy(alpha = 0.05f),
            inkPrimary = Color(0xFFF5F4F0),
            inkSecondary = Color(0xFFA3A096),
            inkTertiary = Color(0xFF6F6D65),
            invertedBg = Color(0xFFF5F4F0),
            invertedInk = Color(0xFF11110F),
            navBg = Color(0xFF0C0C0B).copy(alpha = 0.94f),
            accent = accent,
            accentSoft = accentSoft,
            accentInk = accentInk,
            statusOk = Color(0xFF34D399),
            statusWarn = Color(0xFFE5A93B),
            statusDanger = Color(0xFFF87171)
        )

        AppThemeMode.LIGHT_WHITE -> HeloneColors(
            isDark = false,
            canvas = Color(0xFFF4F3EF),
            surface = Color(0xFFFFFFFF),
            well = Color(0xFFECEAE3),
            border = Color(0xFF121210).copy(alpha = 0.09f),
            borderStrong = Color(0xFF121210).copy(alpha = 0.16f),
            topBevel = Color.White.copy(alpha = 0.95f),
            inkPrimary = Color(0xFF121210),
            inkSecondary = Color(0xFF57554E),
            inkTertiary = Color(0xFF858278),
            invertedBg = Color(0xFF121210),
            invertedInk = Color(0xFFF4F3EF),
            navBg = Color(0xFFF4F3EF).copy(alpha = 0.94f),
            accent = accent,
            accentSoft = accentSoft,
            accentInk = accentInk,
            statusOk = Color(0xFF0D9468),
            statusWarn = Color(0xFFB87D14),
            statusDanger = Color(0xFFDC2626)
        )
    }
}

val LocalHeloneColors = staticCompositionLocalOf {
    heloneColorsFor(AppThemeMode.SYSTEM, AccentPalette.BRASS)
}

val HeloneTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 40.sp,
        lineHeight = 44.sp,
        letterSpacing = (-0.8).sp,
        fontFeatureSettings = "tnum, zero"
    ),
    displayMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum, zero"
    ),
    headlineLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
        fontFeatureSettings = "tnum, zero"
    ),
    headlineMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum, zero"
    ),
    titleLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum, zero"
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.1).sp,
        fontFeatureSettings = "tnum, zero"
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum, zero"
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        fontFeatureSettings = "tnum, zero"
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum, zero"
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum, zero"
    ),
    labelLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        fontFeatureSettings = "tnum, zero"
    ),
    labelMedium = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = "tnum, zero"
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = "tnum, zero"
    )
)

private val HeloneShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun HeloneTheme(
    themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    accentPalette: AccentPalette = AccentPalette.BRASS,
    @Suppress("UNUSED_PARAMETER") darkTheme: Boolean = isSystemInDarkTheme(),
    @Suppress("UNUSED_PARAMETER") dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colors = heloneColorsFor(themeMode = themeMode, accentPalette = accentPalette)
    val effectiveDark = colors.isDark

    val colorScheme = if (effectiveDark) {
        darkColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.inkPrimary,
            secondary = colors.inkSecondary,
            onSecondary = colors.canvas,
            secondaryContainer = colors.well,
            onSecondaryContainer = colors.inkPrimary,
            tertiary = colors.statusOk,
            onTertiary = colors.canvas,
            error = colors.statusDanger,
            onError = colors.canvas,
            background = colors.canvas,
            onBackground = colors.inkPrimary,
            surface = colors.surface,
            onSurface = colors.inkPrimary,
            surfaceVariant = colors.well,
            onSurfaceVariant = colors.inkSecondary,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            surfaceContainerLowest = colors.canvas,
            surfaceContainerLow = colors.surface,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.well,
            surfaceContainerHighest = colors.well
        )
    } else {
        lightColorScheme(
            primary = colors.accent,
            onPrimary = colors.accentInk,
            primaryContainer = colors.accentSoft,
            onPrimaryContainer = colors.inkPrimary,
            secondary = colors.inkSecondary,
            onSecondary = colors.surface,
            secondaryContainer = colors.well,
            onSecondaryContainer = colors.inkPrimary,
            tertiary = colors.statusOk,
            onTertiary = colors.surface,
            error = colors.statusDanger,
            onError = colors.surface,
            background = colors.canvas,
            onBackground = colors.inkPrimary,
            surface = colors.surface,
            onSurface = colors.inkPrimary,
            surfaceVariant = colors.well,
            onSurfaceVariant = colors.inkSecondary,
            outline = colors.borderStrong,
            outlineVariant = colors.border,
            surfaceContainerLowest = colors.surface,
            surfaceContainerLow = colors.canvas,
            surfaceContainer = colors.surface,
            surfaceContainerHigh = colors.well,
            surfaceContainerHighest = colors.well
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !effectiveDark
            insetsController.isAppearanceLightNavigationBars = !effectiveDark
        }
    }

    CompositionLocalProvider(LocalHeloneColors provides colors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = HeloneTypography,
            shapes = HeloneShapes,
            content = content
        )
    }
}

val MaterialTheme.heloneColors: HeloneColors
    @Composable
    @ReadOnlyComposable
    get() = LocalHeloneColors.current

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
