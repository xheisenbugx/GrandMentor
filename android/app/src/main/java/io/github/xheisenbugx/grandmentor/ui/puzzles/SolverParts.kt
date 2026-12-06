package io.github.xheisenbugx.grandmentor.ui.puzzles

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.game.MoveInput
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlin.math.roundToInt

/** What the solver panel shows (web `st.feedback`). */
enum class Feedback {
    Loading, Ready, Correct, Wrong, Solved, SolvedLate, Solution, Error;

    val done: Boolean get() = this == Solved || this == SolvedLate || this == Solution
}

/** The turn banner for a solver feedback state. [find] is the "your move" text. */
@Composable
fun FeedbackTurnBar(fb: Feedback, compact: Boolean, side: Side, loading: String, solved: String, find: String) {
    val tone = when (fb) {
        Feedback.Correct, Feedback.Solved, Feedback.SolvedLate -> Tone.Good
        Feedback.Wrong, Feedback.Error -> Tone.Bad
        Feedback.Solution -> Tone.Info
        else -> Tone.Neutral
    }
    TurnBar(tone, compact) {
        when (fb) {
            Feedback.Loading -> TurnBarContent(loading, spinner = true)
            Feedback.Error -> TurnBarContent(t("puzzles.solver.bar.error"), icon = "alert")
            Feedback.Solved, Feedback.SolvedLate -> TurnBarContent(solved, icon = "check")
            Feedback.Solution -> TurnBarContent(t("puzzles.solver.bar.solution"), icon = "eye")
            else -> TurnBarContent(find, side = side)
        }
    }
}

/** The typed-move field wired to a runner (web `createMoveInput({board})`). */
@Composable
fun RunnerMoveInput(runner: PuzzleRunner) {
    val notYourTurn = t("a11y.moveInput.notYourTurn")
    MoveInput(
        legal = runner.game?.legal.orEmpty(),
        onMove = { runner.handleMove(it) },
        blocked = { if (runner.state != RunnerState.User) notYourTurn else null },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Hint / Solution buttons, disabled while loading (web `pz-actions` default state). */
@Composable
fun HintSolutionButtons(enabled: Boolean, onHint: () -> Unit, onSolution: () -> Unit, hintGrow: Boolean = true) {
    ActionRow {
        GmButton(t("puzzles.solver.buttons.hint"), onHint, Modifier.weight(if (hintGrow) 2f else 1f), kind = ButtonKind.Secondary, icon = GmIcons.icon("hint"), enabled = enabled)
        GmButton(t("puzzles.solver.buttons.solution"), onSolution, Modifier.weight(1f), kind = ButtonKind.Ghost, icon = GmIcons.icon("eye"), enabled = enabled)
    }
}

/** A button in an [ActionRow]. */
@Composable
fun RowScope.ActionButton(text: String, icon: String, kind: ButtonKind, grow: Boolean = false, onClick: () -> Unit) {
    GmButton(text, onClick, Modifier.weight(if (grow) 2f else 1f), kind = kind, icon = GmIcons.icon(icon))
}

/** The hint text for a stage (web `hintMsg`). */
@Composable
fun hintText(stage: Int, pieceKey: String): String =
    if (stage == 1) t("puzzles.solver.hintPiece", "piece" to t(pieceKey)) else t("puzzles.solver.hintArrow")

private val EaseOutCubic = CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

/** A number that counts from [from] to [to] (web `animateNumber`). [key] restarts it. */
@Composable
fun AnimatedNumber(from: Int?, to: Int?, key: Any?, style: @Composable (String) -> Unit) {
    val reduced = reducedMotion()
    val anim = remember { Animatable((to ?: 0).toFloat()) }
    LaunchedEffect(key, to) {
        if (to == null) return@LaunchedEffect
        if (reduced || from == null || from == to) {
            anim.snapTo(to.toFloat())
        } else {
            anim.snapTo(from.toFloat())
            anim.animateTo(to.toFloat(), tween(900, easing = EaseOutCubic))
        }
    }
    style(if (to == null) "—" else anim.value.roundToInt().toString())
}

/** `.pz-delta`: `+9` green, `-14` red, `±0` neutral, popping in. */
@Composable
fun DeltaPill(delta: Int, key: Any?) {
    val c = gm
    val (bg, fg) = when {
        delta > 0 -> c.successSoft to c.successText
        delta < 0 -> c.dangerSoft to c.dangerText
        else -> c.surface3 to c.textMuted
    }
    val s = popIn(key)
    Text(
        if (delta > 0) "+$delta" else if (delta < 0) "$delta" else "±0",
        modifier = Modifier.scale(s).clip(CircleShape).background(bg).padding(horizontal = 8.dp, vertical = 1.dp),
        color = fg,
        fontSize = FontSize.sm,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
    )
}

/** `.chip` toggle (theme filter). */
@Composable
fun Chip(text: String, active: Boolean, onClick: () -> Unit) {
    val c = gm
    Text(
        text,
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .background(if (active) c.primarySoft else c.surface2)
            .border(1.dp, if (active) c.primary.copy(alpha = 0.5f) else c.border, CircleShape)
            .toggleable(active, role = Role.Checkbox) { onClick() }
            .padding(horizontal = Space.s3, vertical = 8.dp)
            .wrapContentWidth(),
        color = if (active) c.text else c.textMuted,
        fontSize = FontSize.sm,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

/** `.pz-score`: a small tinted box with a label and a value. */
@Composable
fun ScoreBox(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(Radius.md))
            .background(gm.surface2)
            .padding(horizontal = Space.s3, vertical = Space.s2),
    ) {
        StatLabel(label)
        content()
    }
}

/** A labelled group in the panel body (`.stack-sm` with a `.stat-label`). */
@Composable
fun LabelledGroup(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        StatLabel(label)
        content()
    }
}
