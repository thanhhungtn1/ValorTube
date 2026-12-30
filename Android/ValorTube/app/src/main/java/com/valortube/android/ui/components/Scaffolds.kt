package com.valortube.android.ui.components

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.valortube.android.R
import com.valortube.android.AppIcon
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.theme.StreamTubeTheme
import kotlin.math.roundToInt
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch

/**
 * A screen whose header slides away while scrolling down and comes back on any scroll up,
 * then settles fully shown or hidden, like YouTube's top bar.
 */
@Composable
fun HideOnScrollScaffold(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    var headerHeight by remember { mutableIntStateOf(0) }
    var offset by remember { mutableFloatStateOf(0f) }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                offset = (offset + available.y).coerceIn(-headerHeight.toFloat(), 0f)
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val h = headerHeight.toFloat()
                if (offset != 0f && offset != -h) {
                    val target = if (offset < -h / 2) -h else 0f
                    animate(offset, target, animationSpec = tween(180)) { v, _ -> offset = v }
                }
                return Velocity.Zero
            }
        }
    }
    // Tapping the current tab again scrolls to the top: bring the header back too.
    val reselect = com.valortube.android.ui.LocalTabReselect.current
    androidx.compose.runtime.LaunchedEffect(reselect) {
        reselect.collect { animate(offset, 0f, animationSpec = tween(180)) { v, _ -> offset = v } }
    }
    val density = LocalDensity.current
    Box(modifier.fillMaxSize().clipToBounds().nestedScroll(connection)) {
        val top = with(density) { headerHeight.toDp() }
        content(PaddingValues(top = top))
        Box(
            Modifier.fillMaxWidth()
                .offset { IntOffset(0, offset.roundToInt()) }
                .onSizeChanged { headerHeight = it.height }
                // Warm, nearly opaque bar: without blur, a translucent header
                // loses contrast whenever bright thumbnails scroll underneath.
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f))
        ) {
            header()
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            )
        }
        if (!com.valortube.android.ui.LocalHideMainTopBar.current) {
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)))
        }
    }
}

@Composable
fun AppLogo(modifier: Modifier = Modifier, markSize: androidx.compose.ui.unit.Dp = 30.dp, wordSize: Int = 20) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        // Launcher-style logo tile whose gradient follows the chosen accent.
        Box(
            Modifier.size(markSize).clip(RoundedCornerShape(markSize / 4f))
                .background(Brush.linearGradient(AppIcon.of(LocalSettings.current.iconAccent).gradient.map { Color(it) })),
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.mipmap.ic_launcher_foreground), null, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(8.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) { append("Valor") }
                withStyle(SpanStyle(color = StreamTubeTheme.extra.brand)) { append(" Tube") }
            },
            fontSize = wordSize.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
        )
    }
}

/**
 * One compact top row for the main tabs: monogram + wordmark, flexible search
 * pill and profile circle. Keeping search on the same row as the brand saves
 * ~50dp of vertical space above the feed.
 */
@Composable
fun MainTopBar(extraActions: @Composable RowScope.() -> Unit = {}) {
    if (com.valortube.android.ui.LocalHideMainTopBar.current) return
    val actions = LocalActions.current
    val account by com.valortube.android.ui.LocalContainer.current.account.account.collectAsState(initial = null)
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(56.dp)
            // The bar sits over the feed: taking part in touches keeps taps on its empty and logo areas
            // from reaching it. Nothing is consumed, or a tap on a button that moves a little is lost.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLogo(markSize = 28.dp, wordSize = 18)
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { actions.openSearch() }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.action_search), Modifier.size(19.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                Text(
                    "Search videos, channels",
                    fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        extraActions()
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { if (account != null) actions.openAccount() else actions.openSettings() },
            contentAlignment = Alignment.Center,
        ) {
            val avatar = account?.avatar
            if (!avatar.isNullOrBlank()) {
                coil3.compose.AsyncImage(
                    model = avatar,
                    contentDescription = "Account",
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    if (account != null) Icons.Outlined.Person else Icons.Outlined.Settings,
                    contentDescription = if (account != null) "Account" else stringResource(R.string.action_settings),
                    Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Top bar of secondary pages: back arrow, title and actions. */
@Composable
fun BackTopBar(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val app = LocalActions.current
    val formFactor = LocalFormFactor.current
    Row(
        Modifier.fillMaxWidth()
            .then(if (formFactor == FormFactor.Phone) Modifier.statusBarsPadding() else Modifier)
            .height(56.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (formFactor == FormFactor.Phone) {
            IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
        }
        Column(Modifier.weight(1f).padding(start = if (formFactor == FormFactor.Phone) 4.dp else 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        actions()
    }
}
