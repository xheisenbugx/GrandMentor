package io.github.xheisenbugx.grandmentor.ui.play

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.board.LocalPieceArt
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.game.Captures
import io.github.xheisenbugx.grandmentor.ui.game.ClockFace
import io.github.xheisenbugx.grandmentor.ui.game.ClockTicker
import io.github.xheisenbugx.grandmentor.ui.game.EvalBar
import io.github.xheisenbugx.grandmentor.ui.game.ListedMove
import io.github.xheisenbugx.grandmentor.ui.game.MoveInput
import io.github.xheisenbugx.grandmentor.ui.game.MoveList
import io.github.xheisenbugx.grandmentor.ui.game.PlayerBar
import io.github.xheisenbugx.grandmentor.ui.game.captures
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardColors
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface LocalView {
    data class Setup(val linkFen: String?, val seq: Int) : LocalView
    data class Game(val cfg: LocalConfig, val seq: Int) : LocalView
    data object Failed : LocalView
}

/** Play a friend (web pages/local.js): `#/local`, `#/local?fen=<FEN>`. */
@Composable
fun LocalScreen(match: Match, rules: Rules = NativeRules) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val announcer = LocalAnnouncer.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val currentI18n by rememberUpdatedState(i18n)
    var profile by remember { mutableStateOf<Profile?>(null) }
    var seq by remember { mutableIntStateOf(0) }
    var view by remember { mutableStateOf<LocalView>(LocalView.Setup(match.params["fen"]?.takeIf { it.isNotEmpty() }, 0)) }

    LaunchedEffect(Unit) {
        runCatching { profile = services.api.get<Profile>("/api/profile") }
    }

    when (val v = view) {
        is LocalView.Setup -> key(v.seq) {
            LocalSetup(profile, v.linkFen, rules, services.local, services.settings.value.showLegal) { cfg -> view = LocalView.Game(cfg, ++seq) }
        }
        is LocalView.Game -> key(v.seq) {
            val state = remember {
                runCatching {
                    val env = GameEnv(
                        api = services.api,
                        local = services.local,
                        scope = scope,
                        i18n = { currentI18n },
                        bgScope = playBackgroundScope,
                        rules = rules,
                        toast = { text, kind -> toaster.show(text, kind) },
                        sound = { services.playSound(it) },
                        announce = { text, assertive -> announcer?.announce(text, assertive) },
                        announceMove = { mv, side, mine -> announcer?.announceMove(mv, side, mine) },
                        navigate = { nav.go(it) },
                        engine = { LiveEngine(scope, { currentI18n.t("common.errors.engineUnreachable") }) },
                        profile = { profile },
                    )
                    LocalGameState(v.cfg, env, animationMs = { services.settings.value.animationMs })
                }.getOrNull()
            }
            if (state == null) {
                LaunchedEffect(Unit) { view = LocalView.Failed }
            } else {
                LocalGameScreen(
                    state,
                    onNewGame = { view = LocalView.Setup(null, ++seq) },
                    onRematch = { cfg -> view = LocalView.Game(cfg, ++seq) },
                )
            }
        }
        LocalView.Failed -> FixedPage {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                EmptyState("alert", t("local.error.title"), t("local.error.text"), t("local.error.back"), "users") {
                    services.local.remove(LOCAL_SAVE_KEY)
                    view = LocalView.Setup(null, ++seq)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Side avatars: a king on a white or black tile (web `.lc-avatar`)
// ---------------------------------------------------------------------------------------------

@Composable
fun KingAvatar(side: Side, size: Dp, modifier: Modifier = Modifier, ring: Color? = null) {
    val c = gm
    val shape = RoundedCornerShape(if (size >= 56.dp) Radius.md else Radius.sm)
    val bg = if (side == Side.White) {
        Brush.linearGradient(listOf(c.surface3, c.surface2))
    } else {
        Brush.linearGradient(listOf(mix(BoardColors.evalWhite, 0.7f, c.surface3), c.surface3))
    }
    val art = LocalPieceArt.current
    val set = LocalBoardPrefs.current.pieceSet
    val px = with(LocalDensity.current) { (size * 0.82f).roundToPx() }
    val code = if (side == Side.White) "wK" else "bK"
    // The art is cached after the first load; produceState keeps its last value when the keys
    // change, so the loaded bitmap is tagged with its key and only used when it matches.
    val key = "$set/$code@$px"
    val loaded by produceState<Pair<String, ImageBitmap?>?>(null, art, key) {
        if (art != null && art.cached(set, code, px) == null) {
            value = key to withContext(Dispatchers.Default) { runCatching { art.load(set, px)[code] }.getOrNull() }
        }
    }
    val img = art?.cached(set, code, px) ?: loaded?.takeIf { it.first == key }?.second
    Box(
        modifier
            .size(size)
            .then(if (ring != null) Modifier.border(3.dp, ring, shape) else Modifier)
            .shadow(1.dp, shape)
            .clip(shape)
            .background(bg)
            .border(1.dp, c.divider, shape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp: ImageBitmap? = img
        if (bmp != null) {
            Image(bmp, null, Modifier.size(size * 0.82f))
        } else {
            Text(if (side == Side.White) "♔" else "♚", fontSize = (size.value * 0.6f).sp, color = c.text)
        }
    }
}

@Composable
private fun KingPair(size: Dp) {
    Box(Modifier.width(size * 2 - size / 4).height(size + size / 6)) {
        KingAvatar(Side.White, size)
        KingAvatar(Side.Black, size, Modifier.offset(x = size - size / 4, y = size / 6))
    }
}

// ---------------------------------------------------------------------------------------------
// Setup
// ---------------------------------------------------------------------------------------------

@Composable
internal fun LocalSetup(profile: Profile?, linkFen: String?, rules: Rules, local: LocalStore, showLegal: Boolean, onPlay: (LocalConfig) -> Unit) {
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    // Android is always a touch device: auto-flip defaults on (web `isTouchLike`).
    val prefs = remember { loadLocalPrefs(local, touch = true, showLegal = showLegal) }
    var saved by remember { mutableStateOf(loadSavedLocalGame(local, rules)) }
    var white by remember { mutableStateOf(prefs.white) }
    var black by remember { mutableStateOf(prefs.black) }
    var tc by remember { mutableStateOf(prefs.tc) }
    var custom by remember { mutableStateOf(linkFen != null) }
    var fenText by remember { mutableStateOf(linkFen?.take(MAX_FEN).orEmpty()) }
    var opts by remember { mutableStateOf(prefs.opts) }
    var askDiscard by remember { mutableStateOf(false) }
    var askReplace by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (linkFen != null && normalizeFen(linkFen, rules) == null) toaster.show(i18n.t("local.setup.fenLinkInvalid"), ToastKind.Warning)
    }
    // Prefill White with the profile name the first time (players can swap or edit it).
    LaunchedEffect(profile) {
        val name = cleanName(profile?.name)
        if (!prefs.stored && name.isNotEmpty() && white.isEmpty() && black.isEmpty()) white = name
    }

    val check = remember(custom, fenText) { if (custom) checkLocalFen(fenText, rules) else null }
    val fen = if (check is FenCheck.Ok) check.fen else START_FEN
    val ok = !custom || check is FenCheck.Ok

    fun proceed() {
        val w = cleanName(white)
        val b = cleanName(black)
        local.write(LOCAL_PREFS_KEY, StoredLocalPrefs.serializer(), StoredLocalPrefs(w, b, tc, opts.autoFlip, opts.showLegal, opts.evalBar))
        onPlay(LocalConfig(w, b, fen, tc, opts))
    }

    fun start() {
        if (!ok) return
        if (saved != null) askReplace = true else proceed()
    }

    val form = SetupForm(
        white = white, black = black, tc = tc, custom = custom, fenText = fenText, check = check, opts = opts,
        setWhite = { white = it }, setBlack = { black = it },
        swap = {
            val w = white
            white = black
            black = w
        },
        setTc = { tc = it }, setCustom = { custom = it }, setFen = { fenText = it.take(MAX_FEN) },
        setOpt = { k, v ->
            opts = when (k) {
                "autoFlip" -> opts.copy(autoFlip = v)
                "showLegal" -> opts.copy(showLegal = v)
                else -> opts.copy(evalBar = v)
            }
        },
        submit = ::start,
    )
    val resume = { saved?.let { onPlay(LocalConfig(resume = it)) } ?: Unit }

    FixedPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > 1000.dp) {
                val panelW = if (maxWidth > 1100.dp) 420.dp else 380.dp
                val pad = if (maxWidth > 1100.dp) Space.s6 else Space.s4
                val pv = minOf(maxHeight - 200.dp, maxWidth - panelW - pad * 3, 600.dp).coerceAtLeast(260.dp)
                Row(
                    Modifier.fillMaxSize().padding(start = pad, end = pad, top = Space.s4, bottom = Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(pad, Alignment.CenterHorizontally),
                ) {
                    LocalPreview(fen, custom && ok, pv)
                    LocalSetupPanel(saved, form, ok, resume, { askDiscard = true }, Modifier.width(panelW).fillMaxHeight(), ::start)
                }
            } else {
                val pad = if (maxWidth <= 860.dp) Space.s3 else Space.s4
                Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.TopCenter) {
                    LocalSetupPanel(saved, form, ok, resume, { askDiscard = true }, Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(), ::start)
                }
            }
        }
    }

    if (askDiscard) {
        ConfirmDialog(
            title = t("local.resume.discardTitle"),
            message = t("local.resume.discardMessage"),
            confirmLabel = t("local.resume.discard"),
            danger = true,
            onConfirm = {
                askDiscard = false
                local.remove(LOCAL_SAVE_KEY)
                saved = null
            },
            onDismiss = { askDiscard = false },
        )
    }
    if (askReplace) {
        ConfirmDialog(
            title = t("local.resume.replaceTitle"),
            message = t("local.resume.replaceMessage"),
            confirmLabel = t("local.resume.replaceConfirm"),
            onConfirm = {
                askReplace = false
                local.remove(LOCAL_SAVE_KEY)
                saved = null
                proceed()
            },
            onDismiss = { askReplace = false },
        )
    }
}

