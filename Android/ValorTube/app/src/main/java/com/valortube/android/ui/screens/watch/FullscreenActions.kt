package com.valortube.android.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import com.valortube.android.R
import com.valortube.android.data.Rating
import com.valortube.android.player.PlayerState
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalSettings
import com.valortube.android.util.Format
import androidx.compose.material.icons.outlined.Share

/** The row under the fullscreen seek bar, like YouTube's: like, dislike, comments, save, share. */
@Composable
fun FullscreenActions(vm: WatchViewModel, state: PlayerState, onComments: () -> Unit, onSave: () -> Unit, onMore: () -> Unit = {}, commentsOpen: Boolean = false) {
    val actions = LocalActions.current
    val settings = LocalSettings.current
    if (settings.hidePlayerActions) return
    val rating by vm.rating.collectAsState()
    val votes by vm.votes.collectAsState()
    val comments by vm.comments.collectAsState()
    val live by vm.liveChat.collectAsState()
    val d = state.details
    val liked = rating == Rating.Liked
    val disliked = rating == Rating.Disliked
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val likes = (d?.likeCount?.takeIf { it >= 0 } ?: votes?.likes)?.takeIf { it >= 0 }
        FsButton(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, likes?.let { stringResource(R.string.watch_like) + " " + Format.compact(LocalResources.current, it + if (liked) 1 else 0) } ?: stringResource(R.string.watch_like), selected = liked) { vm.toggleLike() }
        FsButton(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, votes?.dislikes?.takeIf { it >= 0 }?.let { stringResource(R.string.watch_dislike) + " " + Format.compact(LocalResources.current, it + if (disliked) 1 else 0) } ?: stringResource(R.string.watch_dislike), selected = disliked) { vm.toggleDislike() }
        if (!settings.hideComments) {
            val label = if (live != null) stringResource(R.string.watch_live_chat) else comments?.state?.collectAsState()?.value?.countText ?: stringResource(R.string.watch_comments)
            FsButton(Icons.AutoMirrored.Outlined.Comment, label, selected = commentsOpen, onClick = onComments)
        }
        FsButton(Icons.AutoMirrored.Outlined.PlaylistAdd, stringResource(R.string.watch_save), onClick = onSave)
        state.current?.let { v -> FsButton(Icons.AutoMirrored.Outlined.Reply, stringResource(R.string.watch_share), mirrorIcon = true) { actions.share(v.title, v.url) } }
        if (state.details?.related?.any { it is com.valortube.android.data.model.VideoItem } == true) {
            FsButton(Icons.Filled.KeyboardArrowUp, stringResource(R.string.watch_more_videos), onClick = onMore)
        }
    }
}

@Composable
private fun FsButton(icon: ImageVector, label: String, selected: Boolean = false, mirrorIcon: Boolean = false, onClick: () -> Unit) {
    val extra = com.valortube.android.ui.theme.StreamTubeTheme.extra
    val bg by androidx.compose.animation.animateColorAsState(if (selected) extra.brand else Color.White.copy(alpha = 0.14f), label = "fsBg")
    val fg = if (selected) extra.onBrand else Color.White
    Row(
        Modifier.height(42.dp).clip(RoundedCornerShape(21.dp)).background(bg).clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(19.dp).graphicsLayer { if (mirrorIcon) scaleX = -1f })
        Spacer(Modifier.width(6.dp))
        Text(label, color = fg, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 1)
    }
}
