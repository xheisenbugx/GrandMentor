package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.board.LocalBoardPrefs
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.Pill
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.SwitchRow
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.ceil

/** `#/drills` (hub) and `#/drills/:drillId` (a timed drill). Web `pages/drills.js`. */
@Composable
fun DrillsScreen(match: Match) {
    val id = match.params["drillId"]
    when {
        id == null -> DrillsHub()
        id !in DRILL_IDS -> LazyPage {
            pageItem("nf") { EmptyStateLink(t("drills.notFoundTitle"), t("drills.notFoundText"), icon = "help", actionLabel = t("drills.allDrills"), href = "#/drills") }
        }
        else -> DrillPage(id)
    }
}

/** The tone colour of a drill card / HUD (`[data-tone]`) and its text variant. */
@Composable
fun drillTone(tone: String): Pair<Color, Color> {
    val c = gm
    return when (tone) {
        "gold" -> c.gold to (if (c.isDark) c.gold else Color(0xFF7A5A00))
        "blue" -> c.accent to c.accentText
        "red" -> c.danger to c.dangerText
        "teal" -> c.cls.brilliant to c.cls.brilliant
        else -> c.primary to c.primaryText
    }
}

@Composable
private fun fmt(n: Int): String {
    val lang = LocalI18n.current.language
    return remember(n, lang) { NumberFormat.getIntegerInstance(Locale.forLanguageTag(lang.locale)).format(n) }
}

// ============================================================================== hub

