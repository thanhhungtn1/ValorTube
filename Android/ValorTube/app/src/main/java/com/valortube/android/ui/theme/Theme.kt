package com.valortube.android.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import com.valortube.android.ui.rememberFocusRingIndication
import androidx.compose.runtime.SideEffect

/** Colors outside Material's scheme: Ember & Brass brand accents and UI tones. */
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
    /** Fixed brand ember for wordmark, hero CTAs and marquee moments. */
    val brand: Color = Color(0xFFF0642D),
    val onBrand: Color = Color(0xFF1C110A),
    val brass: Color = Color(0xFFD6A756),
    val heroScrim: Color = Color(0xFF100E0C),
)

val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors(
        isDark = true,
        textSecondary = Color(0xFFB7AA9C),
        chip = Color(0x14FFFFFF),
        chipSelected = Color(0xFFF5EFE6),
        onChipSelected = Color(0xFF100E0C),
        divider = Color(0x1AFFFFFF),
        skeleton = Color(0x14FFFFFF),
        badge = Color(0xCC000000),
        live = Color(0xFFE5484D),
        subscribe = Color(0xFFF0642D),
        onSubscribe = Color(0xFF1C110A),
        brand = Color(0xFFF0642D),
        onBrand = Color(0xFF1C110A),
        brass = Color(0xFFD6A756),
        heroScrim = Color(0xFF100E0C),
    )
}

object StreamTubeTheme {
    val extra: ExtraColors @Composable get() = LocalExtraColors.current
}

/** Ember, amber and brass are bright enough to carry dark ink; deep user accents carry white. */
private fun onColorFor(c: Color) = if (c.luminance() > 0.28f) Color(0xFF1A120D) else Color.White

/**
 * Ember & Brass design tokens: warm charcoal, cream ink, ember primary and
 * brass secondary. AMOLED keeps pure black with warm panels.
 */
private fun darkScheme(accent: Color, amoled: Boolean): ColorScheme {
    val bg = if (amoled) Color.Black else Color(0xFF100E0C)
    return darkColorScheme(
        primary = accent,
        onPrimary = onColorFor(accent),
        primaryContainer = accent.copy(alpha = 0.22f).compositeOver(bg),
        onPrimaryContainer = Color(0xFFF5EFE6),
        secondary = Color(0xFFD6A756),
        onSecondary = Color(0xFF1C110A),
        secondaryContainer = Color(0xFF33261C),
        onSecondaryContainer = Color(0xFFF5EFE6),
        tertiary = accent,
        background = bg,
        onBackground = Color(0xFFF5EFE6),
        surface = bg,
        onSurface = Color(0xFFF5EFE6),
        surfaceVariant = Color(0xFF26201B),
        onSurfaceVariant = Color(0xFFB7AA9C),
        surfaceContainerLowest = if (amoled) Color.Black else Color(0xFF0C0A08),
        surfaceContainerLow = if (amoled) Color(0xFF0A0908) else Color(0xFF151210),
        surfaceContainer = if (amoled) Color(0xFF12100E) else Color(0xFF1C1815),
        surfaceContainerHigh = if (amoled) Color(0xFF1B1714) else Color(0xFF26201B),
        surfaceContainerHighest = if (amoled) Color(0xFF231E1A) else Color(0xFF302822),
        inverseSurface = Color(0xFFF5EFE6),
        inverseOnSurface = Color(0xFF1A1613),
        outline = Color(0xFF5A4B3E),
        outlineVariant = Color(0xFF332A23),
        error = Color(0xFFFF8A80),
        scrim = Color.Black,
    )
}

