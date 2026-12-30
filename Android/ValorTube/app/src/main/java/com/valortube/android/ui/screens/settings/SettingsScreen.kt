package com.valortube.android.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.RoundedCorner
import androidx.compose.material.icons.outlined.Wallpaper
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwipeVertical
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import com.valortube.android.ui.components.Spinner
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.valortube.android.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.datastore.preferences.core.Preferences
import com.valortube.android.AppContainer
import com.valortube.android.BuildConfig
import com.valortube.android.data.backup.FullBackup
import com.valortube.android.data.backup.SubscriptionFormats
import com.valortube.android.data.prefs.ACCENTS
import com.valortube.android.data.update.UpdateState
import com.valortube.android.data.prefs.AppSettings
import com.valortube.android.data.prefs.K
import com.valortube.android.data.prefs.SbCategory
import com.valortube.android.data.prefs.SegmentAction
import com.valortube.android.data.services.SponsorBlock
import com.valortube.android.ui.AppActions
import com.valortube.android.ui.FormFactor
import com.valortube.android.ui.LocalActions
import com.valortube.android.ui.LocalContainer
import com.valortube.android.ui.LocalFormFactor
import com.valortube.android.ui.LocalSettings
import com.valortube.android.ui.descriptionRes
import com.valortube.android.ui.labelRes
import com.valortube.android.ui.components.AppLogo
import com.valortube.android.ui.components.BackTopBar
import com.valortube.android.ui.components.StateMessage
import com.valortube.android.ui.theme.StreamTubeTheme
import com.valortube.android.ui.tv.LocalTvFocusMemory
import com.valortube.android.util.Format
import com.valortube.android.util.speed
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalResources

data class SettingsCategory(val key: String, val title: String, val summary: String, val icon: ImageVector)

val SETTINGS_CATEGORIES = listOf(
    SettingsCategory("general", "General", "Theme, colors, layout, language and region", Icons.Outlined.Palette),
    SettingsCategory("content", "Feed & content", "Hide Shorts, live, watched videos, channels and keywords", Icons.Outlined.Visibility),
    SettingsCategory("player", "Player", "Quality, codec, speed, autoplay and background play", Icons.Outlined.PlayCircle),
    SettingsCategory("gestures", "Gestures", "Double tap, hold for speed, swipe controls", Icons.Outlined.SwipeVertical),
    SettingsCategory("captions", "Captions", "Default language, size and background", Icons.Outlined.ClosedCaption),
    SettingsCategory("shorts", "Shorts", "Auto-advance and how Shorts open", com.valortube.android.ui.icons.AppIcons.ShortsOutlined),
    SettingsCategory("sponsorblock", "SponsorBlock", "Skip sponsors, intros, reminders and more", Icons.Outlined.Block),
    SettingsCategory("ryd", "Return YouTube Dislike", "Show dislike counts", Icons.Outlined.ThumbDown),
    SettingsCategory("dearrow", "DeArrow", "Better titles and thumbnails from the community", Icons.Outlined.Title),
    SettingsCategory("downloads", "Downloads", "Quality, audio only, Wi-Fi only and folder", Icons.Outlined.Download),
    SettingsCategory("privacy", "History & privacy", "Watch and search history", Icons.Outlined.PrivacyTip),
    SettingsCategory("backup", "Import & export", "Subscriptions from YouTube, NewPipe, FreeTube; full backups", Icons.Outlined.FileUpload),
    SettingsCategory("network", "Network", "IPv4 only and proxy", Icons.Outlined.Lan),
    SettingsCategory("about", "About", "Version, libraries and reset", Icons.Outlined.Info),
)

@Composable
private fun localizedSettingsCategories(): List<SettingsCategory> = listOf(
    SettingsCategory("general", stringResource(R.string.settings_category_general), stringResource(R.string.settings_category_general_summary), Icons.Outlined.Palette),
    SettingsCategory("content", stringResource(R.string.settings_category_content), stringResource(R.string.settings_category_content_summary), Icons.Outlined.Visibility),
    SettingsCategory("player", stringResource(R.string.settings_category_player), stringResource(R.string.settings_category_player_summary), Icons.Outlined.PlayCircle),
    SettingsCategory("gestures", stringResource(R.string.settings_category_gestures), stringResource(R.string.settings_category_gestures_summary), Icons.Outlined.SwipeVertical),
    SettingsCategory("captions", stringResource(R.string.settings_category_captions), stringResource(R.string.settings_category_captions_summary), Icons.Outlined.ClosedCaption),
    SettingsCategory("shorts", stringResource(R.string.settings_category_shorts), stringResource(R.string.settings_category_shorts_summary), com.valortube.android.ui.icons.AppIcons.ShortsOutlined),
    SettingsCategory("sponsorblock", stringResource(R.string.settings_category_sponsorblock), stringResource(R.string.settings_category_sponsorblock_summary), Icons.Outlined.Block),
    SettingsCategory("ryd", stringResource(R.string.settings_category_ryd), stringResource(R.string.settings_category_ryd_summary), Icons.Outlined.ThumbDown),
    SettingsCategory("dearrow", stringResource(R.string.settings_category_dearrow), stringResource(R.string.settings_category_dearrow_summary), Icons.Outlined.Title),
    SettingsCategory("downloads", stringResource(R.string.settings_category_downloads), stringResource(R.string.settings_category_downloads_summary), Icons.Outlined.Download),
    SettingsCategory("privacy", stringResource(R.string.settings_category_privacy), stringResource(R.string.settings_category_privacy_summary), Icons.Outlined.PrivacyTip),
    SettingsCategory("backup", stringResource(R.string.settings_category_backup), stringResource(R.string.settings_category_backup_summary), Icons.Outlined.FileUpload),
    SettingsCategory("network", stringResource(R.string.settings_category_network), stringResource(R.string.settings_category_network_summary), Icons.Outlined.Lan),
    SettingsCategory("about", stringResource(R.string.settings_category_about), stringResource(R.string.settings_category_about_summary), Icons.Outlined.Info),
)

private val QUALITIES = listOf(0 to "Auto", 2160 to "2160p (4K)", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p", 240 to "240p", 144 to "144p")
private val DL_QUALITIES = listOf(2160 to "2160p (4K)", 1440 to "1440p", 1080 to "1080p", 720 to "720p", 480 to "480p", 360 to "360p")
private val LANGUAGES = listOf(
    "" to "", "en" to "English", "es" to "Español", "fr" to "Français", "de" to "Deutsch", "it" to "Italiano",
    "pt" to "Português", "ru" to "Русский", "uk" to "Українська", "pl" to "Polski", "nl" to "Nederlands", "tr" to "Türkçe",
    "ar" to "العربية", "hi" to "हिन्दी", "ja" to "日本語", "ko" to "한국어", "zh-CN" to "中文 (简体)", "zh-TW" to "中文 (繁體)",
    "id" to "Bahasa Indonesia", "vi" to "Tiếng Việt", "th" to "ไทย",
)
private val REGION_CODES = listOf(
    "", "US", "GB", "IN", "CA", "AU", "DE", "FR", "ES", "IT", "NL", "PL", "SE", "BR", "MX",
    "AR", "JP", "KR", "TW", "RU", "UA", "TR", "ID", "PH", "VN", "TH", "EG", "SA", "ZA", "NG",
)

/** What a settings page needs to change things. */
class SettingsEnv(
    val c: AppContainer,
    val actions: AppActions,
    val scope: CoroutineScope,
    val context: Context,
    val pickImport: () -> Unit,
    val pickRestore: () -> Unit,
    val export: (ExportKind) -> Unit,
) {
    fun <T> set(key: Preferences.Key<T>, value: T) { scope.launch { c.settings.set(key, value) } }
    fun copy(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) actions.toast("$label copied")
    }
}

