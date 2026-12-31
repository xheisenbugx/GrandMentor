package io.github.xheisenbugx.grandmentor.ui.play

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Work that must outlive a screen (saving a finished game, counting it for the rating). */
internal val playBackgroundScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

/** Page-wide data shared by the setup and game views (web `ctx`). */
@Stable
class PlayCtx(val api: Api? = null) {
    var bots by mutableStateOf<List<Bot>>(emptyList())
    var profile by mutableStateOf<Profile?>(null)
    var stats by mutableStateOf<PlayStats?>(null)
    var estimate by mutableStateOf<AdaptiveEstimate?>(null)
    var custom by mutableStateOf<CustomFen.Ok?>(null)
    var customColor: Char = 'w'
    var customError: String? = null
    var practice by mutableStateOf<Practice?>(null)

    /** A fresh estimate (after a game): the adaptive bot's level follows it. */
    fun applyEstimate(e: AdaptiveEstimate) {
        estimate = e
        val lvl = e.botLevel ?: return
        bots = bots.map { if (it.id == ADAPTIVE_ID) it.copy(elo = lvl) else it }
    }
}

private sealed interface PlayView {
    data object Loading : PlayView
    data class Failed(val message: String) : PlayView
    data class Setup(val preselect: String?, val seq: Int, val career: Boolean = false) : PlayView
    data class Playing(val cfg: PlayConfig, val seq: Int) : PlayView
}

/**
 * Opening practice from the URL (`#/play?opening=<id>&line=<uci…>&color=w|b`, web
 * `resolvePractice`): `(practice, null)`, `(null, errorKey)`, or null when absent.
 */
