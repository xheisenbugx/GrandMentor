package io.github.xheisenbugx.grandmentor.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import io.github.xheisenbugx.grandmentor.ui.analysis.AnalysisScreen
import io.github.xheisenbugx.grandmentor.ui.analysis.EditorScreen
import io.github.xheisenbugx.grandmentor.ui.analysis.ReviewScreen
import io.github.xheisenbugx.grandmentor.ui.endgames.EndgamesScreen
import io.github.xheisenbugx.grandmentor.ui.home.HomeScreen
import io.github.xheisenbugx.grandmentor.ui.insights.InsightsScreen
import io.github.xheisenbugx.grandmentor.ui.learn.ClassicsScreen
import io.github.xheisenbugx.grandmentor.ui.learn.DrillsScreen
import io.github.xheisenbugx.grandmentor.ui.learn.LearnScreen
import io.github.xheisenbugx.grandmentor.ui.learn.LessonScreen
import io.github.xheisenbugx.grandmentor.ui.learn.StartScreen
import io.github.xheisenbugx.grandmentor.ui.library.LibraryScreen
import io.github.xheisenbugx.grandmentor.ui.openings.OpeningsScreen
import io.github.xheisenbugx.grandmentor.ui.play.LocalScreen
import io.github.xheisenbugx.grandmentor.ui.play.PlayScreen
import io.github.xheisenbugx.grandmentor.ui.profile.ProfileScreen
import io.github.xheisenbugx.grandmentor.ui.puzzles.PuzzlesScreen
import io.github.xheisenbugx.grandmentor.ui.repertoire.RepertoireScreen
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.Match
import io.github.xheisenbugx.grandmentor.ui.nav.MoreScreen
import io.github.xheisenbugx.grandmentor.ui.nav.NAV
import io.github.xheisenbugx.grandmentor.ui.nav.Route
import io.github.xheisenbugx.grandmentor.ui.settings.SettingsScreen
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/**
 * Route → screen. Each page lives in its own file under `ui/<feature>/`; pages not
 * ported yet show [PagePlaceholder].
 */
@Composable
fun Screen(match: Match, route: Route) {
    when (match.page) {
        "home" -> HomeScreen(match)
        "play" -> PlayScreen(match)
        "local" -> LocalScreen(match)
        "analysis" -> AnalysisScreen(match)
        "editor" -> EditorScreen(match)
        "review" -> ReviewScreen(match)
        "library" -> LibraryScreen(match)
        "puzzles" -> PuzzlesScreen(match)
        "learn" -> LearnScreen(match)
        "lesson" -> LessonScreen(match)
        "drills" -> DrillsScreen(match)
        "classics" -> ClassicsScreen(match)
        "start" -> StartScreen(match)
        "openings" -> OpeningsScreen(match)
        "repertoire" -> RepertoireScreen(match)
        "endgames" -> EndgamesScreen(match)
        "insights" -> InsightsScreen(match)
        "profile" -> ProfileScreen(match)
        "settings" -> SettingsScreen()
        "more" -> MoreScreen()
        else -> PagePlaceholder(match)
    }
}

/** Title and a short "coming soon" note for a page that is not ported yet. */
@Composable
fun PagePlaceholder(match: Match) {
    val icon = NAV.firstOrNull { it.key == match.nav }?.icon ?: "board"
    ScrollPage {
        PageHeader(t(match.titleKey), null, GmIcons.icon(icon))
        GmCard(Modifier.fillMaxWidth()) {
            Text(t("android.placeholder.title"), fontSize = FontSize.lg, fontWeight = FontWeight.Bold, color = gm.text)
            Spacer(Modifier.height(Space.s2))
            Text(t("android.placeholder.desc"), fontSize = FontSize.md, color = gm.textMuted)
        }
    }
}