private class SetupForm(
    val white: String,
    val black: String,
    val tc: String,
    val custom: Boolean,
    val fenText: String,
    val check: FenCheck?,
    val opts: LocalOpts,
    val setWhite: (String) -> Unit,
    val setBlack: (String) -> Unit,
    val swap: () -> Unit,
    val setTc: (String) -> Unit,
    val setCustom: (Boolean) -> Unit,
    val setFen: (String) -> Unit,
    val setOpt: (String, Boolean) -> Unit,
    val submit: () -> Unit,
)

@Composable
private fun LocalPreview(fen: String, custom: Boolean, size: Dp) {
    val c = gm
    Column(Modifier.width(size).semantics { invisibleToUser() }, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(Modifier.heightIn(min = 72.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
            KingPair(56.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Text(t("local.setup.heroTitle"), fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text)
                Text(t("local.setup.heroText"), fontSize = FontSize.sm, color = c.textMuted)
            }
        }
        ChessBoard(
            fen,
            Modifier.size(size).shadow(8.dp, RoundedCornerShape(Radius.xs)).clip(RoundedCornerShape(Radius.xs)),
            sounds = false,
            animate = false,
        )
        Text(
            t(if (custom) "local.setup.previewCustom" else "local.setup.previewStandard"),
            fontSize = FontSize.sm,
            color = c.textSubtle,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun LocalSetupPanel(
    saved: SavedLocalGame?,
    form: SetupForm,
    ok: Boolean,
    onResume: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier,
    onStart: () -> Unit,
) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(modifier.shadow(if (c.isDark) 2.dp else 1.dp, shape, clip = false).clip(shape).background(c.surface).border(1.dp, c.divider, shape)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.lg)).background(c.primarySoft), contentAlignment = Alignment.Center) {
                Icon(GmIcons.icon("users"), null, tint = c.primaryText, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(t("local.title"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() })
                Text(t("local.subtitle"), fontSize = FontSize.md, color = c.textMuted)
            }
        }
        HorizontalDivider(color = c.divider, thickness = 1.dp)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(top = Space.s4, bottom = Space.s5)) {
            localSetupItems(saved, form, onResume, onDiscard)
        }
        HorizontalDivider(color = c.divider, thickness = 1.dp)
        Box(Modifier.fillMaxWidth().background(c.surface).padding(start = Space.s5, end = Space.s5, top = Space.s3, bottom = Space.s4)) {
            GmButton(t("local.setup.start"), onStart, kind = ButtonKind.Primary, size = ButtonSize.XLarge, icon = GmIcons.icon("play"), block = true, enabled = ok)
        }
    }
}