suspend fun resolvePractice(api: Api, rules: Rules, query: Map<String, String>): Pair<Practice?, String?>? {
    val id = query["opening"]?.trim().orEmpty()
    val rawLine = query["line"].orEmpty()
    if (id.isEmpty() && rawLine.isBlank()) return null
    var opening: OpeningInfo? = null
    if (id.isNotEmpty()) {
        if (!Regex("^[A-Za-z0-9_-]{1,80}$").matches(id)) return null to "practice.error.notFound"
        opening = try {
            withTimeout(10_000) { api.get<OpeningInfo>("/api/openings/" + encodeQuery(id)) }
        } catch (e: TimeoutCancellationException) {
            return null to "practice.error.notFound"
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null to "practice.error.notFound"
        }
    }
    val main = opening?.uci?.take(MAX_LINE_PLIES).orEmpty()
    val parsed = parseLine(if (rawLine.isNotBlank()) rawLine else main.joinToString(" "), rules)
    if (parsed !is LineParse.Ok) {
        val key = when ((parsed as? LineParse.Error)?.reason) {
            "tooLong" -> "practice.error.tooLong"
            "finished" -> "practice.error.finished"
            else -> "practice.error.invalid"
        }
        return null to key
    }
    val n = minOf(parsed.moves.size, main.size)
    val followsBook = main.isNotEmpty() && (0 until n).all { parsed.moves[it] == main[it] }
    var name = opening?.name.orEmpty()
    if (name.isEmpty()) {
        name = try {
            withTimeout(8000) { api.get<OpeningMatch?>("/api/openings/lookup?fen=" + encodeQuery(parsed.fen)) }?.opening?.name.orEmpty()
        } catch (e: TimeoutCancellationException) {
            ""
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
    }
    val qc = query["color"].orEmpty().lowercase()
    val color = when {
        qc == "w" || qc == "white" -> "w"
        qc == "b" || qc == "black" -> "b"
        opening?.side == "black" -> "b"
        else -> "w"
    }
    return Practice(
        id = opening?.id?.takeIf { it.isNotEmpty() },
        name = name.take(120),
        moves = parsed.moves,
        sans = parsed.sans,
        book = if (followsBook) main else parsed.moves,
        color = color,
        fen = parsed.fen,
    ) to null
}

/** Play vs Bots (web pages/play.js): `#/play`, `#/play/:botId`, `?fen=&color=&bot=`, `?opening=&line=&color=`. */
@Composable
fun PlayScreen(match: Match) {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val announcer = LocalAnnouncer.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()
    val ctx = remember { PlayCtx(services.api) }
    var view by remember { mutableStateOf<PlayView>(PlayView.Loading) }
    var seq by remember { mutableIntStateOf(0) }
    val currentI18n by rememberUpdatedState(i18n)
    val params = match.params

    suspend fun load() {
        try {
            val bots = services.api.get<List<Bot>>("/api/bots").filter { it.id.isNotEmpty() }
            ctx.bots = bots
            if (bots.isEmpty()) throw IllegalStateException(currentI18n.t("play.error.noBots"))
            if (ctx.practice == null && (params["opening"] != null || params["line"] != null)) {
                val pr = resolvePractice(services.api, NativeRules, params)
                val err = pr?.second
                if (err != null) {
                    ctx.customError = currentI18n.t(err, "count" to MAX_LINE_PLIES)
                } else if (pr?.first != null) {
                    ctx.practice = pr.first
                    ctx.custom = null
                    ctx.customError = null
                }
            }
            view = PlayView.Setup(params["botId"] ?: params["bot"], ++seq)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            view = PlayView.Failed(e.message?.takeIf { it.isNotBlank() } ?: currentI18n.t("play.error.generic"))
        }
    }

    LaunchedEffect(Unit) {
        // Custom start position from the URL: #/play?fen=<FEN>[&color=w|b].
        params["fen"]?.let { raw ->
            when (val cf = checkCustomFen(raw)) {
                is CustomFen.Ok -> {
                    ctx.custom = cf
                    ctx.customColor = params["color"]?.firstOrNull()?.takeIf { it == 'w' || it == 'b' } ?: cf.turn
                }
                is CustomFen.Error -> ctx.customError = currentI18n.t(cf.key)
                null -> Unit
            }
        }
        // Non-critical data (name for saved games, recommended bot, estimated rating).
        launch { runCatching { ctx.profile = services.api.get<Profile>("/api/profile") } }
        launch { runCatching { ctx.stats = services.api.get<PlayStats>("/api/stats") } }
        launch { runCatching { ctx.estimate = services.api.get<AdaptiveEstimate>("/api/adaptive/estimate") } }
        load()
    }

    when (val v = view) {
        PlayView.Loading -> FixedPage { LoadingBlock(t("play.loading"), Modifier.fillMaxSize()) }
        is PlayView.Failed -> FixedPage {
            Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
                EmptyState("robot", t("play.error.botsDown"), t("play.error.botsDownText", "message" to v.message), t("play.error.tryAgain"), "refresh") {
                    view = PlayView.Loading
                    scope.launch { load() }
                }
            }
        }
        is PlayView.Setup -> key(v.seq) {
            PlaySetup(ctx, v.preselect, services.local, services.settings.value.showEvalBar, v.career, onPlay = { cfg -> view = PlayView.Playing(cfg, ++seq) })
        }
        is PlayView.Playing -> key(v.seq) {
            val state = remember {
                val fresh = ctx.bots.firstOrNull { it.id == v.cfg.bot.id }
                val cfg = if (fresh != null) v.cfg.copy(bot = fresh) else v.cfg
                val env = GameEnv(
                    api = services.api,
                    local = services.local,
                    scope = scope,
                    i18n = { currentI18n },
                    bgScope = playBackgroundScope,
                    toast = { text, kind -> toaster.show(text, kind) },
                    sound = { services.playSound(it) },
                    announce = { text, assertive -> announcer?.announce(text, assertive) },
                    announceMove = { mv, side, mine -> announcer?.announceMove(mv, side, mine) },
                    navigate = { nav.go(it) },
                    engine = { LiveEngine(scope, { currentI18n.t("common.errors.engineUnreachable") }) },
                    profile = { ctx.profile },
                    speak = { text ->
                        val locale = currentI18n.language.locale
                        if (services.speech.voiceAvailable(locale) == false || !services.speech.speak(text, locale)) {
                            toaster.show(currentI18n.t("play.mentorLab.unavailable"), ToastKind.Warning)
                        }
                    },
                    silence = services.speech::cancel,
                )
                PlayGameState(cfg, env).also { it.onEstimate = { e -> ctx.applyEstimate(e) } }
            }
            PlayGameScreen(
                state,
                ctx.profile,
                onNewBot = { id -> view = PlayView.Setup(id, ++seq, state.career && state.result != null) },
                onRematch = { cfg -> view = PlayView.Playing(cfg, ++seq) },
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Setup
// ---------------------------------------------------------------------------------------------

@Composable
internal fun PlaySetup(ctx: PlayCtx, preselect: String?, local: LocalStore, showEvalBar: Boolean, career: Boolean = false, onPlay: (PlayConfig) -> Unit) {
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val nav = LocalNavigator.current
    val prefs = remember { loadPlayPrefs(local, showEvalBar) }
    val bots = ctx.bots
    val byId = remember(bots) { bots.associateBy { it.id } }
    var saved by remember { mutableStateOf(loadSavedPlayGame(local)) }
    val recommended = recommendedBotId(bots, ctx.stats?.perBot.orEmpty())

    var botId by remember {
        val practiceBot = if (ctx.practice != null) (if (byId.containsKey(ADAPTIVE_ID)) ADAPTIVE_ID else recommended) else null
        mutableStateOf(preselect?.takeIf { byId.containsKey(it) } ?: practiceBot ?: prefs.botId?.takeIf { byId.containsKey(it) } ?: recommended ?: bots.first().id)
    }
    var color by remember {
        mutableStateOf(
            ctx.practice?.let { if (it.color == "b") "black" else "white" }
                ?: ctx.custom?.let { if (ctx.customColor == 'b') "black" else "white" }
                ?: prefs.color,
        )
    }
    var mode by remember { mutableStateOf(prefs.mode) }
    var opts by remember { mutableStateOf(prefs.opts) }
    var extras by remember { mutableStateOf(prefs.extras) }
    var tcId by remember { mutableStateOf(prefs.tc) }
    var askDiscard by remember { mutableStateOf(false) }
    var hub by remember { mutableStateOf(career) }
    var special by remember { mutableStateOf<PlayConfig?>(null) }
    var askReplace by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (preselect != null && !byId.containsKey(preselect)) toaster.show(i18n.t("play.setup.botNotFound"), ToastKind.Warning)
        ctx.customError?.let {
            toaster.show(it, ToastKind.Warning)
            ctx.customError = null
        }
    }

    val bot = byId[botId] ?: bots.first()
    val startFen = ctx.custom?.fen ?: START_FEN
    val previewFen = ctx.practice?.fen ?: startFen

    fun proceed() {
        special?.let { onPlay(it); return }
        // A colour picked for a one-off custom position should not become the default.
        val storedColor = if (ctx.custom != null || ctx.practice != null) prefs.color else color
        local.write(PLAY_PREFS_KEY, StoredPlayPrefs.serializer(), StoredPlayPrefs(botId, storedColor, mode, opts, extras, tcId))
        val userColor = when (color) {
            "white" -> 'w'
            "black" -> 'b'
            else -> if (Math.random() < 0.5) 'w' else 'b'
        }
        onPlay(PlayConfig(bot, userColor, color, opts, extras, tcId, startFen, ctx.practice))
    }

    fun play() {
        if (saved != null) askReplace = true else proceed()
    }

    fun select(id: String) {
        if (byId.containsKey(id)) botId = id
    }

    val sel = Selection(bot, recommended, color, mode, opts, extras, tcId)
    val handlers = SetupHandlers(
        openHub = { hub = true },
        select = ::select,
        playNow = { id ->
            select(id)
            play()
        },
        setColor = { color = it },
        setMode = { id ->
            mode = id
            MODES[id]?.let { opts = it }
        },
        setOpt = { k, v ->
            opts = opts.with(k, v)
            mode = matchMode(opts)
        },
        setExtra = { k, v -> extras = extras.with(k, v) },
        setTc = { tcId = it },
        resume = { s ->
            onPlay(
                PlayConfig(
                    bot = s.bot!!,
                    userColor = s.userColor.first(),
                    colorChoice = s.colorChoice ?: "random",
                    opts = s.opts ?: HelpOpts(),
                    extras = s.extras ?: Extras(),
                    tcId = s.tcId ?: "none",
                    startFen = s.startFen ?: START_FEN,
                    practice = sanitizePractice(s.practice, s.moves.size),
                    resume = s,
                ),
            )
        },
        discard = { askDiscard = true },
        dropCustom = { ctx.custom = null },
        dropPractice = { ctx.practice = null },
        local = { nav.go("#/local") },
    )

    FixedPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 1000.dp) {
                val pad = Space.s6
                val panelW = if (maxWidth >= 1100.dp) 400.dp else 360.dp
                val pv = minOf(maxHeight - 200.dp, maxWidth - panelW - pad * 3, 640.dp).coerceAtLeast(260.dp)
                Row(
                    Modifier.fillMaxSize().padding(start = pad, end = pad, top = Space.s4, bottom = Space.s4),
                    horizontalArrangement = Arrangement.spacedBy(pad, Alignment.CenterHorizontally),
                ) {
                    Preview(bot, previewFen, color, pv)
                    SetupPanel(ctx, saved, sel, handlers, Modifier.width(panelW).fillMaxHeight(), wide = true, onPlay = ::play)
                }
            } else {
                val pad = if (maxWidth < 860.dp) Space.s3 else Space.s4
                Box(Modifier.fillMaxSize().padding(horizontal = pad, vertical = Space.s3), contentAlignment = Alignment.TopCenter) {
                    SetupPanel(ctx, saved, sel, handlers, Modifier.widthIn(max = 520.dp).fillMaxWidth().fillMaxHeight(), wide = false, onPlay = ::play)
                }
            }
        }
    }

    if (askDiscard) {
        ConfirmDialog(
            title = t("play.resume.discardTitle"),
            message = t("play.resume.discardMessage"),
            confirmLabel = t("play.resume.discard"),
            danger = true,
            onConfirm = {
                askDiscard = false
                local.remove(PLAY_SAVE_KEY)
                saved = null
            },
            onDismiss = { askDiscard = false },
        )
    }
    if (hub && ctx.api != null) {
        TrainingHub(ctx.api, local, bots, extras, tcId, if (career) "career" else "plan", dismiss = { hub = false }) {
            hub = false
            special = it
            play()
        }
    }
    if (askReplace) {
        ConfirmDialog(
            title = t("play.newGame.title"),
            message = t("play.newGame.discardUnfinished", "name" to (saved?.bot?.name ?: "")),
            confirmLabel = t("play.newGame.start"),
            onConfirm = {
                askReplace = false
                local.remove(PLAY_SAVE_KEY)
                saved = null
                proceed()
            },
            onDismiss = { askReplace = false; special = null },
        )
    }
}

