package io.github.xheisenbugx.grandmentor.ui.play

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Score
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.game.EvalBar
import io.github.xheisenbugx.grandmentor.ui.game.ListedMove
import io.github.xheisenbugx.grandmentor.ui.game.MoveList
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.HideAppNavigation
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/** The board, history and actions stay in place while long explanations scroll independently. */
@Composable
internal fun GamePage(
    orientation: Side,
    score: Score?,
    mateWinner: Side?,
    showEval: Boolean,
    detailsKey: Any?,
    onBack: () -> Unit,
    allowFocus: Boolean,
    confirming: Boolean = false,
    player: @Composable (Side, Boolean, Boolean) -> Unit,
    board: @Composable (Dp, Boolean) -> Unit,
    details: @Composable ColumnScope.() -> Unit,
    history: @Composable () -> Unit,
    controls: @Composable () -> Unit,
    widePanel: @Composable ColumnScope.() -> Unit,
) {
    HideAppNavigation()
    var focus by remember(allowFocus) { mutableStateOf(false) }
    BackHandler(enabled = focus) { focus = false }
    val toggle: @Composable () -> Unit = {
        IconButton({ focus = !focus }) {
            Icon(GmIcons.icon(if (focus) "eye" else "eye-off"),
                t(if (focus) "play.mentorLab.exit" else "play.mentorLab.focus"), tint = gm.text)
        }
    }
    val bottom: @Composable (Boolean) -> Unit = { compact ->
        Row(Modifier.fillMaxWidth().height(48.dp).padding(start = Space.s2), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { player(orientation, compact, focus) }
            if (allowFocus) toggle()
        }
    }
    FixedPage(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val landscape = useWideGame(maxWidth, maxHeight)
            if (focus) {
                val sideBySide = maxWidth >= maxHeight + 240.dp
                val opponent: @Composable () -> Unit = {
                    Box(Modifier.height(48.dp).padding(horizontal = Space.s2), contentAlignment = Alignment.CenterStart) {
                        player(orientation.other, true, true)
                    }
                }
                if (sideBySide) {
                    val size = maxHeight
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        board(size, true)
                        Column(Modifier.weight(1f)) {
                            opponent()
                            bottom(true)
                            if (confirming) controls()
                        }
                    }
                } else {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            val size = minOf(maxWidth, (maxHeight - 96.dp).coerceAtLeast(0.dp))
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                opponent()
                                board(size, true)
                                bottom(true)
                            }
                        }
                        if (confirming) controls()
                    }
                }
                return@BoxWithConstraints
            }
            val evalWidth = if (showEval) 26.dp else 0.dp
            val boardRow: @Composable (Dp) -> Unit = { size ->
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    if (showEval) EvalBar(score, Modifier.width(evalWidth).height(size), orientation, mateWinner)
                    board(size, false)
                }
            }
            if (landscape && maxHeight >= 560.dp) {
                val (size, panelW, panelH, pad, gap) = wideGameMetrics(maxWidth, maxHeight, evalWidth)
                Row(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = pad, vertical = Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
                ) {
                    val width = size + if (showEval) evalWidth + Space.s2 else 0.dp
                    Column(Modifier.width(width), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        player(orientation.other, false, false)
                        boardRow(size)
                        bottom(false)
                    }
                    Column(Modifier.width(panelW).height(panelH), verticalArrangement = Arrangement.spacedBy(Space.s3), content = widePanel)
                }
                return@BoxWithConstraints
            }

            val top: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().height(48.dp).padding(end = Space.s2), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(GmIcons.icon("arrow-left"), t("common.back"), tint = gm.text) }
                    player(orientation.other, true, false)
                }
            }
            val evalHeight = with(LocalDensity.current) { maxOf(16.dp, 14.sp.toDp()) }
            val bars = 96.dp + if (showEval) evalHeight + 2.dp else 0.dp
            val size = if (landscape) {
                minOf(maxHeight, maxWidth - 280.dp - evalWidth - Space.s2)
            } else {
                // Always span a phone's width. Only a portrait tablet needs a height cap.
                minOf(maxWidth, maxOf(560.dp, maxHeight - bars - 200.dp))
            }
            val playersAndBoard = if (landscape) 96.dp else size + bars
            // On short screens let the history follow the notes instead of covering a player
            // or the last rank. The action row and pending-move buttons are always pinned.
            val short = maxHeight - playersAndBoard < 180.dp
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (landscape) boardRow(size)
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    val scroll = rememberScrollState()
                    LaunchedEffect(detailsKey, short) { if (!short) scroll.scrollTo(0) }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().then(if (short) Modifier.verticalScroll(scroll) else Modifier),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        top()
                        if (!landscape) {
                            if (showEval) EvalBar(score, Modifier.width(size).padding(bottom = 2.dp).height(evalHeight), orientation, mateWinner, horizontal = true)
                            board(size, false)
                        }
                        bottom(true)
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = Space.s2)
                                .then(if (short) Modifier else Modifier.weight(1f).verticalScroll(scroll)),
                            verticalArrangement = Arrangement.spacedBy(Space.s2),
                        ) {
                            details()
                            if (short) history()
                        }
                    }
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s1),
                        verticalArrangement = Arrangement.spacedBy(Space.s1),
                    ) {
                        if (!short) history()
                        controls()
                    }
                }
            }
        }
    }
}

