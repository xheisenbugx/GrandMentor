package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.post
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** What the coach knows about the board when asked (web MentorPanel `getContext`). */
data class MentorContext(val fen: String, val movesSan: List<String>, val engineLines: List<String>)

enum class MentorKind { Info, Success, Warning, Error, Idea }

@Immutable
data class MentorMessage(
    val id: Long,
    val user: Boolean,
    val text: String = "",
    val items: List<String>? = null,
    val title: String? = null,
    val kind: MentorKind = MentorKind.Info,
    val source: String? = null,
    val typing: Boolean = false,
)

/**
 * The web's `MentorPanel` state: a bounded log ([MAX_MESSAGES]), the last [MAX_HISTORY] turns
 * sent to `POST /api/mentor/chat`, one request at a time.
 */
@Stable
class MentorState(greeting: String?) {
    val log = mutableStateListOf<MentorMessage>()
    var busy by mutableStateOf(false)
        private set
    private val history = ArrayList<ChatTurn>()
    private var seq = 0L
    private var job: Job? = null

    init {
        if (!greeting.isNullOrBlank()) say(greeting)
    }

    private fun append(m: MentorMessage) {
        log += m
        while (log.size > MAX_MESSAGES) log.removeAt(0)
    }

    fun say(text: String, kind: MentorKind = MentorKind.Info, title: String? = null, source: String? = null) {
        if (text.isBlank()) return
        append(MentorMessage(++seq, user = false, text = text, kind = kind, title = title, source = source))
    }

    fun sayList(items: List<String>, kind: MentorKind = MentorKind.Info, title: String? = null) {
        append(MentorMessage(++seq, user = false, items = items, kind = kind, title = title))
    }

    fun ask(raw: String, context: () -> MentorContext, api: Api, i18n: I18n, scope: CoroutineScope) {
        val question = raw.trim().take(MAX_QUESTION)
        if (question.isEmpty() || busy) return
        append(MentorMessage(++seq, user = true, text = question))
        val typing = MentorMessage(++seq, user = false, typing = true)
        append(typing)
        busy = true
        val ctx = runCatching(context).getOrNull() ?: MentorContext("", emptyList(), emptyList())
        val body = ChatRequest(
            question = question,
            fen = ctx.fen,
            movesSan = ctx.movesSan.takeLast(200),
            engineLines = ctx.engineLines.take(5),
            history = history.takeLast(MAX_HISTORY),
        )
        job?.cancel()
        job = scope.launch {
            try {
                val res: ChatResponse = api.post("/api/mentor/chat", body)
                log.remove(typing)
                val answer = res.answer.ifBlank { i18n.t("ui.mentor.noAnswer") }
                say(answer, source = res.source)
                history += ChatTurn("user", question)
                history += ChatTurn("mentor", answer)
                while (history.size > MAX_HISTORY * 2) history.removeAt(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.remove(typing)
                val msg = e.message
                say(if (!msg.isNullOrBlank()) i18n.t("ui.mentor.errorWithMessage", "message" to msg) else i18n.t("ui.mentor.unreachable"), MentorKind.Error)
            } finally {
                busy = false
            }
        }
    }

    companion object {
        const val MAX_MESSAGES = 80
        const val MAX_HISTORY = 12
        const val MAX_QUESTION = 600
    }
}

/** Suggestion lists are stored as `key.0`, `key.1`, ... (web arrays). */
fun I18n.list(prefix: String): List<String> {
    val out = ArrayList<String>()
    var i = 0
    while (has("$prefix.$i")) { out += t("$prefix.$i"); i++ }
    return out
}

/**
 * The chat panel (web `MentorPanel`): message log, suggestion chips and the question box.
 * [header] sits above the log (e.g. the analysis page's "Ideas" button).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MentorPanel(
    state: MentorState,
    context: () -> MentorContext,
    modifier: Modifier = Modifier,
    suggestions: List<String> = LocalI18n.current.list("ui.mentor.suggestions"),
    header: @Composable () -> Unit = {},
) {
    val c = gm
    val i18n = LocalI18n.current
    val api = LocalServices.current.api
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    LaunchedEffect(state.log.size) { if (state.log.isNotEmpty()) listState.animateScrollToItem(state.log.size - 1) }
    fun send(q: String) {
        state.ask(q, context, api, i18n, scope)
        text = ""
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        header()
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
            state = listState,
            verticalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            items(state.log, key = { it.id }) { m -> MentorRow(m) }
        }
        if (suggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (q in suggestions.take(6)) {
                    Chip(onClick = { send(q) }) { Text(q, fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = c.textMuted, maxLines = 1) }
                }
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmTextField(
                value = text,
                onValueChange = { text = it.take(MentorState.MAX_QUESTION) },
                label = i18n.t("ui.mentor.placeholder"),
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(text) }),
            )
            GmButton(null, { send(text) }, kind = ButtonKind.Primary, icon = GmIcons.icon("send"), enabled = !state.busy, contentDescription = i18n.t("ui.mentor.send"))
        }
    }
}

@Composable
private fun MentorRow(m: MentorMessage) {
    val c = gm
    val i18n = LocalI18n.current
    if (m.user) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Bubble(Modifier.widthIn(max = 320.dp), bg = c.primarySoft) { Text(m.text, fontSize = FontSize.sm, color = c.text) }
        }
        return
    }
    Row(horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        CoachAvatar(size = 32.dp)
        if (m.typing) {
            Bubble(Modifier.semantics { contentDescription = i18n.t("ui.mentor.thinking", "name" to i18n.t("ui.mentor.name")) }) { TypingDots() }
            return@Row
        }
        val bg = when (m.kind) {
            MentorKind.Idea -> lerpColor(c.surface2, c.accent, 0.12f)
            MentorKind.Success -> c.primarySoft
            MentorKind.Warning -> c.warningSoft
            MentorKind.Error -> c.dangerSoft
            MentorKind.Info -> c.surface2
        }
        Bubble(Modifier.weight(1f, fill = false), bg = bg) {
            if (m.title != null) Text(m.title, fontWeight = FontWeight.Bold, fontSize = FontSize.sm, color = c.text)
            if (m.items != null) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (item in m.items) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.padding(top = 8.dp).size(5.dp).background(c.textMuted, androidx.compose.foundation.shape.CircleShape))
                            MdText(item, color = c.text)
                        }
                    }
                }
            } else {
                MdText(m.text, color = c.text)
            }
            if (m.source == "llm") Text("✦ " + i18n.t("ui.mentor.aiCoach"), fontSize = FontSize.xs, color = c.textSubtle)
        }
    }
}

/** Linear mix of two colours (CSS `color-mix(in srgb, b t%, a)`). */
fun lerpColor(a: Color, b: Color, t: Float): Color = androidx.compose.ui.graphics.lerp(a, b, t)
