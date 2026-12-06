package io.github.xheisenbugx.grandmentor.core

import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/** Start-up state of the in-process backend. */
sealed interface BackendState {
    data object Starting : BackendState
    data class Ready(val startMs: Long) : BackendState
    data class Failed(val error: String) : BackendState
}

/**
 * Owns the Rust backend: unpacks content, starts the bridge off the main thread as soon as the
 * process starts (so it overlaps the first frame), and exposes [api] once ready.
 */
class Backend(private val context: Context, private val lang: () -> String) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<BackendState>(BackendState.Starting)
    val state: StateFlow<BackendState> = _state.asStateFlow()

    /** Calls wait for start-up, so screens can issue requests right away. */
    val api: Api = object : Api {
        private val native = NativeApi(lang)
        override suspend fun call(method: String, path: String, body: String?): ApiResponse =
            when (val s = state.first { it !is BackendState.Starting }) {
                is BackendState.Failed -> ApiResponse(503, """{"error":${GmJson.encodeToString(s.error)}}""")
                else -> native.call(method, path, body)
            }
    }

    fun start() {
        scope.launch {
            val t0 = SystemClock.elapsedRealtime()
            _state.value = runCatching {
                val dataDir = File(context.filesDir, "content/data")
                val copied = ContentInstaller(context.assets::list, context.assets::open).install("data", dataDir, versionStamp())
                val t1 = SystemClock.elapsedRealtime()
                Log.i(TAG, "content ${if (copied) "unpacked" else "up to date"} in ${t1 - t0} ms")
                val db = context.getDatabasePath("grandmentor.db").apply { parentFile?.mkdirs() }
                val cores = Runtime.getRuntime().availableProcessors()
                // HTTPS (the optional mentor) checks certificates with the Android trust store;
                // without this the first Claude call would fail. Offline features don't need it.
                runCatching { Native.initTls(context.applicationContext) }
                    .onSuccess { e -> if (e != null) Log.w(TAG, "TLS set-up failed: $e") }
                    .onFailure { e -> Log.w(TAG, "TLS set-up failed: ${e.javaClass.simpleName}") }
                // The user's Claude key (Settings → Mentor), if any. Never logged.
                val mentor = runCatching { MentorKeyStore.forDevice(context).load() }.getOrNull()
                val err = Native.init(dataDir.absolutePath, db.absolutePath, cores, mentor?.key, mentor?.model)
                if (err != null) BackendState.Failed(err) else BackendState.Ready(SystemClock.elapsedRealtime() - t0)
            }.getOrElse { BackendState.Failed(it.message ?: it.toString()) }
            Log.i(TAG, "backend ${_state.value}")
        }
    }

    private fun versionStamp(): String {
        val pm = context.packageManager
        val info: PackageInfo = pm.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
        return "$code-${info.lastUpdateTime}"
    }

    private companion object {
        const val TAG = "GrandMentor"
    }
}
