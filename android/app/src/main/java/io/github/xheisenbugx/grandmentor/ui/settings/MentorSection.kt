package io.github.xheisenbugx.grandmentor.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.BackendState
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.MentorKeyStore
import io.github.xheisenbugx.grandmentor.core.Native
import io.github.xheisenbugx.grandmentor.ui.LocalI18n
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.CardTitle
import io.github.xheisenbugx.grandmentor.ui.components.ConfirmDialog
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.components.GmTextField
import io.github.xheisenbugx.grandmentor.ui.components.LocalToaster
import io.github.xheisenbugx.grandmentor.ui.components.SettingRow
import io.github.xheisenbugx.grandmentor.ui.components.ToastKind
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** What Settings → Mentor shows: whether a key is saved, masked, and its model (`null` = default). */
@Immutable
data class MentorStatus(val saved: Boolean = false, val maskedKey: String? = null, val model: String? = null)

/** Outcome of [MentorController.save]. */
enum class MentorSaveResult { Saved, InvalidKey, Failed }

/**
 * The Mentor settings' actions, behind an interface so the section renders in tests without the
 * native backend. Every call may block on disk, crypto or the network: call from a coroutine.
 */
interface MentorController {
    suspend fun status(): MentorStatus

    /** Saves [key] (blank = keep the saved key, change only [model]) and applies it to the backend. */
    suspend fun save(key: String, model: String?): MentorSaveResult

    /** Asks the backend's mentor a short question; `true` when Claude answered (not the offline coach). */
    suspend fun test(): Boolean

    suspend fun remove()
}

/** The real controller: encrypted [MentorKeyStore] + `Native.setMentor` + `/api/mentor/chat`. */
class DeviceMentorController(
    private val store: MentorKeyStore,
    private val api: Api,
    private val backendState: StateFlow<BackendState>,
) : MentorController {
    constructor(context: Context, api: Api, backendState: StateFlow<BackendState>) :
        this(MentorKeyStore.forDevice(context), api, backendState)

    override suspend fun status(): MentorStatus = withContext(Dispatchers.IO) {
        store.load()?.let { MentorStatus(true, MentorKeyStore.masked(it.key), it.model) } ?: MentorStatus()
    }

    override suspend fun save(key: String, model: String?): MentorSaveResult = withContext(Dispatchers.IO) {
        val k = key.trim().ifEmpty { store.load()?.key ?: "" }
        if (!MentorKeyStore.isValidKey(k)) return@withContext MentorSaveResult.InvalidKey
        val cfg = runCatching { store.save(k, model) }.getOrElse { return@withContext MentorSaveResult.Failed }
        apply(cfg.key, cfg.model)
        MentorSaveResult.Saved
    }

    override suspend fun test(): Boolean {
        val body = buildJsonObject {
            put("question", "In one short sentence: what is the main idea of 1. e4?")
            put("fen", START_FEN)
            put("moves_san", JsonArray(emptyList()))
            put("engine_lines", JsonArray(emptyList()))
            put("history", JsonArray(emptyList()))
        }
        val r = api.call("POST", "/api/mentor/chat", body.toString())
        if (!r.ok) return false
        val source = runCatching { GmJson.parseToJsonElement(r.body).jsonObject["source"]?.jsonPrimitive?.contentOrNull }.getOrNull()
        return source == "llm"
    }

    override suspend fun remove() = withContext(Dispatchers.IO) {
        store.clear()
        apply(null, null)
    }

    /** Hands the key to the running backend (after start-up, which reads the store itself). */
    private suspend fun apply(key: String?, model: String?) {
        if (backendState.first { it !is BackendState.Starting } is BackendState.Ready) {
            withContext(Dispatchers.IO) { Native.setMentor(key, model) }
        }
    }
}

@Composable
private fun rememberDeviceMentorController(): MentorController {
    val context = LocalContext.current.applicationContext
    val backend = LocalServices.current.backend
    return remember(backend) { DeviceMentorController(context, backend.api, backend.state) }
}

