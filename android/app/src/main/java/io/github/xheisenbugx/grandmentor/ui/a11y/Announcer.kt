package io.github.xheisenbugx.grandmentor.ui.a11y

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.settings.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ROLES = mapOf('p' to "pawn", 'n' to "knight", 'b' to "bishop", 'r' to "rook", 'q' to "queen", 'k' to "king")

/** Localized piece name without colour: "knight" (web announcer `pieceName`). */
fun pieceName(i18n: I18n, role: Char?): String = ROLES[role?.lowercaseChar()]?.let { i18n.t("a11y.pieces.$it") } ?: ""

/**
 * "White knight to f3", "Black captures on d5, check" (web announcer `describeMove`).
 * [side] is the side that played the move.
 */
fun describeMove(i18n: I18n, mv: MoveInfo, side: Side): String {
    val s = side.code
    val params = arrayOf(
        "piece" to pieceName(i18n, mv.piece),
        "square" to mv.to,
        "from" to mv.from,
        "captured" to pieceName(i18n, mv.captured),
        "promo" to pieceName(i18n, mv.promotion),
    )
    val san = mv.san
    val base = when {
        'k' in mv.flags || (san.startsWith("O-O") && !san.startsWith("O-O-O")) -> i18n.t("a11y.moves.castleShort.$s")
        'q' in mv.flags || san.startsWith("O-O-O") -> i18n.t("a11y.moves.castleLong.$s")
        mv.promotion != null && mv.captured != null -> i18n.t("a11y.moves.capturePromote.$s", *params)
        mv.promotion != null -> i18n.t("a11y.moves.promote.$s", *params)
        'e' in mv.flags -> i18n.t("a11y.moves.enPassant.$s", *params)
        mv.captured != null -> i18n.t("a11y.moves.capture.$s", *params)
        else -> i18n.t("a11y.moves.move.$s", *params)
    }
    return when {
        san.endsWith("#") -> i18n.t("a11y.moves.withMate", "move" to base)
        san.endsWith("+") -> i18n.t("a11y.moves.withCheck", "move" to base)
        else -> base
    }
}

/**
 * Screen-reader announcements and moves read aloud (web `components/announcer.js` + `speech.js`).
 * Messages within 150 ms are joined into one; the same text is not repeated within 1.2 s.
 * [AnnouncerHost] renders the live region; screens use [LocalAnnouncer].
 */
class Announcer(
    private val settings: () -> Settings,
    private val i18n: () -> I18n,
    private val speech: Speech?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queues = mapOf(false to ArrayList<String>(), true to ArrayList<String>())
    private val jobs = HashMap<Boolean, Job>()
    private val recent = LinkedHashMap<String, Long>()

    /** The text the live region shows; changes are read by TalkBack. */
    var polite by mutableStateOf("")
        private set
    var assertive by mutableStateOf("")
        private set

    /** Announce [message] (already translated). [assertive] interrupts (errors, results). */
    fun announce(message: String, assertive: Boolean = false, dedupe: Boolean = true) {
        var text = message.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return
        text = text.replaceFirstChar { it.uppercase() }
        val now = clock()
        if (dedupe) recent[text]?.let { if (now - it < DEDUPE_MS) return }
        recent[text] = now
        if (recent.size > 32) recent.entries.removeAll { now - it.value > DEDUPE_MS }
        val q = queues.getValue(assertive)
        val line = if (text.last() in ".!?…") text else "$text."
        if (line !in q) q += line
        while (q.size > MAX_QUEUE) q.removeAt(0)
        jobs[assertive]?.cancel()
        jobs[assertive] = scope.launch {
            delay(DEBOUNCE_MS)
            val joined = q.joinToString(" ").take(MAX_LEN)
            q.clear()
            // Clear first so the same text after the de-dupe window is read again.
            if (assertive) this@Announcer.assertive = "" else polite = ""
            delay(30)
            if (assertive) this@Announcer.assertive = joined else polite = joined
        }
    }

    /**
     * A move was played: announce it (setting `announceMoves`) and read it aloud (`speakMoves`;
     * the user's own moves only with `speakOwnMoves`). [mine] = the user made it.
     */
    fun announceMove(mv: MoveInfo, side: Side, mine: Boolean = false) {
        val s = settings()
        if (!s.announceMoves && !s.speakMoves) return
        val text = describeMove(i18n(), mv, side)
        if (text.isEmpty()) return
        if (s.announceMoves) announce(text)
        if (s.speakMoves && (!mine || s.speakOwnMoves)) speech?.speak(text.replaceFirstChar { it.uppercase() }, i18n().language.locale)
    }

    /** "White to move" / "Your move". */
    fun announceTurn(side: Side, you: Boolean = false) {
        if (!settings().announceMoves) return
        announce(i18n().t(if (you) "a11y.turn.you" else if (side == Side.Black) "a11y.turn.black" else "a11y.turn.white"))
    }

    /** Say [text] now (settings previews). */
    fun speak(text: String): Boolean = speech?.speak(text, i18n().language.locale) ?: false

    /** Drop pending messages and stop speaking (leaving a screen). */
    fun clear() {
        speech?.cancel()
        jobs.values.forEach { it.cancel() }
        queues.values.forEach { it.clear() }
    }

    private companion object {
        const val DEBOUNCE_MS = 150L
        const val DEDUPE_MS = 1200L
        const val MAX_QUEUE = 6
        const val MAX_LEN = 400
    }
}

val LocalAnnouncer = staticCompositionLocalOf<Announcer?> { null }

/** The invisible live regions; place once near the root. */
@Composable
fun AnnouncerHost(announcer: Announcer) {
    val polite = announcer.polite
    val assertive = announcer.assertive
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; if (polite.isNotEmpty()) contentDescription = polite })
    Box(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Assertive; if (assertive.isNotEmpty()) contentDescription = assertive })
}
