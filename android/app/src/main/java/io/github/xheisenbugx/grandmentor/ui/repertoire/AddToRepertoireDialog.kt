package io.github.xheisenbugx.grandmentor.ui.repertoire

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.Segmented
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.openings.learnDeps
import io.github.xheisenbugx.grandmentor.ui.openings.sanFormatter
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.launch

/** A line (UCI from the initial position) to add to the repertoire. */
data class AddRequest(val ucis: List<String>, val sans: List<String> = emptyList(), val name: String = "", val side: String = "white")

/** "White" / "Black" side name used inside a sentence. */
fun sideInlineKey(side: String) = if (side == "black") "repertoire.side.blackInline" else "repertoire.side.whiteInline"

fun sideNameKey(side: String) = if (side == "black") "repertoire.side.black" else "repertoire.side.white"

/**
 * The web's `openAddToRepertoire`: ask which side, add the line, confirm a replacement when the
 * server reports a conflict, then toast the result. Callers check for an empty line first
 * (`repertoire.add.noMoves`).
 */
@Composable
fun AddToRepertoireDialog(req: AddRequest, onClose: () -> Unit) {
    val c = gm
    val deps = learnDeps()
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val fmt = sanFormatter()
    val scope = rememberCoroutineScope()
    val line = remember(req) { req.ucis.take(80) }
    var chosen by remember { mutableStateOf(if (req.side == "black") "black" else "white") }
    var busy by remember { mutableStateOf(false) }
    var conflict by remember { mutableStateOf<Conflict?>(null) }

    fun finish(res: AddOutcome?) {
        onClose()
        val added = res?.added ?: 0
        val side = i18n.t(sideInlineKey(chosen))
        toaster.show(
            if (added > 0) i18n.t("repertoire.add.done", "count" to added, "side" to side) else i18n.t("repertoire.add.already", "side" to side),
            ToastKind.Success,
        )
    }

    fun submit(replace: Boolean) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val res = RepertoireApi.addLine(deps.api, chosen, line, replace)
                if (res.conflict != null && !replace) conflict = res.conflict else finish(res)
            } catch (e: Exception) {
                toaster.show(e.message ?: "", ToastKind.Error)
            } finally {
                busy = false
            }
        }
    }

    val cf = conflict
    if (cf != null) {
        ConfirmDialog(
            title = t("repertoire.conflict.title"),
            message = t("repertoire.conflict.text", "existing" to moveLabel(cf.ply, cf.existingSan, fmt), "next" to moveLabel(cf.ply, cf.newSan, fmt)),
            confirmLabel = t("repertoire.conflict.replace"),
            onConfirm = { conflict = null; submit(true) },
            onDismiss = { conflict = null },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onClose,
        containerColor = c.surface,
        titleContentColor = c.text,
        textContentColor = c.textMuted,
        shape = RoundedCornerShape(Radius.xl),
        title = { Text(t("repertoire.add.title"), fontWeight = FontWeight.Bold, fontSize = FontSize.xl) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s4)) {
                Text(if (req.name.isNotEmpty()) t("repertoire.add.intro", "name" to req.name) else t("repertoire.add.introLine"), color = c.textMuted, fontSize = FontSize.md)
                Segmented(
                    listOf("white" to t("repertoire.side.white"), "black" to t("repertoire.side.black")),
                    chosen,
                    { chosen = it },
                    Modifier.fillMaxWidth(),
                    block = true,
                )
                if (req.sans.isNotEmpty()) {
                    Text(
                        numbered(req.sans.mapIndexed { i, s -> (i + 1) to s }, fmt),
                        fontSize = FontSize.sm,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text,
                        modifier = Modifier.fillMaxWidth().background(c.surfaceSunken, RoundedCornerShape(Radius.md)).padding(horizontal = Space.s3, vertical = Space.s2),
                    )
                }
                Text(t("repertoire.add.hint"), fontSize = FontSize.sm, color = c.textSubtle)
            }
        },
        confirmButton = { GmButton(t("repertoire.add.confirm"), { submit(false) }, kind = ButtonKind.Primary, icon = GmIcons.icon("plus"), enabled = !busy) },
        dismissButton = { GmButton(t("common.cancel"), onClose, kind = ButtonKind.Ghost) },
    )
}
