package io.github.xheisenbugx.grandmentor.core

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A raw `/api` response. */
data class ApiResponse(val status: Int, val body: String) {
    val ok: Boolean get() = status in 200..299
}

/** A non-2xx reply. [message] is the server's (already localized) `error` text. */
class ApiException(val status: Int, override val message: String) : Exception(message)

/** Shared JSON settings: the API adds fields over time, so unknown keys are ignored. */
val GmJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
    coerceInputValues = true
}

/**
 * The GrandMentor HTTP API (docs/CONTRACT.md), served in-process. The same paths, bodies and
 * errors as the web app, so screens port one-to-one.
 */
interface Api {
    suspend fun call(method: String, path: String, body: String? = null): ApiResponse
}

/** Decodes a 2xx body as [T]; throws [ApiException] otherwise. */
suspend inline fun <reified T> Api.get(path: String): T = decode(call("GET", path))

suspend inline fun <reified B, reified T> Api.post(path: String, body: B): T =
    decode(call("POST", path, GmJson.encodeToString(body)))

suspend inline fun <reified B, reified T> Api.put(path: String, body: B): T =
    decode(call("PUT", path, GmJson.encodeToString(body)))

inline fun <reified T> decode(r: ApiResponse): T {
    if (!r.ok) throw ApiException(r.status, errorText(r))
    return GmJson.decodeFromString(r.body)
}

/** The `error` field of an error body, or the raw body / status when it is not JSON. */
fun errorText(r: ApiResponse): String = runCatching {
    GmJson.parseToJsonElement(r.body).jsonObject["error"]?.jsonPrimitive?.contentOrNull
}.getOrNull() ?: r.body.ifBlank { "HTTP ${r.status}" }

/** Splits the bridge's `"<status>\n<body>"` reply. */
fun parseReply(raw: String): ApiResponse {
    val nl = raw.indexOf('\n')
    if (nl < 0) return ApiResponse(raw.trim().toIntOrNull() ?: 500, "")
    return ApiResponse(raw.substring(0, nl).trim().toIntOrNull() ?: 500, raw.substring(nl + 1))
}

/** [Api] over the JNI bridge. [lang] is read per call so a language switch applies at once. */
class NativeApi(
    private val lang: () -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val transport: (String, String, String, String?) -> String = Native::request,
) : Api {
    override suspend fun call(method: String, path: String, body: String?): ApiResponse =
        withContext(io) { parseReply(transport(method, path, lang(), body)) }
}

/** Typed view of `/api/health`. */
@kotlinx.serialization.Serializable
data class Health(
    val ok: Boolean = false,
    val version: String = "",
    @kotlinx.serialization.SerialName("llm_enabled") val llmEnabled: Boolean = false,
    val engines: Int = 0,
    val content: JsonObject? = null,
)
