//! Stream extraction (Android core slice): the visionOS/iOS HLS clients
//! and the Android VR/Android adaptive-format clients from the desktop
//! `src/api/streams.rs`, minus yt-dlp. Includes the signed-in TVHTML5 client
//! fed by the TV sign-in's OAuth token or the browser sign-in's cookies.
//! Settings come from [`crate::config`].
use crate::http;
use crate::json::*;
use crate::types::*;
use anyhow::{Result, anyhow};
use serde_json::{Value, json};

const WEB_VERSION: &str = "2.20251120.01.00";

const VR_VERSION: &str = "1.65.10";
const VR_UA: &str = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip";

/// Resolves playable streams for a video (cached for a few hours).
pub fn get_streams(video_id: &str) -> Result<StreamInfo> {
    if let Some(info) = cache_get(video_id) {
        return Ok(info);
    }
    let lock = inflight_lock(video_id);
    let _g = lock.lock();
    if let Some(info) = cache_get(video_id) {
        return Ok(info);
    }
    let mut info = resolve(video_id)?;
    if info.id.is_empty() {
        info.id = video_id.to_string();
    }
    if info.title.is_empty() || info.author.is_empty() {
        if let Some(r) = fetch_oembed(video_id) {
            apply_oembed_metadata(&mut info, &r);
        }
    }
    cache_put(video_id, &info);
    Ok(info)
}

/// Public oEmbed metadata: title and author survive when a player response
/// (notably the signed-in TVHTML5 client) omits `videoDetails`.
fn fetch_oembed(video_id: &str) -> Option<Value> {
    let watch = format!("https://www.youtube.com/watch?v={video_id}");
    let url = format!(
        "https://www.youtube.com/oembed?url={}&format=json",
        http::urlencode(&watch)
    );
    http::get_json(&url).ok()
}

fn apply_oembed_metadata(info: &mut StreamInfo, r: &Value) {
    if info.title.is_empty() {
        info.title = s(r, "/title").unwrap_or_default();
    }
    if info.author.is_empty() {
        info.author = s(r, "/author_name").unwrap_or_default();
    }
    if info.channel_id.is_empty() {
        if let Some(id) = s(r, "/author_url")
            .and_then(|u| u.split("/channel/").nth(1).map(str::to_string))
            .and_then(|rest| rest.split(['/', '?', '#']).next().map(str::to_string))
            .filter(|id| !id.is_empty())
        {
            info.channel_id = id;
        }
    }
}

fn resolve(video_id: &str) -> Result<StreamInfo> {
    let res = resolve_once(video_id);
    match res {
        Err(e) if bot_check(&format!("{e:#}")) => with_other_family(video_id, e),
        other => other,
    }
}

fn bot_check(error: &str) -> bool {
    error.to_ascii_lowercase().contains("not a bot")
}

/// The bot check is per address family: retry once on the other family
/// (see `http::switch_family`), keeping it for the session when it works.
fn with_other_family(video_id: &str, first: anyhow::Error) -> Result<StreamInfo> {
    static SWITCHING: parking_lot::Mutex<()> = parking_lot::Mutex::new(());
    let before = http::family(&crate::config());
    let _guard = SWITCHING.lock();
    if http::family(&crate::config()) != before {
        return resolve_once(video_id).map_err(|_| first);
    }
    if !http::switch_family() {
        return Err(first);
    }
    match resolve_once(video_id) {
        Ok(info) => Ok(info),
        Err(_) => {
            http::switch_family();
            Err(first)
        }
    }
}

fn resolve_once(video_id: &str) -> Result<StreamInfo> {
    // visionOS first: an HLS manifest needing neither PO token nor JS
    // solving. A live response without a manifest falls through to iOS.
    let mut last_err = match visionos(video_id) {
        Ok(info) if !(info.is_live && info.hls_url.is_none()) => return Ok(info),
        Ok(info) => {
            if let Ok(i) = ios(video_id) {
                if i.hls_url.is_some() {
                    return Ok(i);
                }
            }
            return Ok(info);
        }
        Err(e) => e,
    };
    if crate::tv_access_token().is_some() || crate::web_session().is_some() {
        match tv_signed_in(video_id) {
            Ok(info) => return Ok(info),
            Err(e) => last_err = anyhow!("{last_err}\n{e}"),
        }
    }
    // The browser sign-in alone also gets a usable HLS manifest (up to 1080p,
    // no PO token), which is how Made for Kids videos outside the Kids
    // catalog reach full quality instead of the anonymous 360p muxed file.
    if crate::web_session().is_some() {
        match web_hls_signed_in(video_id) {
            Ok(info) => return Ok(info),
            Err(e) => last_err = anyhow!("{last_err}\n{e}"),
        }
    }
    // iOS Kids next: serves an HLS manifest for Made for Kids videos, which
    // visionOS and Android VR refuse and the regular iOS client omits HLS for.
    match ios_kids(video_id) {
        Ok(info) => return Ok(info),
        Err(e) => last_err = anyhow!("{last_err}\n{e}"),
    }
    match ios(video_id) {
        Ok(info) => return Ok(info),
        Err(e) => last_err = anyhow!("{last_err}\n{e}"),
    }
    match android_vr(video_id) {
        Ok(info) if !(info.video.is_empty() && info.hls_url.is_none()) => return Ok(info),
        Ok(_) => {}
        Err(e) => last_err = anyhow!("{last_err}\n{e}"),
    }
    match android(video_id) {
        Ok(info) => return Ok(info),
        Err(e) => last_err = anyhow!("{last_err}\n{e}"),
    }
    match android_kids(video_id) {
        Ok(info) => return Ok(info),
        Err(e) => last_err = anyhow!("{last_err}\n{e}"),
    }
    match tv_simply(video_id) {
        Ok(info) => return Ok(info),
        Err(e) => last_err = anyhow!("{last_err}\n{e}"),
    }
    match mweb_muxed(video_id) {
        Ok(info) => Ok(info),
        Err(e) => Err(anyhow!("{last_err}\n{e}")),
    }
}

type Cache = std::collections::HashMap<String, (StreamInfo, std::time::Instant)>;

fn cache() -> &'static parking_lot::Mutex<Cache> {
    static C: std::sync::OnceLock<parking_lot::Mutex<Cache>> = std::sync::OnceLock::new();
    C.get_or_init(Default::default)
}

const CACHE_TTL: std::time::Duration = std::time::Duration::from_secs(4 * 3600);

fn cache_get(id: &str) -> Option<StreamInfo> {
    let c = cache().lock();
    c.get(id)
        .filter(|(_, t)| t.elapsed() < CACHE_TTL && !c.is_empty())
        .map(|(i, _)| i.clone())
}

fn cache_put(id: &str, info: &StreamInfo) {
    if info.is_live {
        return; // live manifests expire quickly
    }
    let mut c = cache().lock();
    c.retain(|_, (_, t)| t.elapsed() < CACHE_TTL);
    c.insert(id.to_string(), (info.clone(), std::time::Instant::now()));
}

/// Removes a cached entry (e.g. after its URLs failed to play).
/// Forgets every resolved stream (after switching the playback client).
pub fn clear_cache() {
    cache().lock().clear();
}

pub fn invalidate(id: &str) {
    cache().lock().remove(id);
}

fn inflight_lock(id: &str) -> std::sync::Arc<parking_lot::Mutex<()>> {
    static L: std::sync::OnceLock<
        parking_lot::Mutex<
            std::collections::HashMap<String, std::sync::Arc<parking_lot::Mutex<()>>>,
        >,
    > = std::sync::OnceLock::new();
    let mut m = L.get_or_init(Default::default).lock();
    if m.len() > 200 {
        m.retain(|_, v| std::sync::Arc::strong_count(v) > 1);
    }
    m.entry(id.to_string()).or_default().clone()
}

