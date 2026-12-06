package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.Pill
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint
import io.github.xheisenbugx.grandmentor.ui.pagePad
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** A screen's data: loading, failed (message), not found, or ready. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Failed(val message: String?) : Load<Nothing>
    data object NotFound : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
}

fun encodeSeg(s: String): String = android.net.Uri.encode(s)

/**
 * A lazily composed page (the web's `.page`, for long lists): status-bar inset, page padding,
 * content capped at 1240dp and centred. [content] gets the inner content width; rows use [pageItem].
 */
@Composable
fun LazyPage(modifier: Modifier = Modifier, content: LazyListScope.(Dp) -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        val pad = pagePad(maxWidth)
        val inner = minOf(maxWidth - pad * 2, 1240.dp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad, bottom = pad + Space.s6)) {
            content(inner)
        }
    }
}

/** One centred, padded page row inside [LazyPage]. */
fun LazyListScope.pageItem(key: Any? = null, contentType: Any? = null, content: @Composable ColumnScope.() -> Unit) {
    item(key = key, contentType = contentType) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val pad = pagePad(maxWidth)
            Box(Modifier.fillMaxWidth().padding(horizontal = pad), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 1240.dp).fillMaxWidth(), content = content)
            }
        }
    }
}

/** Number of grid columns of at least [min] wide in [width] with [gap] between them. */
fun gridColumns(width: Dp, min: Dp, gap: Dp = Space.s4): Int = maxOf(1, ((width + gap) / (min + gap)).toInt())

/** One row of a fixed-column grid: cells share the width equally. */
@Composable
fun <T> GridRow(items: List<T>, columns: Int, gap: Dp = Space.s4, cell: @Composable (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        for (i in 0 until columns) {
            Box(Modifier.weight(1f)) { items.getOrNull(i)?.let { cell(it) } }
        }
    }
}

/** `#/learn` (hub) and `#/learn/:courseId` (course page). Web `pages/learn.js`. */
@Composable
fun LearnScreen(match: Match) {
    val courseId = match.params["courseId"]
    if (courseId != null) CoursePage(courseId) else LearnHub()
}

internal suspend fun fetchProgress(api: Api): List<LessonProgress> = try {
    api.get<List<LessonProgress>>("/api/progress")
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    emptyList()
}

// ============================================================================== hub

private data class HubData(val courses: List<Course>, val serverOrder: List<Course>, val progress: List<LessonProgress>)

@Composable
private fun LearnHub() {
    val services = LocalServices.current
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Load<HubData>>(Load.Loading) }
    val lang = LocalI18n.current.language
    LaunchedEffect(reload, lang) {
        state = Load.Loading
        state = try {
            coroutineScope {
                val courses = async { services.api.get<List<Course>>("/api/courses") }
                val progress = async { fetchProgress(services.api) }
                val raw = courses.await()
                Load.Ready(HubData(sortCourses(raw), raw, progress.await()))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Load.Failed(e.message)
        }
    }
    var active by rememberSaveable { mutableStateOf("all") }
    LazyPage { width ->
        when (val s = state) {
            Load.Loading -> pageItem("skel") { HubSkeleton(width) }
            is Load.Failed -> pageItem("err") { LearnErrorBlock(s.message) { reload++ } }
            Load.NotFound -> {}
            is Load.Ready -> hubContent(s.value, width, active) { active = it }
        }
    }
}

@Composable
private fun HubSkeleton(width: Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        SkeletonBox(Modifier.width(220.dp).height(30.dp), Radius.sm)
        SkeletonBox(Modifier.widthIn(max = 360.dp).fillMaxWidth().height(16.dp), Radius.sm)
        Spacer(Modifier.height(Space.s6))
        val cols = gridColumns(width, 280.dp)
        repeat(2) {
            GridRow((0 until cols).toList(), cols) { SkeletonBox(Modifier.fillMaxWidth().height(190.dp)) }
            Spacer(Modifier.height(Space.s4))
        }
    }
}

