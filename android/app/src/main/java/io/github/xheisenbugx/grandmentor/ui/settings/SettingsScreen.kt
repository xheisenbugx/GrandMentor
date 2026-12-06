package io.github.xheisenbugx.grandmentor.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.Language
import io.github.xheisenbugx.grandmentor.settings.Settings
import io.github.xheisenbugx.grandmentor.sound.SoundCatalog
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.ScrollPage
import io.github.xheisenbugx.grandmentor.ui.board.ChessBoard
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.CardTitle
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.PageHeader
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.SettingRow
import io.github.xheisenbugx.grandmentor.ui.components.SwitchRow
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.BoardTheme
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val PREVIEW_FEN = "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"
private val SPEEDS = listOf(0 to "settings.speed.off", 100 to "settings.speed.fast", 200 to "settings.speed.normal", 400 to "settings.speed.slow")

/** Settings (web/js/pages/settings.js): appearance, board, playing, sounds, accessibility, danger zone. */
@Composable
fun SettingsScreen() {
    val services = LocalServices.current
    val store = services.settings
    val s by store.flow.collectAsStateWithLifecycle()
    fun set(f: (Settings) -> Settings) = store.update(f)

    ScrollPage {
        PageHeader(t("settings.title"), t("settings.subtitle"), GmIcons.icon("settings"))
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val twoCol = maxWidth >= 900.dp
            if (twoCol) {
                Row(horizontalArrangement = Arrangement.spacedBy(Space.s6)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.s4)) { Sections(s, ::set) }
                    Column(Modifier.width(380.dp)) { PreviewCard(s) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                    Sections(s, ::set, previewAfterAppearance = true)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Sections(s: Settings, set: ((Settings) -> Settings) -> Unit, previewAfterAppearance: Boolean = false) {
    val c = gm
    val services = LocalServices.current
    val i18n = LocalI18n.current

    // ---- Appearance ----
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.sections.appearance"), GmIcons.icon("palette"))
        SettingRow(t("settings.language.title"), t("settings.language.desc"), divider = false) {}
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2), modifier = Modifier.padding(bottom = Space.s4).selectableGroup()) {
            for (lang in Language.entries) {
                val on = (s.language ?: i18n.language.code) == lang.code
                Box(
                    Modifier
                        .clip(RoundedCornerShape(Radius.md))
                        .background(if (on) c.primarySoft else c.surface2)
                        .border(1.dp, if (on) c.primary else c.border, RoundedCornerShape(Radius.md))
                        .selectable(on, role = Role.RadioButton) { set { it.copy(language = lang.code) } }
                        .padding(horizontal = Space.s4, vertical = 10.dp),
                ) { Text(lang.nativeName, fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, color = if (on) c.text else c.textMuted) }
            }
        }
        SettingRow(t("settings.theme.title"), t("settings.theme.desc"), divider = false) {}
        Segmented(
            listOf("dark" to t("settings.theme.dark"), "light" to t("settings.theme.light"), "system" to t("android.settings.themeSystem")),
            s.theme,
            { v -> set { it.copy(theme = v) } },
            block = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = Space.s4),
        )
        Text(t("settings.boardColors"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
        Spacer(Modifier.height(Space.s2))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3), modifier = Modifier.selectableGroup()) {
            for (bt in BoardTheme.entries.filter { it != BoardTheme.Contrast }) {
                val on = s.boardTheme == bt.key
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.selectable(on, role = Role.RadioButton) { set { it.copy(boardTheme = bt.key) } }) {
                    Canvas(
                        Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(Radius.md))
                            .border(if (on) 3.dp else 1.dp, if (on) c.primary else c.border, RoundedCornerShape(Radius.md)),
                    ) {
                        val q = size.width / 2
                        for (i in 0..1) for (j in 0..1) drawRect(if ((i + j) % 2 == 0) bt.light else bt.dark, Offset(i * q, j * q), Size(q, q))
                    }
                    Text(t("settings.boardThemes.${bt.key}"), fontSize = FontSize.xs, color = if (on) c.text else c.textMuted, modifier = Modifier.padding(top = 4.dp))
                }
            }
        }
        Spacer(Modifier.height(Space.s4))
        Text(t("settings.pieces"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
        Spacer(Modifier.height(Space.s2))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s3), verticalArrangement = Arrangement.spacedBy(Space.s3), modifier = Modifier.selectableGroup()) {
            for (set in Settings.PIECE_SETS) {
                val on = s.pieceSet == set
                val imgs by produceState<Map<String, ImageBitmap>>(emptyMap(), set) {
                    value = withContext(Dispatchers.Default) { services.pieceArt.load(set, 96) }
                }
                Column(
                    Modifier
                        .clip(RoundedCornerShape(Radius.md))
                        .background(if (on) c.primarySoft else c.surface2)
                        .border(if (on) 2.dp else 1.dp, if (on) c.primary else c.border, RoundedCornerShape(Radius.md))
                        .selectable(on, role = Role.RadioButton) { set { it.copy(pieceSet = set) } }
                        .padding(Space.s2),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row {
                        for (code in listOf("wN", "bQ")) {
                            Canvas(Modifier.size(36.dp)) {
                                imgs[code]?.let { drawImage(it, dstSize = IntSize(size.width.toInt(), size.height.toInt()), dstOffset = IntOffset.Zero) }
                            }
                        }
                    }
                    Text(t("settings.pieceSets.$set"), fontSize = FontSize.xs, fontWeight = FontWeight.SemiBold, color = if (on) c.text else c.textMuted)
                }
            }
        }
    }
    if (previewAfterAppearance) PreviewCard(s)

    // ---- Board ----
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.sections.board"), GmIcons.icon("board"))
        SwitchRow(t("settings.coords.title"), t("settings.coords.desc"), s.showCoords, { v -> set { it.copy(showCoords = v) } })
        SwitchRow(t("settings.legal.title"), t("settings.legal.desc"), s.showLegal, { v -> set { it.copy(showLegal = v) } })
        SwitchRow(t("settings.autoQueen.title"), t("settings.autoQueen.desc"), s.autoQueen, { v -> set { it.copy(autoQueen = v) } })
        SettingRow(t("settings.animation.title"), t("settings.animation.desc"), divider = false) {}
        Segmented(
            SPEEDS.map { (ms, k) -> ms to t(k) },
            SPEEDS.firstOrNull { it.first == s.animationMs }?.first ?: -1,
            { v -> set { it.copy(animationMs = v) } },
            block = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = s.animationMs.toFloat(),
                onValueChange = { v -> set { it.copy(animationMs = (v / 20f).toInt() * 20) } },
                valueRange = 0f..1000f,
                modifier = Modifier.weight(1f).semantics { contentDescription = i18n.t("settings.animationDuration") },
                colors = SliderDefaults.colors(thumbColor = c.primary, activeTrackColor = c.primary, inactiveTrackColor = c.surface3),
            )
            Text(t("settings.ms", "ms" to s.animationMs), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.widthIn(min = 64.dp).padding(start = Space.s2))
        }
        SettingRow(t("settings.notation.title"), t("settings.notation.desc") + " " + if (s.moveNotation == "figurine") "♘f3" else "Nf3", divider = false) {}
        Segmented(
            listOf("san" to t("settings.notation.letters"), "figurine" to t("settings.notation.figurines")),
            s.moveNotation,
            { v -> set { it.copy(moveNotation = v) } },
            block = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // ---- Playing ----
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.sections.playing"), GmIcons.icon("play"))
        SwitchRow(t("settings.evalBar.title"), t("settings.evalBar.desc"), s.showEvalBar, { v -> set { it.copy(showEvalBar = v) } }, divider = false)
    }

    SoundsCard(s, set)
    AccessibilityCard(s, set)
    FirstWeekSettingsSlot()
    BackupSection()
    MentorSection()
    DangerCard()
}

