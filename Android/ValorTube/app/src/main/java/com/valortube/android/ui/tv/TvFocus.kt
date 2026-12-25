package com.valortube.android.ui.tv

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key

/**
 * Focus bookkeeping for the TV shell, adapted from ytm-rs's TvFocusMemory:
 * browse items register their FocusRequester under a stable key; when a
 * route/detail closes, the shell restores the item that had focus (or the
 * route's landing item) instead of dropping focus to nowhere.
 */
class TvFocusMemory {
    val requesters = mutableMapOf<String, FocusRequester>()
    var lastKey: String? = null
    var lastLeftStepTimeMs: Long = 0L

    fun recordLeftStep(eventTimeMs: Long) {
        if (eventTimeMs > 0L) lastLeftStepTimeMs = eventTimeMs
    }

    /**
     * Blocks accidentally opening the sidebar while holding Left (key repeat)
     * or fast-tapping Left right as focus hits index 0 of a horizontal row.
     */
    fun shouldBlockEdgeLeft(repeatCount: Int, eventTimeMs: Long, cooldownMs: Long = 220L): Boolean {
        if (repeatCount > 0) {
            if (eventTimeMs > 0L) lastLeftStepTimeMs = eventTimeMs
            return true
        }
        if (eventTimeMs > 0L && lastLeftStepTimeMs > 0L) {
            val delta = eventTimeMs - lastLeftStepTimeMs
            if (delta in 0L..cooldownMs) {
                lastLeftStepTimeMs = eventTimeMs
                return true
            }
        }
        return false
    }

    fun request(key: String?): Boolean {
        if (key == null) return false
        val r = requesters[key] ?: return false
        // requestFocus() returns false (no throw) when the node is not
        // attached yet — retry callers depend on the honest result.
        return runCatching { r.requestFocus() }.getOrDefault(false)
    }
}

val LocalTvFocusMemory = staticCompositionLocalOf<TvFocusMemory?> { null }

/** Registers an existing [FocusRequester] under [key] while composed. */
@Composable
fun tvRegisterFocusKey(key: String?, requester: FocusRequester): FocusRequester {
    val memory = LocalTvFocusMemory.current
    DisposableEffect(key, requester, memory) {
        if (key != null && memory != null) memory.requesters[key] = requester
        onDispose {
            if (key != null && memory?.requesters?.get(key) === requester) memory.requesters.remove(key)
        }
    }
    return requester
}

/** Creates and registers a [FocusRequester] under [key] while composed. */
@Composable
fun tvFocusKey(key: String?): FocusRequester =
    tvRegisterFocusKey(key, remember { FocusRequester() })

/**
 * Short-tween focus zoom (110ms, ytm-rs tuning for weak TV GPUs): the
 * platform/highlight springs keep animating for hundreds of ms after a
 * D-pad move, so the highlight never settles on Sabrina-class hardware.
 */
@Composable
fun Modifier.tvFocusZoom(
    focusedScale: Float = 1.07f,
    onFocus: (Boolean) -> Unit = {},
): Modifier {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) focusedScale else 1f,
        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing),
        label = "tvFocusZoom",
    )
    return this
        .onFocusChanged {
            focused = it.isFocused || it.hasFocus
            onFocus(it.isFocused || it.hasFocus)
        }
        .graphicsLayer { scaleX = scale; scaleY = scale }
}

/**
 * D-pad activation in the preview phase. On this Compose version the
 * first Center press on a focused clickable surface is sometimes eaten
 * downstream (extra focusable node, preview surface, shelf containers),
 * needing a second press (verified on Sabrina). Intercepting Center
 * here — before all of that, and consuming it so the clickable below
 * does not also fire — makes one press reliably activate. Touch input
 * is unaffected (still goes through the clickable).
 */
fun Modifier.tvActivateOnCenter(onClick: () -> Unit): Modifier = onPreviewKeyEvent { e ->
    if (e.type == KeyEventType.KeyDown && (e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter)) {
        onClick()
        true
    } else false
}

/**
 * Explicit Left/Right moves between the [prev]/[next] row neighbours (null at
 * a row end falls through to default focus search / shell edge handling).
 * Directional beam search Left is unreliable in browse compositions on this
 * Compose version — focus never moved and the event escaped to TvApp's
 * drawer handler (verified on Sabrina + Robolectric at chip, shelf-card and
 * minimal-Row probes; Right worked everywhere). Same explicit pattern as
 * the player seekbar's Left/Right preview handling. A neighbour whose
 * requester is unattached (scrolled out of a LazyRow) returns false from
 * [FocusRequester.requestFocus] and also falls through.
 */
fun Modifier.tvRowLeftRight(
    prev: FocusRequester?,
    next: FocusRequester?,
    memory: TvFocusMemory? = null,
    onUnattachedPrev: (() -> Unit)? = null,
    onUnattachedNext: (() -> Unit)? = null,
): Modifier = onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) false
    else when (e.key) {
        Key.DirectionLeft -> if (prev != null) {
            memory?.recordLeftStep(e.nativeKeyEvent.eventTime)
            if (!runCatching { prev.requestFocus() }.getOrDefault(false)) {
                onUnattachedPrev?.invoke()
            }
            // Never allow Left to escape to TvApp's sidebar opener while index > 0.
            true
        } else {
            val repeat = e.nativeKeyEvent.repeatCount
            val eventTime = e.nativeKeyEvent.eventTime
            memory?.shouldBlockEdgeLeft(repeat, eventTime) ?: (repeat > 0)
        }
        Key.DirectionRight -> if (next != null) {
            if (!runCatching { next.requestFocus() }.getOrDefault(false)) {
                onUnattachedNext?.invoke()
            }
            true
        } else false
        else -> false
    }
}

/** D-pad scrolls settle in 120ms instead of the platform ~300ms redrawing. */
val TvBringIntoViewSpec: BringIntoViewSpec = object : BringIntoViewSpec {
    override val scrollAnimationSpec = tween<Float>(120)
}
