//! JavaScript challenges in YouTube stream URLs: the `n` parameter and the
//! `signatureCipher` of TV and mobile-web formats are scrambled by YouTube's
//! player script, and an unsolved URL is answered with 403. Solved with
//! yt-dlp's challenge solver scripts (github.com/yt-dlp/ejs, public domain)
//! via a host-provided JavaScript runner (QuickJS on Android) or Node/Deno in
//! host builds.

use super::http;
use anyhow::{Context, Result, anyhow};
use parking_lot::Mutex;
use serde_json::{Value, json};
use std::collections::HashMap;
use std::sync::{Arc, OnceLock, RwLock};
use std::time::{Duration, Instant};

const EJS_RELEASE: &str = "https://github.com/yt-dlp/ejs/releases/latest/download";
const LIB_SCRIPT: &str = "yt.solver.lib.min.js";
const CORE_SCRIPT: &str = "yt.solver.core.min.js";
/// How long a downloaded solver script is kept before checking for a newer release.
const SCRIPT_MAX_AGE: Duration = Duration::from_secs(7 * 24 * 3600);
/// Player scripts do not change frequently; refresh hourly.
const PLAYER_MAX_AGE: Duration = Duration::from_secs(3600);
/// Safety timeout when running an external runtime in host tests.
#[cfg(not(target_os = "android"))]
const HOST_RUN_TIMEOUT: Duration = Duration::from_secs(90);

pub type JsRunner = Arc<dyn Fn(&str) -> Result<String> + Send + Sync>;

static RUNNER: RwLock<Option<JsRunner>> = RwLock::new(None);

/// Registers the host JavaScript runner (called from the Android FFI layer
/// during `init_core`).
pub fn set_runner<F>(runner: F)
where
    F: Fn(&str) -> Result<String> + Send + Sync + 'static,
{
    *RUNNER.write().unwrap() = Some(Arc::new(runner));
}

pub fn has_runner() -> bool {
    RUNNER.read().unwrap().is_some()
}

/// YouTube's current TV player script.
pub struct Player {
    pub id: String,
    pub js: String,
    /// `signatureTimestamp`: player requests without it get "The page needs to be reloaded".
    pub sts: Option<u64>,
}

static PLAYER: Mutex<Option<(Arc<Player>, Instant)>> = Mutex::new(None);

/// The current player script, cached for an hour.
pub fn player() -> Result<Arc<Player>> {
    if let Some((p, t)) = PLAYER.lock().clone() {
        if t.elapsed() < PLAYER_MAX_AGE {
            return Ok(p);
        }
    }
    let api = http::get_text("https://www.youtube.com/iframe_api")?;
    let id = player_id(&api).ok_or_else(|| anyhow!("no player id in iframe_api"))?;
    let known = PLAYER.lock().clone().map(|(p, _)| p).filter(|p| p.id == id);
    let player = match known {
        Some(p) => p,
        None => {
            let js = http::get_text(&format!(
                "https://www.youtube.com/s/player/{id}/tv-player-ias.vflset/tv-player-ias.js"
            ))?;
            let sts = signature_timestamp(&js);
            Arc::new(Player { id, js, sts })
        }
    };
    *PLAYER.lock() = Some((player.clone(), Instant::now()));
    Ok(player)
}

/// `.../s/player/<id>/...` from the iframe API script (slashes are escaped there).
fn player_id(api: &str) -> Option<String> {
    let i = api
        .find("player\\/")
        .map(|i| i + 8)
        .or_else(|| api.find("player/").map(|i| i + 7))?;
    let id: String = api[i..]
        .chars()
        .take_while(|c| c.is_ascii_hexdigit())
        .collect();
    (id.len() == 8).then_some(id)
}

fn signature_timestamp(js: &str) -> Option<u64> {
    let i = js.find("signatureTimestamp")? + "signatureTimestamp".len();
    let rest = js[i..].trim_start_matches([':', '=']);
    rest.chars()
        .take_while(char::is_ascii_digit)
        .collect::<String>()
        .parse()
        .ok()
}

type Scripts = Arc<(String, String)>;
static SCRIPTS: Mutex<Option<(Scripts, Instant)>> = Mutex::new(None);

