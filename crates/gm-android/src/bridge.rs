//! The bridge itself, free of JNI so it can be unit-tested on the host.
//!
//! - [`Bridge::request`] runs one request through the same `/api` router the server uses
//!   (`gm_server::api::router`), in-process: no socket, no port, no server process. Every endpoint,
//!   JSON shape and error message in docs/CONTRACT.md §4 is therefore identical on Android.
//! - Engine sessions ([`Bridge::engine_open`] …) replace `GET /api/engine/ws`: the app sends the
//!   same JSON messages (`analyze` / `stop` / `ping`) and polls for the same replies (`info`
//!   throttled to ≤ 10/s, `done`, `error`, `pong`).

use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::Arc;
use std::time::{Duration, Instant};

use axum::body::Body;
use axum::http::{header, Method, Request, StatusCode};
use axum::Router;
use parking_lot::{Mutex, RwLock};
use serde::Deserialize;
use serde_json::{json, Value};
use tokio::runtime::Runtime;
use tokio::sync::mpsc;
use tower::ServiceExt as _;

use gm_engine::{EnginePool, SearchInfo};
use gm_server::AppState;

/// Largest request body the app may send (same limit as the server).
pub const MAX_BODY_BYTES: usize = gm_server::MAX_BODY_BYTES;
/// Backup files may be much larger; the server raises its limit for these two routes only
/// (`routes/backup.rs`), and so does the bridge.
pub const MAX_BACKUP_BODY_BYTES: usize = gm_store::backup::MAX_BACKUP_BYTES + 64 * 1024;
/// Largest response body read back (backups and PGN exports are the big ones).
const MAX_RESPONSE_BYTES: usize = 64 * 1024 * 1024;
/// Open engine sessions at once (one per screen that shows live analysis).
pub const MAX_SESSIONS: usize = 8;
/// Same limits as `/api/engine/ws`.
const MAX_MOVETIME_MS: u64 = 30_000;
const DEFAULT_MOVETIME_MS: u64 = 3_000;
const INFO_INTERVAL: Duration = Duration::from_millis(100);
const OUT_QUEUE: usize = 32;
/// Longest a single `engine_poll` may block.
const MAX_POLL_MS: u64 = 5_000;

/// Start-up options, chosen by the app for the device.
#[derive(Clone, Debug)]
pub struct Config {
    /// Folder with `openings.json`, `puzzles.json`, … and `i18n/` (copied from the APK assets).
    pub data_dir: PathBuf,
    /// SQLite database in the app's private storage.
    pub db_path: PathBuf,
    /// Engines in the pool (searches that can run at once).
    pub engines: usize,
    /// Transposition table per engine, MB.
    pub tt_mb: usize,
    /// Anthropic API key for the optional mentor; `None` = rule-based coach only.
    pub api_key: Option<String>,
    pub model: Option<String>,
}

impl Config {
    /// Sensible defaults for a phone with `cores` CPU cores: leave one core for the UI.
    pub fn for_device(data_dir: PathBuf, db_path: PathBuf, cores: usize) -> Config {
        Config {
            data_dir,
            db_path,
            engines: cores.saturating_sub(1).clamp(1, 4),
            tt_mb: 16,
            api_key: None,
            model: None,
        }
    }
}

/// A response from the in-process router.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Reply {
    pub status: u16,
    pub body: String,
}

struct Session {
    out_tx: mpsc::Sender<String>,
    out_rx: tokio::sync::Mutex<mpsc::Receiver<String>>,
    current: Mutex<Option<Running>>,
}

struct Running {
    stop: Arc<AtomicBool>,
    task: tokio::task::JoinHandle<()>,
}

impl Running {
    fn cancel(&self, abort: bool) {
        self.stop.store(true, Ordering::Relaxed);
        if abort {
            self.task.abort();
        }
    }
}

pub struct Bridge {
    rt: Runtime,
    state: RwLock<AppState>,
    router: RwLock<Router>,
    sessions: Mutex<HashMap<u64, Arc<Session>>>,
    next_session: AtomicU64,
}

fn build_router(state: AppState) -> Router {
    Router::new()
        .nest(
            "/api",
            gm_server::api::router().layer(axum::middleware::from_fn(gm_server::lang::localize_errors)),
        )
        .with_state(state)
}

