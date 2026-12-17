//! UniFFI bindings bridging `rusttube-core` to the Kotlin/Compose Android shell.
//!
//! Shape follows ytm-rs's `ytm-android-ffi`: one process-wide core config,
//! mirror `Ffi*` records, and synchronous exports (the core is blocking
//! `ureq`, so Kotlin calls these on `Dispatchers.IO`).

use std::fmt;
use std::path::PathBuf;

use rusttube_core::types::StreamInfo;
use rusttube_core::{CoreConfig, CoreInfo};

uniffi::setup_scaffolding!();

#[derive(Debug, uniffi::Error)]
pub enum AndroidCoreError {
    InitFailed { reason: String },
    RequestFailed { reason: String },
}

impl fmt::Display for AndroidCoreError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        match self {
            Self::InitFailed { reason } => write!(f, "init failed: {reason}"),
            Self::RequestFailed { reason } => write!(f, "{reason}"),
        }
    }
}

impl std::error::Error for AndroidCoreError {}

fn err(e: anyhow::Error) -> AndroidCoreError {
    AndroidCoreError::RequestFailed {
        reason: format!("{e:#}"),
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiCoreInfo {
    pub core_version: String,
    pub target_arch: String,
    pub data_dir: String,
    pub cache_dir: String,
}

impl From<CoreInfo> for FfiCoreInfo {
    fn from(i: CoreInfo) -> Self {
        Self {
            core_version: i.core_version,
            target_arch: i.target_arch,
            data_dir: i.data_dir,
            cache_dir: i.cache_dir,
        }
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiStreamFormat {
    pub itag: u32,
    pub url: String,
    pub mime_type: String,
    pub codecs: String,
    pub bitrate: u64,
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub quality_label: String,
    pub audio_language: Option<String>,
    pub audio_default: bool,
    pub content_length: Option<u64>,
    pub is_audio: bool,
    pub is_muxed: bool,
    pub init_start: Option<u64>,
    pub init_end: Option<u64>,
    pub index_start: Option<u64>,
    pub index_end: Option<u64>,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiCaption {
    pub lang: String,
    pub name: String,
    pub url: String,
    pub json3_url: Option<String>,
    pub auto: bool,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiStoryboard {
    pub url_template: String,
    pub width: u32,
    pub height: u32,
    pub count: u32,
    pub cols: u32,
    pub rows: u32,
    pub interval_ms: u32,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiStreamInfo {
    pub id: String,
    pub title: String,
    pub author: String,
    pub channel_id: String,
    pub length_secs: u64,
    pub view_count: Option<u64>,
    pub description: String,
    pub is_live: bool,
    pub hls_url: Option<String>,
    pub hls_only: bool,
    pub source: String,
    pub loudness_db: Option<f64>,
    pub original_language: Option<String>,
    pub default_caption_index: Option<u64>,
    pub formats: Vec<FfiStreamFormat>,
    pub captions: Vec<FfiCaption>,
    pub storyboard: Option<FfiStoryboard>,
}

fn map_format(f: &rusttube_core::types::StreamFormat) -> FfiStreamFormat {
    FfiStreamFormat {
        itag: f.itag,
        url: f.url.clone(),
        mime_type: f.mime.clone(),
        codecs: f.codecs.clone(),
        bitrate: f.bitrate,
        width: f.width,
        height: f.height,
        fps: f.fps,
        quality_label: f.quality_label.clone(),
        audio_language: f.audio_language.clone(),
        audio_default: f.audio_default,
        content_length: f.content_length,
        is_audio: f.is_audio,
        is_muxed: f.is_muxed,
        init_start: f.init_start,
        init_end: f.init_end,
        index_start: f.index_start,
        index_end: f.index_end,
    }
}

fn map_stream_info(info: StreamInfo) -> FfiStreamInfo {
    let mut formats: Vec<FfiStreamFormat> = Vec::new();
    formats.extend(info.video.iter().map(map_format));
    formats.extend(info.audio.iter().map(map_format));
    formats.extend(info.muxed.iter().map(map_format));
    let captions = info
        .captions
        .iter()
        .map(|c| FfiCaption {
            lang: c.lang.clone(),
            name: c.name.clone(),
            url: c.url.clone(),
            json3_url: c.json3_url.clone(),
            auto: c.auto,
        })
        .collect();
    FfiStreamInfo {
        id: info.id.clone(),
        title: info.title.clone(),
        author: info.author.clone(),
        channel_id: info.channel_id.clone(),
        length_secs: info.length_secs,
        view_count: info.view_count,
        description: info.description.clone(),
        is_live: info.is_live,
        hls_url: info.hls_url.clone(),
        hls_only: info.hls_only,
        source: info.source.to_string(),
        loudness_db: info.loudness_db,
        original_language: info.original_language.clone(),
        default_caption_index: info.default_caption_index.map(|i| i as u64),
        formats,
        captions,
        storyboard: info.storyboard.as_ref().map(|s| FfiStoryboard {
            url_template: s.url_template.clone(),
            width: s.width,
            height: s.height,
            count: s.count,
            cols: s.cols,
            rows: s.rows,
            interval_ms: s.interval_ms,
        }),
    }
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiSegment {
    pub category: String,
    pub action: String,
    pub start_secs: f64,
    pub end_secs: f64,
    pub uuid: String,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiVotes {
    pub likes: u64,
    pub dislikes: u64,
    pub views: u64,
    pub rating: f64,
}

#[derive(Clone, Debug, uniffi::Record)]
pub struct FfiBranding {
    pub title: Option<String>,
    pub thumbnail_time: Option<f64>,
}

// --------------------------------------------------------------- lifecycle

#[uniffi::export]
pub fn init_core(
    data_dir: String,
    cache_dir: String,
    proxy: String,
    ipv4_only: bool,
    language: String,
    region: String,
    original_audio: bool,
) -> Result<FfiCoreInfo, AndroidCoreError> {
    #[cfg(target_os = "android")]
    {
        use std::sync::Once;
        static LOGGER: Once = Once::new();
        LOGGER.call_once(|| {
            let _ = android_logger::init_once(
                android_logger::Config::default()
                    .with_tag("rusttube-core")
                    .with_max_level(log::LevelFilter::Info),
            );
        });
    }
    rusttube_core::init_core(CoreConfig {
        data_dir: PathBuf::from(data_dir),
        cache_dir: PathBuf::from(cache_dir),
        proxy,
        ipv4_only,
        language,
        region,
        original_audio,
    })
    .map_err(|e| AndroidCoreError::InitFailed {
        reason: format!("{e:#}"),
    })?;
    Ok(rusttube_core::core_info().into())
}

#[uniffi::export]
pub fn set_network_config(proxy: String, ipv4_only: bool) {
    rusttube_core::set_network_config(proxy, ipv4_only);
}

#[uniffi::export]
pub fn set_locale(language: String, region: String) {
    rusttube_core::set_locale(language, region);
}

#[uniffi::export(callback_interface)]
pub trait FfiJsEvaluator: Send + Sync {
    fn eval(&self, script: String) -> Result<String, AndroidCoreError>;
}

#[uniffi::export]
pub fn set_js_evaluator(evaluator: Box<dyn FfiJsEvaluator>) {
    let evaluator: std::sync::Arc<dyn FfiJsEvaluator> = std::sync::Arc::from(evaluator);
    rusttube_core::jsc::set_runner(move |script| {
        evaluator
            .eval(script.to_string())
            .map_err(|e| anyhow::anyhow!("{e}"))
    });
}

#[uniffi::export]
pub fn set_tv_access_token(token: Option<String>) {
    rusttube_core::set_tv_access_token(token);
}

/// The browser sign-in's youtube.com cookies (joined for a `Cookie` header) and
/// its brand-account page id, so signed-in playback works without the TV
/// sign-in — Made for Kids videos then resolve to full-quality adaptive
/// streams instead of the anonymous 360p fallback.
#[uniffi::export]
pub fn set_web_session(cookies: Option<String>, page_id: Option<String>) {
    rusttube_core::set_web_session(
        cookies.map(|cookies| rusttube_core::WebSession { cookies, page_id }),
    );
}

#[uniffi::export]
pub fn set_original_audio(on: bool) {
    rusttube_core::set_original_audio(on);
}

/// The TV player script's `signatureTimestamp`. A signed-in TV player request
/// without it is answered "The page needs to be reloaded" / UNPLAYABLE, so the
/// watch-history reporter must send it like the stream resolver does. Fetched
/// (and cached for an hour) by the same code the signed-in resolution uses.
#[uniffi::export]
pub fn player_signature_timestamp() -> Option<i64> {
    rusttube_core::jsc::player()
        .ok()
        .and_then(|p| p.sts)
        .map(|v| v as i64)
}

#[uniffi::export]
pub fn core_info() -> FfiCoreInfo {
    rusttube_core::core_info().into()
}

// ----------------------------------------------------------------- streams

/// Resolves playable streams (visionOS/iOS HLS first, then the signed-in
/// TVHTML5 client when either sign-in is connected, then Android VR /
/// Android adaptive formats), mirroring the desktop auto backend minus
/// yt-dlp.
#[uniffi::export]
pub fn resolve_streams(video_id: String) -> Result<FfiStreamInfo, AndroidCoreError> {
    let info = rusttube_core::streams::get_streams(&video_id).map_err(err)?;
    Ok(map_stream_info(info))
}

#[uniffi::export]
pub fn clear_stream_cache() {
    rusttube_core::streams::clear_cache();
}

#[uniffi::export]
pub fn invalidate_stream(video_id: String) {
    rusttube_core::streams::invalidate(&video_id);
}

// ---------------------------------------------------------------- services

#[uniffi::export]
pub fn sponsor_segments(
    video_id: String,
    server: String,
    categories: Vec<String>,
) -> Result<Vec<FfiSegment>, AndroidCoreError> {
    let segs =
        rusttube_core::services::sponsor_segments(&video_id, &server, &categories).map_err(err)?;
    Ok(segs
        .into_iter()
        .map(|s| FfiSegment {
            category: s.category,
            action: s.action,
            start_secs: s.start,
            end_secs: s.end,
            uuid: s.uuid,
        })
        .collect())
}

#[uniffi::export]
pub fn sponsor_viewed(server: String, uuid: String) {
    rusttube_core::services::sponsor_viewed(&server, &uuid);
}

#[uniffi::export]
pub fn dearrow_branding(video_id: String) -> Option<FfiBranding> {
    rusttube_core::services::dearrow_branding(&video_id).map(|b| FfiBranding {
        title: b.title,
        thumbnail_time: b.thumbnail_time,
    })
}

#[uniffi::export]
pub fn ryd_votes(video_id: String) -> Result<FfiVotes, AndroidCoreError> {
    let v = rusttube_core::services::ryd_votes(&video_id).map_err(err)?;
    Ok(FfiVotes {
        likes: v.likes,
        dislikes: v.dislikes,
        views: v.views,
        rating: v.rating,
    })
}