private data class Selection(val bot: Bot, val recommended: String?, val color: String, val mode: String, val opts: HelpOpts, val extras: Extras, val tc: String)

private class SetupHandlers(
    val openHub: () -> Unit,
    val select: (String) -> Unit,
    val playNow: (String) -> Unit,
    val setColor: (String) -> Unit,
    val setMode: (String) -> Unit,
    val setOpt: (String, Boolean) -> Unit,
    val setExtra: (String, Boolean) -> Unit,
    val setTc: (String) -> Unit,
    val resume: (SavedPlayGame) -> Unit,
    val discard: () -> Unit,
    val dropCustom: () -> Unit,
    val dropPractice: () -> Unit,
    val local: () -> Unit,
)

/** Left column on wide screens: the selected bot greeting over a board preview. */
@Composable
private fun Preview(bot: Bot, fen: String, color: String, size: Dp) {
    val c = gm
    Column(Modifier.width(size), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        Row(Modifier.heightIn(min = 96.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            BotAvatar(bot, 96.dp, round = false, modifier = Modifier.shadow(4.dp, RoundedCornerShape(Radius.xl)))
            Column(verticalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(bot.name, fontWeight = FontWeight.SemiBold, fontSize = FontSize.lg, color = c.text)
                    Text("(${if (bot.id == ADAPTIVE_ID) "~" + bot.elo else bot.elo.toString()})", fontSize = FontSize.lg, color = c.textSubtle)
                }
                val shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg, bottomEnd = Radius.lg, bottomStart = 4.dp)
                Text(
                    bot.greeting.ifBlank { t("play.setup.defaultGreeting", "name" to bot.name) },
                    fontSize = FontSize.md,
                    color = c.text,
                    modifier = Modifier.widthIn(max = 440.dp).shadow(1.dp, shape).clip(shape).background(c.surface).border(1.dp, c.border, shape)
                        .padding(horizontal = Space.s4, vertical = Space.s3),
                )
            }
        }
        ChessBoard(
            fen,
            Modifier.size(size).shadow(8.dp, RoundedCornerShape(Radius.xs)).clip(RoundedCornerShape(Radius.xs)),
            orientation = if (color == "black") Side.Black else Side.White,
            sounds = false,
        )
    }
}