/// Anonymous visitor id. Player requests carrying one are far less likely to be
/// answered with "Sign in to confirm you're not a bot". Cached for the session.
pub fn visitor_data() -> Option<String> {
    use parking_lot::Mutex;
    static VD: Mutex<Option<(String, std::time::Instant)>> = Mutex::new(None);
    if let Some((v, t)) = VD.lock().clone() {
        if t.elapsed() < std::time::Duration::from_secs(6 * 3600) {
            return Some(v);
        }
    }
    let body = json!({ "context": { "client": { "clientName": "WEB", "clientVersion": WEB_VERSION, "hl": "en", "gl": "US" } } });
    let r = http::post_json(
        "https://www.youtube.com/youtubei/v1/visitor_id?prettyPrint=false",
        &body,
        &[],
    )
    .ok()?;
    let v = r
        .pointer("/responseContext/visitorData")?
        .as_str()?
        .to_string();
    *VD.lock() = Some((v.clone(), std::time::Instant::now()));
    Some(v)
}

const VISION_VERSION: &str = "1.02";
const VISION_UA: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15";

const IOS_VERSION: &str = "20.10.4";
const IOS_UA: &str =
    "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";

const IOS_KIDS_VERSION: &str = "10.12.0";
const IOS_KIDS_UA: &str =
    "com.google.ios.youtubekids/10.12.0 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)";

/// An Apple Innertube client whose player response carries a usable HLS manifest.
struct HlsClient {
    label: &'static str,
    source: &'static str,
    id: &'static str,
    version: &'static str,
    ua: &'static str,
    client: Value,
    /// iOS leaves the HLS manifest out of responses tied to the app's visitor id
    visitor: bool,
}

/// visionOS client: metadata, captions and storyboard from the player
/// response, playback from its HLS manifest (variants up to 4K with separate
/// audio renditions).
fn visionos(video_id: &str) -> Result<StreamInfo> {
    hls_client(
        video_id,
        HlsClient {
            label: "visionOS",
            source: "visionos",
            id: "101",
            version: VISION_VERSION,
            ua: VISION_UA,
            client: json!({
                "clientName": "VISIONOS", "clientVersion": VISION_VERSION,
                "deviceMake": "Apple", "deviceModel": "RealityDevice17,1",
                "osName": "visionOS", "osVersion": "26.5.23O471",
            }),
            visitor: true,
        },
    )
}

/// iOS client: the same HLS playback as visionOS, and it also plays videos
/// made for kids, which visionOS and Android VR refuse.
/// The iOS client's HLS master playlist for a video (used to download videos
/// made for kids, which yt-dlp gets no formats for).
pub fn ios_hls_manifest(video_id: &str) -> Result<String> {
    ios(video_id)?
        .hls_url
        .ok_or_else(|| anyhow!("iOS: no HLS manifest"))
}

fn ios(video_id: &str) -> Result<StreamInfo> {
    hls_client(
        video_id,
        HlsClient {
            label: "iOS",
            source: "ios",
            id: "5",
            version: IOS_VERSION,
            ua: IOS_UA,
            client: json!({
                "clientName": "IOS", "clientVersion": IOS_VERSION,
                "deviceMake": "Apple", "deviceModel": "iPhone16,2",
                "osName": "iPhone", "osVersion": "18.3.2.22D82",
            }),
            visitor: false,
        },
    )
}

/// YouTube Kids iOS client: serves an HLS manifest for Made for Kids videos
/// (including ones where regular `ANDROID` no longer includes muxed formats).
fn ios_kids(video_id: &str) -> Result<StreamInfo> {
    hls_client(
        video_id,
        HlsClient {
            label: "iOS Kids",
            source: "ios_kids",
            id: "18",
            version: IOS_KIDS_VERSION,
            ua: IOS_KIDS_UA,
            client: json!({
                "clientName": "IOS_KIDS", "clientVersion": IOS_KIDS_VERSION,
                "deviceMake": "Apple", "deviceModel": "iPhone16,2",
                "osName": "iPhone", "osVersion": "18.3.2.22D82",
            }),
            visitor: true,
        },
    )
}

/// The visitor id that last got the iOS client an HLS manifest. YouTube puts
/// some visitors in a SABR-only experiment that leaves the manifest out, so a
/// visitor that works is kept.
static IOS_VISITOR: parking_lot::Mutex<String> = parking_lot::Mutex::new(String::new());

fn hls_client(video_id: &str, c: HlsClient) -> Result<StreamInfo> {
    let s = crate::config();
    let label = c.label;
    let call = |vd: &str| -> Result<Value> {
        let mut client = c.client.clone();
        client["userAgent"] = json!(c.ua);
        client["hl"] = json!(s.language);
        client["gl"] = json!(s.region);
        if !vd.is_empty() {
            client["visitorData"] = json!(vd);
        }
        let body = json!({
            "videoId": video_id,
            "contentCheckOk": true,
            "racyCheckOk": true,
            "context": { "client": client }
        });
        let mut headers = vec![
            ("User-Agent", c.ua),
            ("X-YouTube-Client-Name", c.id),
            ("X-YouTube-Client-Version", c.version),
            ("Origin", "https://www.youtube.com"),
        ];
        if !vd.is_empty() {
            headers.push(("X-Goog-Visitor-Id", vd));
        }
        let r = http::post_json(
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            &body,
            &headers,
        )?;
        if let Some(err) = playability_error(&r, Some(label)) {
            return Err(err);
        }
        Ok(r)
    };
    let has_hls = |r: &Value| r.pointer("/streamingData/hlsManifestUrl").is_some();
    let r = if c.visitor {
        call(&visitor_data().unwrap_or_default())?
    } else {
        // the kept visitor first, then fresh ones (each new request is a new visitor)
        let mut last = None;
        for attempt in 0..5 {
            let kept = IOS_VISITOR.lock().clone();
            let vd = if attempt % 2 == 0 {
                kept.clone()
            } else {
                String::new()
            };
            let r = call(&vd)?;
            if has_hls(&r) {
                if vd.is_empty() {
                    if let Some(v) = r
                        .pointer("/responseContext/visitorData")
                        .and_then(Value::as_str)
                    {
                        *IOS_VISITOR.lock() = v.to_string();
                    }
                }
                last = Some(r);
                break;
            }
            if !kept.is_empty() && vd == kept && attempt >= 2 {
                IOS_VISITOR.lock().clear();
            }
            last = Some(r);
        }
        last.ok_or_else(|| anyhow!("{label}: no response"))?
    };
    let mut info = parse_player(&r);
    let hls = info
        .hls_url
        .clone()
        .ok_or_else(|| anyhow!("{label}: no HLS manifest"))?;
    // adaptive URLs from this client need a PO token; only the HLS path is usable
    info.audio.clear();
    info.muxed.clear();
    let (video, audio, hls_orig_lang) = match hls_variants(video_id, &hls, !info.is_live) {
        Ok(v) => v,
        // a manifest whose audio playlist is gone plays without sound: try another client
        Err(e) if e.to_string().starts_with("HLS audio") => return Err(anyhow!("{label}: {e}")),
        Err(_) => Default::default(),
    };
    info.video = video;
    // audio renditions (dubbed tracks): only names, the proxy picks the playlist
    info.audio = audio;
    if info.original_language.is_none() {
        info.original_language = hls_orig_lang;
    }
    info.hls_only = true;
    info.source = c.source;
    Ok(info)
}

