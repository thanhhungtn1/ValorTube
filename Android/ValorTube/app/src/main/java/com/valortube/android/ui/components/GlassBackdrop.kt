package com.valortube.android.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.valortube.android.ui.LocalAmbientColors
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Palette extracted from the active media's artwork: [accent] drives the theme
 * primary tint while [primaryGlow] and [secondaryGlow] drive the ambient backdrop.
 */
@Immutable
data class ArtworkColors(
    val accent: Color? = null,
    val primaryGlow: Color? = null,
    val secondaryGlow: Color? = null,
)

/**
 * Ambient color glow backdrop behind the phone and car shells.
 * Renders soft, slowly drifting radial blooms tinted by the active video's
 * ambient palette (or theme primary/secondary when idle) entirely in the Draw phase.
 */
@Composable
fun GlassBackdrop(
    ambientColors: ArtworkColors = LocalAmbientColors.current,
    dimProvider: () -> Float,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val isDark = StreamTubeTheme.extra.isDark
    val amoled = LocalSettings.current.amoled

    val targetPrimary = ambientColors.primaryGlow ?: scheme.primary
    val targetSecondary = ambientColors.secondaryGlow ?: scheme.secondary
    val primaryState = animateColorAsState(targetPrimary, tween(900), label = "ambientPrimary")
    val secondaryState = animateColorAsState(targetSecondary, tween(900), label = "ambientSecondary")

    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val drift = remember { Animatable(0f) }
    LaunchedEffect(paused, active) {
        if (!paused && active) {
            drift.animateTo(
                1f,
                infiniteRepeatable(tween(durationMillis = 24_000, easing = LinearEasing), RepeatMode.Reverse),
            )
        }
    }

    val bg = scheme.background
    Box(
        modifier.drawBehind {
            drawRect(bg)
            val w = size.width
            val h = size.height
            val maxDim = maxOf(w, h)
            val dim = dimProvider().coerceIn(0f, 1f)
            val visibility = 1f - dim * 0.55f
            val baseAlpha = when {
                !isDark -> 0.14f
                amoled -> 0.18f
                else -> 0.28f
            } * visibility
            if (maxDim <= 0f || baseAlpha <= 0.001f) return@drawBehind

            val t = drift.value
            val c1 = primaryState.value
            val c2 = secondaryState.value

            val center1 = Offset(w * (0.16f + 0.08f * t), h * (0.08f + 0.04f * t))
            drawRect(
                Brush.radialGradient(
                    0f to c1.copy(alpha = baseAlpha),
                    0.45f to c1.copy(alpha = baseAlpha * 0.38f),
                    1f to Color.Transparent,
                    center = center1,
                    radius = maxDim * 0.72f,
                ),
            )

            val center2 = Offset(w * (0.88f - 0.08f * t), h * (0.28f - 0.05f * t))
            drawRect(
                Brush.radialGradient(
                    0f to c2.copy(alpha = baseAlpha * 0.78f),
                    0.45f to c2.copy(alpha = baseAlpha * 0.28f),
                    1f to Color.Transparent,
                    center = center2,
                    radius = maxDim * 0.65f,
                ),
            )

            val center3 = Offset(w * (0.24f + 0.06f * (1f - t)), h * (0.90f - 0.04f * t))
            drawRect(
                Brush.radialGradient(
                    0f to c1.copy(alpha = baseAlpha * 0.50f),
                    0.50f to c2.copy(alpha = baseAlpha * 0.16f),
                    1f to Color.Transparent,
                    center = center3,
                    radius = maxDim * 0.55f,
                ),
            )
        },
    )
}

/**
 * Extracts a vivid accent and two harmonious ambient glow colors from [bitmap]
 * in a single 24x24 pass.
 */