enum class ExportKind(val fileName: String, val mime: String) {
    NewPipe("newpipe_subscriptions.json", "application/json"),
    Opml("subscriptions.opml", "text/x-opml"),
    Takeout("subscriptions.csv", "text/csv"),
    Full("streamtube_backup.json", "application/json"),
}

private fun qualityIndex(list: List<Pair<Int, String>>, v: Int) = list.indexOfFirst { it.first == v }.coerceAtLeast(0)
private fun <T> idx(list: List<Pair<T, *>>, v: T) = list.indexOfFirst { it.first == v }.coerceAtLeast(0)

/** Settings items of one category, built from the current settings. */
fun categoryItems(key: String, s: AppSettings, env: SettingsEnv): List<PrefItem> = when (key) {
    "general" -> generalItems(s, env)
    "content" -> contentItems(s, env)
    "player" -> playerItems(s, env)
    "gestures" -> gestureItems(s, env)
    "captions" -> captionItems(s, env)
    "shorts" -> shortsItems(s, env)
    "sponsorblock" -> sponsorBlockItems(s, env)
    "ryd" -> rydItems(s, env)
    "dearrow" -> deArrowItems(s, env)
    "downloads" -> downloadItems(s, env)
    "privacy" -> privacyItems(s, env)
    "backup" -> backupItems(env)
    "network" -> networkItems(s, env)
    "about" -> aboutItems(s, env)
    else -> emptyList()
}

private fun generalItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val context = e.context
    val appLocale = context.resources.configuration.locales[0]
    val themes = listOf("system" to R.string.settings_theme_system, "light" to R.string.settings_theme_light, "dark" to R.string.settings_theme_dark)
    val starts = listOf("home" to R.string.nav_home, "shorts" to R.string.nav_shorts, "subscriptions" to R.string.nav_subs, "library" to R.string.nav_you)
    val columns = listOf(context.getString(R.string.settings_automatic)) + (1..4).map {
        context.resources.getQuantityString(R.plurals.settings_column_count, it, it)
    }
    val accents = ACCENTS
    val accentTitle = context.getString(R.string.settings_accent)
    val accentSummary = if (s.dynamicColor) context.getString(R.string.settings_accent_wallpaper)
        else accents.firstOrNull { it.first == s.accent }?.second ?: context.getString(R.string.settings_accent_custom)
    return listOf(
        PrefItem.Group(context.getString(R.string.settings_group_appearance)),
        PrefItem.Choice(
            context.getString(R.string.settings_theme), themes.map { context.getString(it.second) },
            idx(themes, s.theme), icon = Icons.Outlined.DarkMode,
        ) { e.set(K.theme, themes[it].first) },
        PrefItem.Toggle(
            context.getString(R.string.settings_amoled), context.getString(R.string.settings_amoled_on), context.getString(R.string.settings_amoled_off),
            s.amoled, enabled = s.theme != "light", icon = Icons.Outlined.Contrast,
        ) { e.set(K.amoled, it) },
        PrefItem.Toggle(
            context.getString(R.string.settings_dynamic_color), context.getString(R.string.settings_dynamic_color_on), context.getString(R.string.settings_dynamic_color_off),
            s.dynamicColor, enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S, icon = Icons.Outlined.Wallpaper,
        ) { e.set(K.dynamicColor, it) },
        PrefItem.Custom(accentTitle, "$accentSummary ${accents.joinToString(" ") { it.second }}") {
            AccentPicker(accentTitle, accentSummary, accents, s.accent, enabled = !s.dynamicColor) { e.set(K.accent, it) }
        },
        PrefItem.Toggle(
            context.getString(R.string.settings_rounded), context.getString(R.string.settings_rounded_on), context.getString(R.string.settings_rounded_off),
            s.roundedThumbnails, icon = Icons.Outlined.RoundedCorner,
        ) { e.set(K.roundedThumbnails, it) },
        PrefItem.Group(context.getString(R.string.settings_group_layout)),
        PrefItem.Choice(
            context.getString(R.string.settings_start_page), starts.map { context.getString(it.second) },
            idx(starts, s.startPage), description = context.getString(R.string.settings_start_page_summary), icon = Icons.Outlined.Home,
        ) { e.set(K.startPage, starts[it].first) },
        PrefItem.Choice(
            "Form factor",
            listOf("Automatic", "Phone", "Android TV", "Car box"),
            idx(listOf("auto" to "Automatic", "phone" to "Phone", "tv" to "Android TV", "car" to "Car box"), s.formFactorOverride),
            description = "Automatic detects phone, TV or car box. Override it if a TV or car box uses the wrong layout.",
        ) { e.set(K.formFactorOverride, listOf("auto", "phone", "tv", "car")[it]) },
        PrefItem.Choice(
            context.getString(R.string.settings_grid_columns), columns, s.gridColumns.takeIf { it in columns.indices } ?: 0,
            description = context.getString(R.string.settings_grid_columns_summary), icon = Icons.Outlined.GridView,
        ) { e.set(K.gridColumns, it) },
        PrefItem.Toggle(
            context.getString(R.string.settings_nav_labels), context.getString(R.string.settings_nav_labels_on), context.getString(R.string.settings_nav_labels_off),
            s.showNavLabels, icon = Icons.AutoMirrored.Outlined.Label,
        ) { e.set(K.showNavLabels, it) },
        PrefItem.Group(context.getString(R.string.settings_language_group)),
        PrefItem.Action(
            context.getString(R.string.settings_app_language),
            context.getString(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) R.string.settings_app_language_picker else R.string.settings_app_language_system),
            icon = Icons.Outlined.Translate,
            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val uri = Uri.fromParts("package", context.packageName, null)
                try {
                    context.startActivity(Intent(Settings.ACTION_APP_LOCALE_SETTINGS, uri))
                } catch (_: ActivityNotFoundException) {
                    e.actions.toast(context.getString(R.string.settings_app_language_unavailable))
                }
            }
        },
        PrefItem.Choice(
            context.getString(R.string.settings_youtube_language),
            LANGUAGES.map { (code, _) ->
                if (code.isEmpty()) context.getString(R.string.settings_device_language)
                else Locale.forLanguageTag(code).getDisplayName(appLocale)
            },
            idx(LANGUAGES, s.contentLanguage), description = context.getString(R.string.settings_youtube_language_summary),
            icon = Icons.Outlined.Translate,
        ) { e.set(K.contentLanguage, LANGUAGES[it].first) },
        PrefItem.Choice(
            context.getString(R.string.settings_region),
            REGION_CODES.map { code ->
                if (code.isEmpty()) context.getString(R.string.settings_automatic)
                else Locale.Builder().setRegion(code).build().getDisplayCountry(appLocale)
            },
            REGION_CODES.indexOf(s.region).coerceAtLeast(0), description = context.getString(R.string.settings_region_summary),
            icon = Icons.Outlined.Public,
        ) { e.set(K.region, REGION_CODES[it]) },
    )
}

