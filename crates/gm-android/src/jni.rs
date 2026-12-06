//! JNI entry points for `io.github.xheisenbugx.grandmentor.core.Native` (android/core).
//!
//! Thin wrappers: strings in, strings out, no `unsafe` blocks. Every call is wrapped in
//! `catch_unwind` because a panic must never unwind into the JVM. Calls block, so the app makes
//! them from a background dispatcher, never the main thread.
#![allow(unsafe_code)] // `#[no_mangle]` only; there is no `unsafe` block in this file.

use std::panic::{catch_unwind, AssertUnwindSafe};
use std::path::PathBuf;
use std::sync::OnceLock;

use jni::objects::{JClass, JString};
use jni::sys::{jint, jlong, jstring};
use jni::JNIEnv;

use crate::bridge::{Bridge, Config};

static BRIDGE: OnceLock<Bridge> = OnceLock::new();

fn read(env: &mut JNIEnv, s: &JString) -> Option<String> {
    if s.is_null() {
        return None;
    }
    env.get_string(s).ok().map(Into::into)
}

fn out(env: &mut JNIEnv, s: Option<String>) -> jstring {
    match s {
        Some(s) => env.new_string(s).map(|j| j.into_raw()).unwrap_or(std::ptr::null_mut()),
        None => std::ptr::null_mut(),
    }
}

fn guarded<T>(fallback: T, f: impl FnOnce() -> T) -> T {
    catch_unwind(AssertUnwindSafe(f)).unwrap_or(fallback)
}

/// `init(dataDir, dbPath, cores, apiKey?, model?)`: `null` on success (or if already started),
/// otherwise the error text.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_init<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    data_dir: JString<'l>,
    db_path: JString<'l>,
    cores: jint,
    api_key: JString<'l>,
    model: JString<'l>,
) -> jstring {
    let (Some(data_dir), Some(db_path)) = (read(&mut env, &data_dir), read(&mut env, &db_path)) else {
        return out(&mut env, Some("missing paths".into()));
    };
    let api_key = read(&mut env, &api_key);
    let model = read(&mut env, &model);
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
    out(&mut env, result.err())
}

/// `request(method, path, lang, body?)` → `"<status>\n<body>"`.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_request<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    method: JString<'l>,
    path: JString<'l>,
    lang: JString<'l>,
    body: JString<'l>,
) -> jstring {
    let method = read(&mut env, &method).unwrap_or_default();
    let path = read(&mut env, &path).unwrap_or_default();
    let lang = read(&mut env, &lang).unwrap_or_else(|| "en".into());
    let body = read(&mut env, &body);
    let reply = guarded("500\n{\"error\":\"internal error\"}".to_string(), || match BRIDGE.get() {
        Some(b) => {
            let r = b.request(&method, &path, &lang, body);
            format!("{}\n{}", r.status, r.body)
        }
        None => "503\n{\"error\":\"not started\"}".to_string(),
    });
    out(&mut env, Some(reply))
}

/// `setMentor(apiKey?, model?)`.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_setMentor<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    api_key: JString<'l>,
    model: JString<'l>,
) {
    let api_key = read(&mut env, &api_key);
    let model = read(&mut env, &model);
    guarded((), || {
        if let Some(b) = BRIDGE.get() {
            b.set_mentor(api_key, model);
        }
    });
}

/// `engineOpen()` → session id, or 0 when none is free / not started.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_engineOpen<'l>(
    _env: JNIEnv<'l>,
    _class: JClass<'l>,
) -> jlong {
    guarded(0, || {
        BRIDGE
            .get()
            .and_then(Bridge::engine_open)
            .and_then(|id| jlong::try_from(id).ok())
            .unwrap_or(0)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_engineSend<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    session: jlong,
    message: JString<'l>,
) {
    let Some(message) = read(&mut env, &message) else { return };
    guarded((), || {
        if let (Some(b), Ok(id)) = (BRIDGE.get(), u64::try_from(session)) {
            b.engine_send(id, &message);
        }
    });
}

/// `enginePoll(session, timeoutMs)` → next message or `null`.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_enginePoll<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    session: jlong,
    timeout_ms: jlong,
) -> jstring {
    let msg = guarded(None, || {
        let (b, id) = (BRIDGE.get()?, u64::try_from(session).ok()?);
        b.engine_poll(id, u64::try_from(timeout_ms).unwrap_or(0))
    });
    out(&mut env, msg)
}

#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_engineClose<'l>(
    _env: JNIEnv<'l>,
    _class: JClass<'l>,
    session: jlong,
) {
    guarded((), || {
        if let (Some(b), Ok(id)) = (BRIDGE.get(), u64::try_from(session)) {
            b.engine_close(id);
        }
    });
}

/// `chess(requestJson)` → replayed game JSON (see [`crate::chess::position`]). Pure, needs no
/// `init`, fast enough for the UI thread.
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_chess<'l>(
    mut env: JNIEnv<'l>,
    _class: JClass<'l>,
    request: JString<'l>,
) -> jstring {
    let request = read(&mut env, &request).unwrap_or_default();
    let reply = guarded("{\"error\":\"internal error\"}".to_string(), || crate::chess::position(&request));
    out(&mut env, Some(reply))
}

/// `initTls(context)`: lets HTTPS from Rust (the mentor's Claude calls) verify certificates with
/// the Android trust store. `rustls-platform-verifier` reaches it through the JVM and panics on
/// first use unless it was given the app `Context` first. Call once, before `init`. Returns
/// `null` on success, else the error text. Written with jni 0.22 (the verifier's own version):
/// `EnvUnowned::with_env` catches panics, so nothing unwinds into the JVM.
#[cfg(target_os = "android")]
#[no_mangle]
pub extern "system" fn Java_io_github_xheisenbugx_grandmentor_core_Native_initTls<'caller>(
    mut env: jni22::EnvUnowned<'caller>,
    _class: jni22::objects::JClass<'caller>,
    context: jni22::objects::JObject<'caller>,
) -> jni22::objects::JString<'caller> {
    env.with_env(|env| -> jni22::errors::Result<jni22::objects::JString<'caller>> {
        match rustls_platform_verifier::android::init_with_env(env, context) {
            Ok(()) => Ok(jni22::objects::JString::null()),
            Err(e) => env.new_string(format!("TLS set-up failed: {e}")),
        }
    })
    .resolve::<jni22::errors::ThrowRuntimeExAndDefault>()
}
