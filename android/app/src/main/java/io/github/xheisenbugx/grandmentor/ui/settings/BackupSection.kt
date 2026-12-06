package io.github.xheisenbugx.grandmentor.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiException
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.errorText
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.CardTitle
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.home.BadgeKind
import io.github.xheisenbugx.grandmentor.ui.home.Fmt
import io.github.xheisenbugx.grandmentor.ui.home.GmBadge
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A file picked through the Storage Access Framework. */
data class PickedFile(val uri: Uri, val name: String, val size: Long)

/** File access for the backup section (SAF documents; no storage permission). Blocking calls. */
interface BackupFiles {
    fun info(uri: Uri): PickedFile
    fun read(uri: Uri): String
    fun write(uri: Uri, text: String)
}

/** [BackupFiles] over the app's [android.content.ContentResolver]. */
class ContentBackupFiles(context: Context) : BackupFiles {
    private val resolver = context.applicationContext.contentResolver

    override fun info(uri: Uri): PickedFile {
        var name = uri.lastPathSegment ?: "backup.json"
        var size = -1L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 && !c.isNull(it) }?.let { name = c.getString(it) }
                c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
            }
        }
        return PickedFile(uri, name, size)
    }

    override fun read(uri: Uri): String =
        (resolver.openInputStream(uri) ?: error("unreadable")).use { it.readBytes().toString(Charsets.UTF_8) }

    override fun write(uri: Uri, text: String) {
        (resolver.openOutputStream(uri, "wt") ?: error("unwritable")).use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }
}

private sealed interface RestoreState {
    data object Idle : RestoreState
    data class Reading(val name: String) : RestoreState
    data class Preview(val file: PickedFile, val preview: BackupPreview) : RestoreState
    data class Bad(val message: String) : RestoreState
    data class Done(val report: ImportReport, val prefsRestored: Boolean) : RestoreState
}