private fun lightScheme(accent: Color): ColorScheme = lightColorScheme(
    primary = accent,
    onPrimary = onColorFor(accent),
    primaryContainer = accent.copy(alpha = 0.14f).compositeOver(Color(0xFFFBF8F2)),
    onPrimaryContainer = Color(0xFF1A1613),
    secondary = Color(0xFF8A6424),
    onSecondary = Color(0xFFFFF7EC),
    secondaryContainer = Color(0xFFF0E3CA),
    onSecondaryContainer = Color(0xFF2A1F0C),
    tertiary = accent,
    background = Color(0xFFFBF8F2),
    onBackground = Color(0xFF1A1613),
    surface = Color(0xFFFBF8F2),
    onSurface = Color(0xFF1A1613),
    surfaceVariant = Color(0xFFF3EEE6),
    onSurfaceVariant = Color(0xFF6E6258),
    surfaceContainerLowest = Color(0xFFFFFDF9),
    surfaceContainerLow = Color(0xFFF7F2EA),
    surfaceContainer = Color(0xFFF0E9DF),
    surfaceContainerHigh = Color(0xFFE8DFD3),
    surfaceContainerHighest = Color(0xFFDFD5C7),
    inverseSurface = Color(0xFF1A1613),
    inverseOnSurface = Color(0xFFFBF8F2),
    outline = Color(0xFFB8AA9B),
    outlineVariant = Color(0xFFDED4C6),
    error = Color(0xFFB3261E),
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
    displayLarge = TextStyle(fontFamily = InterFamily, fontSize = 44.sp, lineHeight = 48.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp),
    displayMedium = TextStyle(fontFamily = InterFamily, fontSize = 36.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp),
    displaySmall = TextStyle(fontFamily = InterFamily, fontSize = 30.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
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
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun isAppDark(settings: AppSettings): Boolean = when (settings.theme) {
    "dark" -> true
    "light" -> false
    else -> isSystemInDarkTheme()
}

// The platform's scrims behind the 3-button navigation bar. `enableEdgeToEdge()`
// picks them from the system theme; the app theme can differ.
private val NavBarLightScrim = 0xe6FFFFFF.toInt()
private val NavBarDarkScrim = 0x801B1B1B.toInt()

// Material's focused state layer is only 10% opaque: too faint to follow with a D-pad,
// especially on the light theme (#547). Stock Material controls only get this stronger layer,
// because they draw their own ripple; the app's clickables also draw a focus ring.
private val TvRippleConfiguration = RippleConfiguration(
    rippleAlpha = RippleAlpha(
        draggedAlpha = RippleDefaults.RippleAlpha.draggedAlpha,
        focusedAlpha = 0.3f,
        hoveredAlpha = RippleDefaults.RippleAlpha.hoveredAlpha,
        pressedAlpha = RippleDefaults.RippleAlpha.pressedAlpha,
    ),
)

@Composable
@Suppress("DEPRECATION")
fun StreamTubeTheme(settings: AppSettings, accentOverride: Color? = null, content: @Composable () -> Unit) {
    val dark = isAppDark(settings)
    // The app theme can differ from the system one (for example Dark in a light
    // system), so the status and navigation bar icons and the navigation bar scrim
    // have to follow the app.
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view, dark) {
            val window = view.context.findActivity()?.window ?: return@LaunchedEffect
            window.navigationBarColor = if (dark) NavBarDarkScrim else NavBarLightScrim
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
            }
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
    val accent = accentOverride ?: Color(settings.accent)
    val context = LocalContext.current
    var scheme = if (dark) darkScheme(accent, settings.amoled) else lightScheme(accent)
    if (accentOverride == null && settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        // Material You supplies selection/focus accents only; the warm Ember &
        // Brass surfaces and ink stay intact so the app keeps its identity.
        scheme = scheme.copy(
            primary = dyn.primary, onPrimary = if (dyn.primary.luminance() > 0.28f) Color(0xFF1A120D) else dyn.onPrimary,
            primaryContainer = dyn.primary.copy(alpha = 0.20f).compositeOver(scheme.background),
            onPrimaryContainer = scheme.onBackground,
            secondary = scheme.secondary, onSecondary = scheme.onSecondary,
            tertiary = dyn.primary,
            surfaceTint = dyn.primary,
        )
    }
    val brand = Color(0xFFF0642D)
    val extra = ExtraColors(
        isDark = dark,
        textSecondary = scheme.onSurfaceVariant,
        chip = if (dark) Color(0xFFF5EFE6).copy(alpha = 0.08f) else Color(0xFF1A1613).copy(alpha = 0.05f),
        chipSelected = if (dark) Color(0xFFF5EFE6) else Color(0xFF1A1613),
        onChipSelected = if (dark) Color(0xFF1A1613) else Color(0xFFFBF8F2),
        divider = if (dark) Color(0xFFF5EFE6).copy(alpha = 0.10f) else Color(0xFF1A1613).copy(alpha = 0.10f),
        skeleton = if (dark) Color(0xFFF5EFE6).copy(alpha = 0.07f) else Color(0xFF1A1613).copy(alpha = 0.07f),
        badge = Color(0xCC120F0C),
        live = Color(0xFFE5484D),
        subscribe = brand,
        onSubscribe = Color(0xFF1C110A),
        brand = brand,
        onBrand = Color(0xFF1C110A),
        brass = Color(0xFFD6A756),
        heroScrim = if (dark) Color(0xFF100E0C) else Color(0xFF1A1613),
    )
    CompositionLocalProvider(LocalExtraColors provides extra) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes) {
            // Screens draw straight onto the window background, so give plain text the
            // theme's on-surface colour instead of Compose's black default.
            CompositionLocalProvider(
                LocalIndication provides rememberFocusRingIndication(),
                LocalRippleConfiguration provides TvRippleConfiguration,
                androidx.compose.material3.LocalContentColor provides scheme.onSurface,
                content = content,
            )
        }
    }
}

/** Dark colours whatever the app's theme is, for controls over a video. */
@Composable
fun OverVideoTheme(settings: AppSettings, active: Boolean = true, content: @Composable () -> Unit) {
    if (active) StreamTubeTheme(settings.copy(theme = "dark"), content = content) else content()
}

/** Light status bar icons while something black is behind them: Shorts, or the open player. */
@Composable
fun StatusBarOverVideo(settings: AppSettings, overVideo: Boolean, navBarToo: Boolean) {
    val dark = isAppDark(settings)
    val view = LocalView.current
    if (view.isInEditMode) return
    LaunchedEffect(view, overVideo, navBarToo, dark) {
        val window = view.context.findActivity()?.window ?: return@LaunchedEffect
        @Suppress("DEPRECATION")
        window.navigationBarColor = if (dark || navBarToo) NavBarDarkScrim else NavBarLightScrim
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark && !overVideo
        controller.isAppearanceLightNavigationBars = !dark && !navBarToo
    }
}

/** Compose wraps the activity in a theme context, so unwrap it for the window. */
private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}
