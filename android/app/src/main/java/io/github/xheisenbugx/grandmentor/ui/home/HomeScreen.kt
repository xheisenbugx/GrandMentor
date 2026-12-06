package io.github.xheisenbugx.grandmentor.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.Backend
import io.github.xheisenbugx.grandmentor.core.BackendState
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.EngineSession
import io.github.xheisenbugx.grandmentor.core.SearchInfo
import io.github.xheisenbugx.grandmentor.core.get
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.jsonPrimitive

private const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

/**
 * Scaffold screen: proves the bridge (bots from the in-process API, localized), live analysis
 * and the theme. Replaced by the real Home and Play screens in the next PRs.
 */
@Composable
fun HomeScreen(backend: Backend) {
    val state by backend.state.collectAsStateWithLifecycle()
    val lang = LocalI18n.current.language
    var bots by remember { mutableStateOf<List<Bot>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var engine by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(lang) {
        bots = null
        error = null
        try {
            bots = backend.api.get<List<Bot>>("/api/bots")
        } catch (e: ApiException) {
            error = e.message
        }
    }
    LaunchedEffect(Unit) {
        backend.state.first { it is BackendState.Ready }
        engine = analyseStart()
    }

    BotList(state, bots, error, engine)
}

/** Depth-12 search of the start position: "d12 · +0.25 · e4". */
private suspend fun analyseStart(): String? {
    val session = EngineSession.open() ?: return null
    try {
        session.analyze(START_FEN, depth = 12)
        val done = SearchInfo.of(session.messages.first { it["type"]?.jsonPrimitive?.content in setOf("done", "error") })
        val best = done.best ?: return done.error
        return "d${done.depth} · ${best.score.label()} · ${best.san.firstOrNull().orEmpty()}"
    } finally {
        session.close()
    }
}

@Composable
internal fun BotList(state: BackendState, bots: List<Bot>?, error: String?, engine: String?) {
    val c = gm
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(c.bg).testTag("home"),
        contentPadding = PaddingValues(
            start = Space.s4,
            end = Space.s4,
            top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding() + Space.s4,
            bottom = WindowInsets.safeDrawing.asPaddingValues().calculateBottomPadding() + Space.s4,
        ),
        verticalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        item {
            Column(Modifier.padding(bottom = Space.s2)) {
                Text(
                    t("play.title"),
                    style = MaterialTheme.typography.headlineMedium,
                    color = c.text,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.size(Space.s1))
                StatusLine(state, engine)
            }
        }
        when {
            error != null -> item { Text(error, color = c.dangerText, style = MaterialTheme.typography.bodyMedium) }
            bots == null -> item { Text(t("play.loading"), color = c.textMuted, style = MaterialTheme.typography.bodyMedium) }
            else -> items(bots, key = { it.id }) { BotCard(it) }
        }
    }
}

@Composable
private fun StatusLine(state: BackendState, engine: String?) {
    val c = gm
    val (dot, text) = when (state) {
        BackendState.Starting -> c.warning to "…"
        is BackendState.Ready -> c.primary to "${state.startMs} ms" + (engine?.let { " · $it" } ?: "")
        is BackendState.Failed -> c.danger to state.error
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(dot, CircleShape))
        Spacer(Modifier.width(Space.s2))
        Text(text, color = c.textMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("status"))
    }
}

@Composable
private fun BotCard(bot: Bot) {
    val c = gm
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.surface, RoundedCornerShape(Radius.lg))
            .border(1.dp, c.border, RoundedCornerShape(Radius.lg))
            .padding(Space.s4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).background(c.surface2, RoundedCornerShape(Radius.md)),
            contentAlignment = Alignment.Center,
        ) { Text(bot.avatar, fontSize = 26.sp) }
        Spacer(Modifier.width(Space.s3))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    bot.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = c.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(Space.s2))
                Text(
                    "${bot.elo}",
                    style = MaterialTheme.typography.labelMedium,
                    color = c.primaryText,
                    modifier = Modifier.background(c.primarySoft, RoundedCornerShape(Radius.full)).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            Text(
                bot.description,
                style = MaterialTheme.typography.bodySmall,
                color = c.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