/// The solver's lib and core scripts: from `data_dir/ejs` when less than a week
/// old, otherwise the latest release (falling back to the cached copy offline).
fn scripts() -> Result<Scripts> {
    if let Some((s, t)) = SCRIPTS.lock().clone() {
        if t.elapsed() < Duration::from_secs(24 * 3600) {
            return Ok(s);
        }
    }
    let dir = crate::config().data_dir.join("ejs");
    let _ = std::fs::create_dir_all(&dir);
    let load = |name: &str| -> Result<String> {
        let path = dir.join(name);
        let fresh = std::fs::metadata(&path)
            .and_then(|m| m.modified())
            .ok()
            .and_then(|m| m.elapsed().ok())
            .is_some_and(|age| age < SCRIPT_MAX_AGE);
        if fresh {
            if let Ok(s) = std::fs::read_to_string(&path) {
                return Ok(s);
            }
        }
        match http::get_text(&format!("{EJS_RELEASE}/{name}")) {
            Ok(code) if code.contains("jsc") || code.len() > 1000 => {
                let _ = std::fs::write(&path, &code);
                Ok(code)
            }
            Ok(_) => Err(anyhow!("unexpected content for {name}")),
            Err(e) => std::fs::read_to_string(&path)
                .map_err(|_| e)
                .context(format!("downloading {name}")),
        }
    };
    let s = Arc::new((load(LIB_SCRIPT)?, load(CORE_SCRIPT)?));
    *SCRIPTS.lock() = Some((s.clone(), Instant::now()));
    Ok(s)
}

#[derive(Default, Debug)]
pub struct Solved {
    pub n: HashMap<String, String>,
    pub sig: HashMap<String, String>,
}

/// Solved challenges by (player id, is signature, challenge).
type SolvedCache = Mutex<HashMap<(String, bool, String), String>>;

fn solved_cache() -> &'static SolvedCache {
    static C: OnceLock<SolvedCache> = OnceLock::new();
    C.get_or_init(Default::default)
}

static PREPROCESSED: Mutex<Option<(String, String)>> = Mutex::new(None);

fn preprocessed_path(player_id: &str) -> std::path::PathBuf {
    crate::config()
        .data_dir
        .join("ejs")
        .join(format!("preprocessed-{player_id}.js"))
}

fn load_preprocessed(player_id: &str) -> Option<String> {
    if let Some((id, code)) = PREPROCESSED.lock().clone() {
        if id == player_id && !code.is_empty() {
            return Some(code);
        }
    }
    let code = std::fs::read_to_string(preprocessed_path(player_id)).ok()?;
    if code.is_empty() {
        return None;
    }
    *PREPROCESSED.lock() = Some((player_id.to_string(), code.clone()));
    Some(code)
}

fn save_preprocessed(player_id: &str, code: &str) {
    if code.is_empty() {
        return;
    }
    *PREPROCESSED.lock() = Some((player_id.to_string(), code.to_string()));
    let path = preprocessed_path(player_id);
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let _ = std::fs::write(path, code);
}

fn clear_preprocessed(player_id: &str) {
    let mut lock = PREPROCESSED.lock();
    if lock.as_ref().is_some_and(|(id, _)| id == player_id) {
        *lock = None;
    }
    let _ = std::fs::remove_file(preprocessed_path(player_id));
}

/// Builds the self-contained solver script handed to Node or the embedded
/// Android JS engine. Unwraps `lib.lib` when present, shims `require(...)`,
/// and accepts either a callable `jsc` or `{ default: fn }`.
fn solver_program(lib: &str, core: &str, data: &Value) -> Result<String> {
    // Provide structuredClone / console / require shims when lib/core are
    // concatenated into one global script; evaluate ends with `__jsc_out;`
    // so embedded engines return the JSON string directly.
    Ok(format!(
        r#"if (typeof globalThis.structuredClone !== "function") {{
  globalThis.structuredClone = function(v, seen) {{
    if (v === null || typeof v !== "object") return v;
    if (!seen) seen = new Map();
    if (seen.has(v)) return seen.get(v);
    if (v instanceof RegExp) return new RegExp(v.source, v.flags);
    if (v instanceof Date) return new Date(v.getTime());
    if (Array.isArray(v)) {{
      var a = new Array(v.length);
      seen.set(v, a);
      for (var i = 0; i < v.length; i++) a[i] = globalThis.structuredClone(v[i], seen);
      return a;
    }}
    var o = {{}};
    seen.set(v, o);
    var ks = Object.keys(v);
    for (var i = 0; i < ks.length; i++) o[ks[i]] = globalThis.structuredClone(v[ks[i]], seen);
    return o;
  }};
}}
if (typeof globalThis.console === "undefined") {{
  globalThis.console = {{ log: function(){{}}, warn: function(){{}}, error: function(){{}}, info: function(){{}}, debug: function(){{}} }};
}}
{}
var _mods = (typeof lib !== "undefined" && lib && lib.lib) ? lib.lib : lib;
Object.assign(globalThis, _mods);
var require = function(m) {{ return (_mods && _mods[m]) || (typeof lib !== "undefined" && lib && lib[m]) || globalThis[m]; }};
globalThis.require = require;
{}
var __jsc_out = JSON.stringify((typeof jsc === "function" ? jsc : jsc.default)({}));
__jsc_out;"#,
        lib,
        core,
        serde_json::to_string(data)?
    ))
}

