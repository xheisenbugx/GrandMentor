package io.github.xheisenbugx.grandmentor.ui.puzzles

import android.icu.text.DateFormat
import android.icu.text.NumberFormat
import android.icu.text.RelativeDateTimeFormatter
import android.os.Build
import android.os.SystemClock
import android.provider.Settings as SystemSettings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.decode
import io.github.xheisenbugx.grandmentor.settings.Settings
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * What the puzzle pages need from the app: the API, per-device storage, sounds, the move rules and
 * the user's settings. Provided by [LocalServices] in the app; tests provide a fake via [LocalPuzzleEnv].
 */
class PuzzleEnv(
    val api: Api,
    val local: LocalStore?,
    val sound: (String) -> Unit,
    val rules: Rules = NativeRules,
    val settings: () -> Settings = { Settings() },
    /** Local wall-clock time (daily puzzle key, calendar). */
    val now: () -> Long = System::currentTimeMillis,
)

val LocalPuzzleEnv = staticCompositionLocalOf<PuzzleEnv?> { null }

@Composable
fun puzzleEnv(): PuzzleEnv {
    LocalPuzzleEnv.current?.let { return it }
    val s = LocalServices.current
    return remember(s) { PuzzleEnv(s.api, s.local, { name -> s.playSound(name) }, NativeRules, { s.settings.value }) }
}

/** `DELETE` with a decoded reply (the foundation has get/post/put). */
suspend inline fun <reified T> Api.delete(path: String): T = decode(call("DELETE", path))

/** True for a cancelled coroutine (the web's `isAbort`). */
fun Throwable.isCancel(): Boolean = this is CancellationException

/** The server's message, or the exception's. */
val Throwable.text: String get() = (this as? ApiException)?.message ?: message ?: toString()

// ----- Themes --------------------------------------------------------------------------------

private val THEME_EMOJI = mapOf(
    "mate" to "♚", "mateIn1" to "1️⃣", "mateIn2" to "2️⃣", "mateIn3" to "3️⃣", "fork" to "🍴", "pin" to "📌", "skewer" to "🍢",
    "discoveredAttack" to "💥", "hangingPiece" to "🎁", "backRankMate" to "🧱", "sacrifice" to "🔥", "endgame" to "🏁",
    "opening" to "📖", "middlegame" to "⚔️", "promotion" to "👑", "deflection" to "↪️", "trappedPiece" to "🪤",
    "doubleCheck" to "⚡", "smotheredMate" to "🐴", "kingsideAttack" to "🎯", "defensiveMove" to "🛡️",
)

fun themeEmoji(id: String): String = THEME_EMOJI[id] ?: "♟"

/** Themes that describe length / evaluation are noise as filters for beginners. */
val HIDDEN_FILTER_THEMES = setOf("short", "long", "veryLong", "oneMove", "crushing", "advantage", "equality", "master", "masterVsMaster", "superGM")

/** `themes.<id>` when translated, else "camelCase" → "Camel Case" (web `themeLabel`). */
fun themeLabel(i18n: I18n, id: String): String {
    if (id.isNotEmpty() && i18n.has("themes.$id")) return i18n.t("themes.$id")
    return id.replace(Regex("([a-z])([A-Z0-9])"), "$1 $2").replaceFirstChar { it.uppercase() }
}

/** Visible filter themes, most puzzles first. */
fun filterThemes(list: List<ThemeCount>): List<ThemeCount> =
    list.filter { it.theme.isNotEmpty() && it.theme !in HIDDEN_FILTER_THEMES }.sortedByDescending { it.count ?: 0 }

fun sideLabel(i18n: I18n, side: Side): String = i18n.t(if (side == Side.White) "puzzles.white" else "puzzles.black")

fun toMove(i18n: I18n, side: Side): String = i18n.t("puzzles.toMove", "side" to sideLabel(i18n, side))

// ----- Dates and numbers -----------------------------------------------------------------------

fun localeOf(i18n: I18n): Locale = Locale.forLanguageTag(i18n.language.locale)

