//! `gm-android`: the Rust side of the native Android app (`android/`).
//!
//! The app is fully offline: it links this crate as `libgm_android.so` and gets the whole
//! GrandMentor backend in-process: engine, bots, review, content, SQLite store and the optional
//! mentor. See [`bridge`] for how requests and live analysis work, and `android/README.md` for the
//! app side.

pub mod bridge;
pub mod chess;
mod jni;

pub use bridge::{Bridge, Config, Reply};