private fun contentItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val feeds = listOf("foryou" to "For you", "subscriptions" to "Subscriptions only")
    return listOf(
        PrefItem.Group(e.context.getString(R.string.nav_home)),
        PrefItem.Choice(
            "Home feed", feeds.map { it.second }, idx(feeds, s.homeFeed),
            optionDescriptions = listOf("Related to what you watch, mixed with new uploads from subscriptions", "Only the latest videos from channels you follow"),
        ) { e.set(K.homeFeed, feeds[it].first) },
        PrefItem.Toggle("Hide Explore chips", "Home shows only All and Recently uploaded", "Home shows Gaming, Music, Podcasts, Live and Movies", s.hideExplore) { e.set(K.hideExplore, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_hidden_videos)),
        PrefItem.Toggle("Hide Shorts", "Shorts are hidden from feeds, search and the Shorts shelf", "Shorts are shown", s.hideShorts) { e.set(K.hideShorts, it) },
        PrefItem.Toggle("Hide Shorts button", "The Shorts tab is removed from the navigation bar", "The Shorts tab is shown", s.hideShortsNavButton) { e.set(K.hideShortsNavButton, it) },
        PrefItem.Toggle("Hide live streams", "Live streams are hidden from feeds", "Live streams are shown", s.hideLive) { e.set(K.hideLive, it) },
        PrefItem.Toggle("Hide upcoming / premieres", "Scheduled videos are hidden", "Scheduled videos are shown", s.hideUpcoming) { e.set(K.hideUpcoming, it) },
        PrefItem.Toggle("Hide watched videos", "Videos in your history are hidden from feeds", "Watched videos show a progress bar", s.hideWatched) { e.set(K.hideWatched, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_video_details)),
        PrefItem.Toggle("Hide channel avatars", "Feeds show no channel pictures", "Channel pictures are shown", s.hideChannelAvatars) { e.set(K.hideChannelAvatars, it) },
        PrefItem.Toggle("Hide view counts", "View counts are hidden", "View counts are shown", s.hideViewCounts) { e.set(K.hideViewCounts, it) },
        PrefItem.Toggle("Hide subscriber counts", "Subscriber counts are hidden", "Subscriber counts are shown", s.hideSubscriberCounts) { e.set(K.hideSubscriberCounts, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_watch_page)),
        PrefItem.Toggle("Hide comments", "The comments section is hidden", "Comments are shown", s.hideComments) { e.set(K.hideComments, it) },
        PrefItem.Toggle("Hide related videos", "No suggestions under the video", "Related videos are shown", s.hideRelated) { e.set(K.hideRelated, it) },
        PrefItem.Toggle("Hide description", "The description box is hidden", "The description box is shown", s.hideDescription) { e.set(K.hideDescription, it) },
        PrefItem.Toggle("Hide chapters", "Chapters are hidden from the page and the seek bar", "Chapters are shown", s.hideChapters) { e.set(K.hideChapters, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_filters)),
        PrefItem.Custom("Blocked keywords", s.blockedKeywords.joinToString(" ")) { BlockedKeywords(s, e) },
        PrefItem.Custom("Blocked channels", "unblock") { BlockedChannels(e) },
        PrefItem.Action(
            "Videos marked Not interested",
            if (s.notInterested.isEmpty()) "None" else "${s.notInterested.size} hidden from your feeds. Tap to show them again.",
            Icons.Outlined.RestartAlt,
        ) {
            if (s.notInterested.isNotEmpty()) { e.set(K.notInterested, emptySet()); e.actions.toast("Those videos can show up in your feeds again") }
        },
    )
}

private fun playerItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val codecs = listOf("auto" to "Automatic", "av1" to "AV1", "vp9" to "VP9", "h264" to "H.264 (AVC)")
    val timeouts = listOf(2, 3, 4, 5, 8)
    val miniPlayers = listOf("classic" to "Docked bar (Classic)", "youtube" to "Floating window (YouTube)")
    return listOf(
        PrefItem.Group(e.context.getString(R.string.settings_group_quality)),
        PrefItem.Choice("Default quality on Wi-Fi", QUALITIES.map { it.second }, qualityIndex(QUALITIES, s.qualityWifi), description = "Maximum resolution to start videos at.") { e.set(K.qualityWifi, QUALITIES[it].first) },
        PrefItem.Choice("Default quality on mobile data", QUALITIES.map { it.second }, qualityIndex(QUALITIES, s.qualityMobile)) { e.set(K.qualityMobile, QUALITIES[it].first) },
        PrefItem.Toggle("Remember last quality", "The quality you pick becomes the default", "Each video starts at the default quality", s.rememberQuality) { e.set(K.rememberQuality, it) },
        PrefItem.Choice(
            "Preferred codec", codecs.map { it.second }, idx(codecs, s.preferredCodec),
            optionDescriptions = listOf("Picks what your device decodes best", "Best quality per bit; needs hardware support for smooth playback", "Widely supported, up to 4K", "Most compatible, max 1080p, least battery use"),
        ) { e.set(K.preferredCodec, codecs[it].first) },
        PrefItem.Group(e.context.getString(R.string.settings_group_playback)),
        floatChoice("Default speed", SPEEDS, s.defaultSpeed, { Format.speed(it) }) { e.set(K.defaultSpeed, it) },
        PrefItem.Toggle("Remember speed per channel", "Each channel keeps the speed you last used", "Every video starts at the default speed", s.rememberSpeedPerChannel) { e.set(K.rememberSpeedPerChannel, it) },
        PrefItem.Toggle("Autoplay next video", "The next video in the queue or Up next plays", "Playback stops at the end", s.autoplayNext) { e.set(K.autoplayNext, it) },
        PrefItem.Toggle("End screen cards", "The creator's suggested videos and channel show over the last seconds", "End screen cards are hidden", s.showEndScreens) { e.set(K.showEndScreens, it) },
        PrefItem.Toggle("Loop videos by default", "Videos repeat", "Videos play once", s.loop) { e.set(K.loop, it) },
        PrefItem.Toggle("Resume where you left off", "Videos continue from where you stopped", "Videos start from the beginning", s.resumePlayback) { e.set(K.resumePlayback, it) },
        PrefItem.Toggle("Audio only by default", "Videos start as audio, saving data", "Videos start with picture", s.audioOnly) { e.set(K.audioOnly, it) },
        PrefItem.Toggle("Force original audio", "Plays the original language instead of auto-dubbed tracks", "Uses the dubbed track matching your language when available", s.forceOriginalAudio) { e.set(K.forceOriginalAudio, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_background_pip)),
        PrefItem.Toggle("Background play", "Keeps playing with the screen off or in other apps", "Pauses when you leave the app", s.backgroundPlay) { e.set(K.backgroundPlay, it) },
        PrefItem.Toggle("Picture-in-picture", "Leaving the app during playback opens a small window", "Leaving the app doesn't open a window", s.autoPip) { e.set(K.autoPip, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_player_layout)),
        PrefItem.Choice(
            "Mini player style", miniPlayers.map { it.second }, idx(miniPlayers, s.miniPlayerStyle),
            optionDescriptions = listOf("A full-width bar above the tabs, with title and buttons", "A small video you can drag, pinch to resize and tuck into the screen edge, like the YouTube app"),
        ) { e.set(K.miniPlayerStyle, miniPlayers[it].first) },
        PrefItem.Toggle("Rotate to fullscreen", "Turning the phone sideways opens fullscreen", "Fullscreen opens only from its button", s.rotateToFullscreen) { e.set(K.rotateToFullscreen, it) },
        PrefItem.Choice("Hide controls after", timeouts.map { "$it seconds" }, timeouts.indexOf(s.controlsTimeoutSec).coerceAtLeast(0)) { e.set(K.controlsTimeoutSec, timeouts[it]) },
        PrefItem.Toggle("Show video title in player", "The title shows in the top corner of the player", "The player shows no title", s.showTitleInPlayer) { e.set(K.showTitleInPlayer, it) },
        PrefItem.Toggle("Seek bar preview thumbnails", "Dragging the seek bar shows a preview frame", "Dragging shows only the time", s.seekbarThumbnails) { e.set(K.seekbarThumbnails, it) },
        PrefItem.Toggle("Progress line when controls are hidden", "A thin line stays along the bottom of the video", "The line hides with the controls", s.progressWhenHidden) { e.set(K.progressWhenHidden, it) },
        PrefItem.Toggle("Chapters on the seek bar", "The seek bar is split at chapters", "The seek bar is one line", s.seekbarChapters) { e.set(K.seekbarChapters, it) },
        PrefItem.Toggle("Hide extra player buttons", "Like, dislike, comments, save, share and More videos are hidden in fullscreen", "The extra buttons show under the fullscreen seek bar", s.hidePlayerActions) { e.set(K.hidePlayerActions, it) },
    )
}

