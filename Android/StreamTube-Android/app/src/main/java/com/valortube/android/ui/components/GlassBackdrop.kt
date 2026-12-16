package com.valortube.android.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Blurred artwork backdrop behind the phone/car shells, adapted from
 * ytm-rs's Kawarp backdrop idea (their AGSL warp is GPL-3.0 code and is
 * not copied; this is the crossfade+drift treatment): the current video's
 * thumbnail crossfades in, slowly drifts (scale 1f↔1.12), and sits under a
 * theme scrim so content stays readable. Downsampled + drawBehind scrim
 * so sheet drags do not recompose the backdrop.
 */
@Composable
fun GlassBackdrop(
    artUrl: String?,
    dimProvider: () -> Float,
    paused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    var previous by remember { mutableStateOf<String?>(null) }
    var current by remember { mutableStateOf(artUrl) }
    val fade = remember { Animatable(0f) }
    val drift = remember { Animatable(1f) }
    val context = LocalContext.current

    LaunchedEffect(artUrl) {
        if (artUrl != current) {
            previous = current
            current = artUrl
            fade.snapTo(0f)
            fade.animateTo(1f, tween(700))
        }
    }
    LaunchedEffect(current, paused) {
        if (current != null && !paused) {
            drift.animateTo(
                1.12f,
                infiniteRepeatable(tween(durationMillis = 24_000, easing = LinearEasing), RepeatMode.Reverse),
            )
        } else if (current == null) {
            drift.snapTo(1f)
        }
    }

    val bg = androidx.compose.material3.MaterialTheme.colorScheme.background
    val blurMod = if (Build.VERSION.SDK_INT >= 31) Modifier.blur(28.dp) else Modifier
    Box(modifier.background(bg)) {
        previous?.let { url ->
            val req = remember(url, context) { ImageRequest.Builder(context).data(url).size(192).build() }
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(blurMod).graphicsLayer {
                    scaleX = drift.value; scaleY = drift.value; alpha = 1f - fade.value * 0.85f
                },
            )
        }
        current?.let { url ->
            val req = remember(url, context) { ImageRequest.Builder(context).data(url).size(192).build() }
            AsyncImage(
                model = req,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().then(blurMod).graphicsLayer {
                    scaleX = drift.value; scaleY = drift.value; alpha = fade.value
                },
            )
        }
        // Theme scrim: drawn in the draw phase so sheet drags don't recompose.
        Box(
            Modifier.fillMaxSize().drawBehind {
                val dim = dimProvider()
                drawRect(
                    Brush.verticalGradient(
                        colors = listOf(
                            bg.copy(alpha = 0.62f),
                            bg.copy(alpha = (0.55f + dim * 0.4f).coerceIn(0f, 1f)),
                            bg.copy(alpha = (0.72f + dim * 0.25f).coerceIn(0f, 1f)),
                        ),
                    ),
                )
            },
        )
    }
}

/**
 * Sample a vivid accent from artwork (ytm-rs derives its accent from the
 * track art): fetch a tiny cached bitmap via Coil, average the saturated
 * pixels, and lift saturation. Returns null for near-grey art so the user's
 * chosen accent stands.
 */
@Composable
fun rememberArtworkAccent(artUrl: String?): Color? {
    val context = LocalContext.current
    var accent by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(artUrl) {
        if (artUrl.isNullOrBlank()) {
            accent = null
            return@LaunchedEffect
        }
        accent = withContext(Dispatchers.IO) {
            runCatching {
                val req = ImageRequest.Builder(context).data(artUrl).size(48).allowHardware(false).build()
                val res = SingletonImageLoader.get(context).execute(req) as? SuccessResult ?: return@runCatching null
                val bitmap = res.image.toBitmap()
                val small = Bitmap.createScaledBitmap(bitmap, 24, 24, true)
                var r = 0.0; var g = 0.0; var b = 0.0; var w = 0.0
                val hsv = FloatArray(3)
                for (y in 0 until small.height) {
                    for (x in 0 until small.width) {
                        val px = small.getPixel(x, y)
                        AndroidColor.RGBToHSV(AndroidColor.red(px), AndroidColor.green(px), AndroidColor.blue(px), hsv)
                        val weight = (hsv[1] * hsv[1] * hsv[2]).coerceAtLeast(0.02f)
                        r += AndroidColor.red(px) * weight
                        g += AndroidColor.green(px) * weight
                        b += AndroidColor.blue(px) * weight
                        w += weight
                    }
                }
                if (small !== bitmap) small.recycle()
                if (w == 0.0) return@runCatching null
                val hsv2 = FloatArray(3)
                AndroidColor.RGBToHSV((r / w).toInt(), (g / w).toInt(), (b / w).toInt(), hsv2)
                if (hsv2[1] < 0.18f) return@runCatching null
                hsv2[1] = hsv2[1].coerceAtLeast(0.55f)
                hsv2[2] = hsv2[2].coerceIn(0.55f, 0.85f)
                Color(AndroidColor.HSVToColor(hsv2))
            }.getOrNull()
        }
    }
    return accent
}