/**
 * Settings → Mentor (Android only): the Claude API key for Mentor Mira. The web gets its key from
 * the server's `ANTHROPIC_API_KEY`; on Android the user enters it here. Stored encrypted on the
 * device, never shown again in full.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MentorSection(controller: MentorController = rememberDeviceMentorController()) {
    val c = gm
    val toaster = LocalToaster.current
    val i18n = LocalI18n.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<MentorStatus?>(null) }
    var key by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    LaunchedEffect(controller) {
        val s = controller.status()
        status = s
        model = s.model.orEmpty()
    }
    val saved = status?.saved == true

    fun run(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                block()
            } finally {
                busy = false
            }
        }
    }

    GmCard(Modifier.fillMaxWidth()) {
        CardTitle(t("android.home.mentor.title"), GmIcons.icon("mentor"))
        Text(t("android.home.mentor.intro"), fontSize = FontSize.sm, color = c.textMuted)
        Spacer(Modifier.height(Space.s2))
        Text(t("android.home.mentor.privacy"), fontSize = FontSize.sm, color = c.textMuted)
        val s = status
        SettingRow(
            t("android.home.mentor.keyLabel"),
            when {
                s == null -> t("common.loading")
                s.saved -> t("android.home.mentor.status.saved", "key" to s.maskedKey, "model" to (s.model ?: MentorKeyStore.DEFAULT_MODEL))
                else -> t("android.home.mentor.status.notSet")
            },
        )
        Spacer(Modifier.height(Space.s3))
        GmTextField(
            key,
            { key = it },
            label = t("android.home.mentor.keyLabel"),
            placeholder = if (saved) t("android.home.mentor.keyReplace") else t("android.home.mentor.keyPlaceholder"),
            leadingIcon = GmIcons.icon("lock"),
            mono = key.isNotEmpty(),
            enabled = !busy,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.s3))
        Text(t("android.home.mentor.modelLabel"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text)
        Spacer(Modifier.height(Space.s1))
        GmTextField(
            model,
            { model = it },
            label = t("android.home.mentor.modelLabel"),
            placeholder = MentorKeyStore.DEFAULT_MODEL,
            mono = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            t("android.home.mentor.modelHint", "model" to MentorKeyStore.DEFAULT_MODEL),
            fontSize = FontSize.xs,
            color = c.textSubtle,
            modifier = Modifier.padding(top = Space.s1),
        )
        Spacer(Modifier.height(Space.s4))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Space.s2), verticalArrangement = Arrangement.spacedBy(Space.s2)) {
            GmButton(
                t("common.save"),
                {
                    run {
                        when (controller.save(key, model)) {
                            MentorSaveResult.Saved -> {
                                key = ""
                                status = controller.status()
                                model = status?.model.orEmpty()
                                toaster.show(i18n.t("android.home.mentor.savedToast"), ToastKind.Success)
                            }
                            MentorSaveResult.InvalidKey -> toaster.show(i18n.t("android.home.mentor.invalidKey"), ToastKind.Warning)
                            MentorSaveResult.Failed -> toaster.show(i18n.t("android.home.mentor.saveFailed"), ToastKind.Error)
                        }
                    }
                },
                kind = ButtonKind.Primary,
                icon = GmIcons.icon("check"),
                enabled = !busy && (key.isNotBlank() || (saved && model.trim() != status?.model.orEmpty())),
            )
            GmButton(
                t("android.home.mentor.test"),
                {
                    run {
                        val ok = runCatching { controller.test() }.getOrDefault(false)
                        if (ok) toaster.show(i18n.t("android.home.mentor.testOk"), ToastKind.Success)
                        else toaster.show(i18n.t("android.home.mentor.testFailed"), ToastKind.Error)
                    }
                },
                kind = ButtonKind.Secondary,
                icon = GmIcons.icon("send"),
                enabled = !busy && saved,
            )
            GmButton(
                t("android.home.mentor.remove"),
                { confirmRemove = true },
                kind = ButtonKind.Danger,
                icon = GmIcons.icon("trash"),
                enabled = !busy && saved,
            )
        }
    }

    if (confirmRemove) {
        ConfirmDialog(
            t("android.home.mentor.removeTitle"),
            t("android.home.mentor.removeMessage"),
            t("android.home.mentor.remove"),
            danger = true,
            onConfirm = {
                confirmRemove = false
                run {
                    controller.remove()
                    key = ""
                    model = ""
                    status = controller.status()
                    toaster.show(i18n.t("android.home.mentor.removedToast"), ToastKind.Success)
                }
            },
            onDismiss = { confirmRemove = false },
        )
    }
}