private fun gestureItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val seeks = listOf(5, 10, 15, 20, 30)
    return listOf(
        PrefItem.Group(e.context.getString(R.string.settings_group_taps)),
        PrefItem.Choice("Double-tap to seek", seeks.map { "$it seconds" }, seeks.indexOf(s.doubleTapSeekSec).coerceAtLeast(0), description = "Double-tap the left or right side of the player to jump back or ahead. Tap again to add more.") { e.set(K.doubleTapSeekSec, seeks[it]) },
        PrefItem.Toggle("Hold for speed", "Touch and hold the player to play faster", "Holding does nothing", s.holdForSpeed) { e.set(K.holdForSpeed, it) },
        floatChoice("Hold speed", HOLD_SPEEDS, s.holdSpeed, { Format.speed(it) }, enabled = s.holdForSpeed) { e.set(K.holdSpeed, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_swipe_controls)),
        PrefItem.Toggle("Swipe for brightness", "Swipe up or down on the left side to change brightness", "Swiping on the left side does nothing", s.swipeBrightness) { e.set(K.swipeBrightness, it) },
        PrefItem.Toggle("Swipe for volume", "Swipe up or down on the right side to change volume", "Swiping on the right side does nothing", s.swipeVolume) { e.set(K.swipeVolume, it) },
        PrefItem.Toggle("Swipe down to exit fullscreen", "Swiping down in the middle minimizes to the mini player", "Use the button to leave fullscreen", s.swipeToDismissFullscreen) { e.set(K.swipeToDismissFullscreen, it) },
    )
}

private fun captionItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Captions on by default", "Captions turn on when a video has them", "Turn captions on from the player", s.captionsByDefault) { e.set(K.captionsByDefault, it) },
    PrefItem.Choice("Preferred language", LANGUAGES.map { if (it.first.isEmpty()) "Same as the app" else it.second }, idx(LANGUAGES, s.captionLanguage), description = "Used when captions turn on automatically. Auto-generated captions are used if no others exist.") { e.set(K.captionLanguage, LANGUAGES[it].first) },
    floatChoice("Caption size", CAPTION_SIZES, s.captionScale, { if (it == 1f) "100% (default)" else "${(it * 100).toInt()}%" }) { e.set(K.captionScale, it) },
    PrefItem.Choice("Caption alignment", CAPTION_ALIGNS.map { it.replaceFirstChar(Char::uppercase) }, CAPTION_ALIGNS.indexOf(s.captionAlign).coerceAtLeast(0), description = "Where captions sit on the video.") { e.set(K.captionAlign, CAPTION_ALIGNS[it]) },
    PrefItem.Toggle("Caption background", "Captions sit on a dark box", "Captions have an outline and no box", s.captionBackground) { e.set(K.captionBackground, it) },
    PrefItem.Custom("Preview", "") { CaptionPreview(s) },
)

private fun shortsItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Play next automatically", "The next Short plays when one ends", "Shorts loop until you swipe", s.shortsAutoAdvance) { e.set(K.shortsAutoAdvance, it) },
    PrefItem.Toggle("Full screen Shorts", "The navigation bar and system bars hide while you watch Shorts; go back to leave", "The navigation bar stays below Shorts", s.shortsFullscreen) { e.set(K.shortsFullscreen, it) },
    PrefItem.Toggle("Open Shorts in the regular player", "Shorts open like normal videos, with the seek bar and settings", "Shorts open in the vertical Shorts player", s.shortsInRegularPlayer) { e.set(K.shortsInRegularPlayer, it) },
    PrefItem.Toggle("Dislikes on Shorts", "Return YouTube Dislike counts show on Shorts", "Shorts show no dislike count", s.rydShorts, enabled = s.rydEnabled) { e.set(K.rydShorts, it) },
    PrefItem.Toggle("Hide Shorts", "Shorts are hidden from feeds and search", "Shorts are shown", s.hideShorts) { e.set(K.hideShorts, it) },
)

private fun sponsorBlockItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val actions = SegmentAction.entries
    val mins = listOf(0f, 1f, 2f, 3f, 5f, 10f)
    val items = mutableListOf<PrefItem>(
        PrefItem.Toggle("Enable SponsorBlock", "Segments are skipped or shown as you choose below", "SponsorBlock is off", s.sbEnabled) { e.set(K.sbEnabled, it) },
        PrefItem.Custom("About SponsorBlock", "crowdsourced") {
            Text(
                "SponsorBlock is a crowdsourced database of sponsor segments, intros and other parts of videos you may want to skip. Videos are looked up by a short hash prefix, so the server never learns what you watch.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        },
        PrefItem.Group(e.context.getString(R.string.settings_group_segments)),
    )
    SbCategory.entries.forEach { cat ->
        items += PrefItem.Choice(
            e.context.getString(cat.labelRes()), actions.map { e.context.getString(it.labelRes()) }, actions.indexOf(s.sbAction(cat)),
            summary = e.context.getString(s.sbAction(cat).labelRes()), description = e.context.getString(cat.descriptionRes()), enabled = s.sbEnabled,
            leading = Color(cat.color),
        ) { e.scope.launch { e.c.settings.setSbAction(cat, actions[it]) } }
    }
    items += listOf(
        PrefItem.Group(e.context.getString(R.string.settings_group_behavior)),
        PrefItem.Toggle("Show skip notifications", "A message with Undo appears after a skip", "Segments are skipped silently", s.sbShowToast, enabled = s.sbEnabled) { e.set(K.sbShowToast, it) },
        PrefItem.Choice("Minimum segment duration", mins.map { if (it == 0f) "No minimum" else "${it.toInt()} seconds" }, mins.indexOf(s.sbMinDuration).coerceAtLeast(0), description = "Shorter segments are ignored.", enabled = s.sbEnabled) { e.set(K.sbMinDuration, mins[it]) },
        PrefItem.Group(e.context.getString(R.string.settings_group_contributions)),
        PrefItem.Custom("Your SponsorBlock stats", "stats time saved") { SponsorBlockStats(s, e) },
        PrefItem.Action("Private user ID", "Tap to copy. Keep it secret: it lets anyone submit as you.", Icons.Outlined.ContentCopy) { e.copy("Private ID", s.sbUserId) },
        PrefItem.Input("Change private user ID", "", "Paste an ID from another device to keep your stats", "At least 30 characters") { v ->
            if (v.length >= 30) e.set(K.sbUserId, v) else e.actions.toast("A private ID has at least 30 characters")
        },
        PrefItem.Action("Generate a new ID", "Starts fresh stats", Icons.Outlined.Refresh, confirm = "Your current ID will be replaced. Copy it first if you want to keep your stats.") {
            e.set(K.sbUserId, SponsorBlock.newUserId()); e.actions.toast("New SponsorBlock ID created")
        },
        PrefItem.Input("Server", s.sbServer, s.sbServer, "https://sponsor.ajay.app") { v -> e.set(K.sbServer, v.ifBlank { AppSettings().sbServer }.trimEnd('/')) },
    )
    return items
}

private fun rydItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("Show dislikes", "Dislike counts appear next to the dislike button", "Dislike counts are hidden", s.rydEnabled) { e.set(K.rydEnabled, it) },
    PrefItem.Toggle("Show as percentage", "Dislikes show as a percentage of votes", "Dislikes show as a number", s.rydPercentage, enabled = s.rydEnabled) { e.set(K.rydPercentage, it) },
    PrefItem.Toggle("Dislikes on Shorts", "Shorts show dislike counts", "Shorts show no dislike count", s.rydShorts, enabled = s.rydEnabled) { e.set(K.rydShorts, it) },
    PrefItem.Custom("About", "returnyoutubedislike.com") {
        Text(
            "Dislike counts come from returnyoutubedislikeapi.com. They're estimated from archived data and extension users' votes, so they aren't exact.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        )
    },
)

private fun deArrowItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Toggle("DeArrow titles", "Clickbait titles are replaced with community ones", "Original video titles", s.daTitles) { e.set(K.daTitles, it) },
    PrefItem.Toggle("DeArrow thumbnails", "Thumbnails are replaced with a frame from the video", "Original thumbnails", s.daThumbnails) { e.set(K.daThumbnails, it) },
    PrefItem.Group(e.context.getString(R.string.settings_group_servers)),
    PrefItem.Input("API server", s.daServer, s.daServer, "https://sponsor.ajay.app") { e.set(K.daServer, it.ifBlank { AppSettings().daServer }.trimEnd('/')) },
    PrefItem.Input("Thumbnail server", s.daThumbServer, s.daThumbServer, "https://dearrow-thumb.ajay.app") { e.set(K.daThumbServer, it.ifBlank { AppSettings().daThumbServer }.trimEnd('/')) },
)