@Composable
private fun SetupPanel(ctx: PlayCtx, saved: SavedPlayGame?, sel: Selection, h: SetupHandlers, modifier: Modifier, wide: Boolean, onPlay: () -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.lg)
    Column(
        modifier
            .shadow(if (c.isDark) 2.dp else 1.dp, shape, clip = false)
            .clip(shape)
            .background(c.surface)
            .border(1.dp, c.divider, shape),
    ) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(bottom = Space.s5)) {
            item(key = "head") {
                SetupHead(ctx)
                HorizontalDivider(color = c.divider, thickness = 1.dp)
                Spacer(Modifier.height(Space.s4))
            }
            setupItems(ctx, saved, sel, h, wide)
        }
        HorizontalDivider(color = c.divider, thickness = 1.dp)
        Box(Modifier.fillMaxWidth().background(c.surface).padding(start = Space.s5, end = Space.s5, top = Space.s3, bottom = Space.s4)) {
            GmButton(t("play.setup.playBot", "name" to sel.bot.name), onPlay, kind = ButtonKind.Primary, size = ButtonSize.XLarge, icon = GmIcons.icon("play"), block = true)
        }
    }
}

@Composable
private fun SetupHead(ctx: PlayCtx) {
    val c = gm
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.s5, vertical = Space.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.lg)).background(c.primarySoft), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon("robot"), null, tint = c.primaryText, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(t("play.title"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() })
            Text(t("play.setup.subtitle"), fontSize = FontSize.md, color = c.textMuted)
            EstimateLine(ctx.estimate)
        }
    }
}

