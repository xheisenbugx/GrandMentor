package io.github.xheisenbugx.grandmentor.ui.play

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.Classification
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.game.ClockFace
import io.github.xheisenbugx.grandmentor.ui.game.ClockTicker
import io.github.xheisenbugx.grandmentor.ui.game.EvalBar
import io.github.xheisenbugx.grandmentor.ui.game.ListedMove
import io.github.xheisenbugx.grandmentor.ui.game.MoveList
import io.github.xheisenbugx.grandmentor.ui.game.CapturesRow
import io.github.xheisenbugx.grandmentor.ui.game.captures
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.launch

/**
 * The game screen of Play vs Bots (web play.js `buildGame` DOM): player bars with captures,
 * clocks, the bot's thinking dots and chat bubble, the board with the eval bar, and the panel
 * (status, coach, moves, navigation, confirm bar, typed moves, actions, after-game buttons).
 * Phones stack the panel under a full-width board; tablets put it beside the board.
 */
@Composable
fun PlayGameScreen(
    state: PlayGameState,
    profile: Profile?,
    onNewBot: (String) -> Unit,
    onRematch: (PlayConfig) -> Unit,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(state, lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) state.persist() }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            state.dispose()
        }
    }
    LaunchedEffect(state) { state.start() }
    state.clock?.let { ClockTicker(it) }
    // Back returns to the bot list; the unfinished game stays resumable (it is saved on leave).
    BackHandler { onNewBot(state.bot.id) }

    var confirmResign by remember { mutableStateOf(false) }
    var confirmNew by remember { mutableStateOf(false) }
    val actions = GameActions(
        onResign = { confirmResign = true },
        onNew = {
            if (state.newGameNeedsResign) confirmNew = true else {
                state.abandonForNewGame()
                onNewBot(state.bot.id)
            }
        },
        onNewBot = { onNewBot(state.bot.id) },
        onRematch = { onRematch(state.rematchConfig()) },
    )

    FixedPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= SidebarBreakpoint
            if (wide) WideGame(state, profile, actions, maxWidth, maxHeight) else PhoneGame(state, profile, actions, maxWidth)
        }
    }

    if (confirmResign) {
        ConfirmDialog(
            title = t("play.resign.title"),
            message = t("play.resign.message", "name" to state.bot.name),
            confirmLabel = t("play.resign.confirm"),
            danger = true,
            onConfirm = {
                confirmResign = false
                state.resign()
            },
            onDismiss = { confirmResign = false },
        )
    }
    if (confirmNew) {
        ConfirmDialog(
            title = t("play.newGame.title"),
            message = t("play.newGame.resignMessage"),
            confirmLabel = t("play.newGame.resignAndStart"),
            danger = true,
            onConfirm = {
                confirmNew = false
                state.abandonForNewGame()
                onNewBot(state.bot.id)
            },
            onDismiss = { confirmNew = false },
        )
    }
    if (state.showGameOver) GameOverDialog(state, profile, actions)
}

private class GameActions(val onResign: () -> Unit, val onNew: () -> Unit, val onNewBot: () -> Unit, val onRematch: () -> Unit)

@Composable
private fun PhoneGame(state: PlayGameState, profile: Profile?, actions: GameActions, width: Dp) {
    val evalW = if (state.opts.evalBar) 26.dp + 8.dp else 0.dp
    val board = width - 24.dp - evalW
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s3, vertical = Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        BoardColumn(state, profile, board, compact = true)
        Spacer(Modifier.height(4.dp))
        GamePanel(Modifier.fillMaxWidth()) { PanelContent(state, strip = true) }
        Controls(state, actions, columns = if (width < 560.dp) 3 else 6)
        Spacer(Modifier.height(Space.s4))
    }
}

