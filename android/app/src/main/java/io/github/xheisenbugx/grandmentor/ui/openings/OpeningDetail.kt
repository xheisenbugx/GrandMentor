package io.github.xheisenbugx.grandmentor.ui.openings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.repertoire.AddRequest
import io.github.xheisenbugx.grandmentor.ui.repertoire.AddToRepertoireDialog
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private sealed interface DetailState {
    data object Loading : DetailState
    data object NotFound : DetailState
    data class Failed(val message: String?) : DetailState
    data class Ready(val o: Opening, val main: Line) : DetailState
}

/** `#/openings/:id` (web `mountDetail`); [initialMode] is `?mode=train|explore`. */
@Composable
fun OpeningDetailScreen(id: String, initialMode: String?) {
    val deps = learnDeps()
    val nav = LocalNavigator.current
    var state by remember(id) { mutableStateOf<DetailState>(DetailState.Loading) }
    LaunchedEffect(id) {
        state = try {
            val o: Opening = deps.api.get("/api/openings/" + android.net.Uri.encode(id))
            DetailState.Ready(o, withContext(Dispatchers.Default) { openingLine(deps.rules, o) })
        } catch (e: Exception) {
            if (e.isNotFound()) DetailState.NotFound else DetailState.Failed(e.message)
        }
    }
    when (val s = state) {
        DetailState.Loading -> ScrollPage { LoadingBlock(t("openings.loading")) }
        DetailState.NotFound -> ScrollPage {
            EmptyState(t("openings.notFound.title"), t("openings.notFound.text"), emoji = "🔍") {
                GmButton(t("openings.allOpenings"), { nav.go("#/openings") }, kind = ButtonKind.Primary)
            }
        }
        is DetailState.Failed -> ScrollPage { ErrorBlock(s.message, onBack = { nav.go("#/learn") }) }
        is DetailState.Ready -> OpeningDetail(s.o, s.main, initialMode)
    }
}

/** Translated [Msg] with SAN in the user's notation. */
fun msgText(i18n: I18n, m: Msg, fmt: (String) -> String) =
    htmlLite(i18n.t(m.key, m.params.mapValues { (k, v) -> if (k == "san" && v is String) fmt(v) else v }))

@Composable
private fun OpeningDetail(o: Opening, main: Line, initialMode: String?) {
    val deps = learnDeps()
    val scope = rememberCoroutineScope()
    val i18n = LocalI18n.current
    val announcer = LocalAnnouncer.current
    val fx = remember { BoardFx() }
    val model = remember(o.id) {
        OpeningDetailModel(o, main, deps, scope, { i18n.language.code }, { mv, side, mine -> announcer?.announceMove(mv, side, mine) }, fx)
    }
    DisposableEffect(model) { onDispose { model.dispose() } }
    LaunchedEffect(model) { model.start(initialMode) }
    val fmt = sanFormatter()
    var addReq by remember { mutableStateOf<AddRequest?>(null) }
    val toaster = LocalToaster.current
    val nav = LocalNavigator.current

    val fen = model.fen
    val game = remember(fen) { Game.of(fen, emptyList(), deps.rules) }

    BoardLayout(
        chrome = 110.dp,
        panelWidth = 420.dp,
        above = { NameLine(model) },
        board = { mod ->
            FxBox(fx, mod) {
                ChessBoard(
                    fen = fen,
                    modifier = Modifier.fillMaxWidth(),
                    orientation = model.orientation,
                    legalMoves = if (model.movable) game?.legal.orEmpty() else emptyList(),
                    onMove = { mv -> model.onBoardMove(mv) },
                    lastMove = model.lastMove,
                    inCheck = game?.state?.check == true,
                    arrows = model.arrows,
                    highlights = model.highlights,
                    badges = model.badges,
                    sounds = model.sound,
                )
            }
        },
        below = {
            Toolbar {
                ToolButton("first", t("openings.nav.first"), model.canBack) { model.first() }
                ToolButton("chevron-left", t("openings.nav.prev"), model.canBack) { model.prev() }
                ToolButton(if (model.playing) "pause" else "play-circle", if (model.playing) t("openings.nav.pause") else t("openings.nav.play"), model.canPlay) { model.togglePlay() }
                ToolButton("chevron-right", t("openings.nav.next"), model.canForward) { model.next() }
                ToolButton("last", t("openings.nav.last"), model.canForward) { model.last() }
                ToolButton("flip", t("openings.nav.flip")) { model.flip() }
            }
        },
    ) {
        DetailHead(o)
        DetailPanel(
            model,
            fmt,
            onPractice = { nav.go(model.practiceUrl()) },
            onAdd = {
                val (ucis, sans, name) = model.repertoirePick()
                if (ucis.isEmpty()) toaster.show(i18n.t("repertoire.add.noMoves"), ToastKind.Warning)
                else addReq = AddRequest(ucis, sans, name, if (model.userSide == Side.Black) "black" else "white")
            },
        )
    }
    addReq?.let { AddToRepertoireDialog(it) { addReq = null } }
}