private fun downloadItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Choice("Default quality", DL_QUALITIES.map { it.second }, qualityIndex(DL_QUALITIES, s.dlQuality), description = "Video and audio are downloaded separately and joined into one MP4.") { e.set(K.dlQuality, DL_QUALITIES[it].first) },
    PrefItem.Toggle("Audio only by default", "Downloads save just the audio (M4A)", "Downloads save video with audio", s.dlAudioOnly) { e.set(K.dlAudioOnly, it) },
    PrefItem.Toggle("Download on Wi-Fi only", "Downloads wait for an unmetered network", "Downloads use any network", s.dlWifiOnly) { e.set(K.dlWifiOnly, it) },
    PrefItem.Toggle(
        "Save to Downloads folder", "Files go to Download/Valor Tube, visible to other apps", "Files stay private to Valor Tube",
        s.dlPublicFolder, enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
    ) { e.set(K.dlPublicFolder, it) },
    PrefItem.Action("Open downloads", null, Icons.AutoMirrored.Outlined.ArrowForward) { e.actions.openDownloads() },
)

private fun privacyItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Group(e.context.getString(R.string.settings_group_watch_history)),
    PrefItem.Toggle("Save watch history", "Kept on this device, and in your YouTube history when signed in with the TV code", "Watch history is paused", s.saveWatchHistory) { e.set(K.saveWatchHistory, it) },
    PrefItem.Action("Clear watch history", "Removes every watched video and resume position", Icons.Outlined.DeleteOutline, destructive = true, confirm = "All watch history will be deleted. This can't be undone.") {
        e.scope.launch { e.c.library.clearHistory(); e.actions.toast("Watch history cleared") }
    },
    PrefItem.Group(e.context.getString(R.string.settings_group_search_history)),
    PrefItem.Toggle("Save search history", "Searches are suggested again later", "Searches aren't saved", s.saveSearchHistory) { e.set(K.saveSearchHistory, it) },
    PrefItem.Action("Clear search history", null, Icons.Outlined.DeleteOutline, destructive = true, confirm = "All saved searches will be deleted.") {
        e.scope.launch { e.c.library.clearSearches(); e.actions.toast("Search history cleared") }
    },
    PrefItem.Custom("Privacy", "account google") {
        Text(
            "Valor Tube has no account. Everything (subscriptions, history, playlists) stays on this device. Video pages are fetched straight from YouTube; SponsorBlock and DeArrow use hash prefixes so they don't learn what you watch.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
        )
    },
)

private fun backupItems(e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Group(e.context.getString(R.string.settings_group_import)),
    PrefItem.Action("Import subscriptions", "Google Takeout CSV, NewPipe JSON, FreeTube, OPML or a Valor Tube backup", Icons.Outlined.FileDownload) { e.pickImport() },
    PrefItem.Action("Restore full backup", "Subscriptions, history, playlists and settings", Icons.Outlined.RestartAlt) { e.pickRestore() },
    PrefItem.Group(e.context.getString(R.string.settings_group_export)),
    PrefItem.Action("Export subscriptions (NewPipe JSON)", "Works with NewPipe, LibreTube, Tubular and others", Icons.Outlined.FileUpload) { e.export(ExportKind.NewPipe) },
    PrefItem.Action("Export subscriptions (OPML)", "For RSS readers", Icons.Outlined.FileUpload) { e.export(ExportKind.Opml) },
    PrefItem.Action("Export subscriptions (YouTube CSV)", "The format of Google Takeout", Icons.Outlined.FileUpload) { e.export(ExportKind.Takeout) },
    PrefItem.Action("Export full backup", "Everything Valor Tube stores, in one file", Icons.Outlined.FileUpload) { e.export(ExportKind.Full) },
)

private fun networkItems(s: AppSettings, e: SettingsEnv): List<PrefItem> {
    val types = listOf("none" to "No proxy", "http" to "HTTP", "socks" to "SOCKS5")
    return listOf(
        PrefItem.Toggle("Use IPv4 only", "New requests use IPv4. Turn off if YouTube flags your IPv4 address", "IPv4 and IPv6 are used", s.ipv4Only) { e.set(K.ipv4Only, it) },
        PrefItem.Group(e.context.getString(R.string.settings_group_proxy)),
        PrefItem.Choice("Proxy type", types.map { it.second }, idx(types, s.proxyType)) { e.set(K.proxyType, types[it].first) },
        PrefItem.Input("Host", s.proxyHost, s.proxyHost.ifBlank { "Not set" }, "127.0.0.1", enabled = s.proxyType != "none") { e.set(K.proxyHost, it) },
        PrefItem.Input("Port", if (s.proxyPort > 0) s.proxyPort.toString() else "", if (s.proxyPort > 0) s.proxyPort.toString() else "Not set", "8080", numeric = true, enabled = s.proxyType != "none") {
            e.set(K.proxyPort, it.toIntOrNull()?.coerceIn(0, 65535) ?: 0)
        },
    )
}