@Composable
private fun DrillsHub() {
    val services = LocalServices.current
    var stats by remember { mutableStateOf<List<DrillStats>?>(null) }
    LaunchedEffect(Unit) {
        stats = try {
            services.api.get<DrillsResponse>("/api/drills").drills
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList() // still show the drills; bests are just unavailable
        }
    }
    LazyPage { width ->
        pageItem("header") {
            PageHeader(t("drills.title"), t("drills.subtitle"), GmIcons.icon("bolt"), Modifier.padding(bottom = Space.s4))
            Text(t("drills.hubIntro"), color = gm.textMuted, fontSize = FontSize.md, modifier = Modifier.widthIn(max = 640.dp).padding(bottom = Space.s5))
        }
        val cols = when { width >= 860.dp -> 3; width >= 560.dp -> 2; else -> 1 }
        val s = stats
        if (s == null) {
            pageItem("skel") {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    repeat(2) { GridRow((0 until cols).toList(), cols) { SkeletonBox(Modifier.fillMaxWidth().height(200.dp)) } }
                }
            }
        } else {
            val byId = s.associateBy { it.id }
            // The first card spans two columns (web `.drl-grid > .drl-card:first-child`):
            // 3 columns → [first(2) + second], then rows of three; 2 columns → [first], then pairs.
            val rows: List<List<String>> = when (cols) {
                1 -> DRILL_IDS.map { listOf(it) }
                2 -> listOf(DRILL_IDS.take(1)) + DRILL_IDS.drop(1).chunked(2)
                else -> listOf(DRILL_IDS.take(2)) + DRILL_IDS.drop(2).chunked(3)
            }
            rows.forEachIndexed { ri, row ->
                pageItem("row-$ri-$cols") {
                    Row(Modifier.fillMaxWidth().padding(bottom = Space.s4), horizontalArrangement = Arrangement.spacedBy(Space.s4)) {
                        if (ri == 0 && cols > 1) {
                            Box(Modifier.weight(2f)) { DrillCard(row[0], byId[row[0]], big = true) }
                            row.getOrNull(1)?.let { Box(Modifier.weight(1f)) { DrillCard(it, byId[it]) } }
                        } else {
                            for (i in 0 until cols) Box(Modifier.weight(1f)) { row.getOrNull(i)?.let { DrillCard(it, byId[it]) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DrillCard(id: String, stats: DrillStats?, big: Boolean = false) {
    val c = gm
    val nav = LocalNavigator.current
    val meta = DRILL_META.getValue(id)
    val (tone, toneText) = drillTone(meta.tone)
    val best = bestOf(stats)
    val recent = recentOf(stats)
    DecoratedCard(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 200.dp),
        decor = {
                val r = 80.dp.toPx()
                val center = Offset(size.width - 60.dp.toPx() + r - r * 0.5f, -70.dp.toPx() + r)
                drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = 0.22f), Color.Transparent), center = center, radius = r), radius = r, center = center)
                drawRect(tone, size = Size(size.width, 4.dp.toPx()))
        },
        onClick = { nav.go("#/drills/$id") },
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            EmojiTile(meta.emoji, if (big) 64.dp else 56.dp, if (big) 34.sp else 28.sp, bg = androidx.compose.ui.graphics.lerp(c.surface2, tone, 0.16f))
            Spacer(Modifier.weight(1f))
            Pill(t("drills.seconds", "n" to meta.seconds), icon = GmIcons.icon("timer"))
        }
        Text(t("drills.$id.title"), fontSize = if (big) FontSize.xl else FontSize.lg, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.padding(top = Space.s3).semantics { heading() })
        Text(t("drills.$id.blurb"), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = Space.s2))
        Spacer(Modifier.weight(1f, fill = false))
        Row(Modifier.fillMaxWidth().padding(top = Space.s4).heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            if (best?.first != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(GmIcons.icon("trophy"), null, tint = c.gold, modifier = Modifier.size(16.dp))
                    Text(t("drills.bestShort", "n" to fmt(best.first!!)), fontWeight = FontWeight.Bold, color = c.gold)
                }
            } else {
                Text(t("drills.notPlayed"), fontSize = FontSize.sm, color = c.textSubtle, fontWeight = FontWeight.Medium)
            }
            Sparkline(recent, tone)
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(t("drills.play"), fontWeight = FontWeight.Bold, color = toneText)
                Icon(GmIcons.icon("chevron-right"), null, tint = toneText, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** `.drl-spark`: tiny bars of recent scores; the last one in the tone colour. */
@Composable
private fun Sparkline(values: List<Int>, tone: Color) {
    val c = gm
    if (values.size < 2 || values.max() <= 0) return
    val max = maxOf(1, values.max())
    Canvas(Modifier.height(22.dp).width((values.size * 7).dp)) {
        val bw = 5.dp.toPx()
        val gap = 2.dp.toPx()
        values.forEachIndexed { i, v ->
            val h = size.height * maxOf(0.08f, v.toFloat() / max)
            drawRoundRect(
                if (i == values.size - 1) tone else c.surface3,
                Offset(i * (bw + gap), size.height - h), Size(bw, h), CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
        }
    }
}

// ============================================================================== drill page

@Composable
private fun DrillPage(id: String) {
    val services = LocalServices.current
    val scope = rememberCoroutineScope()
    val i18n by rememberUpdatedState(LocalI18n.current)
    val announcer by rememberUpdatedState(LocalAnnouncer.current)
    val game = remember(id) { DrillGame(id, services, scope, { i18n }, { announcer }) }
    DisposableEffect(game) {
        game.boot()
        onDispose { game.dispose() }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BoardPanelLayout(
        modifier = Modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val cp = e.utf16CodePoint
                val ch = if (cp in 32..126) cp.toChar() else null
                game.onKey(ch, e.key == Key.Enter || e.key == Key.NumPadEnter, e.key == Key.Escape, e.key == Key.Backspace)
            }
            .focusable(),
        top = {},
        above = { w -> Hud(game, w) },
        board = { side -> DrillBoard(game, side) },
        below = { w -> Answers(game, w) },
        panel = { mod, wide -> DrillPanel(game, mod, wide) },
        chrome = 150.dp,
    )
}

/** `.drl-hud`: timer with its track, the prompt, and the score. */
@Composable
private fun Hud(g: DrillGame, width: Dp) {
    val c = gm
    val (tone, _) = drillTone(g.meta.tone)
    val secs = ceil(g.remainingMs / 1000.0).toInt()
    val low = g.phase == DrillPhase.Play && secs <= 5
    val total = g.meta.seconds * 1000f
    val bump = remember { Animatable(1f) }
    LaunchedEffect(g.scoreBump) {
        if (g.scoreBump == 0) return@LaunchedEffect
        bump.snapTo(1.35f)
        bump.animateTo(1f, tween(260))
    }
    Box(
        Modifier
            .width(width)
            .height(52.dp)
            .clip(RoundedCornerShape(Radius.md))
            .background(c.surface)
            .border(1.dp, c.divider, RoundedCornerShape(Radius.md))
            .drawBehind {
                val pad = 8.dp.toPx()
                val h = 4.dp.toPx()
                val y = size.height - 3.dp.toPx() - h
                val w = size.width - pad * 2
                drawRoundRect(c.surface3, Offset(pad, y), Size(w, h), CornerRadius(h / 2))
                val frac = (g.remainingMs / total).coerceIn(0f, 1f)
                if (frac > 0f) drawRoundRect(if (low) c.danger else tone, Offset(pad, y), Size(w * frac, h), CornerRadius(h / 2))
            }
            .padding(horizontal = Space.s3),
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            Row(Modifier.widthIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(GmIcons.icon("timer"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
                Text("$secs", fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = if (low) c.dangerText else c.text)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Prompt(g, tone) }
            Column(Modifier.widthIn(min = 56.dp), horizontalAlignment = Alignment.End) {
                Text(t("drills.score").uppercase(), fontSize = FontSize.xs, color = c.textSubtle, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
                Text(fmt(g.score), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = if (bump.value > 1.01f) c.primaryText else c.text, modifier = Modifier.scale(bump.value), lineHeight = 26.sp)
            }
        }
        if (g.typed.isNotEmpty()) {
            Text(
                g.typed, fontFamily = FontFamily.Monospace, fontSize = FontSize.sm, color = c.text,
                modifier = Modifier.align(Alignment.BottomCenter).offset(y = 10.dp).clip(RoundedCornerShape(Radius.sm)).background(c.surface3).border(1.dp, c.borderStrong, RoundedCornerShape(Radius.sm)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun Prompt(g: DrillGame, tone: Color) {
    val c = gm
    val muted = @Composable { s: String -> Text(s, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold) }
    val chip = @Composable { s: String ->
        Text(s, fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.clip(CircleShape).background(c.surface3).padding(horizontal = 8.dp, vertical = 2.dp))
    }
    val target = @Composable { s: String -> Text(s, fontFamily = FontFamily.Monospace, fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = tone) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        val label = @Composable { s: String -> Text(s, color = c.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
        when {
            g.phase == DrillPhase.Over -> muted(t("drills.timeUp"))
            g.phase != DrillPhase.Play -> muted(t("drills.ready"))
            g.waiting -> muted(t("common.loading"))
            g.id == "coordinates" -> {
                val sq = g.coordSquare.orEmpty()
                if (g.prefs.mode == "find") { label(t("drills.coordinates.findPrompt")); target(sq) } else label(t("drills.coordinates.namePrompt"))
            }
            else -> {
                val it = g.item ?: return@Row
                when (g.id) {
                    "hanging" -> { label(t("drills.hanging.prompt", "count" to it.hanging.size)); chip("${g.found.size}/${it.hanging.size}") }
                    "material" -> label(t("drills.material.prompt"))
                    "checks" -> { label(t("drills.checks.prompt.${drillVariant(g.id, g.prefs)}", "count" to it.answers.size)); chip("${g.found.size}/${it.answers.size}") }
                    "knight" -> { label(t("drills.knight.prompt", "count" to it.minMoves)); target(it.target) }
                }
            }
        }
    }
}

@Composable
private fun DrillBoard(g: DrillGame, side: Dp) {
    val prefs = LocalBoardPrefs.current
    val legal = remember(g.fen, g.interactiveSide) {
        if (g.interactiveSide == null) emptyList() else chessAt(g.fen)?.legal.orEmpty()
    }
    val reduced = rememberReducedMotion()
    val shakeX = remember { Animatable(0f) }
    LaunchedEffect(g.shake) {
        if (g.shake == 0 || reduced) return@LaunchedEffect
        for (x in listOf(-6f, 6f, -4f, 3f, 0f)) shakeX.animateTo(x, tween(60))
    }
    Box(Modifier.size(side).offset { IntOffset(shakeX.value.dp.roundToPx(), 0) }) {
        androidx.compose.runtime.key(g.boardKey) {
            ChessBoard(
                fen = g.fen,
                modifier = Modifier.fillMaxSize(),
                orientation = g.orientation,
                legalMoves = legal,
                onMove = { mv -> g.onBoardMove(mv) },
                lastMove = g.lastMove,
                arrows = g.arrows,
                circles = g.circles,
                highlights = g.highlights,
                onSquareClick = { sq -> g.onSquareClick(sq) },
                animate = g.id == "knight",
                sounds = false,
                prefs = if (g.id == "coordinates") prefs.copy(showCoords = g.prefs.coords) else prefs,
            )
        }
        Overlay(g, side)
        FloatingMsg(g.floatMsg)
        ConfettiBurst(g.confetti, count = 28, durationMs = 1400)
    }
}

@Composable
private fun Overlay(g: DrillGame, side: Dp) {
    val c = gm
    val ov = g.overlay
    if (ov == DrillOverlay.None) return
    val dim = ov != DrillOverlay.Go && ov !is DrillOverlay.Coord
    Box(
        Modifier.fillMaxSize().then(if (dim || ov == DrillOverlay.Go) Modifier.background(c.bg.copy(alpha = 0.55f)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        when (ov) {
            DrillOverlay.Intro -> OverlayCard {
                Text(g.meta.emoji, fontSize = 48.sp)
                Text(t("drills.${g.id}.title"), fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center)
                GmButton(t("drills.start"), { g.startRun() }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play-circle"))
                Text(t("drills.seconds", "n" to g.meta.seconds), fontSize = FontSize.sm, color = c.textMuted)
            }
            is DrillOverlay.Count -> BigText(ov.n.toString(), (side.value * 0.36f).coerceAtMost(180f).sp, c.text, ov.n)
            DrillOverlay.Go -> BigText(t("drills.go"), (side.value * 0.24f).coerceAtMost(140f).sp, c.primaryText, 0)
            is DrillOverlay.Coord -> BigText(ov.square, (side.value * 0.26f).coerceAtMost(140f).sp, c.text.copy(alpha = 0.82f), ov.square.hashCode(), mono = true, pop = false)
            DrillOverlay.Over -> OverCard(g)
            DrillOverlay.None -> {}
        }
    }
}

@Composable
private fun OverlayCard(border: Color? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.xl)
    Column(
        Modifier
            .widthIn(max = 320.dp)
            .padding(Space.s4)
            .clip(shape)
            .background(c.surface)
            .border(if (border != null) 2.dp else 1.dp, border ?: c.divider, shape)
            .padding(horizontal = Space.s7, vertical = Space.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s3),
        content = content,
    )
}

@Composable
private fun BigText(text: String, size: androidx.compose.ui.unit.TextUnit, color: Color, key: Any, mono: Boolean = false, pop: Boolean = true) {
    val reduced = rememberReducedMotion()
    val s = remember(key) { Animatable(if (reduced) 1f else if (pop) 1.8f else 0.6f) }
    val a = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key) {
        if (reduced) return@LaunchedEffect
        kotlinx.coroutines.coroutineScope {
            launch { s.animateTo(1f, tween(if (pop) 200 else 220)) }
            launch { a.animateTo(1f, tween(180)) }
        }
    }
    Text(
        text, fontSize = size, lineHeight = size, fontWeight = FontWeight.Black, color = color,
        fontFamily = if (mono) FontFamily.Monospace else null,
        modifier = Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value; alpha = a.value },
    )
}

@Composable
private fun OverCard(g: DrillGame) {
    val c = gm
    val res = g.result
    val acc = accuracyOf(g.correct, g.wrong)
    val newBest = res != null && !res.pending && res.isBest && g.score > 0
    val firstBest = newBest && res?.previousBest == null
    OverlayCard(border = if (newBest) c.gold.copy(alpha = 0.6f) else null) {
        Text(
            (if (newBest) (if (firstBest) t("drills.firstScore") else t("drills.newBest")) else t("drills.timeUp")).uppercase(),
            fontSize = FontSize.sm, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = if (newBest) c.gold else c.textSubtle,
        )
        Text(fmt(g.score), fontSize = 64.sp, lineHeight = 64.sp, fontWeight = FontWeight.Black, color = if (newBest) c.gold else c.text)
        Text(
            if (res?.best != null && !newBest) t("drills.bestIs", "n" to fmt(res.best)) else if (acc == null) t("drills.points", "count" to g.score) else t("drills.accuracyLine", "n" to acc),
            fontSize = FontSize.sm, color = c.textMuted,
        )
        GmButton(t("drills.again"), { g.startRun() }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("refresh"))
    }
}

@Composable
private fun FloatingMsg(msg: FloatMsg?) {
    val c = gm
    if (msg == null || rememberReducedMotion()) return
    val p = remember(msg.seq) { Animatable(0f) }
    LaunchedEffect(msg.seq) { p.animateTo(1f, tween(900)) }
    if (p.value >= 1f) return
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            msg.text,
            fontWeight = FontWeight.Black, fontSize = FontSize.lg, color = Color.White,
            modifier = Modifier
                .graphicsLayer {
                    val v = p.value
                    alpha = if (v < 0.2f) v / 0.2f else 1f - (v - 0.2f) / 0.8f
                    translationY = -size.height * (if (v < 0.2f) 0f else (v - 0.2f) * 1.5f) - 30.dp.toPx()
                    val sc = if (v < 0.2f) 0.8f + v else 1f
                    scaleX = sc; scaleY = sc
                }
                .clip(CircleShape)
                .background(if (msg.bad) c.dangerFill else c.primaryFill)
                .padding(horizontal = Space.s4, vertical = Space.s2),
        )
    }
}

/** `.drl-answers` below the board: options, pips, the checks side + skip, knight hops. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answers(g: DrillGame, width: Dp) {
    val c = gm
    Box(Modifier.width(width).heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
        if (g.phase != DrillPhase.Play) return@Box
        when (g.id) {
            "coordinates" -> if (g.prefs.mode == "name" && g.options.isNotEmpty()) {
                val cols = if (width >= 420.dp) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    g.options.withIndex().toList().chunked(cols).forEach { row ->
                        GridRow(row, cols, Space.s2) { (i, opt) ->
                            AnswerButton(opt, "${i + 1}", g.answerMarks[opt] ?: AnswerState.Idle, true, mono = true) { g.answerCoordinate(opt) }
                        }
                    }
                }
            }
            "material" -> g.item?.let { item ->
                val cols = if (width >= 420.dp) 4 else 2
                Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    item.options.withIndex().toList().chunked(cols).forEach { row ->
                        GridRow(row, cols, Space.s2) { (i, d) ->
                            AnswerButton(g.diffLabel(d), "${i + 1}", g.answerMarks[d.toString()] ?: AnswerState.Idle, true) { g.answerMaterial(d) }
                        }
                    }
                }
            }
            "hanging" -> g.item?.let { item ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item.hanging.indices.forEach { i ->
                            Box(Modifier.size(12.dp).clip(CircleShape).background(if (i < g.found.size) c.primary else c.surface3).border(1.dp, c.borderStrong, CircleShape))
                        }
                    }
                    Text(t("drills.hanging.legend"), fontSize = FontSize.sm, color = c.textSubtle)
                }
            }
            "checks" -> g.item?.let { item ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    val white = sideToMoveName(item.fen) == "white"
                    TurnSquare(white, round = true)
                    Text(t(if (white) "common.whiteToMove" else "common.blackToMove"), color = c.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    GmButton(t("drills.checks.doneNext"), { g.skipChecks() }, icon = GmIcons.icon("chevron-right"))
                }
            }
            "knight" -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                Text(t("drills.knight.hops", "n" to g.knightHops), fontWeight = FontWeight.Bold, color = c.text)
                if (drillVariant(g.id, g.prefs) == "advanced") Text(t("drills.knight.legend"), fontSize = FontSize.sm, color = c.textSubtle)
            }
        }
    }
}

// ------------------------------------------------------------------------------ panel

@Composable
private fun DrillPanel(g: DrillGame, modifier: Modifier, wide: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    Panel(modifier) {
        PanelHeader {
            GmButton(null, { nav.go("#/drills") }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("chevron-left"), contentDescription = t("drills.allDrills"))
            Text(g.meta.emoji, fontSize = 18.sp)
            Text(t("drills.${g.id}.title"), fontWeight = FontWeight.Bold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        }
        val scroll = rememberScrollState()
        LaunchedEffect(g.phase) { scroll.scrollTo(0) }
        Column(
            (if (wide) Modifier.weight(1f).verticalScroll(scroll) else Modifier).padding(horizontal = Space.s4, vertical = Space.s3),
            verticalArrangement = Arrangement.spacedBy(Space.s4),
        ) {
            when (g.phase) {
                DrillPhase.Intro -> IntroPanel(g)
                DrillPhase.Countdown, DrillPhase.Play -> LivePanel(g)
                DrillPhase.Over -> OverPanel(g)
            }
        }
    }
}

@Composable
private fun IntroPanel(g: DrillGame) {
    val c = gm
    val i18n = LocalI18n.current
    if (g.loadFailed) Callout(FbKind.Bad, t("drills.loadFailed"))
    Text(t("drills.${g.id}.description"), color = c.text, fontSize = FontSize.md)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (r in i18n.linesOf(drillRulesKey(g.id, g.prefs))) {
            Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                Text("•", color = c.textMuted)
                Text(r, color = c.textMuted, fontSize = FontSize.md)
            }
        }
    }
    DrillOptions(g)
    BestsBlock(g)
    GmButton(t("drills.start"), { g.startRun() }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play-circle"), block = true)
    if (hasHardwareKeyboard()) Text(t("drills.kbd.${g.kbdKind()}"), fontSize = FontSize.xs, color = c.textSubtle)
}

@Composable
private fun OptionGroup(label: String, choices: List<Pair<String, String>>, current: String, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = gm.textMuted)
        Segmented(choices, current, { if (it != current) onPick(it) }, Modifier.fillMaxWidth(), block = true)
    }
}

@Composable
private fun DrillOptions(g: DrillGame) {
    val p = g.prefs
    when (g.id) {
        "coordinates" -> Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            OptionGroup(t("drills.options.mode"), listOf("find" to t("drills.coordinates.find"), "name" to t("drills.coordinates.name")), p.mode) { g.updatePrefs(p.copy(mode = it)) }
            OptionGroup(t("drills.options.playAs"), listOf("white" to t("common.white"), "black" to t("common.black")), p.color) { g.updatePrefs(p.copy(color = it)) }
            SwitchRow(t("drills.options.showCoords"), null, p.coords, { g.updatePrefs(p.copy(coords = it)) }, divider = false)
        }
        "checks" -> OptionGroup(t("drills.options.find"), listOf("checks" to t("drills.checks.variantChecks"), "captures" to t("drills.checks.variantCaptures")), p.variant) { g.updatePrefs(p.copy(variant = it)) }
        "knight" -> OptionGroup(t("drills.options.level"), listOf("basic" to t("drills.knight.basic"), "advanced" to t("drills.knight.advanced")), p.variant) { g.updatePrefs(p.copy(variant = it)) }
    }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    val c = gm
    Column(
        modifier.clip(RoundedCornerShape(Radius.md)).background(c.surface2).border(1.dp, c.divider, RoundedCornerShape(Radius.md)).padding(horizontal = Space.s3, vertical = Space.s2),
    ) {
        StatTile(label, value, valueSize = FontSize.xl)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BestsBlock(g: DrillGame) {
    val v = g.variantStats
    val (tone, _) = drillTone(g.meta.tone)
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalAlignment = Alignment.CenterVertically) {
        StatBox(t("drills.personalBest"), v?.best?.let { fmt(it) } ?: "–", Modifier.weight(1f))
        StatBox(t("drills.plays"), fmt(v?.plays ?: 0), Modifier.weight(1f))
        if (v != null && v.recent.size > 1) {
            Column(Modifier.weight(1f)) {
                Text(t("drills.recent").uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, letterSpacing = 0.7.sp, color = gm.textSubtle)
                Spacer(Modifier.height(4.dp))
                Sparkline(v.recent, tone)
            }
        }
    }
}

@Composable
private fun LiveStats(g: DrillGame) {
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        StatBox(t("drills.correct"), fmt(g.correct), Modifier.weight(1f))
        StatBox(t("drills.mistakes"), fmt(g.wrong), Modifier.weight(1f))
        StatBox(t("drills.streak"), fmt(g.streak), Modifier.weight(1f))
    }
}

@Composable
private fun LivePanel(g: DrillGame) {
    Text(t("drills.${g.id}.description"), color = gm.text, fontSize = FontSize.md)
    LiveStats(g)
    GmButton(t("drills.endNow"), { g.endNow() }, kind = ButtonKind.Ghost, size = ButtonSize.Small)
}

@Composable
private fun OverPanel(g: DrillGame) {
    val c = gm
    val nav = LocalNavigator.current
    val res = g.result
    val acc = accuracyOf(g.correct, g.wrong)
    val newBest = res != null && !res.pending && res.isBest && g.score > 0
    Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(if (newBest) t("drills.newBestTitle") else t("drills.cheer.${g.cheer()}"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, textAlign = TextAlign.Center)
        Text(t("drills.scoreLine", "n" to fmt(g.score)), color = c.textMuted)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        StatBox(t("drills.personalBest"), if (res == null || res.pending) "…" else res.best?.let { fmt(it) } ?: "–", Modifier.weight(1f))
        StatBox(t("drills.accuracy"), acc?.let { "$it%" } ?: "–", Modifier.weight(1f))
        StatBox(t("drills.bestStreak"), fmt(g.bestStreak), Modifier.weight(1f))
    }
    if (res?.failed == true) Callout(FbKind.Warn, t("drills.saveFailed"))
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        GmButton(t("drills.again"), { g.startRun() }, Modifier.weight(1f), kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
        GmButton(t("drills.changeOptions"), { g.changeOptions() }, icon = GmIcons.icon("settings"))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(t("drills.reviewTitle"), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
        if (g.mistakes.isNotEmpty()) Pill("${g.mistakes.size}")
    }
    if (g.mistakes.isNotEmpty()) {
        Text(t("drills.reviewHint"), fontSize = FontSize.sm, color = c.textSubtle)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).border(1.dp, c.divider, RoundedCornerShape(Radius.md))) {
            g.mistakes.forEachIndexed { i, m ->
                MistakeRow(g, i, m)
                if (i < g.mistakes.size - 1) HorizontalDivider(color = c.divider, thickness = 1.dp)
            }
        }
    } else {
        Callout(FbKind.Good, if (g.correct > 0) t("drills.noMistakes") else t("drills.noAnswers"))
    }
    GmButton(t("drills.allDrills"), { nav.go("#/drills") }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("grid"))
}

@Composable
private fun MistakeRow(g: DrillGame, i: Int, m: DrillMistake) {
    val c = gm
    val title = g.mistakeTitle(m)
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (g.activeMistake == i) c.primarySoft else Color.Transparent)
            .clickable(role = Role.Button) { g.showMistake(i) }
            .padding(horizontal = Space.s3, vertical = Space.s3),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Text("${i + 1}", fontWeight = FontWeight.Bold, color = c.textSubtle, modifier = Modifier.widthIn(min = 18.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(g.mistakeSub(m), fontSize = FontSize.sm, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(GmIcons.icon("eye"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
    }
}