/** `.op-opening-name`: the named opening of the shown position (above the board). */
@Composable
private fun NameLine(model: OpeningDetailModel) {
    val c = gm
    val nm = model.lookup?.opening?.takeIf { it.name.isNotEmpty() }
    Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        val bookIcon = @Composable { Icon(GmIcons.icon("book"), null, tint = c.cls.book, modifier = Modifier.size(16.dp)) }
        when {
            model.ply == 0 && model.mode != OpeningMode.Train && nm == null -> {
                bookIcon()
                Text(t("openings.startingPosition"), fontWeight = FontWeight.SemiBold, color = c.textMuted, fontSize = FontSize.sm)
            }
            nm != null -> {
                bookIcon()
                if (nm.eco.isNotEmpty()) EcoTag(nm.eco)
                Text(nm.name, fontWeight = FontWeight.SemiBold, color = c.textMuted, fontSize = FontSize.sm, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            model.lookupLoading -> Text("…", color = c.textSubtle, fontSize = FontSize.sm)
            model.lookup?.continuations?.isNotEmpty() == true -> {
                bookIcon()
                Text(t("openings.bookPosition"), color = c.textSubtle, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold)
            }
            else -> Text(t("openings.outOfBook"), color = c.textSubtle, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailHead(o: Opening) {
    val c = gm
    val nav = LocalNavigator.current
    Column {
        Breadcrumbs(
            buildList {
                add(t("openings.title") to { nav.go("#/openings") })
                if (o.family.isNotEmpty() && o.family != o.name) add(o.family to null)
                add(o.name to null)
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s2), itemVerticalAlignment = Alignment.CenterVertically) {
            Text(o.name, fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.semantics { heading() })
            if (o.eco.isNotEmpty()) EcoTag(o.eco)
            SidePill(o.userSide, if (o.userSide == Side.Black) t("openings.black") else t("openings.white"))
            LevelPill(o.level)
            val n = popularityDots(o.popularity)
            Dots(n, 5, c.gold, description = t("openings.popularityAria", "n" to n))
        }
    }
}

@Composable
private fun DetailPanel(model: OpeningDetailModel, fmt: (String) -> String, onPractice: () -> Unit, onAdd: () -> Unit) {
    val c = gm
    val nav = LocalNavigator.current
    val shape = RoundedCornerShape(Radius.lg)
    Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.divider, shape)) {
        Tabs(
            listOf(
                Triple(OpeningMode.Learn, "book", t("openings.tabs.learn")),
                Triple(OpeningMode.Explore, "search", t("openings.tabs.explore")),
                Triple(OpeningMode.Train, "target", t("openings.tabs.train")),
            ),
            model.mode,
            { model.changeMode(it) },
        )
        HorizontalDivider(color = c.divider)
        Column(Modifier.fillMaxWidth().padding(horizontal = Space.s4, vertical = Space.s3)) {
            when (model.mode) {
                OpeningMode.Learn -> LearnBody(model, fmt)
                OpeningMode.Explore -> ExploreBody(model, fmt)
                OpeningMode.Train -> TrainBody(model, fmt, onPractice)
            }
        }
        HorizontalDivider(color = c.divider)
        Column(Modifier.fillMaxWidth().padding(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s1)) {
            GmButton(t("practice.cta.practice"), onPractice, kind = ButtonKind.Primary, icon = GmIcons.icon("robot"), block = true, contentDescription = t("practice.cta.hint"))
            GmButton(t("openings.addToRepertoire"), onAdd, icon = GmIcons.icon("plus"), block = true)
            GmButton(t("openings.analyze"), { nav.go(model.analysisHref()) }, icon = GmIcons.icon("analysis"), block = true)
        }
    }
}

/** Uppercase muted label (`text-xs subtle semibold uppercase`). */
@Composable
private fun SmallCaps(text: String, modifier: Modifier = Modifier) = StatLabel(text, modifier)

/** `.op-moves`: numbered move buttons; [active] is the current ply. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoveButtons(sans: List<String>, active: Int, fmt: (String) -> String, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val c = gm
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        sans.forEachIndexed { i, s ->
            if (i % 2 == 0) Text("${i / 2 + 1}.", color = c.textSubtle, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = if (i == 0) 0.dp else 4.dp))
            val on = active == i + 1
            Text(
                fmt(s),
                fontWeight = FontWeight.SemiBold,
                fontSize = FontSize.sm,
                color = if (on) androidx.compose.ui.graphics.Color.White else c.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(Radius.sm))
                    .background(if (on) c.primaryFill else c.surface2)
                    .clickable(role = Role.Button) { onPick(i + 1) }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun ColumnScope.LearnBody(model: OpeningDetailModel, fmt: (String) -> String) {
    val c = gm
    val o = model.opening
    val deps = learnDeps()
    SmallCaps(t("openings.mainLine"))
    Spacer(Modifier.height(Space.s2))
    MoveButtons(model.main.sans, model.ply, fmt) { p -> model.stopPlay(); model.setPly(p) }
    Spacer(Modifier.height(Space.s2))
    Text(t("openings.learnTip"), fontSize = FontSize.xs, color = c.textSubtle)
    if (o.description.isNotBlank()) {
        Spacer(Modifier.height(Space.s4))
        Text(mdLite(o.description), fontSize = FontSize.md, color = c.text, lineHeight = 22.5.sp())
    }
    val ideas = o.ideas.filter { it.isNotBlank() }
    if (ideas.isNotEmpty()) {
        BlockTitle("hint", t("openings.keyIdeas"))
        Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            for (idea in ideas) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(c.primary))
                    Text(mdLite(idea), fontSize = FontSize.sm, color = c.text, modifier = Modifier.weight(1f))
                }
            }
        }
    }
    val traps = o.traps.filter { it.isNotBlank() }
    if (traps.isNotEmpty()) {
        BlockTitle("alert", t("openings.traps"))
        for (trap in traps) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = Space.s2)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(c.warningSoft)
                    .drawBehind { drawRect(c.warning, Offset.Zero, Size(4.dp.toPx(), size.height)) }
                    .padding(start = Space.s3 + 4.dp, end = Space.s3, top = Space.s3, bottom = Space.s3),
                horizontalArrangement = Arrangement.spacedBy(Space.s3),
            ) {
                Icon(GmIcons.icon("alert"), null, tint = c.warningText, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                Text(mdLite(trap), fontSize = FontSize.sm, color = c.text, modifier = Modifier.weight(1f))
            }
        }
    }
    val rec = model.record
    val ready = t(if (model.userSide == Side.White) "openings.readyWhite" else "openings.readyBlack")
    val streak = rec?.let { r -> " " + t("openings.currentStreak", "streak" to r.streak, "due" to dueLabel(r, deps.now())) } ?: ""
    Spacer(Modifier.height(Space.s6))
    Callout(htmlLite(ready + streak), icon = "target")
    Spacer(Modifier.height(Space.s3))
    GmButton(t("openings.trainThis"), { model.changeMode(OpeningMode.Train) }, kind = ButtonKind.Primary, icon = GmIcons.icon("target"), block = true)
}

@Composable
private fun dueLabel(rec: TrainRecord?, now: Long): String {
    val (key, n) = dueLabelKey(rec, now) ?: return ""
    return t(key, "count" to n)
}

private fun Double.sp() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Sp)

/** `.op-block-title`: gold icon + bold label. */
@Composable
private fun BlockTitle(icon: String, text: String) {
    val c = gm
    Row(Modifier.padding(top = Space.s5, bottom = Space.s2), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        Icon(GmIcons.icon(icon), null, tint = c.gold, modifier = Modifier.size(18.dp))
        Text(text, fontWeight = FontWeight.Bold, fontSize = FontSize.md, color = c.text, modifier = Modifier.semantics { heading() })
    }
}

@Composable
private fun ColumnScope.ExploreBody(model: OpeningDetailModel, fmt: (String) -> String) {
    val c = gm
    Row(Modifier.fillMaxWidth().padding(bottom = Space.s2), verticalAlignment = Alignment.CenterVertically) {
        SmallCaps(t("openings.explore.yourLine"), Modifier.weight(1f))
        GmButton(t("openings.explore.backToMain"), { model.backToMain() }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("refresh"))
    }
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 30.dp)
            .clip(RoundedCornerShape(Radius.sm))
            .background(c.surfaceSunken)
            .padding(Space.s2),
    ) {
        if (model.line.sans.isNotEmpty()) {
            MoveButtons(model.line.sans, model.ply, fmt) { p -> model.setPly(p) }
        } else {
            Text(t("openings.explore.start"), color = c.textSubtle, fontSize = FontSize.sm)
        }
    }
    Spacer(Modifier.height(Space.s3))
    SmallCaps(t("openings.explore.bookMoves"), Modifier.padding(bottom = Space.s2))
    when {
        model.lookupLoading -> Box(Modifier.fillMaxWidth().padding(Space.s6), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = c.primary, trackColor = c.surface3, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
        }
        else -> {
            val rows = explorerRows(model.lookup?.continuations.orEmpty())
            if (rows.isEmpty()) {
                Callout(htmlLite(t("openings.explore.outOfBook")), icon = "info", kind = CalloutKind.Warning)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    for ((mv, pct) in rows) ExplorerRow(mv, pct, fmt, model)
                }
            }
        }
    }
}

