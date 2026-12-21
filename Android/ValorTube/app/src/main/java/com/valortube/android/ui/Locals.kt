package com.valortube.android.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.compositionLocalOf
import com.valortube.android.AppContainer
import com.valortube.android.data.model.VideoItem
import com.valortube.android.data.prefs.AppSettings

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }
val LocalSettings = compositionLocalOf { AppSettings() }
val LocalActions = staticCompositionLocalOf<AppActions> { error("No AppActions") }

/** Navigation and app-wide actions any screen can trigger. */
interface AppActions {
    fun playVideo(video: VideoItem, queue: List<VideoItem>? = null, queueTitle: String? = null, startMs: Long? = null)
    fun playOffline(video: VideoItem, uri: android.net.Uri)
    fun openShort(video: VideoItem, list: List<VideoItem> = listOf(video))
    fun openChannel(url: String, name: String? = null)
    fun openPlaylist(url: String)
    fun openLocalPlaylist(id: Long)
    fun openWatchLater() { openLocalPlaylist(com.valortube.android.data.db.AppDatabase.WATCH_LATER) }
    fun openSearch(query: String? = null)
    fun openSettings(category: String? = null)
    fun openHistory()
    fun openAccount()
    fun openDownloads()
    fun openSubscriptionsManager()
    fun showVideoMenu(video: VideoItem, playlistId: Long? = null, fromHistory: Boolean = false)
    fun share(title: String, url: String)
    fun openUrl(url: String)
    fun toast(message: String, actionLabel: String? = null, action: (() -> Unit)? = null)
    fun back()
    fun handleLink(url: String): Boolean
}

/** Taps on the bottom-bar tab that is already showing its main page (the tab's route object). */
val LocalTabReselect = staticCompositionLocalOf<kotlinx.coroutines.flow.SharedFlow<Any>> { kotlinx.coroutines.flow.MutableSharedFlow() }

/** True inside the car shell, whose own top bar carries search + profile;
 *  phone screens then skip their built-in [com.valortube.android.ui.components.MainTopBar]. */
val LocalHideMainTopBar = staticCompositionLocalOf { false }

/** Active device shell form factor (Phone, Tv, or CarBox). */
val LocalFormFactor = staticCompositionLocalOf { FormFactor.Phone }

/** Ambient glow and accent colors extracted from the currently playing video's artwork. */
val LocalAmbientColors = androidx.compose.runtime.compositionLocalOf { com.valortube.android.ui.components.ArtworkColors() }

/** Runs [action] when the user taps the bottom-bar tab of [route] while already on it. */
@androidx.compose.runtime.Composable
fun OnTabReselect(route: Any, action: suspend () -> Unit) {
    val flow = LocalTabReselect.current
    val latest = androidx.compose.runtime.rememberUpdatedState(action)
    androidx.compose.runtime.LaunchedEffect(flow, route) { flow.collect { if (it::class == route::class) latest.value() } }
}