private fun LazyListScope.row(key: String, content: @Composable () -> Unit) = item(key = key) {
    Box(Modifier.fillMaxWidth().padding(horizontal = Space.s5).padding(bottom = Space.s3)) { content() }
}

private fun LazyListScope.localSetupItems(saved: SavedLocalGame?, f: SetupForm, onResume: () -> Unit, onDiscard: () -> Unit) {
    if (saved != null) row("resume") { LocalResumeCard(saved, onResume, onDiscard) }
    row("t-players") { SectionLabel(t("local.setup.players")) }
    row("players") { Players(f) }
    row("t-time") { SectionLabel(t("local.setup.time")) }
    row("tc") { TimeControlGrid(f.tc, "local", f.setTc) }
    row("t-pos") { SectionLabel(t("local.setup.position")) }
    row("pos") {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Segmented(listOf(false to t("local.setup.standard"), true to t("local.setup.custom")), f.custom, f.setCustom, Modifier.fillMaxWidth(), block = true)
            if (f.custom) FenBox(f)
        }
    }
    row("t-opts") { SectionLabel(t("local.setup.options")) }
    row("opts") {
        OptionList {
            OptionRow("flip", t("local.options.autoFlip.title"), t("local.options.autoFlip.desc"), f.opts.autoFlip) { f.setOpt("autoFlip", it) }
            OptionRow("target", t("local.options.showLegal.title"), t("local.options.showLegal.desc"), f.opts.showLegal) { f.setOpt("showLegal", it) }
            OptionRow("chart", t("local.options.evalBar.title"), t("local.options.evalBar.desc"), f.opts.evalBar) { f.setOpt("evalBar", it) }
        }
    }
}