private suspend inline fun <reified T> Api.callJson(method: String, path: String, body: String? = null): T {
    val r = call(method, path, body)
    if (!r.ok) throw ApiException(r.status, errorText(r))
    return GmJson.decodeFromString(r.body)
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * Settings → "Your data" (web/js/components/backup.js): backup status and reminder, download a
 * backup (saved with the system file picker), restore one (preview, merge or replace with a typed
 * confirmation, optional preferences). Device sync needs a reachable server, so the app explains
 * that instead (see [SyncNote]).
 */
@Composable
fun BackupSection(
    api: Api = LocalServices.current.api,
    prefs: BackupPrefs = LocalServices.current.let { remember(it) { DeviceBackupPrefs(it.settings, it.local) } },
    files: BackupFiles = LocalContext.current.let { remember(it) { ContentBackupFiles(it) } },
) {
    val c = gm
    val i18n = LocalI18n.current
    val toaster = LocalToaster.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fmt = remember(i18n) { Fmt(i18n) }
    var status by remember { mutableStateOf<BackupStatus?>(null) }
    var statusFailed by remember { mutableStateOf(false) }
    var statusSeq by remember { mutableIntStateOf(0) }
    var downloading by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf<RestoreState>(RestoreState.Idle) }

    LaunchedEffect(statusSeq) {
        try {
            status = api.callJson<BackupStatus>("GET", "/api/backup/status")
            statusFailed = false
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            statusFailed = true
        }
    }

    val createDoc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) {
            downloading = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                val r = api.call("GET", "/api/backup/export")
                if (!r.ok) throw ApiException(r.status, errorText(r))
                val text = withContext(Dispatchers.Default) { withBrowserSettings(r.body, prefs.collect()) }
                withContext(Dispatchers.IO) { files.write(uri, text) }
                toaster.show(i18n.t("settings.data.download.done", "size" to formatBytes(text.toByteArray(Charsets.UTF_8).size.toLong())), ToastKind.Success)
                statusSeq++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toaster.show(e.message?.takeIf { it.isNotBlank() && e is ApiException } ?: i18n.t("settings.data.errors.generic"), ToastKind.Error)
            } finally {
                downloading = false
            }
        }
    }

    val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) { files.info(uri) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                PickedFile(uri, uri.lastPathSegment ?: "backup.json", -1)
            }
            if (file.size > MAX_BACKUP_FILE_BYTES) {
                toaster.show(i18n.t("settings.data.errors.tooBig"), ToastKind.Error)
                return@launch
            }
            restore = RestoreState.Reading(file.name)
            restore = try {
                val text = withContext(Dispatchers.IO) { files.read(uri) }
                if (text.length > MAX_BACKUP_FILE_BYTES) {
                    toaster.show(i18n.t("settings.data.errors.tooBig"), ToastKind.Error)
                    RestoreState.Idle
                } else {
                    val p = api.callJson<BackupPreview>("POST", "/api/backup/preview", text)
                    RestoreState.Preview(file.copy(size = if (file.size >= 0) file.size else text.length.toLong()), p)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                RestoreState.Bad(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("settings.data.errors.generic"))
            }
        }
    }

    suspend fun runImport(file: PickedFile, replace: Boolean, restorePrefs: Boolean): Boolean {
        return try {
            val text = withContext(Dispatchers.IO) { files.read(file.uri) }
            val q = if (replace) "?mode=replace&confirm=replace" else "?mode=merge"
            val rep = api.callJson<ImportReport>("POST", "/api/backup/import$q", text)
            val restored = if (restorePrefs) prefs.restore(rep.browser) else 0
            restore = RestoreState.Done(rep, restored > 0)
            statusSeq++
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            toaster.show(e.message?.takeIf { it.isNotBlank() } ?: i18n.t("settings.data.errors.generic"), ToastKind.Error)
            false
        }
    }

    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("settings.data.title"), GmIcons.icon("shield"))
        Text(t("settings.data.intro"), fontSize = FontSize.sm, color = c.textMuted)
        val st = status
        if (st != null && shouldRemind(st)) {
            Callout(CalloutKind.Warning, "clock", Modifier.padding(top = Space.s3)) {
                Text(
                    if (st.lastBackupAt != null) t("settings.data.reminder.titleOld") else t("settings.data.reminder.titleNever"),
                    fontWeight = FontWeight.Bold, color = c.text,
                )
                Text(t("settings.data.reminder.text"), fontSize = FontSize.sm, color = c.text)
            }
        }

        // ---- Download ----
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stack = maxWidth < 480.dp
            val text: @Composable (Modifier) -> Unit = { m ->
                Column(m, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(t("settings.data.download.title"), fontSize = FontSize.md, fontWeight = FontWeight.SemiBold, color = c.text)
                    Text(t("settings.data.download.desc"), fontSize = FontSize.sm, color = c.textMuted)
                    Text(
                        when {
                            st?.lastBackupAt != null -> t("settings.data.status.lastBackup", "when" to fmt.relative(st.lastBackupAt))
                            st != null -> t("settings.data.status.never")
                            statusFailed -> t("settings.data.status.unavailable")
                            else -> t("common.loading")
                        },
                        fontSize = FontSize.sm, color = c.textMuted,
                    )
                    if (st != null) {
                        val chips = listOf(
                            st.rows("games") to "settings.data.status.games",
                            st.rows("puzzle_attempts") to "settings.data.status.puzzles",
                            st.rows("lesson_progress") to "settings.data.status.lessons",
                        ).filter { it.first > 0 }
                        if (chips.isNotEmpty()) {
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(Modifier.padding(top = Space.s2), horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                                for ((n, k) in chips) GmBadge(i18n.t(k, "count" to n), large = true)
                            }
                        }
                    }
                }
            }
            val button: @Composable () -> Unit = {
                GmButton(
                    t("settings.data.download.button"),
                    {
                        downloading = true
                        runCatching { createDoc.launch(backupFileName()) }.onFailure {
                            downloading = false
                            toaster.show(i18n.t("settings.data.errors.generic"), ToastKind.Error)
                        }
                    },
                    kind = ButtonKind.Primary, icon = GmIcons.icon("download"), enabled = !downloading,
                )
            }
            if (stack) {
                Column(Modifier.padding(vertical = Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                    text(Modifier.fillMaxWidth())
                    button()
                }
            } else {
                Row(Modifier.padding(vertical = Space.s4), verticalAlignment = Alignment.CenterVertically) {
                    text(Modifier.weight(1f).padding(end = Space.s4))
                    button()
                }
            }
        }
        HorizontalDivider(color = c.divider)

        // ---- Restore ----
        Column(Modifier.padding(vertical = Space.s4).semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(Space.s3)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t("settings.data.restore.title"), fontSize = FontSize.md, fontWeight = FontWeight.SemiBold, color = c.text)
                Text(t("settings.data.restore.desc"), fontSize = FontSize.sm, color = c.textMuted)
            }
            val pick = {
                runCatching { openDoc.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
                    .onFailure { toaster.show(i18n.t("settings.data.errors.generic"), ToastKind.Error) }
                Unit
            }
            when (val r = restore) {
                RestoreState.Idle -> PickArea(pick)
                is RestoreState.Reading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                    CircularProgressIndicator(Modifier.size(18.dp), color = c.textMuted, strokeWidth = 2.dp)
                    Text(t("settings.data.restore.reading", "name" to r.name), color = c.textMuted)
                }
                is RestoreState.Bad -> {
                    Callout(CalloutKind.Danger, "x-circle") {
                        Text(t("settings.data.restore.badFile"), fontWeight = FontWeight.Bold, color = c.text)
                        Text(r.message, fontSize = FontSize.sm, color = c.text)
                    }
                    GmButton(t("settings.data.restore.tryAnother"), { restore = RestoreState.Idle }, kind = ButtonKind.Ghost)
                }
                is RestoreState.Preview -> PreviewPanel(r.file, r.preview, fmt, onCancel = { restore = RestoreState.Idle }) { replace, withPrefs ->
                    runImport(r.file, replace, withPrefs)
                }
                is RestoreState.Done -> {
                    Callout(CalloutKind.Success, "check-circle") {
                        Text(
                            if (r.report.mode == "replace") t("settings.data.result.replaced") else t("settings.data.result.merged"),
                            fontWeight = FontWeight.Bold, color = c.text,
                        )
                        Text(summaryText(i18n, r.report), fontSize = FontSize.sm, color = c.text)
                        if (r.prefsRestored) Text(t("settings.data.result.prefsRestored"), fontSize = FontSize.sm, color = c.text)
                    }
                    WarningList(r.report.warnings)
                    Row(horizontalArrangement = Arrangement.spacedBy(Space.s2)) {
                        GmButton(t("settings.data.result.another"), { restore = RestoreState.Idle }, kind = ButtonKind.Ghost)
                        GmButton(t("settings.data.result.reload"), { context.activity()?.recreate() }, kind = ButtonKind.Primary, icon = GmIcons.icon("refresh"))
                    }
                }
            }
        }
        HorizontalDivider(color = c.divider)

        // ---- Sync ----
        SyncNote()
    }
}