private fun aboutItems(s: AppSettings, e: SettingsEnv): List<PrefItem> = listOf(
    PrefItem.Custom("Valor Tube", "version") { AboutHeader() },
    PrefItem.Group(e.context.getString(R.string.settings_group_updates)),
    PrefItem.Custom("App updates", "check update") { UpdateStatusRow(e) },
    PrefItem.Toggle("Check for updates at startup", "Prompts when a new Android APK is released", "Check manually from About", s.checkUpdates) { e.set(K.checkUpdates, it) },
    PrefItem.Toggle("Delete APK after installation", "Removes downloaded update APKs to save storage space", "Downloaded APKs are kept", s.deleteApkAfterInstall) { e.set(K.deleteApkAfterInstall, it) },
    PrefItem.Group(e.context.getString(R.string.settings_group_built_with)),
    PrefItem.Action("NewPipe Extractor", "Reads YouTube without the official API (GPLv3)") { e.actions.openUrl("https://github.com/TeamNewPipe/NewPipeExtractor") },
    PrefItem.Action("SponsorBlock", "sponsor.ajay.app") { e.actions.openUrl("https://sponsor.ajay.app") },
    PrefItem.Action("Return YouTube Dislike", "returnyoutubedislike.com") { e.actions.openUrl("https://returnyoutubedislike.com") },
    PrefItem.Action("DeArrow", "dearrow.ajay.app") { e.actions.openUrl("https://dearrow.ajay.app") },
    PrefItem.Action("Jetpack Compose, Media3 (ExoPlayer), Room, Coil, OkHttp", "Apache License 2.0") {},
    PrefItem.Group(e.context.getString(R.string.settings_group_reset)),
    PrefItem.Action("Reset all settings", "Subscriptions, history and playlists are kept", Icons.Outlined.RestartAlt, destructive = true, confirm = "Every setting goes back to its default. Your subscriptions, history and playlists are kept.") {
        e.scope.launch {
            val id = e.c.settings.current.sbUserId
            e.c.settings.resetAll()
            e.c.settings.set(K.sbUserId, id)
            e.actions.toast("Settings reset")
        }
    },
)

// ------------------------------------------------------------------ custom rows

@Composable
private fun AboutHeader() {
    Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppLogo()
        Spacer(Modifier.height(10.dp))
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        Text("A private YouTube client. No ads, no account, no tracking.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun UpdateStatusRow(e: SettingsEnv) {
    val state by e.c.updater.state.collectAsState()
    UpdateStatusRow(state, onCheck = { e.c.updater.checkForUpdate(manual = true) }, onUpdate = { e.c.updater.openDialog() })
}

@Composable
internal fun UpdateStatusRow(state: com.valortube.android.data.update.UpdateState, onCheck: () -> Unit, onUpdate: () -> Unit) {
    val idleText = "Check GitHub Releases for a newer APK"
    val currentText = "You have the latest version (${BuildConfig.VERSION_NAME})"
    val subtitle = when (val st = state) {
        com.valortube.android.data.update.UpdateState.Idle -> idleText
        com.valortube.android.data.update.UpdateState.Checking -> "Checking…"
        com.valortube.android.data.update.UpdateState.UpToDate -> currentText
        is com.valortube.android.data.update.UpdateState.Available -> "Version ${st.release.version} is available"
        is com.valortube.android.data.update.UpdateState.Downloading -> "Downloading… ${(st.progress * 100).toInt()}%"
        is com.valortube.android.data.update.UpdateState.ReadyToInstall -> "Version ${st.release.version} ready to install"
        is com.valortube.android.data.update.UpdateState.Error -> st.message
    }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelLarge
    val padding = ButtonDefaults.TextButtonContentPadding
    val slotWidth = with(LocalDensity.current) {
        maxOf(measurer.measure("Check", labelStyle).size.width, measurer.measure("Update", labelStyle).size.width).toDp()
    } + padding.calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr) + padding.calculateRightPadding(androidx.compose.ui.unit.LayoutDirection.Ltr)
    val actionSlot = Modifier.width(maxOf(ButtonDefaults.MinWidth, slotWidth))
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Updates", style = MaterialTheme.typography.bodyLarge)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val style = MaterialTheme.typography.bodyMedium
                // Reserve only the lines the resting status needs at this width and font scale.
                val lines = maxOf(
                    measurer.measure(idleText, style, constraints = constraints).lineCount,
                    measurer.measure(currentText, style, constraints = constraints).lineCount,
                )
                Text(subtitle, minLines = lines, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        when (val st = state) {
            is com.valortube.android.data.update.UpdateState.Available,
            is com.valortube.android.data.update.UpdateState.ReadyToInstall -> {
                TextButton(onClick = onUpdate, modifier = actionSlot) { Text("Update") }
            }
            com.valortube.android.data.update.UpdateState.Checking,
            is com.valortube.android.data.update.UpdateState.Downloading -> {
                Box(actionSlot.height(48.dp), contentAlignment = Alignment.Center) {
                    Spinner(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
            else -> {
                TextButton(onClick = onCheck, modifier = actionSlot) { Text("Check") }
            }
        }
    }
}

@Composable
private fun CaptionPreview(s: AppSettings) {
    val align = com.valortube.android.ui.screens.watch.normalizeCaptionAlign(s.captionAlign)
    Box(
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF3A4A5A), Color(0xFF1B2530)))),
        contentAlignment = when (align) {
            "left" -> Alignment.BottomStart
            "right" -> Alignment.BottomEnd
            else -> Alignment.BottomCenter
        },
    ) {
        Text(
            "Captions look like this",
            color = Color.White,
            fontSize = MaterialTheme.typography.bodyLarge.fontSize * s.captionScale,
            textAlign = when (align) {
                "left" -> androidx.compose.ui.text.style.TextAlign.Start
                "right" -> androidx.compose.ui.text.style.TextAlign.End
                else -> androidx.compose.ui.text.style.TextAlign.Center
            },
            style = if (s.captionBackground) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyLarge.copy(
                shadow = androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 6f),
            ),
            modifier = Modifier.padding(bottom = 14.dp)
                .then(if (s.captionBackground) Modifier.background(Color.Black.copy(alpha = 0.75f)).padding(horizontal = 6.dp, vertical = 2.dp) else Modifier),
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BlockedKeywords(s: AppSettings, e: SettingsEnv) {
    var text by rememberSaveable { mutableStateOf("") }
    val isTv = LocalFormFactor.current == FormFactor.Tv
    val focusManager = LocalFocusManager.current
    fun add() {
        val k = text.trim()
        if (k.isNotEmpty()) e.set(K.blockedKeywords, s.blockedKeywords + k)
        text = ""
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text("Blocked keywords", style = MaterialTheme.typography.bodyLarge)
        Text("Videos whose title or channel contains one of these are hidden.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            text, { text = it }, singleLine = true, placeholder = { Text("Add a keyword") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { TextButton(onClick = { add() }, enabled = text.isNotBlank()) { Text("Add") } },
            modifier = Modifier.fillMaxWidth().then(
                if (isTv) {
                    Modifier.onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.key) {
                            Key.DirectionUp -> { focusManager.moveFocus(FocusDirection.Up); true }
                            Key.DirectionDown -> { focusManager.moveFocus(FocusDirection.Down); true }
                            else -> false
                        }
                    }
                } else Modifier,
            ),
        )
        if (s.blockedKeywords.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            s.blockedKeywords.sorted().forEach { k ->
                InputChip(
                    selected = false, onClick = { e.set(K.blockedKeywords, s.blockedKeywords - k) }, label = { Text(k) },
                    trailingIcon = { Icon(Icons.Outlined.Close, "Remove $k", Modifier.size(16.dp)) },
                )
            }
        }
    }
}

