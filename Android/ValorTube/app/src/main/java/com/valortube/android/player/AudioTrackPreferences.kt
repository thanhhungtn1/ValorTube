package com.valortube.android.player

import androidx.media3.common.C
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.valortube.android.data.model.VideoDetails
import com.valortube.android.data.prefs.AppSettings
import uniffi.rusttube_android_ffi.FfiStreamInfo
import java.util.Locale

/**
 * The original language of the video, from the core's metadata, else the HLS
 * rendition marked original, else the fallback details' original audio track.
 */
internal fun resolveOriginalAudioLanguage(
    details: VideoDetails,
    core: FfiStreamInfo?,
): String? {
    core?.originalLanguage?.takeIf { it.isNotBlank() }?.let { return it }
    if (core != null && core.hlsOnly) {
        core.formats
            .firstOrNull { it.isAudio && it.audioDefault && it.qualityLabel.isNotBlank() }
            ?.qualityLabel?.takeIf { it.isNotBlank() }
            ?.let { return it }
    }
    return details.audioStreams
        .firstOrNull { it.isOriginalAudio && !it.language.isNullOrBlank() }
        ?.language?.takeIf { it.isNotBlank() }
}

/**
 * HLS audio renditions carry a language code but no role flags or default flag,
 * so without an explicit preference ExoPlayer falls back to the device locale
 * and plays a dub. Prefer the original language when forced, or the app
 * language (the dub) when not.
 */
internal fun preferredAudioLanguage(settings: AppSettings, originalAudioLanguage: String?): String? =
    if (settings.forceOriginalAudio) {
        originalAudioLanguage
    } else {
        settings.contentLanguage.ifBlank { Locale.getDefault().language }.takeIf { it.isNotBlank() }
    }

/**
 * Applies the preferred audio language and original-track role to the selector
 * parameters. Clears the language when unknown, so a reused selector can't keep
 * the previous video's language.
 */
internal fun DefaultTrackSelector.Parameters.Builder.applyAudioLanguagePreference(
    settings: AppSettings,
    originalAudioLanguage: String?,
): DefaultTrackSelector.Parameters.Builder {
    setPreferredAudioRoleFlags(if (settings.forceOriginalAudio) C.ROLE_FLAG_MAIN else 0)
    val lang = preferredAudioLanguage(settings, originalAudioLanguage)
    if (lang != null) setPreferredAudioLanguages(lang) else setPreferredAudioLanguages()
    return this
}