/** `YYYY-MM-DD` in local time (web `todayKey`). */
fun todayKey(millis: Long, tz: TimeZone = TimeZone.getDefault()): String {
    val c = Calendar.getInstance(tz).apply { timeInMillis = millis }
    return String.format(Locale.ROOT, "%04d-%02d-%02d", c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
}

fun dailyKey(millis: Long) = "gm.puzzles.daily.${todayKey(millis)}"

/** The web's `store(key)` value: a string. */
fun LocalStore.string(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

fun LocalStore.putString(key: String, value: String) = set(key, JsonPrimitive(value))

/** `Intl.DateTimeFormat` with a skeleton (`"MMM"`, `"EEE"`, `"EEEEMMMMd"`), trailing dot removed like the web. */
fun formatDate(i18n: I18n, millis: Long, skeleton: String, stripDot: Boolean = false, utc: Boolean = false): String {
    val f = DateFormat.getInstanceForSkeleton(skeleton, localeOf(i18n))
    if (utc) f.timeZone = android.icu.util.TimeZone.getTimeZone("UTC")
    val s = f.format(Date(millis))
    return if (stripDot) s.removeSuffix(".") else s
}

fun formatFullDate(i18n: I18n, millis: Long): String =
    DateFormat.getDateInstance(DateFormat.FULL, localeOf(i18n)).format(Date(millis))

/** Noon UTC of a `YYYY-MM-DD` day (web `new Date(`${d}T12:00:00Z`)`), or null. */
fun dayMillis(ymd: String): Long? {
    val m = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$").matchEntire(ymd.trim()) ?: return null
    val c = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    c.clear()
    c.set(m.groupValues[1].toInt(), m.groupValues[2].toInt() - 1, m.groupValues[3].toInt(), 12, 0, 0)
    return c.timeInMillis
}

fun formatNumber(i18n: I18n, n: Number): String = NumberFormat.getInstance(localeOf(i18n)).format(n)

/** "in 3 hours" for a number of seconds from now (web `relTime`). */
fun relTime(i18n: I18n, secs: Long?): String {
    val s = maxOf(0L, secs ?: 0L)
    if (s < 60) return i18n.t("puzzles.mistakes.inAMoment")
    return runCatching {
        val f = RelativeDateTimeFormatter.getInstance(localeOf(i18n))
        val (q, unit) = when {
            s < 3600 -> Math.round(s / 60.0) to 0
            s < 86400 -> Math.round(s / 3600.0) to 1
            else -> Math.round(s / 86400.0) to 2
        }
        if (Build.VERSION.SDK_INT >= 28) {
            val u = when (unit) {
                0 -> RelativeDateTimeFormatter.RelativeDateTimeUnit.MINUTE
                1 -> RelativeDateTimeFormatter.RelativeDateTimeUnit.HOUR
                else -> RelativeDateTimeFormatter.RelativeDateTimeUnit.DAY
            }
            f.format(q.toDouble(), u)
        } else {
            val u = when (unit) {
                0 -> RelativeDateTimeFormatter.RelativeUnit.MINUTES
                1 -> RelativeDateTimeFormatter.RelativeUnit.HOURS
                else -> RelativeDateTimeFormatter.RelativeUnit.DAYS
            }
            f.format(q.toDouble(), RelativeDateTimeFormatter.Direction.NEXT, u)
        }
    }.getOrDefault("")
}

// ----- Motion --------------------------------------------------------------------------------

/** The web's `reducedMotion()`: the Motion setting, or the system's "remove animations". */
@Composable
fun reducedMotion(): Boolean {
    val env = puzzleEnv()
    val ctx = LocalContext.current
    val system = remember(ctx) {
        runCatching { SystemSettings.Global.getFloat(ctx.contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }.getOrDefault(false)
    }
    val motion = env.settings().motion
    return motion == "reduce" || (motion == "system" && system)
}

// ----- Announcements -------------------------------------------------------------------------

/** Board-move announcer for a [PuzzleRunner] (the web board's `_announceMove`). */
@Composable
fun rememberMoveAnnouncer(): (MoveInfo, Side, Boolean) -> Unit {
    val announcer = LocalAnnouncer.current
    return remember(announcer) { { mv: MoveInfo, side: Side, mine: Boolean -> announcer?.announceMove(mv, side, mine) } }
}

/** Announces [text] politely whenever it changes (the web's `aria-live` status card). */
@Composable
fun AnnounceOnChange(text: String, assertive: Boolean = false) {
    val announcer = LocalAnnouncer.current
    LaunchedEffect(text) {
        if (text.isNotBlank()) announcer?.announce(text, assertive)
    }
}

// ----- Stopwatch -----------------------------------------------------------------------------

/**
 * Elapsed time on a puzzle (web `Stopwatch`). Time while the app is in the background doesn't
 * count: [StopwatchLifecycle] pauses it, so `time_ms` is the time actually spent.
 */
@Stable
class Stopwatch(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private var acc = 0L
    private var start = 0L
    private var wanted = false
    private var visible = true
    var running by mutableStateOf(false)
        private set
    /** Bumps while running so a display recomposes. */
    var tick by mutableLongStateOf(0L)
        private set

    val ms: Long get() = acc + if (running) clock() - start else 0L

    fun reset() {
        stop()
        acc = 0
        tick++
    }

    fun run() {
        wanted = true
        sync()
    }

    fun stop() {
        wanted = false
        pause()
    }

    fun setVisible(v: Boolean) {
        visible = v
        sync()
    }

    private fun sync() = if (wanted && visible) resume() else pause()

    private fun resume() {
        if (running) return
        start = clock()
        running = true
    }

    private fun pause() {
        if (!running) return
        acc += clock() - start
        running = false
        tick++
    }

    fun refresh() {
        tick++
    }
}

/** Pauses [sw] while the app is stopped and refreshes its display every 250 ms while it runs. */
@Composable
fun StopwatchLifecycle(sw: Stopwatch) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, sw) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_STOP -> sw.setVisible(false)
                Lifecycle.Event.ON_START -> sw.setVisible(true)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose {
            owner.lifecycle.removeObserver(obs)
            sw.stop()
        }
    }
    LaunchedEffect(sw.running) {
        while (sw.running) {
            delay(250)
            sw.refresh()
        }
    }
}

@Composable
fun i18n(): I18n = LocalI18n.current