fn invoke_solver(scripts: &Scripts, data: &Value) -> Result<Value> {
    let program = solver_program(&scripts.0, &scripts.1, data)?;
    let raw = run_js(&program)?;
    let v: Value = serde_json::from_str(raw.trim()).context("solver output is not JSON")?;
    if v.get("type").and_then(Value::as_str) == Some("error") {
        return Err(anyhow!(
            "solver: {}",
            v.get("error")
                .and_then(Value::as_str)
                .unwrap_or("unknown error")
        ));
    }
    Ok(v)
}

/// Solves `n` and signature challenges against the given player. Results are
/// cached per player, so a video whose challenges were seen before costs no
/// JS engine invocation.
pub fn solve(player: &Player, n: &[String], sig: &[String]) -> Result<Solved> {
    let mut out = Solved::default();
    let (mut todo_n, mut todo_sig) = (Vec::new(), Vec::new());
    {
        let cache = solved_cache().lock();
        for c in n {
            match cache.get(&(player.id.clone(), false, c.clone())) {
                Some(v) => {
                    out.n.insert(c.clone(), v.clone());
                }
                None => todo_n.push(c.clone()),
            }
        }
        for c in sig {
            match cache.get(&(player.id.clone(), true, c.clone())) {
                Some(v) => {
                    out.sig.insert(c.clone(), v.clone());
                }
                None => todo_sig.push(c.clone()),
            }
        }
    }
    todo_n.dedup();
    todo_sig.dedup();
    if todo_n.is_empty() && todo_sig.is_empty() {
        return Ok(out);
    }

    let scripts = scripts()?;
    let mut requests = Vec::new();
    if !todo_n.is_empty() {
        requests.push(json!({ "type": "n", "challenges": todo_n }));
    }
    if !todo_sig.is_empty() {
        requests.push(json!({ "type": "sig", "challenges": todo_sig }));
    }

    let cached = load_preprocessed(&player.id).and_then(|pre| {
        let pre_data = json!({
            "type": "preprocessed",
            "preprocessed_player": pre,
            "requests": requests
        });
        match invoke_solver(&scripts, &pre_data) {
            Ok(v) => Some(v),
            Err(_) => {
                clear_preprocessed(&player.id);
                None
            }
        }
    });
    let v = match cached {
        Some(v) => v,
        None => {
            let full_data = json!({
                "type": "player",
                "player": player.js,
                "requests": requests,
                "output_preprocessed": true
            });
            let v = invoke_solver(&scripts, &full_data)?;
            if let Some(p) = v.get("preprocessed_player").and_then(Value::as_str) {
                save_preprocessed(&player.id, p);
            }
            v
        }
    };

    let responses = v
        .get("responses")
        .and_then(Value::as_array)
        .ok_or_else(|| anyhow!("solver: no responses"))?;
    let mut cache = solved_cache().lock();
    for (req, resp) in requests.iter().zip(responses) {
        let is_sig = req["type"] == "sig";
        if resp.get("type").and_then(Value::as_str) == Some("error") {
            continue;
        }
        for (challenge, solved) in resp
            .get("data")
            .and_then(Value::as_object)
            .into_iter()
            .flatten()
        {
            let Some(solved) = solved.as_str() else {
                continue;
            };
            cache.insert(
                (player.id.clone(), is_sig, challenge.clone()),
                solved.to_string(),
            );
            if is_sig { &mut out.sig } else { &mut out.n }
                .insert(challenge.clone(), solved.to_string());
        }
    }
    Ok(out)
}

fn run_js(program: &str) -> Result<String> {
    if let Some(runner) = RUNNER.read().unwrap().clone() {
        return runner(program);
    }
    #[cfg(not(target_os = "android"))]
    {
        return run_host_node(program);
    }
    #[cfg(target_os = "android")]
    {
        Err(anyhow!("no JS evaluator registered for challenge solving"))
    }
}