@Composable
private fun LocalResumeCard(saved: SavedLocalGame, onResume: () -> Unit, onDiscard: () -> Unit) {
    val c = gm
    val i18n = LocalI18n.current
    val w = cleanName(saved.white).ifEmpty { i18n.t("local.white") }
    val b = cleanName(saved.black).ifEmpty { i18n.t("local.black") }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.primarySoft)
            .border(1.dp, mix(c.primary, 0.4f, Color.Transparent), RoundedCornerShape(Radius.md)).padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        KingPair(30.dp)
        Column(Modifier.weight(1f)) {
            Text(t("local.resume.title", "white" to w, "black" to b), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(t("local.resume.detail", "count" to (saved.moves.size + 1) / 2), fontSize = FontSize.xs, color = c.textSubtle)
        }
        GmButton(t("local.resume.resume"), onResume, kind = ButtonKind.Primary, size = ButtonSize.Small, icon = GmIcons.icon("play"))
        GmButton(null, onDiscard, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("trash"), contentDescription = t("local.resume.discardAria"))
    }
}

@Composable
private fun Players(f: SetupForm) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val showSide = maxWidth > 400.dp
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            PlayerRow(Side.White, f.white, f.setWhite, showSide, f.submit)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                GmButton(null, f.swap, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("flip"), contentDescription = t("local.setup.swap"))
            }
            PlayerRow(Side.Black, f.black, f.setBlack, showSide, f.submit)
        }
    }
}