@Composable
private fun EstimateLine(e: AdaptiveEstimate?) {
    val c = gm
    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(GmIcons.icon("chart"), null, tint = c.primaryText, modifier = Modifier.padding(top = 1.dp).size(14.dp))
        WrapRow(hGap = 6.dp, vGap = 2.dp) { EstimateText(e) }
    }
}

@Composable
private fun EstimateText(e: AdaptiveEstimate?) {
    val c = gm
    run {
        if (e?.rating == null) {
            Text(t("play.estimate.none"), fontSize = FontSize.xs, color = c.textMuted, lineHeight = 16.sp)
        } else {
            Text(t("play.estimate.label"), fontSize = FontSize.xs, color = c.textMuted)
            Text("~${e.rating}", fontSize = FontSize.xs, fontWeight = FontWeight.Bold, color = c.text)
            if (e.provisional) {
                val more = t("play.estimate.provisionalTitle", "count" to maxOf(0, 5 - e.games))
                GmBadge(t("play.estimate.provisional"), modifier = Modifier.semantics { contentDescription = more })
            }
        }
    }
}

private fun LazyListScope.section(key: String, content: @Composable () -> Unit) = item(key = key) {
    Box(Modifier.fillMaxWidth().padding(horizontal = Space.s5).padding(bottom = Space.s3)) { content() }
}

