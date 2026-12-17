//! Shared pure-Rust core for the RustTube Android client.
//!
//! Extracted from the desktop app's `src/api` layer following the ytm-rs
//! workflow (`ytm-core` + UniFFI): no GPUI, no libmpv, no subprocesses.
//! The desktop binary still carries its own copy; this crate is the
//! Android slice — HTTP (ureq/rustls), InnerTube player parsing and
//! stream extraction (visionOS/iOS/Android VR/Android clients),
//! the signed-in TV client with JS-challenge solving (the TV sign-in's
//! OAuth token, or the browser sign-in's cookies), SponsorBlock/DeArrow/RYD
//! services. yt-dlp and the desktop's browser-profile sign-in stay desktop.
//!
//! Settings come from the host through [`CoreConfig`] instead of the
//! desktop store: the Android app owns its preferences (DataStore) and
//! pushes them in at init and on change, like ytm-rs's
//! `setStartupProxy`/`setContentLocale` pre-init setters.

pub mod http;
pub mod jsc;
pub mod json;
pub mod services;
pub mod streams;
pub mod types;

use std::path::PathBuf;
use std::sync::RwLock;

#[derive(Clone, Debug, PartialEq)]
pub struct CoreConfig {
    pub data_dir: PathBuf,
    pub cache_dir: PathBuf,
    /// HTTP/SOCKS proxy URL, empty for direct.
    pub proxy: String,
    pub ipv4_only: bool,
    pub language: String,
    pub region: String,
    /// Force the original audio track instead of the interface-language dub.
    pub original_audio: bool,
}

impl Default for CoreConfig {
    fn default() -> Self {
        Self {
            data_dir: PathBuf::from("."),
            cache_dir: PathBuf::from("."),
            proxy: String::new(),
            ipv4_only: false,
            language: "en".to_string(),
            region: "US".to_string(),
            original_audio: false,
        }
    }
}

static CONFIG: RwLock<Option<CoreConfig>> = RwLock::new(None);
static TV_TOKEN: RwLock<Option<String>> = RwLock::new(None);

/// The browser ("Sign in with Google") session: youtube.com's own cookies,
/// which the core sends with a signed-in player request exactly as the desktop
/// app feeds them to yt-dlp. Playback then sees the same account as the app.
#[derive(Clone, Debug, PartialEq)]
pub struct WebSession {
    /// The cookies already joined for a `Cookie` header: `name=value; name=value`.
    pub cookies: String,
    /// The brand-account page id, when youtube.com showed one (`X-Goog-PageId`).
    pub page_id: Option<String>,
}

static WEB_SESSION: RwLock<Option<WebSession>> = RwLock::new(None);

pub fn set_tv_access_token(token: Option<String>) {
    let next = token.filter(|t| !t.is_empty());
    let mut guard = TV_TOKEN.write().unwrap();
    if *guard != next {
        *guard = next;
        drop(guard);
        crate::streams::clear_cache();
    }
}

pub fn tv_access_token() -> Option<String> {
    TV_TOKEN.read().unwrap().clone()
}

/// Sets (or clears) the browser session used for signed-in playback. Streams
/// resolved for the previous account are forgotten: a signed-out resolution
/// may be the 360p kids fallback, while the signed-in one is full quality.
pub fn set_web_session(session: Option<WebSession>) {
    let next = session.and_then(|s| {
        let cookies = s.cookies.trim().to_string();
        if cookies.is_empty() {
            None
        } else {
            Some(WebSession {
                cookies,
                page_id: s.page_id.filter(|p| !p.is_empty()),
            })
        }
    });
    let mut guard = WEB_SESSION.write().unwrap();
    if *guard != next {
        *guard = next;
        drop(guard);
        crate::streams::clear_cache();
    }
}

pub fn web_session() -> Option<WebSession> {
    WEB_SESSION.read().unwrap().clone()
}

/// Initializes (or updates) the core configuration and creates the
/// data/cache directories. Safe to call repeatedly; later calls update
/// the settings the HTTP layer reads.
pub fn init_core(config: CoreConfig) -> anyhow::Result<()> {
    std::fs::create_dir_all(&config.data_dir)?;
    std::fs::create_dir_all(&config.cache_dir)?;
    *CONFIG.write().unwrap() = Some(config);
    Ok(())
}

pub fn config() -> CoreConfig {
    CONFIG.read().unwrap().clone().unwrap_or_default()
}

pub fn set_network_config(proxy: String, ipv4_only: bool) {
    let mut c = CONFIG.write().unwrap();
    let cfg = c.get_or_insert_with(CoreConfig::default);
    cfg.proxy = proxy;
    cfg.ipv4_only = ipv4_only;
}

pub fn set_locale(language: String, region: String) {
    let mut c = CONFIG.write().unwrap();
    let cfg = c.get_or_insert_with(CoreConfig::default);
    cfg.language = language;
    cfg.region = region;
}

pub fn set_original_audio(on: bool) {
    let mut c = CONFIG.write().unwrap();
    c.get_or_insert_with(CoreConfig::default).original_audio = on;
}

#[derive(Clone, Debug)]
pub struct CoreInfo {
    pub core_version: String,
    pub target_arch: String,
    pub data_dir: String,
    pub cache_dir: String,
}

pub fn core_info() -> CoreInfo {
    let c = config();
    CoreInfo {
        core_version: env!("CARGO_PKG_VERSION").to_owned(),
        target_arch: std::env::consts::ARCH.to_owned(),
        data_dir: c.data_dir.to_string_lossy().into_owned(),
        cache_dir: c.cache_dir.to_string_lossy().into_owned(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn init_creates_dirs_and_keeps_config() {
        let base = std::env::temp_dir().join(format!("rusttube-core-test-{}", std::process::id()));
        let cfg = CoreConfig {
            data_dir: base.join("data"),
            cache_dir: base.join("cache"),
            proxy: "http://127.0.0.1:8080".into(),
            ipv4_only: true,
            ..Default::default()
        };
        init_core(cfg.clone()).expect("init");
        assert!(base.join("data").is_dir());
        assert_eq!(config().proxy, cfg.proxy);
        assert!(config().ipv4_only);
        set_network_config(String::new(), false);
        assert!(!config().ipv4_only);
        let _ = std::fs::remove_dir_all(&base);
    }
}
