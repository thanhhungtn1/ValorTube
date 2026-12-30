package com.valortube.android.ui.screens.watch

import android.graphics.Color
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView

/** The video picture and captions. Controls are drawn in Compose on top of it. */
@Composable
fun VideoSurface(
    player: Player,
    modifier: Modifier = Modifier,
    zoom: Boolean = false,
    captionScale: Float = 1f,
    captionBackground: Boolean = true,
    captionAlign: String = "center",
    showCaptions: Boolean = true,
    useSurfaceView: Boolean = false,
) {
    var aligner by remember { mutableStateOf<CaptionAligner?>(null) }
    // Added after the view's own listener, so it has the last word on where captions go.
    DisposableEffect(player, aligner) {
        val a = aligner
        if (a != null) {
            a.onCues(player.currentCues)
            player.addListener(a)
        }
        onDispose { if (a != null) player.removeListener(a) }
    }
    AndroidView(
        factory = { ctx ->
            val layoutId = if (useSurfaceView) {
                com.valortube.android.R.layout.player_surface_view
            } else {
                com.valortube.android.R.layout.player_texture_view
            }
            (android.view.LayoutInflater.from(ctx).inflate(layoutId, null, false) as PlayerView).apply {
                useController = false
                // The surface must never take part in D-pad focus (it sits
                // inside focusable cards on TV; a focusable descendant
                // would steal focus from the card).
                isFocusable = false
                isFocusableInTouchMode = false
                videoSurfaceView?.apply {
                    isFocusable = false
                    isFocusableInTouchMode = false
                }
                this.player = player
                subtitleView?.let { aligner = CaptionAligner(it, captionAlign) }
            }
        },
        update = { view ->
            if (view.player !== player) view.player = player
            aligner?.align = captionAlign
            view.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            view.subtitleView?.apply {
                // WebVTT lines count from the very bottom; keep them off the edge.
                setPadding(0, 0, 0, (10 * resources.displayMetrics.density).toInt())
                visibility = if (showCaptions) android.view.View.VISIBLE else android.view.View.INVISIBLE
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
                setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * captionScale)
                setStyle(
                    CaptionStyleCompat(
                        Color.WHITE,
                        if (captionBackground) Color.argb(190, 8, 8, 8) else Color.TRANSPARENT,
                        Color.TRANSPARENT,
                        if (captionBackground) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        Color.BLACK,
                        Typeface.create("sans-serif-medium", Typeface.NORMAL),
                    )
                )
            }
        },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}
