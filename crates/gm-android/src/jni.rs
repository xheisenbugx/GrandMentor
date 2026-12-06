//! JNI entry points for `io.github.xheisenbugx.grandmentor.core.Native` (android/core).
//!
//! Thin wrappers: strings in, strings out, no `unsafe` blocks. Each entry point runs inside
//! `EnvUnowned::with_env`, which catches panics so nothing unwinds into the JVM, and calls into
//! the bridge are also wrapped in `catch_unwind` so a panic there returns the same fallback reply
//! as before (an error status) instead of a Java exception. Calls block, so the app makes them
//! from a background dispatcher, never the main thread (except `chess`, which is fast and pure).
#![allow(unsafe_code)] // `#[no_mangle]` only; there is no `unsafe` block in this file.

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::PathBuf;
use std::sync::OnceLock;

use jni::errors::ThrowRuntimeExAndDefault;
use jni::objects::{JClass, JString};
use jni::sys::{jint, jlong};
use jni::{Env, EnvUnowned};

use crate::bridge::{Bridge, Config};

static BRIDGE: OnceLock<Bridge> = OnceLock::new();

type JniResult<T> = jni::errors::Result<T>;

/// A Java string argument as Rust, `None` for `null` (or unreadable text).
fn read(env: &Env, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    s.try_to_string(env).ok()
}

/// A Rust reply as a Java string, `null` for `None`.
fn out<'local>(env: &mut Env<'local>, s: Option<String>) -> JniResult<JString<'local>> {
    match s {
        Some(s) => env.new_string(s),
        None => Ok(JString::null()),
    }
}

fn guarded<T>(fallback: T, f: impl FnOnce() -> T) -> T {
    catch_unwind(AssertUnwindSafe(f)).unwrap_or(fallback)
}

/// `init(dataDir, dbPath, cores, apiKey?, model?)`: `null` on success (or if already started),
/// otherwise the error text.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_init<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    data_dir: JString<'caller>,
    db_path: JString<'caller>,
    cores: jint,
    api_key: JString<'caller>,
    model: JString<'caller>,
) -> JString<'caller> {
    unowned
        .with_env(|env| -> JniResult<JString<'caller>> {
            let (Some(data_dir), Some(db_path)) = (read(env, &data_dir), read(env, &db_path)) else {
                return out(env, Some("missing paths".into()));
            };
            let api_key = read(env, &api_key);
            let model = read(env, &model);
            let result = guarded(Err("start-up panicked".to_string()), || {
                if BRIDGE.get().is_some() {
                    return Ok(());
                }
                let mut cfg = Config::for_device(PathBuf::from(data_dir), PathBuf::from(db_path), usize::try_from(cores).unwrap_or(2));
                cfg.api_key = api_key;
                cfg.model = model;
                let bridge = Bridge::start(cfg).map_err(|e| format!("{e:#}"))?;
                let _ = BRIDGE.set(bridge);
                Ok(())
            });
            out(env, result.err())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

/// `request(method, path, lang, body?)` → `"<status>\n<body>"`.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_request<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    method: JString<'caller>,
    path: JString<'caller>,
    lang: JString<'caller>,
    body: JString<'caller>,
) -> JString<'caller> {
    unowned
        .with_env(|env| -> JniResult<JString<'caller>> {
            let method = read(env, &method).unwrap_or_default();
            let path = read(env, &path).unwrap_or_default();
            let lang = read(env, &lang).unwrap_or_else(|| "en".into());
            let body = read(env, &body);
            let reply = guarded("500\n{\"error\":\"internal error\"}".to_string(), || match BRIDGE.get() {
                Some(b) => {
                    let r = b.request(&method, &path, &lang, body);
                    format!("{}\n{}", r.status, r.body)
                }
                None => "503\n{\"error\":\"not started\"}".to_string(),
            });
            out(env, Some(reply))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

/// `setMentor(apiKey?, model?)`.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_setMentor<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    api_key: JString<'caller>,
    model: JString<'caller>,
) {
    unowned
        .with_env(|env| -> JniResult<()> {
            let api_key = read(env, &api_key);
            let model = read(env, &model);
            guarded((), || {
                if let Some(b) = BRIDGE.get() {
                    b.set_mentor(api_key, model);
                }
            });
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

/// `engineOpen()` → session id, or 0 when none is free / not started.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_engineOpen<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
) -> jlong {
    unowned
        .with_env(|_env| -> JniResult<jlong> {
            Ok(guarded(0, || {
                BRIDGE
                    .get()
                    .and_then(Bridge::engine_open)
                    .and_then(|id| jlong::try_from(id).ok())
                    .unwrap_or(0)
            }))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_engineSend<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    session: jlong,
    message: JString<'caller>,
) {
    unowned
        .with_env(|env| -> JniResult<()> {
            let Some(message) = read(env, &message) else { return Ok(()) };
            guarded((), || {
                if let (Some(b), Ok(id)) = (BRIDGE.get(), u64::try_from(session)) {
                    b.engine_send(id, &message);
                }
            });
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

/// `enginePoll(session, timeoutMs)` → next message or `null`.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_enginePoll<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    session: jlong,
    timeout_ms: jlong,
) -> JString<'caller> {
    unowned
        .with_env(|env| -> JniResult<JString<'caller>> {
            let msg = guarded(None, || {
                let (b, id) = (BRIDGE.get()?, u64::try_from(session).ok()?);
                b.engine_poll(id, u64::try_from(timeout_ms).unwrap_or(0))
            });
            out(env, msg)
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_engineClose<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    session: jlong,
) {
    unowned
        .with_env(|_env| -> JniResult<()> {
            guarded((), || {
                if let (Some(b), Ok(id)) = (BRIDGE.get(), u64::try_from(session)) {
                    b.engine_close(id);
                }
            });
            Ok(())
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

/// `chess(requestJson)` → replayed game JSON (see [`crate::chess::position`]). Pure, needs no
/// `init`, fast enough for the UI thread.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_chess<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    request: JString<'caller>,
) -> JString<'caller> {
    unowned
        .with_env(|env| -> JniResult<JString<'caller>> {
            let request = read(env, &request).unwrap_or_default();
            let reply = guarded("{\"error\":\"internal error\"}".to_string(), || crate::chess::position(&request));
            out(env, Some(reply))
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}

/// `initTls(context)`: lets HTTPS from Rust (the mentor's Claude calls) verify certificates with
/// the Android trust store. `rustls-platform-verifier` reaches it through the JVM and panics on
/// first use unless it was given the app `Context` first. Call once, before `init`. Returns
/// `null` on success, else the error text.
#[cfg(target_os = "android")]
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_initTls<'caller>(
    mut unowned: EnvUnowned<'caller>,
    _class: JClass<'caller>,
    context: jni::objects::JObject<'caller>,
) -> JString<'caller> {
    unowned
        .with_env(|env| -> JniResult<JString<'caller>> {
            match rustls_platform_verifier::android::init_with_env(env, context) {
                Ok(()) => Ok(JString::null()),
                Err(e) => env.new_string(format!("TLS set-up failed: {e}")),
            }
        })
        .resolve::<ThrowRuntimeExAndDefault>()
}