@Composable
private fun WideGame(state: PlayGameState, profile: Profile?, actions: GameActions, width: Dp, height: Dp) {
    val panelW = if (width < 1100.dp) 320.dp else 380.dp
    val evalW = if (state.opts.evalBar) 26.dp else 0.dp
    val board = wideBoardSize(width, height, panelW, evalW)
    val panelH = maxOf(420.dp, board + 88.dp + 16.dp)
    Row(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s6, vertical = Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Space.s6, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) { BoardColumn(state, profile, board, compact = false) }
        Column(Modifier.width(panelW).height(panelH), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            GamePanel(Modifier.fillMaxWidth().weight(1f).heightIn(min = 180.dp)) { PanelContent(state, strip = false) }
            Controls(state, actions, columns = 3)
        }
    }
}

@Composable
private fun ColumnScope.BoardColumn(state: PlayGameState, profile: Profile?, boardSize: Dp, compact: Boolean) {
    val top = state.orientation.other
    val bottom = state.orientation
    val ply = state.currentPly
    val fen = state.fenAt(ply)
    val caps = remember(fen) { captures(fen) }
    val totalW = boardSize + if (state.opts.evalBar) 26.dp + 8.dp else 0.dp
    Box(Modifier.width(totalW)) { SideBar(state, profile, top, caps, compact) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.opts.evalBar) {
            EvalBar(state.evalScore, Modifier.width(26.dp).height(boardSize), orientation = state.orientation, mateWinner = state.evalMateWinner)
        }
        val prefs = LocalBoardPrefs.current
        val canMove = state.canMove
        ChessBoard(
            fen = fen,
            modifier = Modifier.size(boardSize).shadow(4.dp, RoundedCornerShape(Radius.xs)).clip(RoundedCornerShape(Radius.xs)),
            orientation = state.orientation,
            legalMoves = if (canMove) state.game.legal else emptyList(),
            onMove = { state.onUserMove(it) },
            lastMove = state.lastMoveAt(ply),
            inCheck = state.checkAt(ply),
            arrows = state.arrows,
            highlights = state.highlights,
            badges = state.badges,
            premoveSide = state.premoveSide,
            premove = state.premove,
            onPremove = { state.premove = it },
            blindfold = state.blindfoldOn,
            prefs = if (state.extras.blindfold) prefs.copy(showCoords = true) else prefs,
        )
    }
    Box(Modifier.width(totalW)) { SideBar(state, profile, bottom, caps, compact) }
}

@Composable
private fun SideBar(state: PlayGameState, profile: Profile?, side: Side, caps: Map<Side, io.github.xheisenbugx.grandmentor.ui.game.Captures>, compact: Boolean) {
    val c = gm
    val isBot = side == state.botSide
    val bot = state.bot
    val name = if (isBot) bot.name else profile?.name?.takeIf { it.isNotBlank() } ?: t("play.you")
    val rating = if (isBot) "(${if (bot.id == ADAPTIVE_ID) "~" else ""}${bot.elo})" else null
    val chat = if (isBot) state.botChat else null
    Row(
        Modifier.fillMaxWidth().height(if (compact) 40.dp else 44.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        if (isBot) BotAvatar(bot, 36.dp) else UserAvatar(profile?.avatar, 36.dp)
        Column(Modifier.weight(1f, fill = chat == null)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (rating != null) Text(rating, fontSize = FontSize.sm, fontWeight = FontWeight.Medium, color = c.textSubtle, maxLines = 1)
                if (isBot && state.botPending) {
                    val aria = t("play.status.botThinkingAria", "name" to bot.name)
                    ThinkingDots(modifier = Modifier.semantics { contentDescription = aria })
                }
            }
            CapturesRow(caps.getValue(side))
        }
        if (chat != null) {
            val shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg, bottomEnd = Radius.lg, bottomStart = 4.dp)
            Text(
                chat,
                fontSize = FontSize.xs,
                lineHeight = 15.sp,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1.3f)
                    .widthIn(max = 420.dp)
                    .shadow(1.dp, shape)
                    .clip(shape)
                    .background(c.surface)
                    .border(1.dp, c.border, shape)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .padding(horizontal = Space.s3, vertical = 3.dp),
            )
        }
        state.clock?.let { ClockFace(it, side, compact = compact) }
    }
}