@Composable
private fun PlayerRow(side: Side, value: String, onChange: (String) -> Unit, showSide: Boolean, submit: () -> Unit) {
    val c = gm
    val sideLabel = t(if (side == Side.White) "local.white" else "local.black")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        KingAvatar(side, 36.dp)
        if (showSide) Text(sideLabel, fontWeight = FontWeight.SemiBold, color = c.textMuted, fontSize = FontSize.sm, modifier = Modifier.width(56.dp))
        GmTextField(
            value = value,
            onValueChange = { onChange(it.take(MAX_NAME)) },
            label = t(if (side == Side.White) "local.setup.whiteName" else "local.setup.blackName"),
            placeholder = sideLabel,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun FenBox(f: SetupForm) {
    val c = gm
    val (msg, color) = when (val ch = f.check) {
        FenCheck.Invalid -> t("local.setup.fenInvalid") to c.dangerText
        FenCheck.Over -> t("local.setup.fenOver") to c.dangerText
        is FenCheck.Ok -> t(if (ch.blackToMove) "local.setup.fenOkBlack" else "local.setup.fenOkWhite") to c.primaryText
        else -> t("local.setup.fenHelp") to c.textSubtle
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
        Text(t("local.setup.fenLabel"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
        GmTextField(
            value = f.fenText,
            onValueChange = f.setFen,
            label = t("local.setup.fenLabel"),
            placeholder = START_FEN,
            singleLine = false,
            minLines = 2,
            mono = true,
            isError = f.check == FenCheck.Invalid || f.check == FenCheck.Over,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(msg, fontSize = FontSize.xs, color = color, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

// ---------------------------------------------------------------------------------------------
// Game
// ---------------------------------------------------------------------------------------------

private class LocalActions(val onNew: () -> Unit, val onNewGame: () -> Unit, val onRematch: () -> Unit)

/** The local game screen (web local.js `buildGame` DOM). */
@Composable
fun LocalGameScreen(state: LocalGameState, onNewGame: () -> Unit, onRematch: (LocalConfig) -> Unit) {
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
    // Back goes to the setup screen; the unfinished game stays resumable there.
    BackHandler { onNewGame() }

    var confirmNew by remember { mutableStateOf(false) }
    val actions = LocalActions(
        onNew = {
            if (state.newGameNeedsConfirm) confirmNew = true else {
                state.discardForNewGame()
                onNewGame()
            }
        },
        onNewGame = onNewGame,
        onRematch = { onRematch(state.rematchConfig()) },
    )

    FixedPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= SidebarBreakpoint) LocalWide(state, actions, maxWidth, maxHeight) else LocalPhone(state, actions, maxWidth)
        }
    }

    if (confirmNew) {
        ConfirmDialog(
            title = t("local.newGame.title"),
            message = t("local.newGame.message"),
            confirmLabel = t("local.newGame.confirm"),
            danger = true,
            onConfirm = {
                confirmNew = false
                state.discardForNewGame()
                onNewGame()
            },
            onDismiss = { confirmNew = false },
        )
    }
    state.ask?.let { AskDialog(state, it) }
    if (state.showGameOver) LocalGameOver(state, actions)
}

@Composable
private fun LocalPhone(state: LocalGameState, actions: LocalActions, width: Dp) {
    val evalW = if (state.opts.evalBar) 26.dp + 8.dp else 0.dp
    val board = width - 24.dp - evalW
    val small = width < 560.dp
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s3, vertical = Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        LocalBoardColumn(state, board, compact = true)
        Spacer(Modifier.height(4.dp))
        TurnBanner(state, compact = true)
        GamePanel(Modifier.fillMaxWidth()) { LocalMovesPanel(state, strip = true, showHeader = !small) }
        LocalControls(state, actions, columns = 6, iconOnly = small)
        Spacer(Modifier.height(Space.s4))
    }
}

@Composable
private fun LocalWide(state: LocalGameState, actions: LocalActions, width: Dp, height: Dp) {
    val panelW = if (width < 1100.dp) 320.dp else 380.dp
    val evalW = if (state.opts.evalBar) 26.dp else 0.dp
    val board = wideBoardSize(width, height, panelW, evalW)
    val panelH = maxOf(420.dp, board + 88.dp + 16.dp)
    Row(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.s6, vertical = Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Space.s6, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.Top,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) { LocalBoardColumn(state, board, compact = false) }
        Column(Modifier.width(panelW).height(panelH), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            TurnBanner(state, compact = false)
            GamePanel(Modifier.fillMaxWidth().weight(1f).heightIn(min = 180.dp)) { LocalMovesPanel(state, strip = false, showHeader = true) }
            LocalControls(state, actions, columns = 3, iconOnly = false)
        }
    }
}

@Composable
private fun ColumnScope.LocalBoardColumn(state: LocalGameState, boardSize: Dp, compact: Boolean) {
    val ply = state.currentPly
    val fen = state.fenAt(ply)
    val caps = remember(fen) { captures(fen) }
    val totalW = boardSize + if (state.opts.evalBar) 26.dp + 8.dp else 0.dp
    val prefs = LocalBoardPrefs.current
    Box(Modifier.width(totalW)) { LocalBar(state, state.orientation.other, caps, compact) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.opts.evalBar) {
            EvalBar(state.evalScore, Modifier.width(26.dp).height(boardSize), orientation = state.orientation, mateWinner = state.evalMateWinner)
        }
        val canMove = state.canMove
        ChessBoard(
            fen = fen,
            modifier = Modifier.size(boardSize).shadow(4.dp, RoundedCornerShape(Radius.xs)).clip(RoundedCornerShape(Radius.xs)),
            orientation = state.orientation,
            legalMoves = if (canMove) state.game.legal else emptyList(),
            onMove = { state.onMove(it) },
            lastMove = state.lastMoveAt(ply),
            inCheck = state.checkAt(ply),
            prefs = prefs.copy(showLegal = state.opts.showLegal),
        )
    }
    Box(Modifier.width(totalW)) { LocalBar(state, state.orientation, caps, compact) }
}

@Composable
private fun LocalBar(state: LocalGameState, side: Side, caps: Map<Side, Captures>, compact: Boolean) {
    val c = gm
    val isTurn = state.isLive && state.result == null && state.turn == side
    val shape = RoundedCornerShape(Radius.md)
    PlayerBar(
        name = state.nameOf(side),
        avatar = { KingAvatar(side, 32.dp) },
        modifier = Modifier
            .clip(shape)
            .then(if (isTurn) Modifier.background(c.primarySoft).border(1.dp, mix(c.primary, 0.45f, Color.Transparent), shape) else Modifier)
            .padding(horizontal = Space.s2),
        caps = caps.getValue(side),
        compact = compact,
        extra = {
            if (isTurn) {
                Text(
                    t("local.turn.pill"),
                    fontSize = FontSize.xs,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    modifier = Modifier.clip(CircleShape).background(c.primaryFill).padding(horizontal = 8.dp, vertical = 1.dp),
                )
            }
        },
        trailing = { state.clock?.let { ClockFace(it, side, compact = compact) } },
    )
}

/** "White to move — pass the device" (web `.lc-turn`); also the result and browsing notes. */
@Composable
private fun TurnBanner(state: LocalGameState, compact: Boolean) {
    val c = gm
    val result = state.result
    val live = state.isLive
    val check = result == null && live && state.game.state.check
    val bg = when {
        result != null -> c.surface2
        !live -> c.accentSoft
        check -> c.dangerSoft
        else -> c.surface
    }
    val strip = when {
        result != null -> c.gold
        !live -> c.borderStrong
        state.turn == Side.White -> BoardColors.evalWhite
        else -> BoardColors.evalBlack
    }
    val shape = RoundedCornerShape(Radius.lg)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (compact) 60.dp else 72.dp)
            .shadow(1.dp, shape)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (check) mix(c.danger, 0.45f, Color.Transparent) else c.divider, shape)
            .drawBehind { drawRect(strip, size = Size(5.dp.toPx(), size.height)) }
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(start = Space.s4, end = Space.s3, top = Space.s2, bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        val avatar = if (compact) 38.dp else 44.dp
        val title: String
        val sub: String
        when {
            result != null -> {
                val win = state.winner
                if (win != null) KingAvatar(win, avatar) else TurnIcon("handshake", c.gold, avatar)
                title = state.resultHeadline()
                sub = terminationText(LocalI18n.current, state.termination, "local")
            }
            !live -> {
                TurnIcon("eye", c.textMuted, avatar)
                title = t("local.turn.viewing")
                sub = t("local.turn.viewingSub")
            }
            else -> {
                KingAvatar(state.turn, avatar)
                val (a, b) = state.turnText()
                title = a
                sub = b
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = FontSize.lg, fontWeight = FontWeight.Black, color = if (check) c.dangerText else c.text, lineHeight = 22.sp)
            Text(sub, fontSize = FontSize.sm, color = c.textMuted)
        }
        if (result == null && !live) {
            GmButton(t("local.turn.back"), { state.goto(state.plies) }, kind = ButtonKind.Primary, size = ButtonSize.Small)
        }
    }
}