/// The variants of an HLS master playlist, as formats for the quality menu,
/// plus its audio renditions (one per language, `audio_language` = display name).
fn hls_variants(
    video_id: &str,
    master_url: &str,
    vod: bool,
) -> Result<(Vec<StreamFormat>, Vec<StreamFormat>, Option<String>)> {
    let text = http::get_text(master_url)?;
    let attr = |l: &str, k: &str| -> Option<String> {
        let rest = l.split(&format!("{k}=")).nth(1)?;
        Some(if let Some(q) = rest.strip_prefix('"') {
            q.split('"').next()?.to_string()
        } else {
            rest.split(',').next()?.to_string()
        })
    };
    let mut out: Vec<StreamFormat> = Vec::new();
    let mut audio: Vec<StreamFormat> = Vec::new();
    let mut hls_orig_lang: Option<String> = None;
    let mut lines = text.lines();
    while let Some(l) = lines.next() {
        if l.starts_with("#EXT-X-MEDIA") && l.contains("TYPE=AUDIO") {
            let lang_code = attr(l, "LANGUAGE")
                .and_then(|c| clean_lang(&c))
                .unwrap_or_default();
            let media_name = hls_media_name(l);
            let is_orig = l.contains("acont=original")
                || l.contains("acont%3Doriginal")
                || media_name
                    .as_deref()
                    .map(is_original_audio_label)
                    .unwrap_or(false);
            if is_orig && !lang_code.is_empty() && hls_orig_lang.is_none() {
                hls_orig_lang = Some(lang_code.clone());
            }
            if let Some(name) = media_name {
                if !audio
                    .iter()
                    .any(|a| a.audio_language.as_deref() == Some(name.as_str()))
                {
                    audio.push(StreamFormat {
                        mime: "audio/hls".into(),
                        is_audio: true,
                        audio_default: is_orig,
                        // the rendition's language code
                        quality_label: lang_code,
                        audio_language: Some(name),
                        ..Default::default()
                    });
                }
            }
            continue;
        }
        if !l.starts_with("#EXT-X-STREAM-INF") {
            continue;
        }
        let Some(url) = lines.next() else { break };
        let (w, h) = attr(l, "RESOLUTION")
            .and_then(|r| {
                r.split_once('x')
                    .and_then(|(w, h)| Some((w.parse().ok()?, h.parse().ok()?)))
            })
            .unwrap_or((0, 0));
        let fps = attr(l, "FRAME-RATE")
            .and_then(|f| f.parse::<f64>().ok())
            .unwrap_or(0.0) as u32;
        let bitrate = attr(l, "BANDWIDTH")
            .and_then(|b| b.parse().ok())
            .unwrap_or(0);
        let class = quality_class(w, h);
        let codecs = attr(l, "CODECS").unwrap_or_default();
        // one entry per quality: keep SDR over HDR, then the higher-bitrate variant
        if let Some(e) = out
            .iter_mut()
            .find(|e| quality_class(e.width, e.height) == class && e.fps == fps)
        {
            let key = |c: &str, b: u64| (!is_hdr_codecs(c), b);
            if key(&codecs, bitrate) > key(&e.codecs, e.bitrate) {
                e.bitrate = bitrate;
                e.url = url.trim().to_string();
                e.codecs = codecs;
            }
            continue;
        }
        out.push(StreamFormat {
            itag: 0,
            url: url.trim().to_string(),
            mime: "application/vnd.apple.mpegurl".into(),
            codecs,
            bitrate,
            width: w,
            height: h,
            fps,
            quality_label: format!(
                "{class}p{}",
                if fps > 30 {
                    fps.to_string()
                } else {
                    String::new()
                }
            ),
            ..Default::default()
        });
    }
    let orig_lang = hls_orig_lang.or_else(|| {
        audio
            .iter()
            .find(|a| a.audio_default && !a.quality_label.is_empty())
            .or_else(|| {
                if audio.len() == 1 {
                    audio.first().filter(|a| !a.quality_label.is_empty())
                } else {
                    None
                }
            })
            .map(|a| a.quality_label.clone())
    });
    if vod {
        // YouTube sometimes serves a manifest whose audio playlists answer 404; mpv/ExoPlayer
        // then plays the picture silently
        let media: Vec<&str> = text
            .lines()
            .filter(|l| {
                l.starts_with("#EXT-X-MEDIA") && l.contains("TYPE=AUDIO") && l.contains("URI=\"")
            })
            .collect();
        let probe = media
            .iter()
            .find(|l| l.contains("acont=original") || l.contains("acont%3Doriginal"))
            .or(media.first())
            .and_then(|l| l.split("URI=\"").nth(1)?.split('"').next());
        if let Some(uri) = probe {
            if let Err(e) = http::get_text(uri) {
                eprintln!("[streams] {video_id}: HLS audio playlist unusable: {e}");
                return Err(anyhow!("HLS audio playlist unavailable"));
            }
        }
    }
    if audio.len() < 2 {
        audio.clear();
    }
    Ok((out, audio, orig_lang))
}

/// NAME="..." of an #EXT-X-MEDIA line.
pub fn hls_media_name(l: &str) -> Option<String> {
    let rest = l
        .split(",NAME=\"")
        .nth(1)
        .or_else(|| l.split(":NAME=\"").nth(1))?;
    Some(rest.split('"').next()?.to_string())
}

/// Which HLS audio rendition to play: the user's pick, else the original
/// (when forced) or the interface-language dub, else the original.
pub fn hls_audio_choice(info: &StreamInfo, picked: Option<&str>) -> Option<String> {
    if info.audio.is_empty() {
        return None;
    }
    if let Some(p) = picked {
        return Some(p.to_string());
    }
    let st = crate::config();
    let original = info
        .audio
        .iter()
        .find(|a| a.audio_default)
        .and_then(|a| a.audio_language.clone());
    if !st.original_audio {
        let lang = st.language.to_lowercase();
        if let Some(a) = info.audio.iter().find(|a| {
            let code = a.quality_label.to_lowercase();
            !lang.is_empty() && (code == lang || code.starts_with(&format!("{lang}-")))
        }) {
            return a.audio_language.clone();
        }
    }
    original
}

fn android_vr(video_id: &str) -> Result<StreamInfo> {
    let s = crate::config();
    let vd = visitor_data().unwrap_or_default();
    let body = json!({
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "context": { "client": {
            "clientName": "ANDROID_VR", "clientVersion": VR_VERSION,
            "deviceMake": "Oculus", "deviceModel": "Quest 3",
            "androidSdkVersion": 32, "osName": "Android", "osVersion": "12L",
            "hl": s.language, "gl": s.region, "visitorData": vd
        }}
    });
    let r = http::post_json(
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
        &body,
        &[
            ("User-Agent", VR_UA),
            ("X-YouTube-Client-Name", "28"),
            ("X-YouTube-Client-Version", VR_VERSION),
            ("X-Goog-Visitor-Id", &vd),
        ],
    )?;
    if let Some(err) = playability_error(&r, None) {
        return Err(err);
    }
    let mut info = parse_player(&r);
    info.source = "innertube";
    if !info.video.is_empty()
        && info.audio.is_empty()
        && info.muxed.is_empty()
        && info.hls_url.is_none()
    {
        eprintln!(
            "[streams] Android VR: {video_id} has {} video formats but no audio",
            info.video.len()
        );
        return Err(anyhow!("Android VR: no audio formats"));
    }
    Ok(info)
}

const ANDROID_VERSION: &str = "20.10.38";
const ANDROID_UA: &str = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip";

const ANDROID_KIDS_VERSION: &str = "10.12.0";
const ANDROID_KIDS_UA: &str =
    "com.google.android.apps.youtube.kids/10.12.0 (Linux; U; Android 11) gzip";

struct AndroidMuxedClient {
    label: &'static str,
    source: &'static str,
    id: &'static str,
    client_name: &'static str,
    version: &'static str,
    ua: &'static str,
}