@Composable
private fun ColumnScope.PanelContent(state: PlayGameState, strip: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    // Header: opening + mode badges.
    PanelHeader("openings") {
        Text(state.openingTitle(), fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
            if (state.opts.coach) GmBadge("🎓 " + t("play.game.coachBadge"), colors = Badges.primary())
            if (state.tc.id != "none") GmBadge(tcLabel(i18n, state.tc), icon = GmIcons.icon("clock"))
            if (state.extras.blindfold) GmBadge(t("play.blindfold.badge"), colors = Badges.info(), icon = GmIcons.icon("eye-off"))
            if (state.opts.none) GmBadge(t("play.modes.challenge.label"), colors = Badges.danger())
        }
    }
    state.practice?.let { pr ->
        Column(Modifier.fillMaxWidth().background(c.accentSoft).padding(horizontal = Space.s4, vertical = Space.s2), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Icon(GmIcons.icon("openings"), null, tint = c.accentText, modifier = Modifier.size(14.dp))
                Text(
                    t("practice.game.banner", "name" to pr.name.ifBlank { t("practice.yourLine") }),
                    fontSize = FontSize.sm,
                    fontWeight = FontWeight.SemiBold,
                    color = c.accentText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.practiceNote.isNotEmpty()) {
                Text(state.practiceNote, fontSize = FontSize.xs, color = c.textMuted, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        HorizontalDivider(color = c.divider, thickness = 1.dp)
    }
    StatusLine(state)
    state.coach?.let { CoachBox(it) }
    val moves = state.game.history.mapIndexed { i, m -> ListedMove(m.san, state.listedClassification(i + 1)) }
    val start = state.startFen.split(' ')
    MoveList(
        moves,
        current = state.currentPly,
        onSelect = { state.goto(it) },
        modifier = if (strip) Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s1) else Modifier.fillMaxWidth().weight(1f).padding(top = Space.s2),
        startColorBlack = start.getOrNull(1) == "b",
        startMoveNumber = start.getOrNull(5)?.toIntOrNull() ?: 1,
        strip = strip,
    )
    NavToolbar(
        state.currentPly,
        state.plies,
        { state.goto(it) },
        listOf(t("play.nav.first"), t("play.nav.prev"), t("play.nav.next"), t("play.nav.last")),
        Modifier.padding(start = Space.s2, end = Space.s2, bottom = Space.s2),
    ) {
        if (!state.isLive && state.result == null) {
            GmButton(t("play.nav.backToGame"), { state.goto(state.plies) }, Modifier.weight(2f), kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("play"))
        } else {
            Spacer(Modifier.weight(0.01f))
        }
    }
}

@Composable
private fun StatusLine(state: PlayGameState) {
    val c = gm
    val bot = state.bot
    val result = state.result
    val (bg, fg) = when {
        result != null -> c.surface2 to c.text
        !state.isLive -> c.accentSoft to c.text
        state.botError != null -> c.dangerSoft to c.text
        state.pending != null -> c.primarySoft to c.text
        state.botPending -> Color.Transparent to c.textMuted
        state.userToMove -> c.primarySoft to c.text
        else -> Color.Transparent to c.textMuted
    }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .background(bg)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = Space.s4, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        val text: String
        when {
            result != null -> {
                Icon(GmIcons.icon("trophy"), null, tint = c.gold, modifier = Modifier.size(16.dp))
                text = t("play.status.result", "result" to state.resultHeadline(), "reason" to terminationText(LocalI18n.current, state.termination))
            }
            !state.isLive -> {
                Icon(GmIcons.icon("eye"), null, tint = fg, modifier = Modifier.size(16.dp))
                text = t("play.status.viewing", "move" to ((state.currentPly + 1) / 2), "back" to t("play.nav.backToGame"))
            }
            state.botError != null -> {
                Icon(GmIcons.icon("alert"), null, tint = c.dangerText, modifier = Modifier.size(16.dp))
                text = t("play.status.botError", "name" to bot.name, "message" to state.botError)
            }
            state.pending != null -> {
                Icon(GmIcons.icon("check-circle"), null, tint = fg, modifier = Modifier.size(16.dp))
                text = t("play.confirm.status")
            }
            state.botPending -> {
                ThinkingDots()
                text = t("play.status.botThinking", "name" to bot.name)
            }
            state.userToMove -> {
                TurnDot(state.userSide)
                text = if (state.game.state.check) t("play.status.inCheck") else t(if (state.userSide == Side.White) "play.status.yourMoveWhite" else "play.status.yourMoveBlack")
            }
            else -> {
                TurnDot(state.botSide)
                text = t("play.status.botToMove", "name" to bot.name)
            }
        }
        Text(text, fontSize = FontSize.sm, color = fg, fontWeight = if (result != null) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
        if (result == null && state.isLive && state.botError != null) {
            GmButton(t("play.status.retry"), { state.requestBotMove() }, kind = ButtonKind.Primary, size = ButtonSize.Small)
        } else if (result == null && state.isLive && state.botPending) {
            state.premove?.let { pm ->
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(c.dangerSoft)
                        .clickable(role = Role.Button) { state.premove = null }
                        .padding(horizontal = Space.s2, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(GmIcons.icon("bolt"), null, tint = c.text, modifier = Modifier.size(12.dp))
                    Text(t("play.premove.queued", "from" to pm.from, "to" to pm.to), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.text)
                    Icon(GmIcons.icon("x"), t("play.premove.cancelTitle"), tint = c.text, modifier = Modifier.size(12.dp))
                }
            }
        }
    }
    HorizontalDivider(color = c.divider, thickness = 1.dp)
}

@Composable
private fun CoachBox(msg: CoachMsg) {
    val c = gm
    Row(Modifier.fillMaxWidth().padding(start = Space.s3, end = Space.s3, top = Space.s3), horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(botAvatarBrush(c, "coach")), contentAlignment = Alignment.Center) {
            Text("🎓", fontSize = 17.sp)
        }
        val shape = RoundedCornerShape(topStart = 4.dp, topEnd = Radius.lg, bottomEnd = Radius.lg, bottomStart = Radius.lg)
        Column(
            Modifier
                .weight(1f)
                .heightIn(max = 132.dp)
                .clip(shape)
                .background(c.surface2)
                .verticalScroll(rememberScrollState())
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = Space.s4, vertical = Space.s3),
        ) {
            Classification.of(msg.cls)?.let { meta ->
                val col = meta.color(c.isDark)
                Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(col), contentAlignment = Alignment.Center) {
                        Text(meta.symbol, fontSize = 10.sp, fontWeight = FontWeight.Black, color = if (c.isDark) Color(0xFF111417) else Color.White, maxLines = 1)
                    }
                    Text(t("ui.cls.${meta.key}.label"), fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = col)
                }
            }
            Text(rememberMd(msg.text), fontSize = FontSize.sm, color = c.text, lineHeight = 20.sp)
        }
    }
}

