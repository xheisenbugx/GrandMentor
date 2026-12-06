package io.github.xheisenbugx.grandmentor.core

/**
 * JNI surface of `libgm_android.so` (crates/gm-android/src/jni.rs). Every call blocks: call it
 * from a background dispatcher, never the main thread. Use [NativeApi] and [EngineSession]
 * rather than this object directly.
 */
object Native {
    init {
        System.loadLibrary("gm_android")
    }

    /**
     * Gives the Rust HTTPS client (rustls-platform-verifier) the app [context] so it can check
     * certificates against the Android trust store. Call once, before [init]. `null` on success.
     */
    @JvmStatic external fun initTls(context: android.content.Context): String?

    /** Starts the in-process backend once. Returns `null` on success, else the error text. */
    @JvmStatic external fun init(dataDir: String, dbPath: String, cores: Int, apiKey: String?, model: String?): String?

    /** One `/api` request. Returns `"<status>\n<body>"`. */
    @JvmStatic external fun request(method: String, path: String, lang: String, body: String?): String

    /** Replaces the mentor's Claude key/model (`null` key = offline coach only). */
    @JvmStatic external fun setMentor(apiKey: String?, model: String?)

    /** Opens a live-analysis session (the web's `/api/engine/ws`). 0 when none is free. */
    @JvmStatic external fun engineOpen(): Long

    /** Sends one client message (`analyze`, `stop`, `ping`) as JSON. */
    @JvmStatic external fun engineSend(session: Long, message: String)

    /** Next server message as JSON, or `null` after [timeoutMs] / when the session is closed. */
    @JvmStatic external fun enginePoll(session: Long, timeoutMs: Long): String?

    @JvmStatic external fun engineClose(session: Long)

    /** Replays `{"fen","moves"}` with the move rules (pure, microseconds; fine on the UI thread). */
    @JvmStatic external fun chess(request: String): String
}
