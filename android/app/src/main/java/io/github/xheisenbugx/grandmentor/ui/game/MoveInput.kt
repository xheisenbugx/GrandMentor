package io.github.xheisenbugx.grandmentor.ui.game

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.a11y.LocalAnnouncer
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

private val UCI_RE = Regex("^([a-h][1-8])-?([a-h][1-8])([qrbn])?$", RegexOption.IGNORE_CASE)
private val SAN_LIKE = Regex("^([KQRBNkqrbn]?[a-h]?[1-8]?x?-?[a-h][1-8](=?[QRBNqrbn])?|[O0o]-?[O0o](-?[O0o])?)[+#]?[!?]*$")

/** Looks like move notation at all (so "not legal" can be told apart from "not understood"). */
fun looksLikeMove(s: String): Boolean = s.trim().let { UCI_RE.matches(it) || SAN_LIKE.matches(it) }

/**
 * A typed move ("e4", "Nf3", "exd5", "O-O", "0-0-0", "e8=Q", "e8Q", "nf3", "e2e4", "e7e8q") among
 * [legal] moves, or null (web `parseMoveText`).
 */
fun parseMoveText(legal: List<MoveInfo>, text: String): MoveInfo? {
    val raw = text.trim().trimEnd('!', '?')
    if (raw.isEmpty() || raw.length > 12) return null
    fun bare(s: String) = s.trimEnd('+', '#')
    fun bySan(s: String) = legal.firstOrNull { bare(it.san) == bare(s) }
    UCI_RE.matchEntire(raw)?.let { m ->
        val from = m.groupValues[1].lowercase()
        val to = m.groupValues[2].lowercase()
        val promo = m.groupValues[3].lowercase().firstOrNull()
        legal.firstOrNull { it.from == from && it.to == to && it.promotion == promo }?.let { return it }
        if (promo == null) legal.firstOrNull { it.from == from && it.to == to && it.promotion == 'q' }?.let { return it }
    }
    val variants = mutableListOf(raw)
    val castle = raw.replace('0', 'O').replace('o', 'O')
    if (Regex("^O-?O(-?O)?[+#]?$").matches(castle)) {
        variants += castle.replace(Regex("^OOO"), "O-O-O").replace(Regex("^O-OO"), "O-O-O").replace(Regex("^OO"), "O-O")
    }
    if (raw[0] in "nrqk") variants += raw[0].uppercase() + raw.substring(1)
    if (Regex("^b[a-h]?[1-8]?x?[a-h][1-8]").containsMatchIn(raw) && !Regex("^b[1-8]").containsMatchIn(raw)) variants += "B" + raw.substring(1)
    variants += raw.replace(Regex("=?([qrbnQRBN])([+#]?)$")) { "=" + it.groupValues[1].uppercase() + it.groupValues[2] }
    for (v in variants) bySan(v)?.let { return it }
    // A pawn move to the last rank without a piece ("e8"): promote to a queen.
    if (Regex("^[a-h](x[a-h])?[18]$").matches(raw)) return bySan("$raw=Q")
    return null
}

/**
 * The typed-move form (web `components/moveinput.js`): a keyboard / TalkBack-friendly way to move.
 * [onMove] returns false when the page rejects the move; [blocked] returns a reason when moves are
 * not possible now (e.g. "not your turn").
 */
@Composable
fun MoveInput(
    legal: List<MoveInfo>,
    onMove: (MoveInfo) -> Boolean,
    modifier: Modifier = Modifier,
    blocked: (() -> String?)? = null,
    label: String? = null,
    enabled: Boolean = true,
) {
    val c = gm
    val i18n = LocalI18n.current
    val announcer = LocalAnnouncer.current
    var text by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf<Pair<String, Boolean>?>(null) } // text, isError
    val name = label ?: i18n.t("a11y.moveInput.label")
    fun fail(msg: String) {
        feedback = msg to true
        announcer?.announce(msg, assertive = true, dedupe = false)
    }
    fun submit() {
        val typed = text.trim()
        if (typed.isEmpty()) return
        blocked?.invoke()?.let { fail(it); return }
        val mv = parseMoveText(legal, typed)
        if (mv == null) {
            fail(i18n.t(if (looksLikeMove(typed)) "a11y.moveInput.illegal" else "a11y.moveInput.unknown", "move" to typed))
            return
        }
        val ok = runCatching { onMove(mv) }.getOrDefault(false)
        if (!ok) { fail(i18n.t("a11y.moveInput.rejected", "move" to mv.san)); return }
        text = ""
        feedback = i18n.t("a11y.moveInput.played", "san" to mv.san) to false
    }
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmTextField(
                value = text,
                onValueChange = { v -> text = v.take(12); if (feedback?.second == true) feedback = null },
                label = name,
                placeholder = i18n.t("a11y.moveInput.placeholder"),
                leadingIcon = GmIcons.icon("keyboard"),
                small = true,
                isError = feedback?.second == true,
                enabled = enabled,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                modifier = Modifier.weight(1f),
            )
            GmButton(null, { submit() }, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("send"), enabled = enabled, contentDescription = i18n.t("a11y.moveInput.submit"))
        }
        feedback?.let { (msg, err) ->
            Text(
                msg,
                fontSize = FontSize.xs,
                color = if (err) c.danger else c.textMuted,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