/** "Sync with another device": pairing needs the desktop server's network listener, which the app doesn't run. */
@Composable
private fun SyncNote() {
    val c = gm
    Column(Modifier.padding(top = Space.s4), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
        Text(t("settings.data.sync.title"), fontSize = FontSize.md, fontWeight = FontWeight.SemiBold, color = c.text)
        Callout(CalloutKind.Neutral, "wifi-off") {
            Text(t("android.home.data.syncUnavailable"), fontSize = FontSize.sm, color = c.text)
        }
    }
}

private fun summaryText(i18n: io.github.xheisenbugx.grandmentor.core.I18n, rep: ImportReport): String =
    i18n.t("settings.data.result.summary", "added" to rep.inserted, "updated" to rep.updated, "kept" to rep.skipped)

@Composable
private fun PickArea(onPick: () -> Unit) {
    val c = gm
    val border = c.borderStrong
    val aria = t("settings.data.restore.dropAria")
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(c.surface2)
            .drawBehind {
                drawRoundRect(
                    border,
                    cornerRadius = CornerRadius(Radius.lg.toPx()),
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
                )
            }
            .clickable(role = Role.Button, onClick = onPick)
            .semantics { contentDescription = aria }
            .padding(horizontal = Space.s5, vertical = Space.s6),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        Icon(GmIcons.icon("upload"), null, tint = c.textSubtle, modifier = Modifier.size(28.dp))
        Text(t("android.home.data.pickTitle"), fontWeight = FontWeight.SemiBold, color = c.text)
        Text(t("settings.data.restore.dropHint"), fontSize = FontSize.sm, color = c.textMuted)
        GmButton(t("settings.data.restore.choose"), onPick, kind = ButtonKind.Secondary, size = ButtonSize.Small, icon = GmIcons.icon("upload"))
    }
}