impl Bridge {
    /// Load content, open the database and start the engines. Blocking (≈ the server's start-up);
    /// the app calls it once, off the main thread.
    pub fn start(cfg: Config) -> anyhow::Result<Bridge> {
        let rt = tokio::runtime::Builder::new_multi_thread()
            .worker_threads(2)
            .enable_all()
            .thread_name("gm-bridge")
            .build()?;
        let content = gm_content::Content::load(&cfg.data_dir)?;
        let store = gm_store::Store::open(&cfg.db_path)?;
        let mentor = Arc::new(gm_mentor::Mentor::new(cfg.api_key, cfg.model));
        let state = AppState::new(Arc::new(content), EnginePool::new(cfg.engines, cfg.tt_mb), store, mentor);
        let router = build_router(state.clone());
        Ok(Bridge {
            rt,
            state: RwLock::new(state),
            router: RwLock::new(router),
            sessions: Mutex::new(HashMap::new()),
            next_session: AtomicU64::new(1),
        })
    }

    /// Replace the mentor (the user saved or removed an API key in Settings).
    pub fn set_mentor(&self, api_key: Option<String>, model: Option<String>) {
        let mut state = self.state.write();
        state.mentor = Arc::new(gm_mentor::Mentor::new(api_key, model));
        *self.router.write() = build_router(state.clone());
    }

    /// One `/api` request. `path` includes the query (`/api/games?limit=3`); `lang` is the app's
    /// language (`en`, `es`, …), sent as `Accept-Language` like the browser does.
    pub fn request(&self, method: &str, path: &str, lang: &str, body: Option<String>) -> Reply {
        let fail = |status: StatusCode, msg: &str| Reply {
            status: status.as_u16(),
            body: json!({ "error": msg }).to_string(),
        };
        let Ok(method) = Method::from_bytes(method.as_bytes()) else {
            return fail(StatusCode::BAD_REQUEST, "bad method");
        };
        if !path.starts_with("/api/") {
            return fail(StatusCode::NOT_FOUND, "not found");
        }
        if body.as_ref().is_some_and(|b| b.len() > body_limit(&method, path)) {
            return fail(StatusCode::PAYLOAD_TOO_LARGE, "request too large");
        }
        let mut req = Request::builder()
            .method(method)
            .uri(path)
            .header(header::ACCEPT_LANGUAGE, lang)
            // The server's handlers treat requests from the device itself as trusted (no PIN).
            .header(header::HOST, "localhost");
        if body.is_some() {
            req = req.header(header::CONTENT_TYPE, "application/json");
        }
        let req = match req.body(body.map(Body::from).unwrap_or_else(Body::empty)) {
            Ok(r) => r,
            Err(_) => return fail(StatusCode::BAD_REQUEST, "bad request"),
        };
        let router = self.router.read().clone();
        self.rt.block_on(async move {
            let res = match router.oneshot(req).await {
                Ok(r) => r,
                Err(never) => match never {},
            };
            let status = res.status().as_u16();
            match axum::body::to_bytes(res.into_body(), MAX_RESPONSE_BYTES).await {
                Ok(bytes) => Reply { status, body: String::from_utf8_lossy(&bytes).into_owned() },
                Err(_) => fail(StatusCode::INTERNAL_SERVER_ERROR, "response too large"),
            }
        })
    }

    // ---- Live analysis (replaces /api/engine/ws) -------------------------------------------

    /// Open a session; `None` when [`MAX_SESSIONS`] are already open.
    pub fn engine_open(&self) -> Option<u64> {
        let mut sessions = self.sessions.lock();
        if sessions.len() >= MAX_SESSIONS {
            return None;
        }
        let id = self.next_session.fetch_add(1, Ordering::Relaxed);
        let (out_tx, out_rx) = mpsc::channel(OUT_QUEUE);
        sessions.insert(id, Arc::new(Session { out_tx, out_rx: tokio::sync::Mutex::new(out_rx), current: Mutex::new(None) }));
        Some(id)
    }