@Composable
private fun ExplorerRow(mv: BookMove, pct: Double, fmt: (String) -> String, model: OpeningDetailModel) {
    val c = gm
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    LaunchedEffect(pressed) { if (pressed) model.previewArrow(mv.uci) }
    val label = "${mv.san.ifEmpty { mv.uci }}${mv.name?.let { ", $it" } ?: ""}, ${pct.toInt()}%"
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.sm))
            .background(if (pressed) c.surfaceHover else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(interaction, null, role = Role.Button) { model.playBookMove(mv.uci) }
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Text(fmt(mv.san.ifEmpty { mv.uci }), fontWeight = FontWeight.Bold, color = c.text, fontSize = FontSize.md, modifier = Modifier.width(64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(mv.name ?: "", fontSize = FontSize.xs, color = c.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val grow = remember(mv.uci) { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(mv.uci) { grow.animateTo(1f, androidx.compose.animation.core.tween(400)) }
            Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(c.surface3)) {
                Box(
                    Modifier
                        .fillMaxWidth((maxOf(2.0, pct) / 100.0).toFloat() * grow.value)
                        .height(10.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(listOf(c.primary, c.primaryHover))),
                )
            }
        }
        Text("${Math.round(pct)}%", fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.textMuted, modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun ColumnScope.TrainBody(model: OpeningDetailModel, fmt: (String) -> String, onPractice: () -> Unit) {
    val c = gm
    val deps = learnDeps()
    val i18n = LocalI18n.current
    val summary = model.summary
    if (summary != null) {
        val rec = summary.record
        val due = dueLabel(rec, deps.now())
        CompleteCard(
            icon = if (summary.perfect) "trophy" else "target",
            badge = if (summary.perfect) c.primaryFill else c.gold,
            badgeEdge = if (summary.perfect) c.primaryShadow else null,
            title = if (summary.perfect) t("openings.train.perfect") else t("openings.train.pctCorrect", "pct" to summary.pct),
            text = when {
                !summary.perfect -> t("openings.train.found", "ok" to summary.ok, "total" to summary.total)
                rec.isLearned -> t("openings.train.learnedMsg", "streak" to rec.streak, "due" to due)
                else -> t("openings.train.moreRuns", "streak" to rec.streak, "count" to LEARNED_STREAK - rec.streak, "due" to due)
            },
        ) {
            GmButton(t("openings.train.again"), { model.startTrain() }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("refresh"), block = true)
            GmButton(t("openings.train.exploreFromHere"), { model.exploreFromEnd() }, icon = GmIcons.icon("search"), block = true)
            GmButton(t("practice.cta.afterTrain"), onPractice, icon = GmIcons.icon("robot"), block = true, contentDescription = t("practice.cta.hint"))
        }
        return
    }
    val rec = model.record
    // Score: streak, best, next review.
    Row(
        Modifier.fillMaxWidth().padding(bottom = Space.s3).clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(horizontal = Space.s4, vertical = Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s5),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column { StatLabel(t("openings.train.streak")); StatValue((rec?.streak ?: 0).toString()) }
        Column { StatLabel(t("openings.train.best")); StatValue(rec?.let { "${it.best}%" } ?: "–") }
        Column(Modifier.weight(1f)) {
            StatLabel(t("openings.train.nextReview"))
            Text(if (rec != null) dueLabel(rec, deps.now()) else t("openings.train.notTrained"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
        }
    }
    // Task.
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(c.surface2).padding(horizontal = Space.s4, vertical = Space.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            Icon(GmIcons.icon("target"), null, tint = c.textSubtle, modifier = Modifier.size(14.dp))
            StatLabel(t(if (model.userSide == Side.White) "openings.train.playWhite" else "openings.train.playBlack"))
            SideSquare(model.userSide, 12.dp, 3.dp)
        }
        Spacer(Modifier.height(4.dp))
        Text(t("openings.train.prompt", "name" to model.opening.name), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
        val tr = model.train
        if (tr != null && tr.userPlies.isNotEmpty()) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.padding(top = Space.s2, bottom = Space.s1), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                tr.userPlies.indices.forEach { i ->
                    val r = tr.results.getOrNull(i)
                    val cur = r == null && i == tr.results.size
                    val col = when {
                        r == true -> c.primary
                        r == false -> c.cls.mistake
                        cur -> c.textSubtle
                        else -> c.surface3
                    }
                    Box(Modifier.size(18.dp, 8.dp).clip(CircleShape).background(col))
                }
            }
        }
    }
    model.feedback?.let { m ->
        Spacer(Modifier.height(Space.s3))
        FeedbackBox(Feedback(m.kind, msgText(i18n, m, fmt), m.seq))
    }
    Row(Modifier.padding(top = Space.s4), horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
        GmButton(t("openings.train.showMove"), { model.trainHint() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("hint"))
        GmButton(t("openings.train.restart"), { model.startTrain() }, kind = ButtonKind.Ghost, icon = GmIcons.icon("refresh"))
    }
}