fn android_muxed_client(video_id: &str, c: AndroidMuxedClient) -> Result<StreamInfo> {
    let s = crate::config();
    let vd = visitor_data().unwrap_or_default();
    let body = json!({
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "context": { "client": {
            "clientName": c.client_name, "clientVersion": c.version,
            "androidSdkVersion": 30, "osName": "Android", "osVersion": "11",
            "hl": s.language, "gl": s.region, "visitorData": vd
        }}
    });
    let r = http::post_json(
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
        &body,
        &[
            ("User-Agent", c.ua),
            ("X-YouTube-Client-Name", c.id),
            ("X-YouTube-Client-Version", c.version),
            ("X-Goog-Visitor-Id", &vd),
        ],
    )?;
    if let Some(err) = playability_error(&r, Some(c.label)) {
        return Err(err);
    }
    let mut info = parse_player(&r);
    // its separate video and audio need a PO token; the muxed file doesn't
    info.video.clear();
    info.audio.clear();
    info.source = c.source;
    if info.muxed.is_empty() && info.hls_url.is_none() {
        return Err(anyhow!("{}: no playable formats", c.label));
    }
    Ok(info)
}

/// The YouTube Android app. Since late 2026 it is the one anonymous client still
/// served videos made for kids (iOS and visionOS get no manifest), though only
/// as a 360p file with sound.
fn android(video_id: &str) -> Result<StreamInfo> {
    android_muxed_client(
        video_id,
        AndroidMuxedClient {
            label: "Android",
            source: "android",
            id: "3",
            client_name: "ANDROID",
            version: ANDROID_VERSION,
            ua: ANDROID_UA,
        },
    )
}

/// YouTube Kids Android app: serves a 360p muxed file when `IOS_KIDS` has no HLS manifest.
fn android_kids(video_id: &str) -> Result<StreamInfo> {
    android_muxed_client(
        video_id,
        AndroidMuxedClient {
            label: "Android Kids",
            source: "android_kids",
            id: "19",
            client_name: "ANDROID_KIDS",
            version: ANDROID_KIDS_VERSION,
            ua: ANDROID_KIDS_UA,
        },
    )
}

const TV5_VERSION: &str = "5.20251120";
const TV5_UA: &str = "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1";

const TV_SIMPLY_VERSION: &str = "1.0";
const TV_SIMPLY_UA: &str = "Mozilla/5.0 (SMART-TV; Linux; Tizen 5.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/5.0 TV Safari/538.1";

const MWEB_UA: &str = "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36";

/// Safari user agent: with a signed-in ("trusted") session the WEB client as
/// Safari answers with pre-merged HLS formats instead of SABR-only data.
const WEB_SAFARI_UA: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.5 Safari/605.1.15,gzip(gfe)";

struct JsMuxedClient {
    label: &'static str,
    source: &'static str,
    id: &'static str,
    client_name: &'static str,
    version: &'static str,
    ua: &'static str,
    origin: &'static str,
}

/// Headers for the signed-in player request: the TV sign-in's bearer token,
/// the browser sign-in's cookies, or both. `None` when neither is connected.
///
/// The cookies are exactly what yt-dlp gets from `--cookies` and what the
/// desktop app's `ytdlp_signed_in` path hands it: the TVHTML5 client accepts
/// them, and unlike the WEB client its adaptive formats need no PO token.
fn signed_in_headers(
    token: Option<&str>,
    web: Option<&crate::WebSession>,
) -> Option<Vec<(&'static str, String)>> {
    if token.is_none() && web.is_none() {
        return None;
    }
    let mut headers: Vec<(&'static str, String)> = vec![
        ("User-Agent", TV5_UA.to_string()),
        ("X-YouTube-Client-Name", "7".to_string()),
        ("X-YouTube-Client-Version", TV5_VERSION.to_string()),
        ("Origin", "https://www.youtube.com".to_string()),
    ];
    if let Some(t) = token {
        headers.push(("Authorization", format!("Bearer {t}")));
    }
    if let Some(w) = web {
        headers.push(("Cookie", w.cookies.clone()));
        headers.push(("X-Origin", "https://www.youtube.com".to_string()));
        headers.push(("X-Goog-AuthUser", "0".to_string()));
        headers.push(("X-Youtube-Bootstrap-Logged-In", "true".to_string()));
        if let Some(p) = w.page_id.as_deref().filter(|p| !p.is_empty()) {
            headers.push(("X-Goog-PageId", p.to_string()));
        }
    }
    Some(headers)
}

fn tv_signed_in(video_id: &str) -> Result<StreamInfo> {
    let token = crate::tv_access_token();
    let web = crate::web_session();
    let Some(headers) = signed_in_headers(token.as_deref(), web.as_ref()) else {
        return Err(anyhow!("TV (signed in): no credentials"));
    };
    let label = if token.is_some() {
        "TV (signed in)"
    } else {
        "TV (browser session)"
    };
    let s = crate::config();
    let player = crate::jsc::player().map_err(|e| anyhow!("{label}: player script: {e}"))?;
    let body = json!({
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "context": { "client": {
            "clientName": "TVHTML5", "clientVersion": TV5_VERSION,
            "deviceMake": "Samsung", "deviceModel": "UKS9800",
            "osName": "Tizen", "osVersion": "2.4.0",
            "userAgent": TV5_UA,
            "hl": s.language, "gl": s.region,
        }},
        "playbackContext": { "contentPlaybackContext": { "signatureTimestamp": player.sts } }
    });
    let header_refs: Vec<(&str, &str)> = headers.iter().map(|(k, v)| (*k, v.as_str())).collect();
    let mut r = http::post_json(
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
        &body,
        &header_refs,
    )?;
    if let Some(err) = playability_error(&r, Some(label)) {
        return Err(err);
    }
    unlock_stream_urls(&mut r, &player).map_err(|e| anyhow!("{label}: {e}"))?;
    let mut info = parse_player(&r);
    sort_formats(&mut info);
    info.source = if token.is_some() {
        "tv-account"
    } else {
        "web-account"
    };
    if info.video.is_empty() && info.muxed.is_empty() && info.hls_url.is_none() {
        return Err(anyhow!("{label}: no playable formats"));
    }
    Ok(info)
}

/// The browser sign-in's HLS path: youtube.com's own WEB client, as Safari,
/// answers a signed-in ("trusted") session with pre-merged 144p–1080p HLS.
/// Unlike its adaptive URLs, that manifest plays without a PO token — the
/// desktop app gets the same through yt-dlp's `web_safari` client — so Made
/// for Kids videos outside the Kids catalog reach full quality here.
fn web_hls_signed_in(video_id: &str) -> Result<StreamInfo> {
    const LABEL: &str = "Web (browser session)";
    let Some(web) = crate::web_session() else {
        return Err(anyhow!("{LABEL}: no cookies"));
    };
    let s = crate::config();
    let body = json!({
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "context": { "client": {
            "clientName": "WEB", "clientVersion": WEB_VERSION,
            "userAgent": WEB_SAFARI_UA,
            "hl": s.language, "gl": s.region,
        }},
    });
    let mut headers = vec![
        ("User-Agent", WEB_SAFARI_UA),
        ("X-YouTube-Client-Name", "1"),
        ("X-YouTube-Client-Version", WEB_VERSION),
        ("Origin", "https://www.youtube.com"),
        ("X-Origin", "https://www.youtube.com"),
        ("X-Goog-AuthUser", "0"),
        ("X-Youtube-Bootstrap-Logged-In", "true"),
        ("Cookie", web.cookies.as_str()),
    ];
    if let Some(p) = web.page_id.as_deref().filter(|p| !p.is_empty()) {
        headers.push(("X-Goog-PageId", p));
    }
    let r = http::post_json(
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
        &body,
        &headers,
    )?;
    if let Some(err) = playability_error(&r, Some(LABEL)) {
        return Err(err);
    }
    let mut info = parse_player(&r);
    let hls = info
        .hls_url
        .clone()
        .ok_or_else(|| anyhow!("{LABEL}: no HLS manifest"))?;
    // the signed-in client's adaptive URLs need a PO token; HLS does not
    info.audio.clear();
    info.muxed.clear();
    let (video, audio, hls_orig_lang) = match hls_variants(video_id, &hls, !info.is_live) {
        Ok(v) => v,
        Err(e) if e.to_string().starts_with("HLS audio") => return Err(anyhow!("{LABEL}: {e}")),
        Err(_) => Default::default(),
    };
    info.video = video;
    info.audio = audio;
    if info.original_language.is_none() {
        info.original_language = hls_orig_lang;
    }
    info.hls_only = true;
    info.source = "web-hls";
    Ok(info)
}