@Composable
private fun BlockedChannels(e: SettingsEnv) {
    val blocked by e.c.library.blocked.collectAsState(emptyList())
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Blocked channels", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 20.dp))
        Text(
            if (blocked.isEmpty()) "Block channels from a video's menu or the channel page." else "Their videos are hidden everywhere.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp),
        )
        blocked.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(b.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).clickable { e.actions.openChannel(b.url, b.name) }.padding(vertical = 12.dp))
                TextButton(onClick = { e.scope.launch { e.c.library.unblock(b.url) } }) { Text("Unblock") }
            }
        }
    }
}

@Composable
private fun SponsorBlockStats(s: AppSettings, e: SettingsEnv) {
    var reload by remember { mutableIntStateOf(0) }
    val stats by produceState<Result<com.valortube.android.data.services.SbUserInfo>?>(null, s.sbUserId, s.sbServer, reload) {
        value = null
        value = runCatching { e.c.sponsorBlock.userInfo(s.sbServer, s.sbUserId) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        val r = stats
        when {
            s.sbUserId.isBlank() -> Text("No ID yet.", style = MaterialTheme.typography.bodyMedium)
            r == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                Spinner(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                Text("Loading your statsâ€¦", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            r.isFailure -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Couldn't load stats", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { reload++ }) { Text("Retry") }
            }
            else -> {
                val u = r.getOrThrow()
                if (u.segmentCount == 0) Text("No submissions yet for this ID. Segments you submit will count here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Segments", u.segmentCount.toString(), Modifier.weight(1f))
                    StatTile("Skips by others", Format.compact(LocalResources.current, u.viewCount), Modifier.weight(1f))
                    StatTile("Time saved", "${(u.minutesSaved / 60).let { if (it >= 1) "%.1f h".format(it) else "${u.minutesSaved.toInt()} min" }}", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(StreamTubeTheme.extra.chip).padding(12.dp)) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------------------------------------------------------------- the screen

@Composable
fun SettingsScreen(category: String?) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val s = LocalSettings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingExport by remember { mutableStateOf<ExportKind?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = "Importing…"
            val msg = runCatching { importSubscriptions(c, context, uri) }.getOrElse { "Import failed: ${it.message ?: it::class.java.simpleName}" }
            busy = null
            actions.toast(msg)
        }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = "Restoring…"
            val msg = runCatching {
                val text = readText(context, uri)
                if (SubscriptionFormats.detect(text) != SubscriptionFormats.Format.StreamTube) error("This isn't a Valor Tube backup")
                val r = FullBackup.restore(text, c.db, c.settings)
                "Restored ${r.subscriptions} new subscriptions, ${r.history} history entries and ${r.playlists} playlists"
            }.getOrElse { "Restore failed: ${it.message ?: it::class.java.simpleName}" }
            busy = null
            actions.toast(msg)
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val kind = pendingExport
        pendingExport = null
        if (uri != null && kind != null) scope.launch {
            busy = "Exporting…"
            val msg = runCatching {
                val subs = c.db.subscriptions().list()
                val text = when (kind) {
                    ExportKind.NewPipe -> SubscriptionFormats.toNewPipe(subs)
                    ExportKind.Opml -> SubscriptionFormats.toOpml(subs)
                    ExportKind.Takeout -> SubscriptionFormats.toTakeoutCsv(subs)
                    ExportKind.Full -> FullBackup.export(c.db, c.settings)
                }
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
                }
                if (kind == ExportKind.Full) "Backup saved" else "Exported ${subs.size} subscriptions"
            }.getOrElse { "Export failed: ${it.message ?: it::class.java.simpleName}" }
            busy = null
            actions.toast(msg)
        }
    }
    val env = SettingsEnv(
        c, actions, scope, context,
        pickImport = { importLauncher.launch(arrayOf("*/*")) },
        pickRestore = { restoreLauncher.launch(arrayOf("application/json", "*/*")) },
        export = { kind -> pendingExport = kind; exportLauncher.launch(kind.fileName) },
    )

    val categories = localizedSettingsCategories()
    val cat = categories.firstOrNull { it.key == category }
    Column(Modifier.fillMaxSize()) {
        if (cat == null) RootSettings(s, env, categories) else {
            BackTopBar(cat.title)
            Box(Modifier.fillMaxSize()) {
                PrefList(
                    categoryItems(cat.key, s, env),
                    Modifier.fillMaxSize(),
                    firstItemMemoryKey = "settings:cat:${cat.key}:first",
                    categoryKey = cat.key,
                )
                busy?.let { BusyBanner(it, Modifier.align(Alignment.BottomCenter)) }
            }
        }
    }
}

@Composable
private fun BusyBanner(text: String, modifier: Modifier) {
    Row(
        modifier.padding(16.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.inverseSurface).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spinner(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.inverseOnSurface)
        Spacer(Modifier.width(12.dp))
        Text(text, color = MaterialTheme.colorScheme.inverseOnSurface)
    }
}

@Composable
private fun RootSettings(s: AppSettings, env: SettingsEnv, categories: List<SettingsCategory>) {
    var query by rememberSaveable { mutableStateOf("") }
    val isTv = LocalFormFactor.current == FormFactor.Tv
    val searchResultFirstFocus = remember { FocusRequester() }
    BackTopBar(stringResource(R.string.settings_title))
    if (isTv) {
        TvSettingsSearchBar(
            query = query,
            onQueryChange = { query = it },
            searchResultFirstFocus = searchResultFirstFocus,
        )
    } else {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(StreamTubeTheme.extra.chip).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) Text(stringResource(R.string.settings_search), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                BasicTextField(
                    query, { query = it }, singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) IconButton(onClick = { query = "" }, modifier = Modifier.size(24.dp)) { Icon(Icons.Outlined.Close, stringResource(R.string.settings_clear)) }
        }
    }
    AnimatedContent(query.isBlank(), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "settingsSearch") { browsing ->
        if (browsing) LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "account", contentType = "account") {
                AccountEntry(env, memoryKey = if (isTv) "settings:root:first" else null)
            }
            items(categories, key = { it.key }, contentType = { "category" }) { cat ->
                BaseRow(
                    cat.title,
                    cat.summary,
                    onClick = { env.actions.openSettings(cat.key) },
                    memoryKey = if (isTv) "settings:root:${cat.key}" else null,
                    leading = {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                            Icon(cat.icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        }
                    },
                )
            }
        } else {
            // Build category items lazily when searching so browsing doesn't allocate every row.
            val all = remember(categories, s, env) { categories.map { it to categoryItems(it.key, s, env) } }
            val words = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
            val results = all.flatMap { (cat, items) ->
                items.filter { it !is PrefItem.Group && words.all { w -> it.search.lowercase().contains(w) || cat.title.lowercase().contains(w) } }.map { cat to it }
            }
            val firstFocusableIndex = remember(results) {
                results.indexOfFirst { (_, it) ->
                    it is PrefItem.Toggle || it is PrefItem.Choice || it is PrefItem.Input || it is PrefItem.Action
                }
            }
            if (results.isEmpty()) StateMessage(Icons.Outlined.Tune, stringResource(R.string.settings_empty))
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                var last: SettingsCategory? = null
                results.forEachIndexed { i, (cat, item) ->
                    if (cat != last) {
                        last = cat
                        item(key = "h:${cat.key}", contentType = "header") {
                            Text(cat.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp))
                        }
                    }
                    item(key = "r:$i:${item.title}", contentType = item::class.simpleName) {
                        PrefRow(
                            item,
                            memoryKey = if (isTv) "settings:search:$i" else null,
                            focusRequester = if (isTv && i == firstFocusableIndex) searchResultFirstFocus else null,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TvSettingsSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    searchResultFirstFocus: FocusRequester,
) {
    var editingSearch by remember { mutableStateOf(false) }
    var pendingFocusTarget by remember { mutableStateOf<String?>(null) }
    var barFocused by remember { mutableStateOf(false) }
    var clearFocused by remember { mutableStateOf(false) }
    val searchBarFocus = remember { FocusRequester() }
    val searchFieldFocus = remember { FocusRequester() }
    val clearFocus = remember { FocusRequester() }
    val memory = LocalTvFocusMemory.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    fun focusListStart(): Boolean {
        val focused = if (query.isBlank()) {
            memory?.request("settings:root:first") == true
        } else {
            runCatching { searchResultFirstFocus.requestFocus() }.getOrDefault(false)
        }
        return focused || focusManager.moveFocus(FocusDirection.Down)
    }

    fun exitEditToList() {
        keyboard?.hide()
        editingSearch = false
        if (!focusListStart()) pendingFocusTarget = "list"
    }

    BackHandler(enabled = editingSearch) {
        keyboard?.hide()
        editingSearch = false
        pendingFocusTarget = "bar"
    }

    LaunchedEffect(editingSearch, pendingFocusTarget) {
        if (editingSearch) {
            runCatching { searchFieldFocus.requestFocus() }
            keyboard?.show()
        } else if (pendingFocusTarget != null) {
            val target = pendingFocusTarget
            pendingFocusTarget = null
            when (target) {
                "list" -> if (!focusListStart()) runCatching { searchBarFocus.requestFocus() }
                "bar" -> runCatching { searchBarFocus.requestFocus() }
            }
        }
    }

    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!editingSearch) {
            Row(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(28.dp))
                    .background(if (barFocused) MaterialTheme.colorScheme.primaryContainer else StreamTubeTheme.extra.chip)
                    .border(
                        if (barFocused) 2.dp else 0.dp,
                        if (barFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                        RoundedCornerShape(28.dp),
                    )
                    .focusRequester(searchBarFocus)
                    .onFocusChanged {
                        barFocused = it.isFocused || it.hasFocus
                        if (barFocused) memory?.lastKey = "settings:root:search"
                    }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                editingSearch = true
                                true
                            }
                            Key.DirectionDown -> {
                                focusListStart()
                                true
                            }
                            Key.DirectionUp -> true
                            Key.DirectionRight -> if (query.isNotEmpty()) {
                                runCatching { clearFocus.requestFocus() }
                                true
                            } else false
                            else -> false
                        }
                    }
                    .focusable()
                    .focusProperties { canFocus = false }
                    .clickable { editingSearch = true }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Outlined.Search,
                    null,
                    tint = if (barFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = query.ifEmpty { "Search settings" },
                    color = when {
                        barFocused -> MaterialTheme.colorScheme.onPrimaryContainer
                        query.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                )
            }
            if (query.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(if (clearFocused) MaterialTheme.colorScheme.primaryContainer else StreamTubeTheme.extra.chip)
                        .border(
                            if (clearFocused) 2.dp else 0.dp,
                            if (clearFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                            CircleShape,
                        )
                        .focusRequester(clearFocus)
                        .onFocusChanged { clearFocused = it.isFocused || it.hasFocus }
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    runCatching { searchBarFocus.requestFocus() }
                                    true
                                }
                                Key.DirectionDown -> {
                                    focusListStart()
                                    true
                                }
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    onQueryChange("")
                                    runCatching { searchBarFocus.requestFocus() }
                                    true
                                }
                                else -> false
                            }
                        }
                        .focusable()
                        .focusProperties { canFocus = false }
                        .clickable {
                            onQueryChange("")
                            runCatching { searchBarFocus.requestFocus() }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        "Clear",
                        tint = if (clearFocused) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            var hadFieldFocus by remember { mutableStateOf(false) }
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(StreamTubeTheme.extra.chip)
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search settings", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { exitEditToList() },
                            onDone = { exitEditToList() },
                        ),
                        modifier = Modifier.fillMaxWidth()
                            .focusRequester(searchFieldFocus)
                            .onFocusChanged {
                                val focusedNow = it.isFocused || it.hasFocus
                                if (focusedNow) {
                                    hadFieldFocus = true
                                } else if (hadFieldFocus) {
                                    editingSearch = false
                                    keyboard?.hide()
                                }
                            }
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (event.key) {
                                    Key.DirectionDown, Key.Enter, Key.NumPadEnter -> {
                                        exitEditToList()
                                        true
                                    }
                                    Key.Escape -> {
                                        keyboard?.hide()
                                        editingSearch = false
                                        pendingFocusTarget = "bar"
                                        true
                                    }
                                    else -> false
                                }
                            },
                    )
                }
            }
        }
    }
}