private fun LazyListScope.setupItems(ctx: PlayCtx, saved: SavedPlayGame?, sel: Selection, h: SetupHandlers, wide: Boolean) {
    if (saved != null) section("resume") { ResumeCard(saved, h) }
    ctx.custom?.let { cf -> section("custom") { CustomCard(cf, h.dropCustom) } }
    ctx.practice?.let { pr -> section("practice") { PracticeCard(pr, h.dropPractice) } }
    if (ctx.api != null) section("training") {
        GmButton(t("play.mentorLab.hub"), h.openHub, icon = GmIcons.icon("trophy"), block = true)
    }
    section("hero") { Hero(sel, showGreeting = !wide) }
    section("t-opp") { SectionLabel(t("play.setup.chooseOpponent")) }
    val bots = ctx.bots
    bots.firstOrNull { it.id == ADAPTIVE_ID }?.let { ab ->
        section("adaptive") { AdaptiveCard(ab, ctx.estimate, ab.id == sel.bot.id, h) }
    }
    for (catId in CATEGORIES + "__other") {
        val list = bots.filter { it.id != ADAPTIVE_ID }
            .filter { if (catId == "__other") it.category !in CATEGORIES else it.category == catId }
            .sortedBy { it.elo }
        if (list.isEmpty()) continue
        section("cat-$catId") { BotGroup(catId, list, sel, h) }
    }
    section("t-color") { SectionLabel(t("play.setup.playAs")) }
    section("color") { ColorChoice(sel.color, h.setColor) }
    section("t-help") { SectionLabel(t("play.setup.help")) }
    section("modes") {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Segmented(MODES.keys.map { it to t("play.modes.$it.label") }, sel.mode, h.setMode, Modifier.fillMaxWidth(), block = true)
            Text(t("play.modes.${sel.mode}.desc"), fontSize = FontSize.sm, color = gm.textMuted)
            OptionList {
                for ((k, ic) in OPTION_DEFS) {
                    OptionRow(ic, t("play.options.$k.title"), t("play.options.$k.desc"), sel.opts.get(k)) { h.setOpt(k, it) }
                }
            }
        }
    }
    section("t-board") { SectionLabel(t("play.setup.boardOptions")) }
    section("extras") {
        OptionList {
            for ((k, ic) in EXTRA_DEFS) {
                OptionRow(ic, t("play.extras.$k.title"), t("play.extras.$k.desc"), sel.extras.get(k)) { h.setExtra(k, it) }
            }
        }
    }
    section("t-time") { SectionLabel(t("play.setup.time")) }
    section("tc") { TimeControlGrid(sel.tc, "play", h.setTc) }
    section("local") { LocalLink(h.local) }
}

@Composable
private fun ResumeCard(saved: SavedPlayGame, h: SetupHandlers) {
    val b = saved.bot ?: return
    val moves = (saved.moves.size + 1) / 2
    ResumeShell(
        leading = { BotAvatar(b, 32.dp) },
        title = t("play.resume.title", "name" to b.name),
        detail = t(if (saved.userColor == "w") "play.resume.detailWhite" else "play.resume.detailBlack", "count" to moves),
        resumeLabel = t("play.resume.resume"),
        onResume = { h.resume(saved) },
        discardAria = t("play.resume.discardAria"),
        onDiscard = h.discard,
    )
}