fn js_muxed_client(video_id: &str, c: JsMuxedClient) -> Result<StreamInfo> {
    let s = crate::config();
    let vd = visitor_data().unwrap_or_default();
    let player = crate::jsc::player().map_err(|e| anyhow!("{}: player script: {e}", c.label))?;
    let body = json!({
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "context": { "client": {
            "clientName": c.client_name, "clientVersion": c.version,
            "userAgent": c.ua,
            "hl": s.language, "gl": s.region,
            "visitorData": vd,
        }},
        "playbackContext": { "contentPlaybackContext": { "signatureTimestamp": player.sts } }
    });
    let mut r = http::post_json(
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
        &body,
        &[
            ("User-Agent", c.ua),
            ("X-YouTube-Client-Name", c.id),
            ("X-YouTube-Client-Version", c.version),
            ("X-Goog-Visitor-Id", &vd),
            ("Origin", c.origin),
        ],
    )?;
    if let Some(err) = playability_error(&r, Some(c.label)) {
        return Err(err);
    }
    unlock_stream_urls(&mut r, &player).map_err(|e| anyhow!("{}: {e}", c.label))?;
    let mut info = parse_player(&r);
    // Anonymous adaptive streams from TV Simply / MWEB require a PO token past
    // the initial buffer, whereas muxed 360p (itag 18) plays full-length.
    info.video.clear();
    info.audio.clear();
    info.source = c.source;
    if info.muxed.is_empty() && info.hls_url.is_none() {
        return Err(anyhow!("{}: no playable formats", c.label));
    }
    Ok(info)
}

/// Embedded TV HTML5 client: plays Made for Kids videos outside the Kids
/// catalog as 360p muxed once the `n` parameter is solved via `jsc`.
fn tv_simply(video_id: &str) -> Result<StreamInfo> {
    js_muxed_client(
        video_id,
        JsMuxedClient {
            label: "TV Simply",
            source: "tv_simply",
            id: "75",
            client_name: "TVHTML5_SIMPLY",
            version: TV_SIMPLY_VERSION,
            ua: TV_SIMPLY_UA,
            origin: "https://www.youtube.com",
        },
    )
}

/// Mobile Web client: backup muxed 360p source with JS challenge solving.
fn mweb_muxed(video_id: &str) -> Result<StreamInfo> {
    js_muxed_client(
        video_id,
        JsMuxedClient {
            label: "Mobile Web",
            source: "mweb_muxed",
            id: "2",
            client_name: "MWEB",
            version: WEB_VERSION,
            ua: MWEB_UA,
            origin: "https://m.youtube.com",
        },
    )
}

/// Solves `n` and `signatureCipher` challenges on formats using the player
/// script; formats whose challenges fail to solve lose their `url`.
fn unlock_stream_urls(r: &mut Value, player: &crate::jsc::Player) -> Result<()> {
    struct Entry {
        url: url::Url,
        n: Option<String>,
        sig: Option<(String, String)>,
    }
    fn entry(f: &Value) -> Option<Entry> {
        let (raw_url, sig) = match f.get("url").and_then(Value::as_str) {
            Some(u) => (u.to_string(), None),
            None => {
                let cipher = f.get("signatureCipher").and_then(Value::as_str)?;
                let q: std::collections::HashMap<String, String> =
                    url::form_urlencoded::parse(cipher.as_bytes())
                        .map(|(k, v)| (k.into_owned(), v.into_owned()))
                        .collect();
                let u = q.get("url")?.clone();
                let s = q.get("s")?.clone();
                let sp = q.get("sp").cloned().unwrap_or_else(|| "signature".into());
                (u, Some((s, sp)))
            }
        };
        let parsed = url::Url::parse(&raw_url).ok()?;
        let n = parsed
            .query_pairs()
            .find(|(k, _)| k == "n")
            .map(|(_, v)| v.into_owned());
        Some(Entry {
            url: parsed,
            n,
            sig,
        })
    }
    let lists = ["adaptiveFormats", "formats"];
    let mut entries: Vec<Vec<Option<Entry>>> = Vec::new();
    for list in lists {
        let fs = r
            .pointer(&format!("/streamingData/{list}"))
            .and_then(Value::as_array)
            .cloned()
            .unwrap_or_default();
        entries.push(fs.iter().map(entry).collect());
    }
    let n: Vec<String> = entries
        .iter()
        .flatten()
        .flatten()
        .filter_map(|e| e.n.clone())
        .collect();
    let sig: Vec<String> = entries
        .iter()
        .flatten()
        .flatten()
        .filter_map(|e| e.sig.as_ref().map(|s| s.0.clone()))
        .collect();
    let solved = if n.is_empty() && sig.is_empty() {
        Default::default()
    } else {
        crate::jsc::solve(player, &n, &sig)?
    };
    for (list, list_entries) in lists.iter().zip(entries) {
        let Some(fs) = r
            .pointer_mut(&format!("/streamingData/{list}"))
            .and_then(Value::as_array_mut)
        else {
            continue;
        };
        for (f, e) in fs.iter_mut().zip(list_entries) {
            let Some(mut e) = e else { continue };
            let n_ok = match &e.n {
                Some(c) => match solved.n.get(c) {
                    Some(v) => {
                        let pairs: Vec<(String, String)> = e
                            .url
                            .query_pairs()
                            .map(|(k, val)| {
                                if k == "n" {
                                    (k.into_owned(), v.clone())
                                } else {
                                    (k.into_owned(), val.into_owned())
                                }
                            })
                            .collect();
                        e.url.query_pairs_mut().clear().extend_pairs(pairs);
                        true
                    }
                    None => false,
                },
                None => true,
            };
            let sig_ok = match &e.sig {
                Some((c, sp)) => match solved.sig.get(c) {
                    Some(v) => {
                        e.url.query_pairs_mut().append_pair(sp, v);
                        true
                    }
                    None => false,
                },
                None => true,
            };
            if let Some(obj) = f.as_object_mut() {
                if n_ok && sig_ok {
                    obj.insert("url".into(), json!(e.url.as_str()));
                } else {
                    obj.remove("url");
                }
            }
        }
    }
    Ok(())
}

fn playability_error(r: &Value, label: Option<&str>) -> Option<anyhow::Error> {
    let status = r
        .pointer("/playabilityStatus/status")
        .and_then(Value::as_str)
        .unwrap_or("");
    if status == "OK" {
        return None;
    }
    let reason = r
        .pointer("/playabilityStatus/reason")
        .and_then(Value::as_str)
        .unwrap_or("");
    let detail = match (status.is_empty(), reason.is_empty()) {
        (_, true) => status.to_string(),
        (true, false) => reason.to_string(),
        (false, false) if reason.eq_ignore_ascii_case(status) => reason.to_string(),
        (false, false) => format!("{reason} ({status})"),
    };
    Some(match label {
        Some(l) => anyhow!("{l}: {detail}"),
        None => anyhow!("{detail}"),
    })
}

