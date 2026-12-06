package io.github.xheisenbugx.grandmentor.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.delay

enum class ToastKind { Info, Success, Warning, Error }

/** The web's `toast(msg, kind)`: one message at a time, bottom of the screen. */
@Stable
class Toaster {
    data class Toast(val text: String, val kind: ToastKind, val seq: Long)

    var current by mutableStateOf<Toast?>(null)
        private set
    private var seq = 0L

    fun show(text: String, kind: ToastKind = ToastKind.Info) {
        current = Toast(text, kind, ++seq)
    }

    fun dismiss() {
        current = null
    }
}

val LocalToaster = staticCompositionLocalOf { Toaster() }

@Composable
fun BoxScope.ToastHost(toaster: Toaster) {
    val c = gm
    val toast = toaster.current
    val a11y = LocalAccessibilityManager.current
    LaunchedEffect(toast?.seq) {
        if (toast == null) return@LaunchedEffect
        val ms = a11y?.calculateRecommendedTimeoutMillis(3500, containsIcons = true, containsText = true) ?: 3500
        delay(ms)
        if (toaster.current?.seq == toast.seq) toaster.dismiss()
    }
    AnimatedVisibility(
        visible = toast != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.navigationBars).padding(bottom = 80.dp, start = Space.s4, end = Space.s4),
    ) {
        val t = toast ?: return@AnimatedVisibility
        val (icon, tint) = when (t.kind) {
            ToastKind.Success -> GmIcons.icon("check") to c.primaryText
            ToastKind.Warning -> GmIcons.icon("alert") to c.warningText
            ToastKind.Error -> GmIcons.icon("x-circle") to c.dangerText
            ToastKind.Info -> GmIcons.icon("info") to c.accentText
        }
        Row(
            Modifier
                .widthIn(max = 480.dp)
                .shadow(8.dp, RoundedCornerShape(Radius.md))
                .background(c.surface2, RoundedCornerShape(Radius.md))
                .border(1.dp, c.border, RoundedCornerShape(Radius.md))
                .padding(horizontal = Space.s4, vertical = Space.s3)
                .semantics { liveRegion = if (t.kind == ToastKind.Error) LiveRegionMode.Assertive else LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Space.s3),
        ) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            Text(t.text, color = c.text, fontSize = FontSize.md, fontWeight = FontWeight.Medium)
        }
    }
}

/** The web's `confirmDialog({title, message, confirmLabel, danger})`. */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val c = gm
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        titleContentColor = c.text,
        textContentColor = c.textMuted,
        shape = RoundedCornerShape(Radius.xl),
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = FontSize.xl) },
        text = { Text(message, fontSize = FontSize.md) },
        confirmButton = {
            GmButton(confirmLabel, onConfirm, kind = if (danger) ButtonKind.Danger else ButtonKind.Primary)
        },
        dismissButton = { GmButton(t("common.cancel"), onDismiss, kind = ButtonKind.Ghost) },
    )
}