/** Keep the current move between the jump and step buttons, in a single thumb-height row. */
@Composable
internal fun PhoneMoves(
    moves: List<ListedMove>,
    current: Int,
    onSelect: (Int) -> Unit,
    startFen: String,
    namespace: String,
) {
    if (moves.isEmpty()) return
    val start = startFen.split(' ')
    val colors = IconButtonDefaults.iconButtonColors(contentColor = gm.text, disabledContentColor = gm.textSubtle.copy(alpha = 0.5f))
    GamePanel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ onSelect(0) }, colors = colors, enabled = current > 0) { Icon(GmIcons.icon("first"), t("$namespace.nav.first")) }
            IconButton({ onSelect(current - 1) }, colors = colors, enabled = current > 0) { Icon(GmIcons.icon("chevron-left"), t("$namespace.nav.prev")) }
            MoveList(
                moves, current, onSelect, Modifier.weight(1f),
                startColorBlack = start.getOrNull(1) == "b",
                startMoveNumber = start.getOrNull(5)?.toIntOrNull() ?: 1,
                strip = true,
            )
            IconButton({ onSelect(current + 1) }, colors = colors, enabled = current < moves.size) { Icon(GmIcons.icon("chevron-right"), t("$namespace.nav.next")) }
            IconButton({ onSelect(moves.size) }, colors = colors, enabled = current < moves.size) { Icon(GmIcons.icon("last"), t("$namespace.nav.last")) }
        }
    }
}

internal class GameAction(
    val icon: String,
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val description: String = label,
    val tint: Color? = null,
    val outline: Color? = null,
    val loading: Boolean = false,
)

/** Keep disruptive actions away from everyday taps on phones. */
@Composable
internal fun GameButtons(phone: Boolean, main: List<GameAction>, other: List<GameAction>) {
    var expanded by remember { mutableStateOf(false) }
    val buttons = if (phone) main + GameAction("more", t("nav.more"), { expanded = true }) else main + other
    val columns = if (phone) buttons.size else 3
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        for (row in buttons.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                for (action in row) {
                    Box(Modifier.weight(1f)) {
                        ActionButton(
                            action.icon, action.label, action.onClick, Modifier.fillMaxWidth(), enabled = action.enabled,
                            iconTint = action.tint, outline = action.outline, loading = action.loading, description = action.description,
                        )
                        if (phone && action === buttons.last()) {
                            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                                for (item in other) {
                                    DropdownMenuItem(
                                        text = { Text(item.label) },
                                        leadingIcon = { Icon(GmIcons.icon(item.icon), item.description) },
                                        enabled = item.enabled && !item.loading,
                                        onClick = { expanded = false; item.onClick() },
                                    )
                                }
                            }
                        }
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