@Composable
private fun PreviewCard(s: Settings) {
    val c = gm
    var game by remember { mutableStateOf(Game.of(PREVIEW_FEN)) }
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.preview.title"), GmIcons.icon("eye")) {
            GmButton(null, { game = Game.of(PREVIEW_FEN) }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("refresh"), contentDescription = t("common.reset"))
        }
        val g = game
        ChessBoard(
            fen = g?.fen ?: PREVIEW_FEN,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.xs)),
            legalMoves = g?.legal.orEmpty(),
            onMove = { m -> game = g?.play(m.uci) },
            lastMove = g?.lastMove?.let { it.from to it.to },
            inCheck = g?.state?.check == true,
        )
        Text(t("settings.preview.hint"), fontSize = FontSize.xs, color = c.textSubtle, modifier = Modifier.padding(top = Space.s2))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SoundsCard(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val c = gm
    val services = LocalServices.current
    val i18n = LocalI18n.current
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.soundSection.title"), GmIcons.icon("volume"))
        SwitchRow(t("settings.sounds.title"), t("settings.sounds.desc"), s.sounds, { v -> set { it.copy(sounds = v) } })
        SettingRow(t("settings.soundSection.volume.title"), t("settings.soundSection.volume.desc"), divider = false) {}
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = s.soundVolume.toFloat(),
                onValueChange = { v -> set { it.copy(soundVolume = ((v / 5f).toInt() * 5).coerceIn(0, 100)) } },
                onValueChangeFinished = { services.playSound("move", force = true) },
                valueRange = 0f..100f,
                modifier = Modifier.weight(1f).semantics { contentDescription = i18n.t("settings.soundSection.volume.title") },
                colors = SliderDefaults.colors(thumbColor = c.primary, activeTrackColor = c.primary, inactiveTrackColor = c.surface3),
            )
            Text(t("settings.soundSection.volume.value", "percent" to s.soundVolume), fontSize = FontSize.sm, color = c.textMuted, modifier = Modifier.widthIn(min = 48.dp).padding(start = Space.s2))
        }
        SettingRow(t("settings.soundSection.theme.title"), t("settings.soundSection.theme.desc"), divider = false) {}
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
            val preset = SoundCatalog.matchPreset(s.soundPicks)
            var open by remember { mutableStateOf(false) }
            Box(Modifier.weight(1f)) {
                GmButton(
                    t("settings.soundSection.presets.${preset ?: "custom"}"),
                    { open = true },
                    block = true,
                    icon = GmIcons.icon("chevron-down"),
                )
                DropdownMenu(open, { open = false }, containerColor = c.surface2) {
                    for (id in SoundCatalog.SOUND_PRESETS.keys) {
                        DropdownMenuItem(
                            text = { Text(t("settings.soundSection.presets.$id"), color = c.text) },
                            onClick = {
                                open = false
                                val picks = SoundCatalog.presetPicks(id) ?: emptyMap()
                                set { it.copy(soundPicks = picks) }
                                services.playSound("move", force = true)
                            },
                        )
                    }
                }
            }
            GmButton(t("settings.testSound"), { services.playSound("move", force = true) }, kind = ButtonKind.Ghost, icon = GmIcons.icon("volume"))
        }
        Spacer(Modifier.height(Space.s4))
        Text(t("settings.soundSection.each.title"), fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
        Text(t("settings.soundSection.each.desc"), fontSize = FontSize.sm, color = c.textMuted)
        Spacer(Modifier.height(Space.s2))
        for (ev in SoundCatalog.SOUND_EVENTS) {
            val current = SoundCatalog.resolveStyle(s.soundPicks, ev.id)
            var open by remember { mutableStateOf(false) }
            val label = t("settings.soundSection.events.${ev.id}")
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = c.text, fontSize = FontSize.md, modifier = Modifier.weight(1f))
                Box {
                    GmButton(t("settings.soundSection.styles.${ev.family}.$current"), { open = true }, size = ButtonSize.Small, icon = GmIcons.icon("chevron-down"))
                    DropdownMenu(open, { open = false }, containerColor = c.surface2) {
                        for (style in SoundCatalog.stylesFor(ev.id)) {
                            DropdownMenuItem(
                                text = { Text(t("settings.soundSection.styles.${ev.family}.$style"), color = c.text) },
                                onClick = {
                                    open = false
                                    set { st ->
                                        val picks = st.soundPicks.toMutableMap()
                                        if (style == SoundCatalog.defaultStyle(ev.id)) picks.remove(ev.id) else picks[ev.id] = style
                                        st.copy(soundPicks = picks)
                                    }
                                    services.playSound(ev.id, force = true, style = style)
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.width(Space.s1))
                GmButton(
                    null,
                    { services.playSound(ev.id, force = true) },
                    kind = ButtonKind.Ghost,
                    size = ButtonSize.Small,
                    icon = GmIcons.icon("play"),
                    contentDescription = t("settings.soundSection.previewOne", "sound" to label),
                )
            }
        }
    }
}

@Composable
private fun AccessibilityCard(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    var lastBoardTheme by rememberSaveable { mutableStateOf(if (s.boardTheme != "contrast") s.boardTheme else "green") }
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("a11y.settings.section"), GmIcons.icon("eye"))
        Text(t("a11y.settings.intro"), fontSize = FontSize.sm, color = gm.textMuted)
        SwitchRow(t("a11y.settings.highContrast.title"), t("a11y.settings.highContrast.desc"), s.highContrast, { v -> set { it.copy(highContrast = v) } })
        SwitchRow(t("a11y.settings.boardContrastRow.title"), t("a11y.settings.boardContrastRow.desc"), s.boardTheme == "contrast", { v ->
            if (v) lastBoardTheme = s.boardTheme
            set { it.copy(boardTheme = if (v) "contrast" else lastBoardTheme) }
        })
        SwitchRow(t("a11y.settings.cbPalette.title"), t("a11y.settings.cbPalette.desc"), s.cbPalette, { v -> set { it.copy(cbPalette = v) } })
        SettingRow(t("a11y.settings.motion.title"), t("a11y.settings.motion.desc"), divider = false) {}
        Segmented(
            listOf("system" to t("a11y.settings.motion.system"), "reduce" to t("a11y.settings.motion.reduce"), "full" to t("a11y.settings.motion.full")),
            s.motion,
            { v -> set { it.copy(motion = v) } },
            block = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = Space.s2),
        )
        SwitchRow(t("a11y.settings.announce.title"), t("a11y.settings.announce.desc"), s.announceMoves, { v -> set { it.copy(announceMoves = v) } })
        SwitchRow(t("a11y.speech.title"), t("a11y.speech.desc"), s.speakMoves, { v -> set { it.copy(speakMoves = v) } })
        SpeechTryIt()
        if (s.speakMoves) SwitchRow(t("a11y.speech.own.title"), t("a11y.speech.own.desc"), s.speakOwnMoves, { v -> set { it.copy(speakOwnMoves = v) } })
        SettingRow(t("a11y.settings.scale.title"), t("a11y.settings.scale.desc"), divider = false) {}
        Segmented(
            Settings.UI_SCALES.map { it to t("a11y.settings.scale.option", "percent" to it) },
            s.uiScale,
            { v -> set { it.copy(uiScale = v) } },
            block = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DangerCard() {
    val services = LocalServices.current
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.sections.danger"), GmIcons.icon("alert"))
        SettingRow(t("settings.reset.button"), t("settings.reset.desc")) {
            GmButton(null, { confirm = "reset" }, kind = ButtonKind.Secondary, icon = GmIcons.icon("refresh"), contentDescription = t("settings.reset.button"))
        }
        SettingRow(t("settings.deleteGames.button"), t("settings.deleteGames.desc")) {
            GmButton(null, { confirm = "deleteGames" }, kind = ButtonKind.Danger, icon = GmIcons.icon("trash"), enabled = !busy, contentDescription = t("settings.deleteGames.button"))
        }
        SettingRow(t("settings.resetPuzzles.button"), t("settings.resetPuzzles.desc")) {
            GmButton(null, { confirm = "resetPuzzles" }, kind = ButtonKind.Danger, icon = GmIcons.icon("refresh"), enabled = !busy, contentDescription = t("settings.resetPuzzles.button"))
        }
        SettingRow(t("android.settings.clearData.button"), t("android.settings.clearData.desc"), divider = false) {
            GmButton(null, { confirm = "clearData" }, kind = ButtonKind.Danger, icon = GmIcons.icon("x-circle"), contentDescription = t("android.settings.clearData.button"))
        }
    }
    when (confirm) {
        "reset" -> ConfirmDialog(t("settings.reset.confirmTitle"), t("settings.reset.confirmMessage"), t("settings.reset.button"), danger = true, onConfirm = {
            confirm = null
            services.settings.reset()
            toaster.show(i18n.t("settings.reset.done"), ToastKind.Success)
        }, onDismiss = { confirm = null })
        "deleteGames" -> ConfirmDialog(t("settings.deleteGames.confirmTitle"), t("settings.deleteGames.confirmMessage"), t("settings.deleteGames.button"), danger = true, onConfirm = {
            confirm = null
            busy = true
            scope.launch {
                var deleted = 0
                try {
                    for (guard in 0 until 100) {
                        val r = services.api.call("GET", "/api/games?limit=200&offset=0")
                        if (!r.ok) throw ApiException(r.status, io.github.xheisenbugx.grandmentor.core.errorText(r))
                        val batch = io.github.xheisenbugx.grandmentor.core.GmJson.parseToJsonElement(r.body) as? JsonArray
                        if (batch.isNullOrEmpty()) break
                        for (g in batch) {
                            val id = g.jsonObject["id"]?.jsonPrimitive?.content ?: continue
                            val d = services.api.call("DELETE", "/api/games/$id")
                            if (!d.ok) throw ApiException(d.status, io.github.xheisenbugx.grandmentor.core.errorText(d))
                            deleted++
                        }
                    }
                    toaster.show(if (deleted > 0) i18n.t("settings.deleteGames.done", "count" to deleted) else i18n.t("settings.deleteGames.alreadyEmpty"), ToastKind.Success)
                } catch (e: ApiException) {
                    val msg = e.message.ifBlank { i18n.t("settings.deleteGames.failed") }
                    toaster.show(if (deleted > 0) i18n.t("settings.deleteGames.partial", "message" to msg, "count" to deleted) else msg, ToastKind.Error)
                } finally {
                    busy = false
                }
            }
        }, onDismiss = { confirm = null })
        "resetPuzzles" -> ConfirmDialog(t("settings.resetPuzzles.confirmTitle"), t("settings.resetPuzzles.confirmMessage"), t("settings.resetPuzzles.button"), danger = true, onConfirm = {
            confirm = null
            busy = true
            scope.launch {
                val r = services.api.call("POST", "/api/profile/puzzles/reset", """{"confirm":true}""")
                busy = false
                if (r.ok) toaster.show(i18n.t("settings.resetPuzzles.done"), ToastKind.Success)
                else toaster.show(io.github.xheisenbugx.grandmentor.core.errorText(r).ifBlank { i18n.t("settings.resetPuzzles.failed") }, ToastKind.Error)
            }
        }, onDismiss = { confirm = null })
        "clearData" -> ConfirmDialog(t("android.settings.clearData.confirmTitle"), t("android.settings.clearData.confirmMessage"), t("android.settings.clearData.confirmButton"), danger = true, onConfirm = {
            confirm = null
            services.local.clear()
            services.settings.reset()
            toaster.show(i18n.t("settings.reset.done"), ToastKind.Success)
        }, onDismiss = { confirm = null })
    }
}