fn json_u64(v: Option<&Value>) -> Option<u64> {
    let v = v?;
    v.as_u64()
        .or_else(|| v.as_str().and_then(|s| s.parse().ok()))
}

fn parse_format(f: &Value) -> Option<StreamFormat> {
    let url = f.get("url")?.as_str()?.to_string();
    let mime_full = f.get("mimeType").and_then(Value::as_str).unwrap_or("");
    let (mime, codecs) = match mime_full.split_once(';') {
        Some((m, c)) => (
            m.trim().to_string(),
            c.trim()
                .trim_start_matches("codecs=")
                .trim_matches('"')
                .to_string(),
        ),
        None => (mime_full.to_string(), String::new()),
    };
    let is_audio = mime.starts_with("audio");
    Some(StreamFormat {
        itag: f.get("itag").and_then(Value::as_u64).unwrap_or(0) as u32,
        url,
        is_audio,
        bitrate: f.get("bitrate").and_then(Value::as_u64).unwrap_or(0),
        width: f.get("width").and_then(Value::as_u64).unwrap_or(0) as u32,
        height: f.get("height").and_then(Value::as_u64).unwrap_or(0) as u32,
        fps: f.get("fps").and_then(Value::as_u64).unwrap_or(0) as u32,
        quality_label: f
            .get("qualityLabel")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_string(),
        audio_language: f
            .pointer("/audioTrack/displayName")
            .and_then(Value::as_str)
            .map(str::to_string),
        audio_default: f
            .pointer("/audioTrack/audioIsDefault")
            .and_then(Value::as_bool)
            .unwrap_or(true),
        content_length: json_u64(f.get("contentLength")),
        is_muxed: false,
        init_start: json_u64(f.pointer("/initRange/start")),
        init_end: json_u64(f.pointer("/initRange/end")),
        index_start: json_u64(f.pointer("/indexRange/start")),
        index_end: json_u64(f.pointer("/indexRange/end")),
        mime,
        codecs,
    })
}

/// Returns true if an audio track display name marks YouTube's original track
/// across localized UI languages (English, Turkish, Russian, CJK, Arabic, etc.).
pub fn is_original_audio_label(name: &str) -> bool {
    let lower = name.to_lowercase();
    lower.contains("original")
        || lower.contains("orijinal")
        || lower.contains("(orig)")
        || lower.contains("Ð¾Ñ€Ð¸Ð³Ð¸Ð½Ð°Ð»")
        || lower.contains("åŽŸå£°")
        || lower.contains("ã‚ªãƒªã‚¸ãƒŠãƒ«")
        || lower.contains("ì›ë³¸")
        || lower.contains("Ø§Ù„Ø£ØµÙ„ÙŠØ©")
}

/// Validates and normalizes an ISO language code, rejecting placeholders like `"und"` or `"zxx"`.
fn clean_lang(code: &str) -> Option<String> {
    let c = code.trim().trim_end_matches("-orig").trim();
    if c.is_empty() {
        return None;
    }
    let low = c.to_ascii_lowercase();
    if matches!(
        low.as_str(),
        "und" | "zxx" | "mul" | "qaa" | "none" | "unknown"
    ) {
        return None;
    }
    Some(c.to_string())
}

fn extract_xtag_lang(xtags: &str) -> Option<String> {
    xtags
        .split(':')
        .find_map(|part| part.strip_prefix("lang="))
        .and_then(clean_lang)
}

fn extract_innertube_original_lang(r: &Value) -> Option<String> {
    if let Some(sd) = r.get("streamingData") {
        let formats = sd
            .get("adaptiveFormats")
            .and_then(Value::as_array)
            .into_iter()
            .flatten()
            .chain(
                sd.get("formats")
                    .and_then(Value::as_array)
                    .into_iter()
                    .flatten(),
            );

        let mut default_lang: Option<String> = None;
        for f in formats {
            let mime = f.get("mimeType").and_then(Value::as_str).unwrap_or("");
            if !mime.starts_with("audio") {
                continue;
            }
            let xtags = f.get("xtags").and_then(Value::as_str).unwrap_or("");
            let track_id = f
                .pointer("/audioTrack/id")
                .and_then(Value::as_str)
                .unwrap_or("");
            let display = f
                .pointer("/audioTrack/displayName")
                .and_then(Value::as_str)
                .unwrap_or("");
            let is_default = f
                .pointer("/audioTrack/audioIsDefault")
                .and_then(Value::as_bool)
                .unwrap_or(false);
            let is_auto_dub = f
                .pointer("/audioTrack/isAutoDubbed")
                .and_then(Value::as_bool)
                .unwrap_or(false);

            let lang = track_id
                .split('.')
                .next()
                .and_then(clean_lang)
                .or_else(|| extract_xtag_lang(xtags));

            let Some(lang) = lang else { continue };

            if xtags.contains("acont=original")
                || is_original_audio_label(display)
                || track_id.ends_with(".4")
            {
                return Some(lang);
            }
            if is_default && !is_auto_dub && default_lang.is_none() {
                default_lang = Some(lang);
            }
        }
        if default_lang.is_some() {
            return default_lang;
        }
    }

    if let Some(tracks) = r
        .pointer("/captions/playerCaptionsTracklistRenderer/audioTracks")
        .and_then(Value::as_array)
    {
        // Prefer canonical original audio track (suffix ".4") over localized defaultAudioTrackIndex
        if let Some(lang) = tracks.iter().find_map(|tr| {
            let id = tr.get("audioTrackId").and_then(Value::as_str)?;
            id.ends_with(".4")
                .then(|| id.split('.').next())
                .flatten()
                .and_then(clean_lang)
        }) {
            return Some(lang);
        }
        if tracks.len() == 1 {
            if let Some(lang) = tracks[0]
                .get("audioTrackId")
                .and_then(Value::as_str)
                .and_then(|id| id.split('.').next())
                .and_then(clean_lang)
            {
                return Some(lang);
            }
        }
    }
    None
}

fn parse_endscreen(r: &Value) -> Vec<EndScreenElement> {
    let Some(elements) = r
        .pointer("/endscreen/endscreenRenderer/elements")
        .and_then(Value::as_array)
    else {
        return Vec::new();
    };
    let mut out = Vec::new();
    for item in elements {
        let Some(el) = item.get("endscreenElementRenderer") else {
            continue;
        };
        let style = s(el, "/style").unwrap_or_default();
        let left = el.get("left").and_then(Value::as_f64).unwrap_or(0.0) as f32;
        let top = el.get("top").and_then(Value::as_f64).unwrap_or(0.0) as f32;
        let width = el.get("width").and_then(Value::as_f64).unwrap_or(0.0) as f32;
        let aspect_ratio = el
            .get("aspectRatio")
            .and_then(Value::as_f64)
            .unwrap_or(16.0 / 9.0) as f32;
        let start_ms = el
            .get("startMs")
            .and_then(|v| {
                v.as_str()
                    .and_then(|x| x.parse::<f64>().ok())
                    .or_else(|| v.as_f64())
            })
            .unwrap_or(0.0);
        let end_ms = el
            .get("endMs")
            .and_then(|v| {
                v.as_str()
                    .and_then(|x| x.parse::<f64>().ok())
                    .or_else(|| v.as_f64())
            })
            .unwrap_or(0.0);
        if width <= 0.0 || end_ms <= start_ms {
            continue;
        }
        let title = el.get("title").map(text).unwrap_or_default();
        let image = el
            .pointer("/image/thumbnails")
            .and_then(Value::as_array)
            .and_then(|ts| ts.last())
            .and_then(|t| s(t, "/url"));
        let target = if let Some(vid) = s(el, "/endpoint/watchEndpoint/videoId") {
            let pid = s(el, "/endpoint/watchEndpoint/playlistId");
            if style == "PLAYLIST" {
                pid.map(|id| EndScreenTarget::Playlist {
                    id,
                    video_id: Some(vid),
                })
            } else {
                Some(EndScreenTarget::Video {
                    id: vid,
                    playlist_id: pid,
                })
            }
        } else if let Some(pid) = s(el, "/endpoint/watchPlaylistEndpoint/playlistId") {
            Some(EndScreenTarget::Playlist {
                id: pid,
                video_id: None,
            })
        } else if let Some(cid) = s(el, "/endpoint/browseEndpoint/browseId") {
            if cid.starts_with("VL") {
                Some(EndScreenTarget::Playlist {
                    id: cid.trim_start_matches("VL").to_string(),
                    video_id: None,
                })
            } else {
                Some(EndScreenTarget::Channel { id: cid })
            }
        } else {
            None
        };
        if target.is_none() {
            continue;
        }
        out.push(EndScreenElement {
            style,
            title,
            image,
            left,
            top,
            width,
            aspect_ratio: aspect_ratio.max(0.25),
            start_secs: start_ms / 1000.0,
            end_secs: end_ms / 1000.0,
            target,
        });
    }
    out
}