    /// Send one client message (`{"type":"analyze","id":…,"fen":…,"multipv":3,"movetime_ms":…}`,
    /// `{"type":"stop"}` or `{"type":"ping","id":…}`), exactly as over the websocket.
    pub fn engine_send(&self, session: u64, message: &str) {
        let Some(s) = self.sessions.lock().get(&session).cloned() else { return };
        let cmd: ClientMsg = match serde_json::from_str(message) {
            Ok(c) => c,
            Err(e) => {
                let _ = s.out_tx.try_send(error_message(&Value::Null, &format!("invalid message: {e}")));
                return;
            }
        };
        match cmd.kind.as_str() {
            "analyze" => {
                if let Some(prev) = s.current.lock().take() {
                    prev.cancel(true);
                }
                let pos = match gm_engine::parse_fen(&cmd.fen) {
                    Ok(p) => p,
                    Err(e) => {
                        let _ = s.out_tx.try_send(error_message(&cmd.id, &e));
                        return;
                    }
                };
                let limits = gm_server::api::clamp_limits(
                    cmd.depth,
                    cmd.movetime_ms,
                    cmd.nodes,
                    cmd.multipv,
                    MAX_MOVETIME_MS,
                    DEFAULT_MOVETIME_MS,
                );
                let stop = Arc::new(AtomicBool::new(false));
                let pool = self.state.read().pool.clone();
                let task = self.rt.spawn(run_analysis(pool, pos, limits, Arc::clone(&stop), cmd.id, s.out_tx.clone()));
                *s.current.lock() = Some(Running { stop, task });
            }
            "stop" => {
                if let Some(prev) = s.current.lock().take() {
                    prev.cancel(false);
                }
            }
            "ping" => {
                let _ = s.out_tx.try_send(json!({ "type": "pong", "id": cmd.id }).to_string());
            }
            other => {
                let _ = s.out_tx.try_send(error_message(&cmd.id, &format!("unknown message type {other:?}")));
            }
        }
    }

    /// Next message for the session, waiting up to `timeout_ms` (capped at 5 s). `None` on
    /// timeout or for an unknown/closed session.
    pub fn engine_poll(&self, session: u64, timeout_ms: u64) -> Option<String> {
        let s = self.sessions.lock().get(&session).cloned()?;
        let wait = Duration::from_millis(timeout_ms.min(MAX_POLL_MS));
        self.rt.block_on(async move {
            let mut rx = s.out_rx.lock().await;
            tokio::time::timeout(wait, rx.recv()).await.ok().flatten()
        })
    }

    /// Stop the session's search and forget it.
    pub fn engine_close(&self, session: u64) {
        if let Some(s) = self.sessions.lock().remove(&session) {
            if let Some(prev) = s.current.lock().take() {
                prev.cancel(true);
            }
        }
    }

    pub fn open_sessions(&self) -> usize {
        self.sessions.lock().len()
    }
}

impl Drop for Bridge {
    fn drop(&mut self) {
        for (_, s) in self.sessions.lock().drain() {
            if let Some(prev) = s.current.lock().take() {
                prev.cancel(true);
            }
        }
    }
}

/// Body limit for one request: the backup upload routes take whole backup files.
fn body_limit(method: &Method, path: &str) -> usize {
    let route = path.split('?').next().unwrap_or(path);
    if *method == Method::POST && matches!(route, "/api/backup/preview" | "/api/backup/import") {
        MAX_BACKUP_BODY_BYTES
    } else {
        MAX_BODY_BYTES
    }
}

#[derive(Deserialize, Default)]
#[serde(default)]
struct ClientMsg {
    #[serde(rename = "type")]
    kind: String,
    id: Value,
    fen: String,
    multipv: Option<usize>,
    movetime_ms: Option<u64>,
    depth: Option<u8>,
    nodes: Option<u64>,
}

/// `{"type": kind, "id": id, ...SearchInfo}` — the websocket's message shape.
fn info_message(kind: &str, id: &Value, info: &SearchInfo) -> String {
    let mut v = serde_json::to_value(info).unwrap_or_else(|_| json!({}));
    if let Value::Object(map) = &mut v {
        map.insert("type".into(), Value::String(kind.into()));
        map.insert("id".into(), id.clone());
    }
    v.to_string()
}

fn error_message(id: &Value, error: &str) -> String {
    json!({ "type": "error", "id": id, "error": error }).to_string()
}