@Composable
private fun InfoCard(icon: String, onNormal: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.accentSoft)
            .border(1.dp, mix(c.accent, 0.4f, Color.Transparent), RoundedCornerShape(Radius.md)).padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        OptionIcon(icon)
        Column(Modifier.weight(1f), content = content)
        GmButton(t("play.custom.useStandard"), onNormal, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("refresh"))
    }
}

@Composable
private fun CustomCard(cf: CustomFen.Ok, onNormal: () -> Unit) {
    val c = gm
    InfoCard("board", onNormal) {
        Text(t("play.custom.title"), fontWeight = FontWeight.SemiBold, color = c.text)
        Text(t(if (cf.turn == 'b') "play.custom.detailBlack" else "play.custom.detailWhite"), fontSize = FontSize.xs, color = c.textSubtle)
    }
}

@Composable
private fun PracticeCard(pr: Practice, onNormal: () -> Unit) {
    val c = gm
    InfoCard("openings", onNormal) {
        Text(t("practice.setup.title", "name" to pr.name.ifBlank { t("practice.yourLine") }), fontWeight = FontWeight.SemiBold, color = c.text)
        Text(numberedSans(pr.sans), fontSize = FontSize.xs, color = c.textSubtle)
        Text(t("practice.setup.detail"), fontSize = FontSize.xs, color = c.textSubtle)
    }
}

private fun categoryLabel(i18n: I18n, id: String): String = if (i18n.has("play.categories.$id.label")) i18n.t("play.categories.$id.label") else id

@Composable
private fun Hero(sel: Selection, showGreeting: Boolean) {
    val c = gm
    val i18n = LocalI18n.current
    val b = sel.bot
    val adaptive = b.id == ADAPTIVE_ID
    val eloText = if (adaptive) "~${b.elo}" else "${b.elo}"
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 420.dp
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).background(c.surface2).padding(Space.s3),
            horizontalArrangement = Arrangement.spacedBy(if (narrow) Space.s3 else Space.s4),
        ) {
            BotAvatar(b, if (narrow) 72.dp else 96.dp, round = false)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Text(b.name, fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text, lineHeight = 24.sp, modifier = Modifier.weight(1f, fill = false))
                    Text(eloText, fontSize = FontSize.md, fontWeight = FontWeight.SemiBold, color = c.textSubtle)
                }
                WrapRow(hGap = Space.s2, vGap = 4.dp) {
                    if (adaptive) GmBadge(t("play.adaptive.badge"), colors = Badges.gold(), icon = GmIcons.icon("bolt"))
                    if (!adaptive && b.style.isNotBlank() && !b.style.equals(b.category, ignoreCase = true)) {
                        val st = if (i18n.has("play.styles.${b.style}")) i18n.t("play.styles.${b.style}") else b.style
                        GmBadge(st.replaceFirstChar { it.uppercase() }, colors = Badges.info())
                    }
                    if (!adaptive && b.category.isNotBlank()) {
                        GmBadge(categoryLabel(i18n, b.category).replaceFirstChar { it.uppercase() }, colors = Badges.level(if (b.category == "coach") "beginner" else b.category))
                    }
                    if (b.id == sel.recommended) GmBadge(t("play.setup.recommended"), colors = Badges.gold(), icon = GmIcons.icon("star-filled"))
                }
                if (b.description.isNotBlank()) Text(b.description, fontSize = FontSize.sm, color = c.textMuted, lineHeight = 20.sp)
                if (showGreeting && b.greeting.isNotBlank()) {
                    val shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg, bottomEnd = Radius.lg, bottomStart = 4.dp)
                    Text(
                        b.greeting,
                        fontSize = FontSize.sm,
                        color = c.text,
                        modifier = Modifier.clip(shape).background(c.surface).border(1.dp, c.border, shape).padding(horizontal = Space.s3, vertical = Space.s2),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AdaptiveCard(ab: Bot, estimate: AdaptiveEstimate?, selected: Boolean, h: SetupHandlers) {
    val c = gm
    val lvl = estimate?.botLevel ?: ab.elo
    val shape = RoundedCornerShape(Radius.md)
    val bg = Brush.linearGradient(listOf(mix(c.gold, 0.14f, c.surface2), c.surface2))
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (selected) Modifier.background(c.primarySoft) else Modifier.background(bg))
            .border(2.dp, if (selected) c.primary else Color.Transparent, shape)
            .combinedClickable(role = Role.RadioButton, onDoubleClick = { h.playNow(ab.id) }) { h.select(ab.id) }
            .semantics(mergeDescendants = true) { this.selected = selected }
            .padding(Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        BotAvatar(ab, 52.dp, ring = selected)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Text(ab.name, fontWeight = FontWeight.SemiBold, color = c.text)
                GmBadge(t("play.adaptive.badge"), colors = Badges.gold())
            }
            Text(t("play.adaptive.tagline"), fontSize = FontSize.xs, color = c.textSubtle, lineHeight = 16.sp)
            Text(t("play.adaptive.level", "level" to lvl), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.text)
        }
    }
}