/// Fetches end-screen cards from the web player endpoint when the stream client
/// didn't include them (#334).
pub fn fetch_endscreen(video_id: &str) -> Vec<EndScreenElement> {
    let s = crate::config();
    let body = json!({
        "videoId": video_id,
        "contentCheckOk": true,
        "racyCheckOk": true,
        "context": { "client": {
            "clientName": "WEB",
            "clientVersion": "2.20260101.00.00",
            "hl": s.language,
            "gl": s.region,
        }},
    });
    let headers = [
        ("User-Agent", crate::http::BROWSER_UA),
        ("X-YouTube-Client-Name", "1"),
        ("X-YouTube-Client-Version", "2.20260101.00.00"),
        ("Origin", "https://www.youtube.com"),
    ];
    http::post_json(
        "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
        &body,
        &headers,
    )
    .map(|r| parse_endscreen(&r))
    .unwrap_or_default()
}

fn parse_player(r: &Value) -> StreamInfo {
    let vd = r.get("videoDetails").cloned().unwrap_or(Value::Null);
    let sd = r.get("streamingData").cloned().unwrap_or(Value::Null);
    let mut info = StreamInfo {
        id: s(&vd, "/videoId").unwrap_or_default(),
        title: s(&vd, "/title").unwrap_or_default(),
        author: s(&vd, "/author").unwrap_or_default(),
        channel_id: s(&vd, "/channelId").unwrap_or_default(),
        length_secs: s(&vd, "/lengthSeconds")
            .and_then(|x| x.parse().ok())
            .unwrap_or(0),
        view_count: s(&vd, "/viewCount").and_then(|x| x.parse().ok()),
        description: s(&vd, "/shortDescription").unwrap_or_default(),
        is_live: vd.get("isLive").and_then(Value::as_bool).unwrap_or(false),
        hls_url: s(&sd, "/hlsManifestUrl"),
        loudness_db: r
            .pointer("/playerConfig/audioConfig/loudnessDb")
            .and_then(Value::as_f64),
        endscreen: parse_endscreen(r),
        ..Default::default()
    };
    for f in sd
        .get("adaptiveFormats")
        .and_then(Value::as_array)
        .into_iter()
        .flatten()
    {
        if let Some(sf) = parse_format(f) {
            if sf.is_audio {
                info.audio.push(sf);
            } else {
                info.video.push(sf);
            }
        }
    }
    for f in sd
        .get("formats")
        .and_then(Value::as_array)
        .into_iter()
        .flatten()
    {
        if let Some(mut sf) = parse_format(f) {
            sf.is_muxed = true;
            info.muxed.push(sf);
        }
    }
    for t in r
        .pointer("/captions/playerCaptionsTracklistRenderer/captionTracks")
        .and_then(Value::as_array)
        .into_iter()
        .flatten()
    {
        let url = s(t, "/baseUrl").unwrap_or_default();
        if url.is_empty() {
            continue;
        }
        info.captions.push(CaptionTrack {
            lang: s(t, "/languageCode").unwrap_or_default(),
            name: t.get("name").map(text).unwrap_or_default(),
            json3_url: Some(format!("{}&fmt=json3", url.replace("&fmt=srv3", ""))),
            url: format!("{}&fmt=vtt", url.replace("&fmt=srv3", "")),
            auto: t.get("kind").and_then(Value::as_str) == Some("asr"),
        });
    }
    info.original_language = extract_innertube_original_lang(r);
    let def_audio_idx = r
        .pointer("/captions/playerCaptionsTracklistRenderer/defaultAudioTrackIndex")
        .and_then(Value::as_u64)
        .unwrap_or(0) as usize;
    info.default_caption_index = r
        .pointer("/captions/playerCaptionsTracklistRenderer/audioTracks")
        .and_then(Value::as_array)
        .and_then(|tracks| {
            let orig_track = tracks
                .iter()
                .find(|tr| {
                    tr.get("audioTrackId")
                        .and_then(Value::as_str)
                        .map(|id| id.ends_with(".4"))
                        .unwrap_or(false)
                })
                .or_else(|| {
                    info.original_language.as_deref().and_then(|orig| {
                        tracks.iter().find(|tr| {
                            tr.get("audioTrackId")
                                .and_then(Value::as_str)
                                .and_then(|id| id.split('.').next())
                                .map(|l| l.eq_ignore_ascii_case(orig))
                                .unwrap_or(false)
                        })
                    })
                })
                .or_else(|| tracks.get(def_audio_idx));
            orig_track
                .and_then(|tr| tr.get("defaultCaptionTrackIndex"))
                .and_then(Value::as_u64)
                .map(|i| i as usize)
                .filter(|&i| i < info.captions.len())
        });
    if let Some(spec) = r
        .pointer("/storyboards/playerStoryboardSpecRenderer/spec")
        .and_then(Value::as_str)
    {
        info.storyboard = parse_storyboard(spec);
    }
    sort_formats(&mut info);
    info
}

/// spec: "base|w#h#count#cols#rows#interval#name#sigh|..."
pub fn parse_storyboard(spec: &str) -> Option<Storyboard> {
    let mut parts = spec.split('|');
    let base = parts.next()?;
    let levels: Vec<&str> = parts.collect();
    // pick the highest-resolution level (last)
    let (li, lvl) = levels.iter().enumerate().last()?;
    let f: Vec<&str> = lvl.split('#').collect();
    if f.len() < 8 {
        return None;
    }
    let url = base.replace("$L", &li.to_string()).replace("$N", f[6]) + &format!("&sigh={}", f[7]);
    Some(Storyboard {
        url_template: url,
        width: f[0].parse().ok()?,
        height: f[1].parse().ok()?,
        count: f[2].parse().ok()?,
        cols: f[3].parse().ok()?,
        rows: f[4].parse().ok()?,
        interval_ms: f[5].parse().ok()?,
    })
}

fn sort_formats(info: &mut StreamInfo) {
    info.video
        .sort_by(|a, b| (b.height, b.fps, b.bitrate).cmp(&(a.height, a.fps, a.bitrate)));
    info.audio.sort_by(|a, b| b.bitrate.cmp(&a.bitrate));
}

pub fn quality_class(width: u32, height: u32) -> u32 {
    const LADDER: [u32; 9] = [144, 240, 360, 480, 720, 1080, 1440, 2160, 4320];
    let (short, long) = (width.min(height), width.max(height));
    let eq = if width == 0 {
        height
    } else {
        short.max(long * 9 / 16)
    };
    LADDER
        .iter()
        .copied()
        .min_by_key(|l| (*l as i64 - eq as i64).abs())
        .unwrap_or(eq)
}