@Composable
private fun Controls(state: PlayGameState, actions: GameActions, columns: Int) {
    val c = gm
    val result = state.result
    // Move confirmation bar.
    val pc = state.pending
    if (pc != null && result == null) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Radius.md))
                .background(c.primarySoft)
                .border(1.dp, mix(c.primary, 0.45f, Color.Transparent), RoundedCornerShape(Radius.md))
                .padding(horizontal = Space.s3, vertical = Space.s2),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s2),
        ) {
            Text(
                t("play.confirm.prompt", "san" to state.game.history.getOrNull(pc.ply - 1)?.san.orEmpty()),
                fontWeight = FontWeight.SemiBold,
                color = c.text,
                modifier = Modifier.weight(1f),
            )
            GmButton(t("play.confirm.undo"), { state.undoPending() }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("undo"))
            GmButton(t("play.confirm.confirm"), { state.confirmPending() }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("check"))
        }
    }
    if (state.showEntry && result == null) MoveEntry(state)
    if (result != null) {
        AfterButtons(state, actions)
    } else {
        val list = buildList {
            if (state.opts.hints) add("hint")
            if (state.opts.takebacks) add("takeback")
            add("flip")
            add("draw")
            add("resign")
            add("new")
        }
        val compact = false
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            for (row in list.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    for (id in row) {
                        val m = Modifier.weight(1f)
                        when (id) {
                            "hint" -> ActionButton(
                                "hint", t("play.actions.hint"), { state.onHint() }, m,
                                enabled = state.hintEnabled, iconTint = c.gold,
                                outline = if (state.hintStage2) mix(c.gold, 0.6f, Color.Transparent) else null,
                                loading = state.hint.loading, description = t("play.actions.hintAria"), compact = compact,
                            )
                            "takeback" -> ActionButton("undo", t("play.actions.takeback"), { state.onTakeback() }, m, enabled = state.pending == null && state.canTakeback, compact = compact)
                            "flip" -> ActionButton("flip", t("play.actions.flip"), { state.flip() }, m, compact = compact)
                            "draw" -> ActionButton("handshake", t("play.actions.draw"), { state.offerDraw() }, m, enabled = state.canOfferDraw, loading = state.drawLoading, description = t("play.actions.drawAria"), compact = compact)
                            "resign" -> ActionButton("flag", t("play.actions.resign"), actions.onResign, m, compact = compact)
                            "new" -> ActionButton("plus", t("play.actions.newGame"), actions.onNew, m, description = t("play.actions.newGameAria"), compact = compact)
                        }
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun MoveEntry(state: PlayGameState) {
    val c = gm
    var text by remember { mutableStateOf("") }
    val fb = state.feedback
    fun submit() {
        if (state.onTypedMove(text)) text = ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmTextField(
                value = text,
                onValueChange = { v ->
                    text = v.take(12)
                    if (state.feedback?.kind == "error") state.feedback = null
                },
                label = t("play.typed.aria"),
                placeholder = t("play.typed.placeholder"),
                mono = true,
                isError = fb?.kind == "error",
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.weight(1f),
            )
            GmButton(null, { submit() }, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("send"), contentDescription = t("play.typed.submit"))
            if (state.extras.blindfold) PeekButton(state)
        }
        Text(
            fb?.text ?: "",
            fontSize = FontSize.xs,
            color = when (fb?.kind) {
                "error" -> c.dangerText
                "ok" -> c.primaryText
                else -> c.textSubtle
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 16.dp).padding(start = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
        )
    }
}

/** Press and hold to see the pieces (blindfold). */
@Composable
private fun PeekButton(state: PlayGameState) {
    val c = gm
    val on = state.peeking
    val shape = RoundedCornerShape(Radius.sm)
    val label = t("play.blindfold.peek")
    val title = t("play.blindfold.peekTitle")
    Row(
        Modifier
            .height(32.dp)
            .clip(shape)
            .background(if (on) c.primarySoft else c.surface3)
            .then(if (on) Modifier.border(2.dp, c.primary, shape) else Modifier)
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    state.peeking = true
                    try {
                        tryAwaitRelease()
                    } finally {
                        state.peeking = false
                    }
                })
            }
            .semantics(mergeDescendants = true) {
                contentDescription = "$label. $title"
                stateDescription = if (on) title else ""
            }
            .padding(horizontal = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(GmIcons.icon("eye"), null, tint = c.text, modifier = Modifier.size(16.dp))
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c.text)
    }
}