private fun LazyListScope.hubContent(data: HubData, width: Dp, active: String, setActive: (String) -> Unit) {
    val done = completedSet(data.progress)
    pageItem("header") { HubHeader() }
    if (data.courses.isEmpty()) {
        pageItem("empty") { EmptyState(t("learn.noCourses.title"), t("learn.noCourses.text"), emoji = "📚") }
        return
    }
    pageItem("hero") {
        val store = LocalServices.current.local
        val cont = remember(data) { pickContinue(data.courses, data.progress, done, data.serverOrder, readLastLesson(store)) }
        Spacer(Modifier.height(Space.s4))
        ContinueHero(cont, done, width)
    }
    pageItem("stats") { HubStats(data.courses, done) }
    pageItem("practice") { PracticeCards(width) }
    val present = CATEGORIES.filter { cat -> data.courses.any { it.category == cat.key } }
    val others = data.courses.filter { c -> CATEGORIES.none { it.key == c.category } }
    pageItem("chips") { CategoryChips(present, active, setActive) }
    val cols = gridColumns(width, 280.dp)
    val groups = present.map { cat -> cat.key to data.courses.filter { it.category == cat.key } } +
        (if (others.isNotEmpty()) listOf("other" to others) else emptyList())
    for ((key, list) in groups) {
        if (active != "all" && active != key) continue
        pageItem("sec-$key") { SectionHead(key, list.size) }
        list.chunked(cols).forEachIndexed { i, row ->
            pageItem("row-$key-$i-$cols", contentType = "courseRow") {
                GridRow(row, cols) { CourseCard(it, done) }
                Spacer(Modifier.height(Space.s4))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubHeader() {
    val nav = LocalNavigator.current
    PageHeader(t("learn.title"), t("learn.subtitle"), GmIcons.icon("learn"), Modifier.padding(bottom = 0.dp))
    Spacer(Modifier.height(Space.s4))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        GmButton(t("learn.openings"), { nav.go("#/openings") }, icon = GmIcons.icon("openings"))
        GmButton(t("learn.endgameDrills"), { nav.go("#/endgames") }, icon = GmIcons.icon("endgames"))
    }
}

/** `.lrn-hero`: gradient card with the lesson to continue (or the "all done" trophy). */
@Composable
private fun ContinueHero(cont: ContinuePick?, done: Set<String>, width: Dp) {
    val c = gm
    val nav = LocalNavigator.current
    val narrow = width < SidebarBreakpoint
    val shape = RoundedCornerShape(Radius.xl)
    val emoji: String
    val kicker: String
    val title: String
    val sub: String
    val pct: Double?
    val btn: String
    val icon: String
    val href: String
    if (cont != null) {
        val st = courseStats(cont.course, done)
        emoji = cont.course.icon.ifEmpty { "♟️" }
        kicker = t(if (cont.kind == ContinueKind.Start) "learn.hero.start" else "learn.hero.resume")
        title = cont.lesson.title
        sub = "${cont.course.title} · ${cont.lesson.summary.ifEmpty { t("learn.hero.nextLesson") }}"
        pct = st.pct
        btn = t(
            when (cont.kind) {
                ContinueKind.Resume -> "learn.hero.btnResume"
                ContinueKind.Start -> "learn.hero.btnStart"
                ContinueKind.Next -> "learn.hero.btnContinue"
            },
        )
        icon = "play"
        href = "#/learn/${encodeSeg(cont.course.id)}/${encodeSeg(cont.lesson.id)}"
    } else {
        emoji = "🏆"
        kicker = t("learn.hero.allDone")
        title = t("learn.hero.allDoneTitle")
        sub = t("learn.hero.allDoneSub")
        pct = null
        btn = t("learn.hero.solvePuzzles")
        icon = "puzzle"
        href = "#/puzzles"
    }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .drawBehind {
                drawRect(Brush.linearGradient(0f to c.primarySoft, 0.65f to Color.Transparent, start = Offset.Zero, end = Offset(size.width, size.height * 0.6f)))
                drawRoundRect(c.divider, style = Stroke(1.dp.toPx()), cornerRadius = CornerRadius(Radius.xl.toPx()))
            }
            .padding(if (narrow) Space.s4 else Space.s6),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (narrow) Space.s4 else Space.s5)) {
            EmojiTile(emoji, if (narrow) 56.dp else 72.dp, if (narrow) 30.sp else 38.sp)
            Column(Modifier.weight(1f)) {
                Text(kicker.uppercase(), fontSize = FontSize.xs, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = c.primaryText)
                Text(title, fontSize = FontSize.xl, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
                Text(sub, fontSize = FontSize.md, color = c.textMuted)
                if (pct != null) ProgressBar((pct / 100).toFloat(), Modifier.padding(top = Space.s3).widthIn(max = 420.dp), height = 4.dp)
            }
            if (!narrow) GmButton(btn, { nav.go(href) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon(icon))
        }
        if (narrow) GmButton(btn, { nav.go(href) }, kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon(icon), block = true, modifier = Modifier.padding(top = Space.s4))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HubStats(courses: List<Course>, done: Set<String>) {
    var totalLessons = 0
    var totalDone = 0
    var coursesDone = 0
    for (c in courses) {
        val st = courseStats(c, done)
        totalLessons += st.total
        totalDone += st.completed
        if (st.total > 0 && st.completed >= st.total) coursesDone++
    }
    FlowRow(Modifier.padding(top = Space.s5), horizontalArrangement = Arrangement.spacedBy(Space.s7), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
        StatTile(t("learn.stats.lessonsCompleted"), "$totalDone/$totalLessons")
        StatTile(t("learn.stats.coursesFinished"), "$coursesDone/${courses.size}")
        StatTile(t("learn.stats.overall"), "${if (totalLessons > 0) Math.round(totalDone * 100.0 / totalLessons) else 0}%")
    }
}

@Composable
private fun PracticeCards(width: Dp) {
    val compact = width < 560.dp
    val cols = if (compact) 1 else 2
    val cards = listOf(Triple("drills", "⚡", "#/drills"), Triple("classics", "🏛️", "#/classics"))
    Column(Modifier.padding(top = Space.s5), verticalArrangement = Arrangement.spacedBy(if (compact) Space.s3 else Space.s4)) {
        cards.chunked(cols).forEach { row -> GridRow(row, cols) { (k, e, href) -> PracticeCard(k, e, href, compact) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PracticeCard(key: String, emoji: String, href: String, compact: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val i18n = LocalI18n.current
    val tone = c.accentSoft
    DecoratedCard(
        Modifier.fillMaxWidth(),
        decor = {
                drawRect(Brush.linearGradient(0f to tone, 0.7f to Color.Transparent, start = Offset.Zero, end = Offset(size.width, size.height)))
                val r = 80.dp.toPx()
                val center = Offset(size.width - 40.dp.toPx(), 40.dp.toPx())
                drawCircle(Brush.radialGradient(listOf(tone, Color.Transparent), center = center, radius = r), radius = r, center = center)
        },
        padding = PaddingValues(if (compact) Space.s4 else Space.s5),
        onClick = { nav.go(href) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(if (compact) Space.s3 else Space.s4)) {
            EmojiTile(emoji, if (compact) 48.dp else 60.dp, if (compact) 26.sp else 32.sp)
            Column(Modifier.weight(1f)) {
                Text(t("learn.practice.$key.title"), fontSize = FontSize.lg, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.padding(bottom = 4.dp).semantics { heading() })
                Text(t("learn.practice.$key.text"), fontSize = FontSize.sm, color = c.textMuted)
                val tags = i18n.linesOf("learn.practice.$key.tags")
                if (tags.isNotEmpty()) {
                    FlowRow(Modifier.padding(top = Space.s2), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (tag in tags) Pill(tag)
                    }
                }
                Row(Modifier.padding(top = Space.s3), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(t("learn.practice.$key.cta"), fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = c.primaryText)
                    Icon(GmIcons.icon("chevron-right"), null, tint = c.primaryText, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChips(present: List<Category>, active: String, setActive: (String) -> Unit) {
    FlowRow(Modifier.padding(top = Space.s6), horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        FilterChip(t("learn.all"), active == "all", { setActive("all") })
        for (cat in present) FilterChip("${cat.emoji} ${t("learn.categories.${cat.key}.label")}", active == cat.key, { setActive(cat.key) })
    }
}

@Composable
private fun SectionHead(key: String, count: Int) {
    val c = gm
    val emoji = CATEGORIES.firstOrNull { it.key == key }?.emoji ?: "✨"
    val label = if (key == "other") t("learn.moreCourses") else t("learn.categories.$key.label")
    val blurb = if (key == "other") "" else t("learn.categories.$key.blurb")
    Row(Modifier.padding(top = Space.s7, bottom = Space.s4), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Text(emoji, fontSize = 22.sp)
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(label, fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = c.text, modifier = Modifier.semantics { heading() })
                Text(" · ${t("learn.courseCount", "count" to count)}", fontSize = FontSize.sm, fontWeight = FontWeight.Medium, color = c.textSubtle, modifier = Modifier.padding(bottom = 2.dp))
            }
            if (blurb.isNotEmpty()) Text(blurb, fontSize = FontSize.sm, color = c.textMuted)
        }
    }
}

@Composable
private fun categorySoft(category: String): Color {
    val c = gm
    return when (category) {
        "openings", "middlegame", "strategy" -> c.accentSoft
        "tactics" -> c.warningSoft
        "endgame" -> c.dangerSoft
        else -> c.primarySoft
    }
}

@Composable
private fun CourseCard(course: Course, done: Set<String>) {
    val c = gm
    val nav = LocalNavigator.current
    val st = courseStats(course, done)
    val soft = categorySoft(course.category)
    DecoratedCard(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 190.dp),
        decor = { drawCircle(soft.copy(alpha = soft.alpha * 0.7f), radius = 60.dp.toPx(), center = Offset(size.width - 20.dp.toPx(), 20.dp.toPx())) },
        onClick = { nav.go("#/learn/${encodeSeg(course.id)}") },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
            EmojiTile(course.icon.ifEmpty { "♟️" }, 52.dp, 28.sp, radius = Radius.md)
            Column(Modifier.weight(1f)) {
                Text(course.title, fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = c.text, lineHeight = 21.sp, modifier = Modifier.padding(bottom = 6.dp))
                LevelPill(course.level)
            }
            ProgressRing(st.pct)
        }
        Spacer(Modifier.height(Space.s3))
        Text(course.description, fontSize = FontSize.sm, color = c.textMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, minLines = 3)
        Spacer(Modifier.height(Space.s3))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(GmIcons.icon("book"), null, tint = c.textSubtle, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(Space.s2))
            Text(t("learn.lessonCount", "count" to st.total), fontSize = FontSize.sm, color = c.textSubtle, modifier = Modifier.weight(1f))
            when {
                st.total > 0 && st.completed >= st.total -> Text(t("learn.completed"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.primaryText)
                st.completed > 0 -> Text(t("learn.doneOf", "done" to st.completed, "total" to st.total), fontSize = FontSize.sm, color = c.textSubtle)
                else -> Text(t("learn.notStarted"), fontSize = FontSize.sm, color = c.textSubtle)
            }
        }
    }
}

// ============================================================================== course page

private data class CourseData(val course: Course, val progress: List<LessonProgress>)

@Composable
private fun CoursePage(courseId: String) {
    val services = LocalServices.current
    var reload by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<Load<CourseData>>(Load.Loading) }
    val lang = LocalI18n.current.language
    LaunchedEffect(courseId, reload, lang) {
        state = Load.Loading
        state = try {
            val course = services.api.get<Course>("/api/courses/${encodeSeg(courseId)}")
            Load.Ready(CourseData(course, fetchProgress(services.api)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.status == 404) Load.NotFound else Load.Failed(e.message)
        } catch (e: Exception) {
            Load.Failed(e.message)
        }
    }
    LazyPage { width ->
        when (val s = state) {
            Load.Loading -> pageItem("skel") { HubSkeleton(width) }
            is Load.Failed -> pageItem("err") { LearnErrorBlock(s.message) { reload++ } }
            Load.NotFound -> pageItem("nf") {
                EmptyStateLink(t("learn.course.notFound"), t("learn.course.notFoundText"), emoji = "🔍", actionLabel = t("learn.error.backToLearn"), href = "#/learn", actionIcon = "learn")
            }
            is Load.Ready -> courseContent(s.value, width)
        }
    }
}

private fun LazyListScope.courseContent(data: CourseData, width: Dp) {
    val course = data.course
    val done = completedSet(data.progress)
    val st = courseStats(course, done)
    val cat = CATEGORIES.firstOrNull { it.key == course.category }
    pageItem("crumbs") {
        Breadcrumbs(
            listOf(
                Crumb(t("learn.title"), "#/learn"),
                Crumb(if (cat != null) t("learn.categories.${cat.key}.label") else t("learn.courseTitle"), "#/learn"),
                Crumb(course.title),
            ),
            Modifier.padding(bottom = Space.s4),
        )
    }
    pageItem("hero") { CourseHero(course, st, cat, width < SidebarBreakpoint) }
    pageItem("lessonsTitle") {
        Text(t("learn.course.lessons"), fontSize = FontSize.xl, fontWeight = FontWeight.Bold, color = gm.text, modifier = Modifier.padding(top = Space.s6, bottom = Space.s3).semantics { heading() })
    }
    if (course.lessons.isEmpty()) {
        pageItem("noLessons") { EmptyState(t("learn.course.noLessons"), t("learn.course.noLessonsText"), emoji = "🛠️") }
        return
    }
    val n = course.lessons.size
    course.lessons.forEachIndexed { i, l ->
        pageItem("lesson-${l.id}", contentType = "lessonRow") {
            LessonRow(course, l, i, n, "${course.id}/${l.id}" in done, st.next?.id == l.id, st.completed > 0, width < SidebarBreakpoint)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseHero(course: Course, st: CourseStats, cat: Category?, narrow: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val lessons = course.lessons
    val allDone = st.total > 0 && st.completed >= st.total
    GmCard(Modifier.fillMaxWidth(), padding = PaddingValues(if (narrow) Space.s4 else Space.s6)) {
        val body: @Composable ColumnScope.() -> Unit = {
            Text(course.title, fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text, modifier = Modifier.padding(bottom = Space.s2).semantics { heading() })
            Text(course.description, fontSize = FontSize.md, color = c.textMuted)
            FlowRow(Modifier.padding(top = Space.s3), horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                LevelPill(course.level)
                if (cat != null) Pill("${cat.emoji} ${t("learn.categories.${cat.key}.label")}")
                Text(t("learn.lessonCount", "count" to st.total), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.align(Alignment.CenterVertically))
                if (allDone) Pill(t("learn.completed"), bg = c.primarySoft, fg = c.primaryText, icon = GmIcons.icon("check"))
            }
            FlowRow(Modifier.padding(top = Space.s4), horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                val next = st.next
                if (next != null) {
                    GmButton(
                        t(if (st.completed > 0) "learn.course.continue" else "learn.course.startCourse"),
                        { nav.go("#/learn/${encodeSeg(course.id)}/${encodeSeg(next.id)}") },
                        kind = ButtonKind.Primary, size = ButtonSize.Large, icon = GmIcons.icon("play"),
                    )
                } else if (lessons.isNotEmpty()) {
                    GmButton(t("learn.course.reviewFromStart"), { nav.go("#/learn/${encodeSeg(course.id)}/${encodeSeg(lessons[0].id)}") }, size = ButtonSize.Large, icon = GmIcons.icon("refresh"))
                }
                Column(Modifier.widthIn(min = 200.dp, max = 360.dp).align(Alignment.CenterVertically), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                    Row {
                        Text(t("learn.course.progress"), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.weight(1f))
                        Text("${st.completed}/${st.total}", fontSize = FontSize.sm, color = c.textMuted)
                    }
                    ProgressBar((st.pct / 100).toFloat())
                }
            }
        }
        if (narrow) {
            EmojiTile(course.icon.ifEmpty { "♟️" }, 64.dp, 34.sp)
            Spacer(Modifier.height(Space.s4))
            body()
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s5)) {
                EmojiTile(course.icon.ifEmpty { "♟️" }, 88.dp, 46.sp)
                Column(Modifier.weight(1f), content = body)
            }
        }
    }
}

/** `.lrn-lesson-row` inside one flush card: the first and last rows round the card's corners. */
@Composable
private fun LessonRow(course: Course, l: Lesson, i: Int, n: Int, isDone: Boolean, isNext: Boolean, anyDone: Boolean, narrow: Boolean) {
    val c = gm
    val nav = LocalNavigator.current
    val top = if (i == 0) Radius.lg else 0.dp
    val bottom = if (i == n - 1) Radius.lg else 0.dp
    val shape = RoundedCornerShape(top, top, bottom, bottom)
    val go = { nav.go("#/learn/${encodeSeg(course.id)}/${encodeSeg(l.id)}") }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(c.surface)
            .background(if (isNext) c.primarySoft else Color.Transparent)
            .drawBehind {
                val w = 1.dp.toPx()
                drawLine(c.divider, Offset(w / 2, 0f), Offset(w / 2, size.height), w)
                drawLine(c.divider, Offset(size.width - w / 2, 0f), Offset(size.width - w / 2, size.height), w)
                if (i == 0) drawLine(c.divider, Offset(0f, w / 2), Offset(size.width, w / 2), w)
                if (i == n - 1) drawLine(c.divider, Offset(0f, size.height - w / 2), Offset(size.width, size.height - w / 2), w)
            }
            .clickable(role = Role.Button, onClick = go),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = if (narrow) Space.s3 else Space.s5, vertical = if (narrow) Space.s3 else Space.s4),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (narrow) Space.s3 else Space.s4),
        ) {
            val doneLabel = t("learn.completed")
            if (isDone) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(c.primaryFill).semantics { contentDescription = doneLabel }, contentAlignment = Alignment.Center) {
                    Icon(GmIcons.icon("check"), null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            } else {
                Box(Modifier.size(32.dp).clip(CircleShape).background(if (isNext) c.primaryFill else c.surface3), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontSize = FontSize.sm, fontWeight = FontWeight.Bold, color = if (isNext) Color.White else c.textMuted)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(l.title, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
                if (l.summary.isNotEmpty()) Text(l.summary, fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.padding(top = 2.dp))
            }
            if (!narrow) {
                if (isNext) {
                    GmButton(t(if (anyDone) "learn.course.continue" else "learn.course.start"), go, kind = ButtonKind.Primary, size = ButtonSize.Small)
                } else if (isDone) {
                    GmButton(t("learn.course.review"), go, kind = ButtonKind.Ghost, size = ButtonSize.Small)
                }
            }
            Icon(GmIcons.icon("chevron-right"), null, tint = c.textSubtle, modifier = Modifier.size(18.dp))
        }
        if (i < n - 1) HorizontalDivider(color = c.divider, thickness = 1.dp)
    }
}
