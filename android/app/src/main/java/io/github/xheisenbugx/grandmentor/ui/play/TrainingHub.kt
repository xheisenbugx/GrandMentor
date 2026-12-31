package io.github.xheisenbugx.grandmentor.ui.play

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.LocalStore
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.serializer

@Composable
internal fun TrainingHub(
    api: Api, local: LocalStore, bots: List<Bot>, extras: Extras, clock: String, initialTab: String,
    dismiss: () -> Unit, start: (PlayConfig) -> Unit,
) {
    val nav = LocalNavigator.current
    var tab by remember { mutableStateOf(initialTab) }
    var data by remember { mutableStateOf<TrainingData?>(null) }
    var failed by remember { mutableStateOf(false) }
    var voice by remember { mutableStateOf(local.read(VOICE_COACH, Boolean.serializer()) == true) }
    val p = remember { local.progress() }
    LaunchedEffect(failed) {
        if (!failed) try {
            data = loadTraining(api)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val adaptive = bots.firstOrNull { it.id == ADAPTIVE_ID } ?: bots.first()
    fun launch(bot: Bot, mode: Training) {
        val side = mode.challenge?.side ?: when (mode.double?.side) {
            'w' -> 'b'
            'b' -> 'w'
            else -> if ((p.round + p.season) % 2 == 0) 'w' else 'b'
        }
        val help = if (mode.fixture != null) HelpOpts(false, false, false, false) else HelpOpts(coach = true)
        start(PlayConfig(bot, side, if (side == 'w') "white" else "black", help, extras,
            if (mode.challenge != null) "none" else clock, mode.challenge?.fen ?: START_FEN, null, training = mode))
    }
    GmModal(t("play.mentorLab.hub"), dismiss, actions = {
        if (tab != "career") OptionRow("volume", t("play.mentorLab.voice"), t("play.mentorLab.speak"), voice) {
            voice = it
            local.write(VOICE_COACH, Boolean.serializer(), it)
        }
    }) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Segmented(listOf("plan" to t("play.mentorLab.plan"), "twin" to t("play.mentorLab.twin"),
                "career" to t("play.mentorLab.career")), tab, { tab = it }, Modifier.fillMaxWidth(), block = true)
            val d = data
            when {
                failed -> GmButton(t("play.error.tryAgain"), { failed = false })
                d == null -> Text(t("play.loading"), color = gm.textMuted)
                tab == "plan" -> {
                    if (d.goals.first().weakness == null) {
                        Text(t("play.mentorLab.intro"), color = gm.textMuted)
                        if (!d.insights.ready) Text(t("insights.empty.progress", "count" to d.insights.gamesAnalyzed,
                            "min" to d.insights.minOrDefault), color = gm.primaryText, fontSize = FontSize.sm)
                    }
                    Text(t("play.mentorLab.goal"), color = gm.text)
                    for (goal in d.goals) {
                        val w = goal.weakness
                        Title(w?.title ?: t("play.mentorLab.starter"))
                        Text(w?.explanation ?: t("play.mentorLab.threat"), color = gm.textMuted)
                        Text(t("play.mentorLab.progress", "done" to goal.positions.count { it.id in p.solved },
                            "total" to goal.positions.size), color = gm.primaryText)
                        GmButton(t("play.mentorLab.train"), { launch(adaptive, Training(challenge = goal.next(p))) },
                            kind = ButtonKind.Primary, icon = GmIcons.icon("target"), block = true)
                        w?.drill?.takeIf { it.href.startsWith("#/") }?.let { drill ->
                            GmButton(drill.label, { nav.go(drill.href) }, block = true)
                        }
                    }
                    GmButton(t("weekly.title"), { nav.go("#/puzzles/weekly") }, icon = GmIcons.icon("puzzle"), block = true)
                    GmButton(t("play.mentorLab.insights"), { nav.go("#/insights") }, icon = GmIcons.icon("chart"), block = true)
                }
                tab == "twin" -> {
                    Title(t("play.mentorLab.mirror"))
                    Text(t("play.mentorLab.mirrorDesc"), color = gm.textMuted)
                    val profile = d.double
                    if (profile == null) Text(t("play.mentorLab.empty"), color = gm.primaryText) else {
                        Text(t("play.mentorLab.sample", "games" to t("play.mentorLab.games", "count" to profile.games),
                            "moves" to t("play.gameOver.moves", "count" to profile.moves),
                            "rate" to 100 * profile.captures / profile.moves), color = gm.primaryText)
                        GmButton(t("play.mentorLab.face", "name" to t("play.mentorLab.twin")),
                            { launch(adaptive, Training(double = profile)) }, kind = ButtonKind.Primary, block = true)
                    }
                }
                else -> {
                    val goal = d.goals.firstOrNull { g -> g.positions.any { it.id !in p.solved } } ?: d.goals.first()
                    val rivals = p.opponents(bots)
                    val rival = rivals[p.round - 1]
                    Title(t("play.mentorLab.cup", "season" to p.season, "division" to p.division))
                    Text(p.score(LocalI18n.current), color = gm.primaryText)
                    Text(t("play.mentorLab.rules"), color = gm.textMuted)
                    for ((i, bot) in rivals.withIndex()) {
                        val r = p.rivals[bot.id] ?: Rivalry()
                        Column {
                            Text("${i + 1}. ${bot.name}  ·  ${bot.elo}", fontWeight = FontWeight.Bold,
                                color = if (i + 1 == p.round) gm.primaryText else gm.text)
                            if (i == 1) Text(goal.weakness?.title ?: t("play.mentorLab.starter"), color = gm.text)
                            Text(t("play.mentorLab.record", "wins" to t("play.mentorLab.wins", "count" to r.wins),
                                "draws" to t("play.mentorLab.draws", "count" to r.draws),
                                "losses" to t("play.mentorLab.losses", "count" to r.losses)),
                                fontSize = FontSize.sm, color = gm.textMuted)
                        }
                    }
                    GmButton(t("play.mentorLab.face", "name" to rival.name), {
                        launch(rival, Training(if (p.round == 2) goal.next(p) else null, fixture = p.fixture))
                    }, kind = ButtonKind.Primary, icon = GmIcons.icon("trophy"), block = true)
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = gm.text)
}