@Composable
private fun AfterButtons(state: PlayGameState, actions: GameActions) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        GmButton(
            t("play.after.review"),
            {
                if (!loading) {
                    loading = true
                    scope.launch {
                        try {
                            state.goReview()
                        } finally {
                            loading = false
                        }
                    }
                }
            },
            kind = ButtonKind.Primary,
            size = ButtonSize.Large,
            icon = GmIcons.icon("sparkles"),
            block = true,
            enabled = !loading,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("play.after.rematch"), actions.onRematch, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"), block = true)
            GmButton(t("play.after.newBot"), actions.onNewBot, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = GmIcons.icon("robot"), block = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("play.after.analyze"), { state.openAnalysis() }, Modifier.weight(1f), kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("analysis"), block = true)
            GmButton(t("play.actions.flip"), { state.flip() }, Modifier.weight(1f), kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("flip"), block = true)
        }
    }
}

@Composable
private fun GameOverDialog(state: PlayGameState, profile: Profile?, actions: GameActions) {
    val c = gm
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    val o = state.userOutcome()
    val bot = state.bot
    val close = { state.showGameOver = false }
    GmModal(
        t("play.gameOver.title"),
        onDismiss = close,
        actions = {
            GmButton(t("play.after.newBot"), { close(); actions.onNewBot() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("robot"))
            GmButton(t("play.after.rematch"), { close(); actions.onRematch() }, kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"))
            if (state.playedPlies >= 2) {
                GmButton(t("play.after.review"), { scope.launch { if (state.goReview()) close() } }, kind = ButtonKind.Primary, icon = GmIcons.icon("sparkles"))
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            if (o == "win") Confetti()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                when (o) {
                    "win" -> ResultIcon("trophy", c.primarySoft, c.primaryText)
                    "loss" -> ResultIcon("flag", c.dangerSoft, c.dangerText)
                    else -> ResultIcon("handshake", c.surface2, c.textMuted)
                }
                Spacer(Modifier.height(Space.s2))
                Text(state.resultHeadline(), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = if (o == "win") c.primaryText else c.text, textAlign = TextAlign.Center)
                Text(terminationText(i18n, state.termination), fontSize = FontSize.md, color = c.textMuted, textAlign = TextAlign.Center)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
                Column(Modifier.widthIn(min = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    UserAvatar(profile?.avatar, 64.dp)
                    Text(profile?.name?.takeIf { it.isNotBlank() } ?: t("play.you"), fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
                }
                Text(
                    if (state.result == "1/2-1/2") "½ – ½" else if (o == "win") "1 – 0" else "0 – 1",
                    fontSize = FontSize.x2l,
                    fontWeight = FontWeight.Black,
                    color = c.text,
                )
                Column(Modifier.widthIn(min = 96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    BotAvatar(bot, 64.dp, round = false)
                    Text(bot.name, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
                    Text((if (bot.id == ADAPTIVE_ID) "~" else "") + bot.elo, fontSize = FontSize.xs, color = c.textSubtle)
                }
            }
            RatingLine(state)
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                GmBadge(t("play.gameOver.moves", "count" to (state.plies + 1) / 2))
                state.openingName?.let { GmBadge(it, colors = Badges.info(), modifier = Modifier.widthIn(max = 160.dp)) }
                if (state.hintsUsed > 0) GmBadge(t("play.gameOver.hints", "count" to state.hintsUsed), colors = Badges.warning())
                if (state.takebacksUsed > 0) GmBadge(t("play.gameOver.takebacks", "count" to state.takebacksUsed), colors = Badges.warning())
            }
            Text(
                if (state.playedPlies >= 2) (if (o == "win") t("play.gameOver.tipWin") else t("play.gameOver.tipOther")) else t("play.gameOver.tooShort"),
                fontSize = FontSize.sm,
                color = c.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RatingLine(state: PlayGameState) {
    val c = gm
    val r = state.ratingUpdate ?: return
    val rating = r.rating
    if (r.skipped != null || rating == null) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surface2).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = Space.s4, vertical = Space.s2),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(t("play.estimate.label"), fontSize = FontSize.sm, color = c.textMuted)
            Text("~$rating", fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text)
            val d = r.delta
            if (r.previous == null) {
                Text(t("play.estimate.first"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.textMuted)
            } else {
                Text(
                    if (d > 0) "+$d" else if (d < 0) "−${-d}" else "±0",
                    fontSize = FontSize.sm,
                    fontWeight = if (d == 0) FontWeight.SemiBold else FontWeight.Black,
                    color = if (d > 0) c.primaryText else if (d < 0) c.dangerText else c.textMuted,
                )
            }
            if (r.provisional) GmBadge(t("play.estimate.provisional"))
        }
        if (state.bot.id == ADAPTIVE_ID && r.botLevelDelta != 0) {
            Text(
                t(if (r.botLevelDelta > 0) "play.adaptive.levelUp" else "play.adaptive.levelDown", "name" to state.bot.name, "level" to r.botLevel),
                fontSize = FontSize.xs,
                color = c.textSubtle,
                textAlign = TextAlign.Center,
            )
        }
    }
}