@Composable
private fun BotGroup(catId: String, list: List<Bot>, sel: Selection, h: SetupHandlers) {
    val c = gm
    val i18n = LocalI18n.current
    val label = if (catId == "__other") t("play.categories.more") else categoryLabel(i18n, catId)
    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        WrapRow(hGap = Space.s2, vGap = 4.dp) {
            GmBadge(label, colors = Badges.level(if (catId == "coach") "beginner" else catId), modifier = Modifier.semantics { heading() })
            if (catId != "__other") Text(t("play.categories.$catId.blurb"), fontSize = FontSize.xs, color = c.textSubtle)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val narrow = maxWidth < 420.dp
            AutoGrid(list, if (narrow) 76.dp else 84.dp) { b -> BotTile(b, b.id == sel.bot.id, b.id == sel.recommended, if (narrow) 44.dp else 52.dp, h) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BotTile(b: Bot, selected: Boolean, recommended: Boolean, avatar: Dp, h: SetupHandlers) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 104.dp)
            .clip(shape)
            .background(if (selected) c.primarySoft else c.surface2)
            .border(2.dp, if (selected) c.primary else Color.Transparent, shape)
            .combinedClickable(role = Role.RadioButton, onDoubleClick = { h.playNow(b.id) }) { h.select(b.id) }
            .semantics(mergeDescendants = true) {
                this.selected = selected
                contentDescription = "${b.name} (${b.elo})"
            },
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = Space.s2), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BotAvatar(b, avatar, ring = selected)
            Text(b.name, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(b.elo.toString(), fontSize = FontSize.xs, color = c.textSubtle)
        }
        if (recommended) Text("★", fontSize = 13.sp, color = c.gold, modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 6.dp))
    }
}

@Composable
private fun ColorChoice(color: String, onSelect: (String) -> Unit) {
    val c = gm
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        for (id in listOf("white", "random", "black")) {
            val label = t("play.color.$id")
            ChoiceTile(color == id, { onSelect(id) }, Modifier.weight(1f), description = label) {
                ColorSwatch(id)
                Spacer(Modifier.height(4.dp))
                Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (color == id) c.text else c.textMuted)
            }
        }
    }
}

@Composable
private fun LocalLink(onClick: () -> Unit) {
    val c = gm
    Row(
        Modifier.fillMaxWidth().padding(top = Space.s2).heightIn(min = 52.dp).clip(RoundedCornerShape(Radius.md)).background(c.surface2)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = Space.s3, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        OptionIcon("users")
        Column(Modifier.weight(1f)) {
            Text(t("play.setup.localTitle"), fontWeight = FontWeight.SemiBold, color = c.text)
            Text(t("play.setup.localDesc"), fontSize = FontSize.xs, color = c.textSubtle)
        }
        Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(20.dp))
    }
}