@Composable
private fun PreviewPanel(
    file: PickedFile,
    p: BackupPreview,
    fmt: Fmt,
    onCancel: () -> Unit,
    onRestore: suspend (replace: Boolean, withPrefs: Boolean) -> Boolean,
) {
    val c = gm
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    val hasBrowser = p.browser.isNotEmpty()
    var replace by remember { mutableStateOf(false) }
    var withPrefs by remember { mutableStateOf(hasBrowser) }
    var busy by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    val known = p.tables.filter { it.known && it.rows > 0 }
    val meta = listOfNotNull(
        p.createdAt?.let { Fmt.parseInstant(it) }?.let { t("settings.data.restore.createdOn", "date" to fmt.date(it, "yMMMdjmm")) },
        p.profileName?.takeIf { it.isNotBlank() }?.let { t("settings.data.restore.player", "name" to it) },
        p.appVersion?.takeIf { it.isNotBlank() }?.let { t("settings.data.restore.version", "version" to it) },
        formatBytes(file.size),
    ).joinToString(" · ")

    fun go() {
        if (busy) return
        busy = true
        scope.launch {
            onRestore(replace, hasBrowser && withPrefs)
            busy = false
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(Radius.md)).background(c.surface3), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon("folder"), null, tint = c.textMuted, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(file.name, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(meta, fontSize = FontSize.sm, color = c.textMuted)
        }
    }
    if (known.isNotEmpty()) {
        Column(Modifier.clip(RoundedCornerShape(Radius.md)).background(c.surface2)) {
            known.forEachIndexed { i, x ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.s3, vertical = Space.s2)) {
                    Text(tableLabelKey(x.name)?.let { i18n.t(it) } ?: humanizeTable(x.name), color = c.text, fontSize = FontSize.sm, modifier = Modifier.weight(1f))
                    Text(t("settings.data.restore.rowsVs", "count" to x.rows, "here" to (x.currentRows ?: 0)), color = c.textMuted, fontSize = FontSize.sm)
                }
                if (i < known.lastIndex) HorizontalDivider(color = c.divider)
            }
        }
    } else {
        Text(t("settings.data.restore.empty"), color = c.textMuted)
    }
    WarningList(p.warnings)
    Text(t("settings.data.restore.howTitle"), fontSize = FontSize.md, fontWeight = FontWeight.SemiBold, color = c.text, modifier = Modifier.padding(top = Space.s2))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cards: @Composable (Modifier) -> Unit = { m ->
            ModeCard(!replace, "plus", t("settings.data.restore.merge.title"), t("settings.data.restore.merge.desc"), m) { replace = false }
            ModeCard(replace, "refresh", t("settings.data.restore.replace.title"), t("settings.data.restore.replace.desc"), m) { replace = true }
        }
        val label = t("settings.data.restore.howTitle")
        if (maxWidth < 560.dp) {
            Column(Modifier.selectableGroup().semantics { contentDescription = label }, verticalArrangement = Arrangement.spacedBy(Space.s2)) { cards(Modifier.fillMaxWidth()) }
        } else {
            Row(Modifier.selectableGroup().semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(Space.s2)) { cards(Modifier.weight(1f)) }
        }
    }
    if (hasBrowser) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).toggleable(withPrefs, role = Role.Checkbox) { withPrefs = it },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(withPrefs, null, colors = CheckboxDefaults.colors(checkedColor = c.primary, uncheckedColor = c.borderStrong, checkmarkColor = Color.White))
            Text(t("settings.data.restore.prefs"), fontSize = FontSize.sm, color = c.text, modifier = Modifier.padding(start = Space.s2))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.s2, Alignment.End)) {
        GmButton(t("common.cancel"), onCancel, kind = ButtonKind.Ghost)
        GmButton(
            t("settings.data.restore.go"), { if (replace) confirming = true else go() },
            kind = if (replace) ButtonKind.Danger else ButtonKind.Primary, icon = GmIcons.icon("upload"), enabled = !busy,
        )
    }
    if (confirming) {
        ReplaceConfirmDialog(onConfirm = {
            confirming = false
            go()
        }, onDismiss = { confirming = false })
    }
}

