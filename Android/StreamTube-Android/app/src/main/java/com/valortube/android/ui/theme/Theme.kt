package com.valortube.android.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.valortube.android.data.prefs.AppSettings

/** Colors outside Material's scheme that the YouTube-style UI needs. */
@Immutable
data class ExtraColors(
    val isDark: Boolean,
    val textSecondary: Color,
    val chip: Color,
    val chipSelected: Color,
    val onChipSelected: Color,
    val divider: Color,
    val skeleton: Color,
    val badge: Color,
    val live: Color,
    val subscribe: Color,
    val onSubscribe: Color,
)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(true, Color.Gray, Color.DarkGray, Color.White, Color.Black, Color.DarkGray, Color.DarkGray, Color.Black, Color.Red, Color.White, Color.Black)
}

object StreamTubeTheme {
    val extra: ExtraColors @Composable get() = LocalExtraColors.current
}

private fun onColorFor(c: Color) = if (c.luminance() > 0.55f) Color(0xFF0F0F0F) else Color.White

/**
 * ytm-rs design tokens (dark glass over artwork): bg #0C0A0E, panel
 * #16121C, glass bar #18141E, dim text #B2ACBA. AMOLED keeps pure black.
 */
private fun darkScheme(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else Color(0xFF0C0A0E)
    return darkColorScheme(
        primary = accent,
        onPrimary = onColorFor(accent),
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(bg),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFF3EA6FF),
        onSecondary = Color.Black,
        secondaryContainer = Color(0xFF241E33),
        onSecondaryContainer = Color(0xFFF2F0F5),
        tertiary = accent,
        background = bg,
        onBackground = Color(0xFFF2F0F5),
        surface = bg,
        onSurface = Color(0xFFF2F0F5),
        surfaceVariant = Color(0xFF241E33),
        onSurfaceVariant = Color(0xFFB2ACBA),
        surfaceContainerLowest = bg,
        surfaceContainerLow = if (amoled) Color(0xFF0A0A0A) else Color(0xFF120E18),
        surfaceContainer = if (amoled) Color(0xFF121212) else Color(0xFF16121C),
        surfaceContainerHigh = if (amoled) Color(0xFF1A1A1A) else Color(0xFF1C1626),
        surfaceContainerHighest = if (amoled) Color(0xFF222222) else Color(0xFF241E33),
        inverseSurface = Color(0xFFF2F0F5),
        inverseOnSurface = Color(0xFF0C0A0E),
        outline = Color(0xFF4A4258),
        outlineVariant = Color(0xFF2E2838),
        error = Color(0xFFFF6B6B),
        scrim = Color.Black,
    )
}

private fun lightScheme(accent: Color): ColorScheme = lightColorScheme(
    primary = accent,
    onPrimary = onColorFor(accent),
    primaryContainer = accent.copy(alpha = 0.14f).compositeOver(Color.White),
    onPrimaryContainer = Color(0xFF0F0F0F),
    secondary = Color(0xFF065FD4),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2F2F2),
    onSecondaryContainer = Color(0xFF0F0F0F),
    tertiary = accent,
    background = Color.White,
    onBackground = Color(0xFF0F0F0F),
    surface = Color.White,
    onSurface = Color(0xFF0F0F0F),
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF606060),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9F9F9),
    surfaceContainer = Color(0xFFF2F2F2),
    surfaceContainerHigh = Color(0xFFEBEBEB),
    surfaceContainerHighest = Color(0xFFE5E5E5),
    inverseSurface = Color(0xFF0F0F0F),
    inverseOnSurface = Color.White,
    outline = Color(0xFFCCCCCC),
    outlineVariant = Color(0xFFE5E5E5),
    error = Color(0xFFCC0000),
)

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

/** Inter (SIL OFL 1.1), the typeface ytm-rs ships in `res/font`. */
val InterFamily = FontFamily(
    Font(com.valortube.android.R.font.inter_regular, FontWeight.Normal),
    Font(com.valortube.android.R.font.inter_medium, FontWeight.Medium),
    Font(com.valortube.android.R.font.inter_semibold, FontWeight.SemiBold),
    Font(com.valortube.android.R.font.inter_extrabold, FontWeight.Bold),
    Font(com.valortube.android.R.font.inter_extrabold, FontWeight.ExtraBold),
    Font(com.valortube.android.R.font.inter_light, FontWeight.Light),
)

val AppTypography = Typography(
    headlineLarge = TextStyle(fontFamily = InterFamily, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineMedium = TextStyle(fontFamily = InterFamily, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
    headlineSmall = TextStyle(fontFamily = InterFamily, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontFamily = InterFamily, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = InterFamily, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isAppDark(settings: AppSettings): Boolean = when (settings.theme) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

@Composable
fun StreamTubeTheme(settings: AppSettings, accentOverride: Color? = null, content: @Composable () -> Unit) {
    val dark = isAppDark(settings)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
    }
    val accent = accentOverride ?: Color(settings.accent)
    val context = LocalContext.current
    var scheme = if (dark) darkScheme(accent, settings.amoled) else lightScheme(accent)
    if (accentOverride == null && settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        scheme = scheme.copy(
            primary = dyn.primary, onPrimary = dyn.onPrimary,
            primaryContainer = dyn.primaryContainer, onPrimaryContainer = dyn.onPrimaryContainer,
            secondaryContainer = dyn.secondaryContainer, onSecondaryContainer = dyn.onSecondaryContainer,
            tertiary = dyn.tertiary,
        )
        if (!settings.amoled) scheme = scheme.copy(
            background = dyn.surface, surface = dyn.surface,
            surfaceContainer = dyn.surfaceContainer, surfaceContainerHigh = dyn.surfaceContainerHigh,
            surfaceContainerLow = dyn.surfaceContainerLow, surfaceContainerHighest = dyn.surfaceContainerHighest,
            surfaceVariant = dyn.surfaceVariant,
        )
    }
    val extra = ExtraColors(
        isDark = dark,
        textSecondary = scheme.onSurfaceVariant,
        chip = if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.05f),
        chipSelected = if (dark) Color(0xFFF1F1F1) else Color(0xFF0F0F0F),
        onChipSelected = if (dark) Color(0xFF0F0F0F) else Color.White,
        divider = if (dark) Color.White.copy(alpha = 0.1f) else Color.Black.copy(alpha = 0.1f),
        skeleton = if (dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f),
        badge = Color.Black.copy(alpha = 0.8f),
        live = Color(0xFFCC0000),
        subscribe = if (dark) Color(0xFFF1F1F1) else Color(0xFF0F0F0F),
        onSubscribe = if (dark) Color(0xFF0F0F0F) else Color.White,
    )
    CompositionLocalProvider(LocalExtraColors provides extra) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes) {
            // Screens draw straight onto the window background, so give plain text the
            // theme's on-surface colour instead of Compose's black default.
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onSurface, content = content)
        }
    }
}