@Composable
private fun TurnIcon(icon: String, tint: Color, size: Dp) {
    Box(Modifier.size(size).clip(CircleShape).background(gm.surface3), contentAlignment = Alignment.Center) {
        Icon(GmIcons.icon(icon), null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.LocalMovesPanel(state: LocalGameState, strip: Boolean, showHeader: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    if (showHeader) {
        PanelHeader("list") {
            Text(t("local.game.moves"), fontWeight = FontWeight.SemiBold, color = c.text)
            Spacer(Modifier.weight(1f))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s1)) {
                if (state.tc.id != "none") GmBadge(tcLabel(i18n, state.tc, "local"), icon = GmIcons.icon("clock"))
                if (state.customStart) GmBadge(t("local.game.customBadge"), colors = Badges.info())
            }
        }
    }
    val moves = state.game.history.map { ListedMove(it.san) }
    val start = state.startFen.split(' ')
    MoveList(
        moves,
        current = state.currentPly,
        onSelect = { state.goto(it) },
        modifier = if (strip) Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s1) else Modifier.fillMaxWidth().weight(1f).padding(top = Space.s2),
        startColorBlack = start.getOrNull(1) == "b",
        startMoveNumber = start.getOrNull(5)?.toIntOrNull() ?: 1,
        strip = strip,
        emptyText = t("local.game.noMoves"),
    )
    NavToolbar(
        state.currentPly,
        state.plies,
        { state.goto(it) },
        listOf(t("local.nav.first"), t("local.nav.prev"), t("local.nav.next"), t("local.nav.last")),
        Modifier.padding(start = Space.s2, end = Space.s2, bottom = Space.s2),
    )
}