@Composable
private fun ModeCard(selected: Boolean, icon: String, title: String, desc: String, modifier: Modifier, onSelect: () -> Unit) {
    val c = gm
    val shape = RoundedCornerShape(Radius.md)
    Row(
        modifier
            .clip(shape)
            .background(if (selected) c.primarySoft else c.surface2)
            .border(if (selected) 2.dp else 1.dp, if (selected) c.primary else c.border, shape)
            .selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .padding(Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(if (selected) c.primary else c.surface3), contentAlignment = Alignment.Center) {
            Icon(GmIcons.icon(icon), null, tint = if (selected) Color.White else c.textMuted, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = c.text, fontSize = FontSize.md)
            Text(desc, fontSize = FontSize.sm, color = c.textMuted)
        }
    }
}

@Composable
private fun ReplaceConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val c = gm
    val i18n = LocalI18n.current
    val word = t("settings.data.replaceConfirm.word")
    val label = t("settings.data.replaceConfirm.label", "word" to word)
    var typed by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val locale = remember(i18n) { Fmt(i18n).locale }
    val submit = {
        if (typed.trim().uppercase(locale) == word.uppercase(locale)) onConfirm() else error = true
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.surface,
        titleContentColor = c.text,
        textContentColor = c.textMuted,
        shape = RoundedCornerShape(Radius.xl),
        title = { Text(t("settings.data.replaceConfirm.title"), fontWeight = FontWeight.Bold, fontSize = FontSize.xl) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                Text(t("settings.data.replaceConfirm.message"), fontSize = FontSize.md)
                Text(label, fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = if (error) c.dangerText else c.text)
                GmTextField(
                    typed, { typed = it; error = false }, label, Modifier.fillMaxWidth(), placeholder = word, isError = error,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                )
            }
        },
        confirmButton = { GmButton(t("settings.data.replaceConfirm.button"), { submit() }, kind = ButtonKind.Danger) },
        dismissButton = { GmButton(t("common.cancel"), onDismiss, kind = ButtonKind.Ghost) },
    )
}

@Composable
private fun WarningList(warnings: List<BackupWarning>) {
    val c = gm
    val i18n = LocalI18n.current
    val list = warnings.take(12)
    if (list.isEmpty()) return
    fun label(table: String?) = table?.let { tableLabelKey(it)?.let { k -> i18n.t(k) } ?: humanizeTable(it) }.orEmpty()
    Callout(CalloutKind.Warning, "alert") {
        Text(t("settings.data.warnings.title"), fontWeight = FontWeight.Bold, color = c.text)
        for (w in list) {
            val text = when (w.code) {
                "unknown_table" -> i18n.t("settings.data.warnings.unknownTable", "table" to label(w.table), "count" to w.count)
                "unknown_column" -> i18n.t("settings.data.warnings.unknownColumn", "table" to label(w.table), "column" to (w.column ?: ""))
                "rows_failed" -> i18n.t("settings.data.warnings.rowsFailed", "table" to label(w.table), "count" to w.count)
                "newer_schema" -> i18n.t("settings.data.warnings.newerSchema")
                "browser_dropped" -> i18n.t("settings.data.warnings.browserDropped")
                else -> w.code
            }
            Text("• $text", fontSize = FontSize.sm, color = c.text)
        }
    }
}

enum class CalloutKind { Neutral, Warning, Danger, Success }

/** `.callout` (app.css): tinted box with a leading icon. */
@Composable
fun Callout(kind: CalloutKind, icon: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = gm
    val (bg, fg) = when (kind) {
        CalloutKind.Neutral -> c.surface2 to c.textMuted
        CalloutKind.Warning -> c.warningSoft to c.warningText
        CalloutKind.Danger -> c.dangerSoft to c.dangerText
        CalloutKind.Success -> c.primarySoft to c.primaryText
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(bg).padding(Space.s3),
        horizontalArrangement = Arrangement.spacedBy(Space.s3),
    ) {
        Icon(GmIcons.icon(icon), null, tint = fg, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = content)
    }
}
