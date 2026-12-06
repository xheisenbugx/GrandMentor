package io.github.xheisenbugx.grandmentor.ui.game

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.delay

/**
 * A two-sided chess clock (web `components/clock.js`). Time is kept against a monotonic [now]
 * so it never drifts; the UI ticks only when the visible text changes (tenths under 10 s,
 * whole seconds otherwise). Drive it with [ClockTicker] while composed.
 */
@Stable
class ClockState(
    initialWhiteMs: Long,
    initialBlackMs: Long = initialWhiteMs,
    val incrementMs: Long = 0,
    lowTimeMs: Long? = null,
    private val now: () -> Long = SystemClock::elapsedRealtime,
) {
    private val remaining = longArrayOf(maxOf(0, initialWhiteMs), maxOf(0, initialBlackMs))
    val lowMs: Long = lowTimeMs ?: if (maxOf(initialWhiteMs, initialBlackMs) >= 600_000) 20_000 else 10_000
    private val lowFired = booleanArrayOf(remaining[0] <= lowMs, remaining[1] <= lowMs)
    private var since = 0L
    private var lastRunning: Side? = null

    var running by mutableStateOf<Side?>(null)
        private set
    var flagged by mutableStateOf<Side?>(null)
        private set

    /** Bumped on each visible change so faces recompose. */
    private var frame by mutableLongStateOf(0)

    var onFlag: ((Side) -> Unit)? = null
    var onLowTime: ((Side) -> Unit)? = null

    private fun idx(s: Side) = if (s == Side.White) 0 else 1

    /** Remaining ms for [side], counting the running clock. Reads [frame] so callers recompose. */
    fun timeOf(side: Side): Long {
        frame
        return raw(side)
    }

    private fun raw(side: Side): Long {
        val r = remaining[idx(side)]
        return if (running == side) maxOf(0, r - (now() - since)) else r
    }

    fun times(): Pair<Long, Long> = raw(Side.White) to raw(Side.Black)

    fun setTimes(white: Long? = null, black: Long? = null) {
        commit()
        white?.let { remaining[0] = maxOf(0, it) }
        black?.let { remaining[1] = maxOf(0, it) }
        for (i in 0..1) lowFired[i] = remaining[i] <= lowMs
        frame++
    }

    fun start(side: Side) {
        if (flagged != null) return
        commit()
        running = side
        lastRunning = side
        since = now()
        frame++
    }

    /** The running side finished its move: add its increment and start the opponent. */
    fun press() {
        val mover = running ?: return
        if (flagged != null) return
        commit()
        remaining[idx(mover)] += incrementMs
        if (remaining[idx(mover)] > lowMs) lowFired[idx(mover)] = false
        start(mover.other)
    }

    fun pause() {
        commit()
        running = null
        frame++
    }

    fun resume() {
        val s = lastRunning ?: return
        if (running == null) start(s)
    }

    private fun commit() {
        val r = running ?: return
        val t = now()
        remaining[idx(r)] = maxOf(0, remaining[idx(r)] - (t - since))
        since = t
    }

    /** Milliseconds until the next visible change (web `_schedule`). */
    fun nextDelay(): Long {
        val r = running ?: return -1
        val left = raw(r)
        val wait = if (left < 10_000) (left % 100).let { if (it == 0L) 100 else it } else (left % 1000).let { if (it == 0L) 1000 else it }
        return (wait + 1).coerceIn(16, 1000)
    }

    /** One tick: fires low-time / flag callbacks and refreshes the faces. */
    fun tick() {
        val c = running ?: return
        val left = raw(c)
        if (!lowFired[idx(c)] && left <= lowMs) {
            lowFired[idx(c)] = true
            onLowTime?.invoke(c)
        }
        if (left <= 0) {
            commit()
            remaining[idx(c)] = 0
            running = null
            flagged = c
            frame++
            onFlag?.invoke(c)
            return
        }
        frame++
    }
}

/** Runs [state]'s timer while composed (no timers survive pause, flag, or leaving the screen). */
@Composable
fun ClockTicker(state: ClockState) {
    LaunchedEffect(state, state.running) {
        while (state.running != null) {
            delay(state.nextDelay())
            state.tick()
        }
    }
}

/** One clock face (web `.gm-clock`): inverted while running, red when low or flagged. */
@Composable
fun ClockFace(state: ClockState, side: Side, modifier: Modifier = Modifier, compact: Boolean = false) {
    val c = gm
    val i18n = LocalI18n.current
    val ms = state.timeOf(side)
    val active = state.running == side
    val low = ms <= state.lowMs
    val flagged = state.flagged == side
    val bg by animateColorAsState(
        when {
            flagged -> c.dangerSoft
            active && low -> c.danger
            active -> c.text
            else -> c.surface2
        },
        label = "clockBg",
    )
    val fg = when {
        active && low -> Color.White
        flagged || low -> c.danger
        active -> c.bg
        else -> c.textMuted
    }
    val text = formatClock(ms)
    val reduced = LocalBoardPrefs.current.animationMs == 0
    val spin = if (active && !reduced) {
        rememberInfiniteTransition(label = "clockSpin").animateFloat(0f, 360f, infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart), label = "spin").value
    } else 0f
    Row(
        modifier
            .widthIn(min = if (compact) 80.dp else 96.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .background(bg)
            .then(if (active) Modifier else Modifier.border(1.dp, c.divider, RoundedCornerShape(Radius.sm)))
            .semantics(mergeDescendants = true) {
                contentDescription = i18n.t(if (side == Side.White) "ui.clock.white" else "ui.clock.black") + ", " + text
                if (low && active) liveRegion = LiveRegionMode.Polite
            }
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
    ) {
        Icon(GmIcons.clock, null, tint = fg, modifier = Modifier.size(16.dp).alpha(if (active) 0.8f else 0f).rotate(spin))
        Text(
            text,
            color = fg,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) FontSize.lg else FontSize.xl,
            maxLines = 1,
        )
    }
}