pub fn fmt_class(f: &StreamFormat) -> u32 {
    quality_class(f.width, f.height)
}

pub fn is_avc(codecs: &str) -> bool {
    codecs
        .to_ascii_lowercase()
        .split(',')
        .map(str::trim)
        .any(|c| c.starts_with("avc1") || c.starts_with("avc3") || c == "h264")
}

/// Whether a codecs string (one codec or an HLS `CODECS` list) is HDR video:
/// VP9 profile 2 or 10-bit AV1. These look washed out here because the software
/// render path converts them to RGB without tone mapping, so SDR is preferred.
pub fn is_hdr_codecs(codecs: &str) -> bool {
    codecs.to_lowercase().split(',').map(str::trim).any(|c| {
        c.starts_with("vp9.2")
            || c.starts_with("vp09.02")
            || (c.starts_with("av01") && c.split('.').nth(3) == Some("10"))
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hls_media_name_extracts_quoted_name() {
        let line = r#"#EXT-X-MEDIA:URI="https://example.com/a.m3u8",TYPE=AUDIO,GROUP-ID="234",LANGUAGE="vi",NAME="Tiếng Việt - original",DEFAULT=NO"#;
        assert_eq!(
            hls_media_name(line).as_deref(),
            Some("Tiếng Việt - original")
        );
    }

    #[test]
    fn signed_in_headers_use_token_or_browser_cookies() {
        use crate::WebSession;
        // Neither sign-in: no signed-in request is attempted.
        assert!(signed_in_headers(None, None).is_none());

        // TV sign-in: the OAuth bearer token, as before.
        let tv = signed_in_headers(Some("tok"), None).expect("tv headers");
        assert!(
            tv.iter()
                .any(|(k, v)| *k == "Authorization" && v == "Bearer tok")
        );
        assert!(!tv.iter().any(|(k, _)| *k == "Cookie"));

        // Browser ("Sign in with Google") session: the same TVHTML5 request,
        // authenticated by youtube.com's cookies instead of a token.
        let web = WebSession {
            cookies: "SID=a; SAPISID=b".into(),
            page_id: Some("12345".into()),
        };
        let browser = signed_in_headers(None, Some(&web)).expect("browser headers");
        assert!(
            browser
                .iter()
                .any(|(k, v)| *k == "Cookie" && v == "SID=a; SAPISID=b")
        );
        assert!(
            browser
                .iter()
                .any(|(k, v)| *k == "X-Goog-AuthUser" && v == "0")
        );
        assert!(
            browser
                .iter()
                .any(|(k, v)| *k == "X-Goog-PageId" && v == "12345")
        );
        assert!(browser.iter().any(|(k, _)| *k == "X-YouTube-Client-Name"));
        assert!(!browser.iter().any(|(k, _)| *k == "Authorization"));

        // Both connected: the bearer token stays, the cookies ride along.
        let both = signed_in_headers(Some("tok"), Some(&web)).expect("headers");
        assert!(both.iter().any(|(k, _)| *k == "Authorization"));
        assert!(both.iter().any(|(k, _)| *k == "Cookie"));

        // An empty page id is not sent.
        let no_page = WebSession {
            cookies: "SID=a".into(),
            page_id: Some(String::new()),
        };
        let h = signed_in_headers(None, Some(&no_page)).expect("headers");
        assert!(!h.iter().any(|(k, _)| *k == "X-Goog-PageId"));
    }

    #[test]
    fn oembed_metadata_fills_missing_title_author_and_channel() {
        let mut info = StreamInfo::default();
        apply_oembed_metadata(
            &mut info,
            &json!({
                "title": "Tom and Jerry | Quiet Please! (1945 Full Episode) | Warner Classics",
                "author_name": "Warner Bros. Classics",
                "author_url": "https://www.youtube.com/channel/UC1234567890abcdef"
            }),
        );
        assert_eq!(
            info.title,
            "Tom and Jerry | Quiet Please! (1945 Full Episode) | Warner Classics"
        );
        assert_eq!(info.author, "Warner Bros. Classics");
        assert_eq!(info.channel_id, "UC1234567890abcdef");
    }

    #[test]
    fn oembed_metadata_keeps_existing_fields() {
        let mut info = StreamInfo {
            title: "Existing".into(),
            author: "Channel".into(),
            channel_id: "UCkeep".into(),
            ..Default::default()
        };
        apply_oembed_metadata(
            &mut info,
            &json!({
                "title": "Other",
                "author_name": "Other Channel",
                "author_url": "https://www.youtube.com/channel/UCother"
            }),
        );
        assert_eq!(info.title, "Existing");
        assert_eq!(info.author, "Channel");
        assert_eq!(info.channel_id, "UCkeep");
    }

    #[test]
    fn parse_format_reads_string_init_and_index_ranges() {
        let f = json!({
            "itag": 137,
            "url": "https://rr1---sn.googlevideo.com/videoplayback?itag=137",
            "mimeType": "video/mp4; codecs=\"avc1.640028\"",
            "bitrate": 2_500_000,
            "width": 1920,
            "height": 1080,
            "fps": 24,
            "qualityLabel": "1080p",
            "contentLength": "175449001",
            "initRange": { "start": "0", "end": "740" },
            "indexRange": { "start": "741", "end": "3256" }
        });
        let sf = parse_format(&f).expect("format parses");
        assert_eq!(sf.init_start, Some(0));
        assert_eq!(sf.init_end, Some(740));
        assert_eq!(sf.index_start, Some(741));
        assert_eq!(sf.index_end, Some(3256));
        assert_eq!(sf.content_length, Some(175_449_001));
    }

    #[test]
    #[ignore]
    fn live_made_for_kids() {
        crate::set_locale("en".into(), "VN".into());
        for vid in ["-l-HZXD59vI", "e_04ZrNroTo"] {
            invalidate(vid);
            let info = resolve(vid).expect("made for kids video resolves");
            println!(
                "{} -> source={} hls_only={} variants={} hls={}",
                vid,
                info.source,
                info.hls_only,
                info.video.len(),
                info.hls_url.is_some()
            );
            assert!(
                info.hls_only && info.hls_url.is_some() && !info.video.is_empty(),
                "{vid}: unexpected stream info"
            );
        }
        invalidate("dQw4w9WgXcQ");
        let regular = resolve("dQw4w9WgXcQ").expect("regular video resolves");
        assert_eq!(regular.source, "visionos");
    }

    #[test]
    #[ignore]
    fn live_non_kids_catalog_made_for_kids() {
        crate::set_locale("en".into(), "VN".into());
        let vid = "C_Wt5jFtOQs";
        invalidate(vid);
        let info = resolve(vid).expect("non-Kids-catalog Made for Kids video resolves");
        println!(
            "{} -> source={} muxed={} hls={} title={}",
            vid,
            info.source,
            info.muxed.len(),
            info.hls_url.is_some(),
            info.title
        );
        assert!(
            !info.muxed.is_empty() || (info.hls_only && info.hls_url.is_some()),
            "{vid}: unexpected stream info"
        );
        if let Some(fmt) = info.muxed.first() {
            let agent = ureq::Agent::new_with_defaults();
            for range in ["bytes=0-1023", "bytes=1500000-1501023"] {
                let resp = agent
                    .get(&fmt.url)
                    .header("Range", range)
                    .call()
                    .expect("range fetch");
                println!(
                    "{} itag={} {} -> HTTP {}",
                    vid,
                    fmt.itag,
                    range,
                    resp.status()
                );
                assert!(resp.status().as_u16() == 206 || resp.status().as_u16() == 200);
            }
        }
    }
}