internal fun extractArtworkColors(bitmap: Bitmap): ArtworkColors {
    val small = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
    try {
        var rAll = 0.0; var gAll = 0.0; var bAll = 0.0; var wAll = 0.0
        var r1 = 0.0; var g1 = 0.0; var b1 = 0.0; var w1 = 0.0
        var r2 = 0.0; var g2 = 0.0; var b2 = 0.0; var w2 = 0.0
        val hsv = FloatArray(3)
        val width = small.width
        for (y in 0 until small.height) {
            for (x in 0 until width) {
                val px = small.getPixel(x, y)
                val pr = AndroidColor.red(px)
                val pg = AndroidColor.green(px)
                val pb = AndroidColor.blue(px)
                AndroidColor.RGBToHSV(pr, pg, pb, hsv)
                val weight = (hsv[1] * hsv[1] * hsv[2]).coerceAtLeast(0.02f).toDouble()
                rAll += pr * weight
                gAll += pg * weight
                bAll += pb * weight
                wAll += weight
                if (x + y < width) {
                    r1 += pr * weight
                    g1 += pg * weight
                    b1 += pb * weight
                    w1 += weight
                } else {
                    r2 += pr * weight
                    g2 += pg * weight
                    b2 += pb * weight
                    w2 += weight
                }
            }
        }
        if (wAll == 0.0) return ArtworkColors()

        val hsvAll = FloatArray(3)
        AndroidColor.RGBToHSV((rAll / wAll).toInt(), (gAll / wAll).toInt(), (bAll / wAll).toInt(), hsvAll)
        val accent = if (hsvAll[1] < 0.18f) {
            null
        } else {
            val accentHsv = floatArrayOf(hsvAll[0], hsvAll[1].coerceAtLeast(0.55f), hsvAll[2].coerceIn(0.55f, 0.85f))
            Color(AndroidColor.HSVToColor(accentHsv))
        }

        val hsv1 = FloatArray(3)
        val hasPrimaryRegion = w1 > 0.0
        if (hasPrimaryRegion) {
            AndroidColor.RGBToHSV((r1 / w1).toInt(), (g1 / w1).toInt(), (b1 / w1).toInt(), hsv1)
        }
        val primaryHsv = when {
            hasPrimaryRegion && hsv1[1] >= 0.14f -> floatArrayOf(
                hsv1[0],
                hsv1[1].coerceIn(0.55f, 0.85f),
                hsv1[2].coerceIn(0.60f, 0.88f),
            )
            hsvAll[1] >= 0.18f -> floatArrayOf(
                hsvAll[0],
                hsvAll[1].coerceIn(0.55f, 0.85f),
                hsvAll[2].coerceIn(0.60f, 0.88f),
            )
            else -> null
        }
        val primaryGlow = primaryHsv?.let { Color(AndroidColor.HSVToColor(it)) }

        val hsv2 = FloatArray(3)
        val hasSecondaryRegion = w2 > 0.0
        if (hasSecondaryRegion) {
            AndroidColor.RGBToHSV((r2 / w2).toInt(), (g2 / w2).toInt(), (b2 / w2).toInt(), hsv2)
        }
        val secondaryGlow = when {
            primaryHsv != null -> {
                val hueDiff = if (hasSecondaryRegion && hsv2[1] >= 0.14f) {
                    val d = abs(hsv2[0] - primaryHsv[0])
                    minOf(d, 360f - d)
                } else {
                    0f
                }
                val secHsv = if (hasSecondaryRegion && hsv2[1] >= 0.14f && hueDiff >= 25f) {
                    floatArrayOf(hsv2[0], hsv2[1].coerceIn(0.50f, 0.85f), hsv2[2].coerceIn(0.58f, 0.86f))
                } else {
                    floatArrayOf(
                        (primaryHsv[0] + 38f) % 360f,
                        (primaryHsv[1] * 0.92f).coerceIn(0.50f, 0.82f),
                        (primaryHsv[2] * 0.94f).coerceIn(0.58f, 0.86f),
                    )
                }
                Color(AndroidColor.HSVToColor(secHsv))
            }
            hasSecondaryRegion && hsv2[1] >= 0.14f -> Color(
                AndroidColor.HSVToColor(
                    floatArrayOf(hsv2[0], hsv2[1].coerceIn(0.55f, 0.85f), hsv2[2].coerceIn(0.60f, 0.88f)),
                ),
            )
            else -> null
        }

        return ArtworkColors(
            accent = accent,
            primaryGlow = primaryGlow ?: accent,
            secondaryGlow = secondaryGlow,
        )
    } finally {
        if (small !== bitmap) small.recycle()
    }
}

/**
 * Sample a vivid accent and ambient glow colors from artwork: fetch a tiny cached bitmap
 * via Coil, compute saturation-weighted averages, and lift saturation.
 * Returns empty [ArtworkColors] for near-grey art so the user's chosen accent stands.
 */
@Composable
fun rememberArtworkColors(artUrl: String?): ArtworkColors {
    val context = LocalContext.current
    var colors by remember { mutableStateOf(ArtworkColors()) }
    LaunchedEffect(artUrl) {
        if (artUrl.isNullOrBlank()) {
            colors = ArtworkColors()
            return@LaunchedEffect
        }
        colors = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context).data(artUrl).size(48).allowHardware(false).build()
                val res = SingletonImageLoader.get(context).execute(req) as? SuccessResult ?: return@runCatching ArtworkColors()
                extractArtworkColors(res.image.toBitmap())
            }.getOrDefault(ArtworkColors())
        }
    }
    return colors
}

@Composable
fun rememberArtworkAccent(artUrl: String?): Color? = rememberArtworkColors(artUrl).accent