/** The account row at the top of Settings, like ReVanced's account entry. */
@Composable
private fun AccountEntry(env: SettingsEnv, memoryKey: String? = null) {
    val account by env.c.account.account.collectAsState(null)
    val webExpired by env.c.account.webExpired.collectAsState()
    BaseRow(
        account?.name ?: stringResource(R.string.settings_sign_in),
        when {
            webExpired && account != null -> "Google session expired · tap to sign in again"
            account != null -> listOfNotNull(account?.handle, stringResource(R.string.settings_account_signed_in)).joinToString(" · ")
            else -> stringResource(R.string.settings_account_signed_out)
        },
        onClick = { env.actions.openAccount() },
        memoryKey = memoryKey,
        leading = {
            if (account?.avatar != null) com.valortube.android.ui.components.Avatar(account?.avatar, 40.dp)
            else Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AccountCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            }
        },
    )
}

private fun openAppLanguageSettings(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
    val intent = android.content.Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS).apply {
        data = android.net.Uri.fromParts("package", context.packageName, null)
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    return runCatching { context.startActivity(intent); true }.getOrDefault(false)
}

private suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    context.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
}

/** Imports subscriptions from any supported file; a full backup restores just its subscriptions. */
suspend fun importSubscriptions(c: AppContainer, context: Context, uri: Uri): String {
    val text = readText(context, uri)
    val format = SubscriptionFormats.detect(text) ?: error("Unrecognised file")
    val subs = withContext(Dispatchers.Default) { SubscriptionFormats.parse(text, format) }
    if (subs.isEmpty()) return "No YouTube channels found in this ${format.label} file"
    val added = c.library.importSubscriptions(subs)
    if (added > 0) c.scope.launch { runCatching { c.feed.refresh() } }
    return "Imported $added new of ${subs.size} channels from ${format.label}"
}


private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)
private val HOLD_SPEEDS = listOf(1.5f, 2f, 2.5f, 3f, 4f)
private val CAPTION_SIZES = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
private val CAPTION_ALIGNS = listOf("left", "center", "right")

/** A choice between fixed numbers; a stored value between two steps selects the nearest. */
private fun floatChoice(
    title: String,
    values: List<Float>,
    current: Float,
    label: (Float) -> String,
    enabled: Boolean = true,
    set: (Float) -> Unit,
) = PrefItem.Choice(
    title, values.map(label), values.indices.minBy { kotlin.math.abs(values[it] - current) }, enabled = enabled,
) { set(values[it]) }
