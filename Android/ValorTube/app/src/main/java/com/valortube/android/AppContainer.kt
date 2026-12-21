package com.valortube.android

import android.content.Context
import android.util.Log
import com.valortube.android.data.FeedRepository
import com.valortube.android.data.core.RustCore
import com.valortube.android.data.LibraryRepository
import com.valortube.android.data.YouTubeRepository
import com.valortube.android.data.location.DeviceRegion
import com.valortube.android.data.db.AppDatabase
import com.valortube.android.data.net.NetworkOptions
import com.valortube.android.data.prefs.AppSettings
import com.valortube.android.data.prefs.K
import com.valortube.android.data.prefs.SettingsRepository
import com.valortube.android.data.services.DeArrow
import com.valortube.android.data.services.ReturnYouTubeDislike
import com.valortube.android.data.services.SponsorBlock
import com.valortube.android.download.DownloadRepository
import com.valortube.android.player.PlayerManager
import com.valortube.android.player.createSharedBandwidthMeter
import com.valortube.android.player.detectVideoHardwareProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Hand-wired dependencies shared by the whole app. */
class AppContainer(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context, scope)
    val db = AppDatabase.build(context)
    val youtube = YouTubeRepository()
    val account = com.valortube.android.data.account.AccountRepository(secureStore(context))
    val homeCache = com.valortube.android.data.HomeFeedCache(context)
    val personalFeed by lazy {
        com.valortube.android.data.PersonalFeed(
            db, account,
            search = { q -> youtube.search(q, com.valortube.android.data.SearchFilter.Videos).items },
        )
    }
    val library = LibraryRepository(db, settings)
    val feed = FeedRepository(db, youtube)
    val sponsorBlock = SponsorBlock()
    val dislikes = ReturnYouTubeDislike()
    val deArrow = DeArrow()
    val videoHardwareProfile by lazy { detectVideoHardwareProfile(context) }
    val bandwidthMeter by lazy { createSharedBandwidthMeter(context) }
    val watchReporter = com.valortube.android.data.account.WatchReporter(account, settings, scope)
    val player by lazy { PlayerManager(context, scope, youtube, library, settings, sponsorBlock, videoHardwareProfile, bandwidthMeter, watchReporter) }
    val downloads = DownloadRepository(context, db, settings)
    val engagement = com.valortube.android.data.Engagement(this)
    val accountSync = com.valortube.android.data.account.AccountSync(account, library)
    val updater = com.valortube.android.data.update.AppUpdater(context, scope, settings)

    /** Country of the device's current location (Region ▸ Automatic); null until resolved. */
    val deviceRegion = MutableStateFlow<String?>(null)

    /** True while a Short is playing on its own player, so the screen stays awake. */
    val shortsPlaying = MutableStateFlow(false)

    /** The region every source uses for [s]: explicit setting, else device location, else system locale. */
    fun effectiveRegion(s: AppSettings): String = DeviceRegion.resolveRegion(s.region, deviceRegion.value)

    /** Re-reads the device location country (e.g. after the permission was granted). */
    fun refreshDeviceRegion() {
        scope.launch { deviceRegion.value = DeviceRegion.currentCountry(context, force = true) }
    }

    init {
        scope.launch {
            settings.settings.collect { s ->
                NetworkOptions.ipv4Only = s.ipv4Only
                NetworkOptions.proxyType = s.proxyType
                NetworkOptions.proxyHost = s.proxyHost
                NetworkOptions.proxyPort = s.proxyPort
            }
        }
        // Region ▸ Automatic follows the device's current location; an
        // explicit region ignores location entirely (see DeviceRegion).
        scope.launch {
            deviceRegion.value = DeviceRegion.currentCountry(context)
        }
        // Rust core (stream resolution + SponsorBlock); best-effort, the
        // Kotlin/NewPipe paths stay as fallbacks when it is unavailable.
        com.valortube.android.data.innertube.InnerTube.onWebSessionRefused = { auth -> account.markWebExpired(auth) }
        RustCore.tvTokenProvider = { account.tvAuth()?.token }
        // The Google sign-in is the cookies the in-app browser got; signed-in
        // playback (Made for Kids, age-restricted) needs them in the core too.
        RustCore.webSessionProvider = {
            account.webAuth()?.let { auth ->
                auth.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" } to auth.pageId
            }
        }
        scope.launch {
            RustCore.init(context, settings.current, effectiveRegion(settings.current))
            combine(settings.settings, deviceRegion) { s, device -> s to device }
                .map { (s, device) ->
                    listOf(s.proxyType, s.proxyHost, s.proxyPort.toString(), s.ipv4Only.toString(), s.contentLanguage, DeviceRegion.resolveRegion(s.region, device), s.forceOriginalAudio.toString())
                }
                .distinctUntilChanged()
                .collect { RustCore.applySettings(settings.current, effectiveRegion(settings.current)) }
        }
        scope.launch {
            combine(settings.settings, deviceRegion) { s, device -> s.contentLanguage to DeviceRegion.resolveRegion(s.region, device) }
                .distinctUntilChanged()
                .collect { (lang, resolved) ->
                    Log.d("AppContainer", "region=$resolved (device location=${deviceRegion.value})")
                    youtube.setLocale(lang, resolved)
                    com.valortube.android.data.innertube.InnerTube.language = lang.ifBlank { java.util.Locale.getDefault().language }
                    com.valortube.android.data.innertube.InnerTube.region = resolved
                }
        }
        scope.launch {
            settings.settings.map { listOf(it.preferredCodec, it.forceOriginalAudio, it.contentLanguage, it.captionsByDefault, it.captionLanguage) }
                .distinctUntilChanged().collect { player.applyTrackPreferences() }
        }
        scope.launch {
            var seenInitial = false
            combine(account.tv, account.web) { tv, web -> (tv?.name ?: "") to (web?.name ?: "") }
                .distinctUntilChanged()
                .collect {
                    if (seenInitial) {
                        RustCore.syncAccount()
                        youtube.clearDetailsCache()
                    }
                    seenInitial = true
                }
        }
        // Signing in (either way) brings the account's subscriptions, watch
        // history, searches and Watch later in; so does each start. Adding a
        // second sign-in is a change too, even when the name is the same.
        scope.launch {
            var seenInitial = false
            combine(account.tv, account.web) { tv, web ->
                Triple(tv != null, web != null, (tv?.name ?: "") + "|" + (web?.name ?: ""))
            }
                .distinctUntilChanged()
                .collect { (hasTv, hasWeb, _) ->
                    if (hasTv || hasWeb) {
                        if (seenInitial) accountSync.sync() else accountSync.syncIfStale()
                    }
                    seenInitial = true
                }
        }
        scope.launch {
            if (settings.current.sbUserId.isBlank()) settings.set(K.sbUserId, SponsorBlock.newUserId())
        }
    }
}

/** The Keystore-backed store, or memory where there is no Keystore (unit tests). */
private fun secureStore(context: Context): com.valortube.android.data.account.SecureStore =
    runCatching { java.security.KeyStore.getInstance("AndroidKeyStore").also { it.load(null) }; com.valortube.android.data.account.KeystoreSecureStore(context) }
        .getOrElse { com.valortube.android.data.account.MemorySecureStore() }