@Composable
private fun LocalControls(state: LocalGameState, actions: LocalActions, columns: Int, iconOnly: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    if (state.result != null) {
        LocalAfter(state, actions)
        return
    }
    MoveInput(
        legal = if (state.canMove) state.game.legal else emptyList(),
        onMove = { state.onMove(it) },
        blocked = { if (!state.canMove) i18n.t("a11y.moveInput.notNow") else null },
    )
    val ids = listOf("takeback", "draw", "resign", "flip", "eval", "new")
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        for (row in ids.chunked(columns)) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                for (id in row) {
                    val m = Modifier.weight(1f)
                    when (id) {
                        "takeback" -> ActionButton("undo", t("local.actions.takeback"), { state.onTakeback() }, m, enabled = state.canTakeback, description = t("local.actions.takebackAria"), compact = iconOnly)
                        "draw" -> ActionButton("handshake", t("local.actions.draw"), { state.onOfferDraw() }, m, enabled = state.canDraw, description = t("local.actions.drawAria"), compact = iconOnly)
                        "resign" -> ActionButton("flag", t("local.actions.resign"), { state.onResign() }, m, enabled = state.canResign, compact = iconOnly)
                        "flip" -> ActionButton("flip", t("local.actions.flip"), { state.flip() }, m, compact = iconOnly)
                        "eval" -> ActionButton(
                            "chart", t("local.actions.eval"), { state.toggleEval() }, m,
                            iconTint = if (state.opts.evalBar) c.primaryText else null,
                            outline = if (state.opts.evalBar) c.primary else null,
                            description = t("local.actions.evalAria"), compact = iconOnly,
                        )
                        "new" -> ActionButton("plus", t("local.actions.newGame"), actions.onNew, m, description = t("local.actions.newGameAria"), compact = iconOnly)
                    }
                }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun LocalAfter(state: LocalGameState, actions: LocalActions) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        if (state.plies >= 2) {
            GmButton(
                t("local.after.review"),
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
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("local.after.rematch"), actions.onRematch, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"), block = true)
            GmButton(t("local.after.newGame"), actions.onNewGame, Modifier.weight(1f), kind = ButtonKind.Secondary, icon = GmIcons.icon("users"), block = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(t("local.after.analyze"), { state.openAnalysis() }, Modifier.weight(1f), kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("analysis"), block = true)
            GmButton(t("local.actions.flip"), { state.flip() }, Modifier.weight(1f), kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("flip"), block = true)
        }
    }
}

/** Takeback / draw requests and the resign side picker (web `ask` / `onResign` modals). */
@Composable
private fun AskDialog(state: LocalGameState, ask: LocalAsk) {
    val c = gm
    when (ask) {
        is LocalAsk.Takeback -> AskModal(
            title = t("local.takeback.title", "name" to state.nameOf(ask.decider)),
            message = t("local.takeback.message", "asker" to state.nameOf(ask.asker), "san" to ask.san),
            icon = "undo",
            yes = t("local.takeback.allow"),
            no = t("local.takeback.decline"),
            onAnswer = { state.answerTakeback(it) },
        )
        is LocalAsk.Draw -> AskModal(
            title = t("local.draw.title", "name" to state.nameOf(ask.decider)),
            message = t("local.draw.message", "offerer" to state.nameOf(ask.offerer)),
            icon = "handshake",
            yes = t("local.draw.accept"),
            no = t("local.draw.decline"),
            onAnswer = { state.answerDraw(it) },
        )
        is LocalAsk.Resign -> GmModal(
            t("local.resign.title"),
            onDismiss = { state.answerResign(null) },
            actions = { GmButton(t("local.resign.cancel"), { state.answerResign(null) }, kind = ButtonKind.Ghost) },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Text(t("local.resign.message"), fontSize = FontSize.sm, color = c.textMuted)
                for (side in listOf(ask.first, ask.first.other)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Radius.md))
                            .background(c.surface2)
                            .clickable(role = Role.Button) { state.answerResign(side) }
                            .padding(Space.s3),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Space.s3),
                    ) {
                        KingAvatar(side, 36.dp)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(t("local.resign.side", "name" to state.nameOf(side)), fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t("local.resign.winner", "name" to state.nameOf(side.other)), fontSize = FontSize.xs, color = c.textSubtle)
                        }
                        Icon(GmIcons.icon("flag"), null, tint = c.dangerText, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AskModal(title: String, message: String, icon: String, yes: String, no: String, onAnswer: (Boolean) -> Unit) {
    val c = gm
    GmModal(
        title,
        onDismiss = { onAnswer(false) },
        actions = {
            GmButton(no, { onAnswer(false) }, kind = ButtonKind.Ghost)
            GmButton(yes, { onAnswer(true) }, kind = ButtonKind.Primary)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(c.primarySoft), contentAlignment = Alignment.Center) {
                Icon(GmIcons.icon(icon), null, tint = c.primaryText, modifier = Modifier.size(22.dp))
            }
            Text(message, color = c.text, fontSize = FontSize.md, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalGameOver(state: LocalGameState, actions: LocalActions) {
    val c = gm
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    val win = state.winner
    val close = { state.showGameOver = false }
    GmModal(
        t("local.gameOver.title"),
        onDismiss = close,
        actions = {
            GmButton(t("local.after.newGame"), { close(); actions.onNewGame() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("users"))
            GmButton(t("local.after.rematch"), { close(); actions.onRematch() }, kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"))
            if (state.plies >= 2) {
                GmButton(t("local.after.review"), { scope.launch { if (state.goReview()) close() } }, kind = ButtonKind.Primary, icon = GmIcons.icon("sparkles"))
            }
        },
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Space.s4)) {
            if (win != null) Confetti()
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (win != null) ResultIcon("trophy", mix(c.gold, 0.22f, Color.Transparent), c.gold) else ResultIcon("handshake", c.surface2, c.textMuted)
                Spacer(Modifier.height(Space.s2))
                Text(state.resultHeadline(), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center)
                Text(terminationText(i18n, state.termination, "local"), fontSize = FontSize.md, color = c.textMuted, textAlign = TextAlign.Center)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                GoPlayer(state, Side.White, win)
                Text(
                    when (state.result) {
                        "1-0" -> "1 – 0"
                        "0-1" -> "0 – 1"
                        else -> "½ – ½"
                    },
                    fontSize = FontSize.x2l,
                    fontWeight = FontWeight.Black,
                    color = c.text,
                )
                GoPlayer(state, Side.Black, win)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GmBadge(t("local.gameOver.moves", "count" to (state.plies + 1) / 2))
                if (state.tc.id != "none") GmBadge(tcLabel(i18n, state.tc, "local"))
                if (state.takebacks > 0) GmBadge(t("local.gameOver.takebacks", "count" to state.takebacks), colors = Badges.warning())
            }
            Text(
                if (state.plies >= 2) t("local.gameOver.tip") else t("local.gameOver.tooShort"),
                fontSize = FontSize.sm,
                color = c.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 360.dp),
            )
        }
    }
}

@Composable
private fun GoPlayer(state: LocalGameState, side: Side, win: Side?) {
    val c = gm
    val alpha = if (win == side) 1f else 0.75f
    Column(
        Modifier.widthIn(min = 72.dp, max = 140.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        KingAvatar(side, 56.dp, ring = if (win == side) c.gold else null)
        Text(state.nameOf(side), fontWeight = FontWeight.SemiBold, color = c.text.copy(alpha = alpha), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(state.sideLabel(side), fontSize = FontSize.xs, color = c.textSubtle.copy(alpha = alpha))
    }
}