async fn run_analysis(
    pool: EnginePool,
    pos: shakmaty::Chess,
    limits: gm_engine::SearchLimits,
    stop: Arc<AtomicBool>,
    id: Value,
    out: mpsc::Sender<String>,
) {
    // If this task is aborted, make sure a search still running on a blocking thread stops too.
    struct Guard(Arc<AtomicBool>);
    impl Drop for Guard {
        fn drop(&mut self) {
            self.0.store(true, Ordering::Relaxed);
        }
    }
    let _guard = Guard(Arc::clone(&stop));
    let (stop2, id2, out2) = (Arc::clone(&stop), id.clone(), out.clone());
    let result = tokio::spawn(async move {
        pool.with_engine(move |engine| {
            if stop2.load(Ordering::Relaxed) {
                return None; // cancelled while waiting for an engine
            }
            let mut last_sent: Option<Instant> = None;
            let info = engine.search(&pos, &limits, &stop2, &mut |info| {
                if stop2.load(Ordering::Relaxed) || info.lines.is_empty() {
                    return;
                }
                let now = Instant::now();
                if last_sent.is_none_or(|t| now.duration_since(t) >= INFO_INTERVAL) {
                    last_sent = Some(now);
                    // Never block the search thread: drop the update if the app is slow.
                    let _ = out2.try_send(info_message("info", &id2, info));
                }
            });
            Some(info)
        })
        .await
    });
    match result.await {
        Ok(Some(info)) => {
            let _ = out.send(info_message("done", &id, &info)).await;
        }
        Ok(None) => {}
        Err(e) if e.is_panic() => {
            let _ = out.send(error_message(&id, "engine error")).await;
        }
        Err(_) => {}
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn data_dir() -> PathBuf {
        PathBuf::from(env!("CARGO_MANIFEST_DIR")).join("../../data")
    }

    fn bridge(tag: &str) -> (Bridge, PathBuf) {
        let dir = std::env::temp_dir().join(format!("gm-android-{tag}-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).expect("tmp dir");
        let mut cfg = Config::for_device(data_dir(), dir.join("gm.db"), 3);
        cfg.tt_mb = 4;
        (Bridge::start(cfg).expect("bridge starts"), dir)
    }

    #[test]
    fn device_defaults_leave_a_core_for_the_ui() {
        let c = Config::for_device(PathBuf::new(), PathBuf::new(), 8);
        assert_eq!(c.engines, 4);
        assert_eq!(Config::for_device(PathBuf::new(), PathBuf::new(), 1).engines, 1);
        assert_eq!(Config::for_device(PathBuf::new(), PathBuf::new(), 3).engines, 2);
    }

    #[test]
    fn serves_the_same_api_as_the_server() {
        let (b, dir) = bridge("api");
        let r = b.request("GET", "/api/health", "en", None);
        assert_eq!(r.status, 200, "{}", r.body);
        let v: Value = serde_json::from_str(&r.body).expect("json");
        assert_eq!(v["ok"], true);
        assert!(v["content"]["puzzles"].as_u64().unwrap_or(0) > 0, "content loaded: {}", r.body);

        let bots: Value = serde_json::from_str(&b.request("GET", "/api/bots", "en", None).body).expect("json");
        assert!(bots.as_array().is_some_and(|a| a.len() > 5));

        // Writes go to the app's own database.
        let r = b.request("PUT", "/api/profile", "en", Some(json!({ "name": "Ana" }).to_string()));
        assert_eq!(r.status, 200, "{}", r.body);
        let p: Value = serde_json::from_str(&b.request("GET", "/api/profile", "en", None).body).expect("json");
        assert_eq!(p["name"], "Ana");
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn errors_are_json_and_localized() {
        let (b, dir) = bridge("err");
        let r = b.request("GET", "/api/games/999999", "es", None);
        assert_eq!(r.status, 404);
        let v: Value = serde_json::from_str(&r.body).expect("json");
        assert!(v["error"].is_string());
        assert_eq!(b.request("GET", "/index.html", "en", None).status, 404, "only /api is served");
        assert_eq!(b.request("BAD METHOD", "/api/health", "en", None).status, 400);
        let big = "x".repeat(MAX_BODY_BYTES + 1);
        assert_eq!(b.request("POST", "/api/games", "en", Some(big)).status, 413);
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }

    fn health(b: &Bridge) -> Value {
        serde_json::from_str(&b.request("GET", "/api/health", "en", None).body).expect("json")
    }

    #[test]
    fn set_mentor_switches_the_llm_on_and_off() {
        let (b, dir) = bridge("mentor");
        assert_eq!(health(&b)["llm_enabled"], false, "no key at start-up");
        // A dummy key: nothing is sent anywhere by this test.
        b.set_mentor(Some("sk-ant-test-0000".into()), Some("claude-opus-5-5".into()));
        assert_eq!(health(&b)["llm_enabled"], true);
        b.set_mentor(Some("   ".into()), None);
        assert_eq!(health(&b)["llm_enabled"], false, "a blank key means no key");
        b.set_mentor(Some("sk-ant-test-0000".into()), None);
        b.set_mentor(None, None);
        assert_eq!(health(&b)["llm_enabled"], false);
        // The rest of the API keeps working after the router is rebuilt.
        assert_eq!(b.request("GET", "/api/bots", "en", None).status, 200);
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn backup_routes_accept_large_bodies() {
        let (b, dir) = bridge("bigbody");
        let big = format!("{{\"x\":\"{}\"}}", "x".repeat(MAX_BODY_BYTES + 10));
        for path in ["/api/backup/preview", "/api/backup/import?mode=merge"] {
            let r = b.request("POST", path, "en", Some(big.clone()));
            assert_ne!(r.status, 413, "{path}: {}", r.body);
            assert_eq!(r.status, 400, "{path}: the route itself rejects a non-backup file: {}", r.body);
        }
        assert_eq!(b.request("POST", "/api/games", "en", Some(big.clone())).status, 413);
        assert_eq!(b.request("PUT", "/api/backup/preview", "en", Some(big)).status, 413, "only POST");
        assert_eq!(body_limit(&Method::POST, "/api/backup/import?mode=replace&confirm=replace"), MAX_BACKUP_BODY_BYTES);
        assert_eq!(body_limit(&Method::POST, "/api/backup/importx"), MAX_BODY_BYTES);
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn engine_session_streams_info_then_done() {
        let (b, dir) = bridge("eng");
        let s = b.engine_open().expect("session");
        b.engine_send(s, &json!({ "type": "analyze", "id": 7, "fen": "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1", "multipv": 2, "depth": 6 }).to_string());
        let mut done = None;
        for _ in 0..100 {
            let Some(msg) = b.engine_poll(s, 2_000) else { continue };
            let v: Value = serde_json::from_str(&msg).expect("json");
            assert_eq!(v["id"], 7);
            if v["type"] == "done" {
                done = Some(v);
                break;
            }
            assert_eq!(v["type"], "info");
        }
        let done = done.expect("search finished");
        assert_eq!(done["lines"].as_array().map(Vec::len), Some(2), "multipv 2: {done}");
        b.engine_send(s, &json!({ "type": "ping", "id": "p" }).to_string());
        let pong: Value = serde_json::from_str(&b.engine_poll(s, 2_000).expect("pong")).expect("json");
        assert_eq!(pong["type"], "pong");
        b.engine_send(s, "{not json");
        let err: Value = serde_json::from_str(&b.engine_poll(s, 2_000).expect("error")).expect("json");
        assert_eq!(err["type"], "error");
        b.engine_close(s);
        assert_eq!(b.engine_poll(s, 10), None);
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn stop_ends_a_long_search_promptly() {
        let (b, dir) = bridge("stop");
        let s = b.engine_open().expect("session");
        b.engine_send(s, &json!({ "type": "analyze", "id": 1, "fen": "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3", "movetime_ms": 20_000 }).to_string());
        std::thread::sleep(Duration::from_millis(300));
        let t = Instant::now();
        b.engine_send(s, r#"{"type":"stop"}"#);
        let mut got_done = false;
        while t.elapsed() < Duration::from_secs(5) {
            if let Some(m) = b.engine_poll(s, 500) {
                if serde_json::from_str::<Value>(&m).is_ok_and(|v| v["type"] == "done") {
                    got_done = true;
                    break;
                }
            }
        }
        assert!(got_done, "stop sends done with the best result so far");
        assert!(t.elapsed() < Duration::from_secs(3), "stopped in {:?}", t.elapsed());
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn sessions_are_bounded() {
        let (b, dir) = bridge("cap");
        let ids: Vec<u64> = (0..MAX_SESSIONS).map(|_| b.engine_open().expect("session")).collect();
        assert_eq!(b.engine_open(), None);
        b.engine_close(ids[0]);
        assert!(b.engine_open().is_some());
        drop(b);
        let _ = std::fs::remove_dir_all(dir);
    }
}
