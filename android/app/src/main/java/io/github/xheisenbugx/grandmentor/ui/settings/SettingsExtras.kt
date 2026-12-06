package io.github.xheisenbugx.grandmentor.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Side
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.describeMove
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/** The sample move the web's "Try it" says: "White knight to f3". */
private val SAMPLE_MOVE = MoveInfo(uci = "g1f3", san = "Nf3", from = "g1", to = "f3", piece = 'n', flags = "n")

/**
 * "Read moves aloud" → "Try it" (settings.js `speakTestBtn`) and the "no voice installed" note
 * once the speech engine has reported on the UI language.
 */
@Composable
fun SpeechTryIt() {
    val services = LocalServices.current
    val i18n = LocalI18n.current
    val c = gm
    var noVoice by remember(i18n) { mutableStateOf(services.speech.voiceAvailable(i18n.language.locale) == false) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Text(
            if (noVoice) t("a11y.speech.noVoice") else "",
            fontSize = FontSize.xs, color = c.textSubtle, modifier = Modifier.weight(1f),
        )
        GmButton(
            t("a11y.speech.test"),
            {
                services.speech.speak(describeMove(i18n, SAMPLE_MOVE, Side.White), i18n.language.locale)
                noVoice = services.speech.voiceAvailable(i18n.language.locale) == false
            },
            kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("volume"),
            contentDescription = t("a11y.speech.testLabel"),
        )
    }
}

// TODO(merge): FirstWeekSettings — the "Your first week" Settings card (firstweek.js
// `createFirstWeekSection()`) belongs to ui/learn/FirstWeek.kt on another branch; render it here.
@Composable
fun FirstWeekSettingsSlot() = Unit