#[cfg(not(target_os = "android"))]
fn run_host_node(program: &str) -> Result<String> {
    use std::io::{Read, Write};
    use std::process::{Command, Stdio};

    let mut cmd = Command::new("node");
    cmd.arg("-")
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::piped());
    let mut child = cmd
        .spawn()
        .context("starting node for JS challenge solve")?;
    let mut stdin = child.stdin.take().ok_or_else(|| anyhow!("no stdin"))?;
    let wrapped = format!("{program}\nconsole.log(__jsc_out);\n");
    let writer = std::thread::spawn(move || {
        let _ = stdin.write_all(wrapped.as_bytes());
    });
    let mut stdout = child.stdout.take();
    let mut stderr = child.stderr.take();
    let out_reader = std::thread::spawn(move || {
        let mut b = Vec::new();
        if let Some(ref mut p) = stdout {
            let _ = p.read_to_end(&mut b);
        }
        String::from_utf8_lossy(&b).into_owned()
    });
    let err_reader = std::thread::spawn(move || {
        let mut b = Vec::new();
        if let Some(ref mut p) = stderr {
            let _ = p.read_to_end(&mut b);
        }
        String::from_utf8_lossy(&b).into_owned()
    });
    let started = Instant::now();
    let status = loop {
        if let Some(status) = child.try_wait()? {
            break status;
        }
        if started.elapsed() > HOST_RUN_TIMEOUT {
            let _ = child.kill();
            let _ = child.wait();
            return Err(anyhow!("node did not finish in {HOST_RUN_TIMEOUT:?}"));
        }
        std::thread::sleep(Duration::from_millis(20));
    };
    let _ = writer.join();
    let out = out_reader.join().unwrap_or_default();
    if !status.success() {
        let err = err_reader.join().unwrap_or_default();
        return Err(anyhow!("node failed: {}", err.trim()));
    }
    Ok(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_player_id_and_sts() {
        let api = r"var scriptUrl = 'https:\/\/www.youtube.com\/s\/player\/b485e332\/www-widgetapi.vflset\/www-widgetapi.js';";
        assert_eq!(player_id(api).as_deref(), Some("b485e332"));
        assert_eq!(
            player_id("https://www.youtube.com/s/player/0123abcd/base.js").as_deref(),
            Some("0123abcd")
        );
        assert_eq!(player_id("nothing here"), None);
        assert_eq!(
            signature_timestamp("a={signatureTimestamp:20779,b:1}"),
            Some(20779)
        );
        assert_eq!(
            signature_timestamp("signatureTimestamp=20780&x"),
            Some(20780)
        );
        assert_eq!(signature_timestamp("no sts"), None);
    }

    #[test]
    fn solver_program_unwraps_lib_lib_and_default_export() {
        let nested_lib = "var lib = { lib: { meriyah: { parse: function(v) { return 'parsed:' + v; } }, astring: {} } };";
        let default_core = "var jsc = (function() { var parser = require('meriyah'); return { default: function(data) { return { type: 'result', data: parser.parse(data.x) }; } }; })();";
        let program = solver_program(nested_lib, default_core, &serde_json::json!({ "x": 1 })).unwrap();
        assert!(program.contains("lib.lib"));
        assert!(program.contains("globalThis.require = require"));
        assert!(program.contains("jsc.default"));
        if std::process::Command::new("node").arg("--version").output().is_ok_and(|o| o.status.success()) {
            let out = run_host_node(&program).unwrap();
            let v: Value = serde_json::from_str(out.trim()).unwrap();
            assert_eq!(v["type"], "result");
            assert_eq!(v["data"], "parsed:1");
        }
    }

    #[test]
    fn solver_program_keeps_flat_lib_and_function_export() {
        let flat_lib = "var lib = { meriyah: { parse: function(v) { return 'old:' + v; } }, astring: {} };";
        let fn_core = "var jsc = function(data) { return { type: 'result', data: require('meriyah').parse(data.x) }; };";
        let program = solver_program(flat_lib, fn_core, &serde_json::json!({ "x": 1 })).unwrap();
        assert!(program.contains("Object.assign(globalThis, _mods)"));
        if std::process::Command::new("node").arg("--version").output().is_ok_and(|o| o.status.success()) {
            let out = run_host_node(&program).unwrap();
            let v: Value = serde_json::from_str(out.trim()).unwrap();
            assert_eq!(v["type"], "result");
            assert_eq!(v["data"], "old:1");
        }
    }
}
