package io.github.xheisenbugx.grandmentor.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/** A UI language (web/js/languages.js). */
enum class Language(val code: String, val nativeName: String, val locale: String) {
    En("en", "English", "en-US"),
    Es("es", "Español", "es-ES"),
    Pt("pt", "Português", "pt-BR"),
    Fr("fr", "Français", "fr-FR"),
    De("de", "Deutsch", "de-DE"),
    ;

    companion object {
        val Default = En

        fun of(code: String?): Language? = entries.firstOrNull { it.code == code }

        /** The first supported language among the device's preferred ones, else English. */
        fun fromSystem(tags: List<String>): Language =
            tags.firstNotNullOfOrNull { of(it.substringBefore('-').substringBefore('_').lowercase()) } ?: Default
    }
}

/** One catalog entry: plain text, a plural set (`{one, other, ...}`) or a list of lines. */
sealed interface Msg {
    data class Text(val text: String) : Msg
    data class Plural(val forms: Map<String, String>) : Msg
    data class Lines(val lines: List<String>) : Msg
}

/** A flat `namespace.key → message` catalog, as written by tools/android/export-locales.mjs. */
class Catalog(private val entries: Map<String, Msg>) {
    val size: Int get() = entries.size
    operator fun get(key: String): Msg? = entries[key]
    fun has(key: String): Boolean = key in entries

    companion object {
        private val PLURAL_KEYS = setOf("zero", "one", "two", "few", "many", "other")

        fun parse(json: String): Catalog {
            val root = GmJson.parseToJsonElement(json).jsonObject
            val out = HashMap<String, Msg>(root.size * 2)
            for ((k, v) in root) {
                out[k] = when (v) {
                    is JsonPrimitive -> Msg.Text(v.contentOrNull ?: "")
                    is JsonArray -> Msg.Lines(v.map { (it as? JsonPrimitive)?.contentOrNull ?: it.toString() })
                    is JsonObject -> if (v.keys.all { it in PLURAL_KEYS } && "other" in v) {
                        Msg.Plural(v.mapValues { (it.value as? JsonPrimitive)?.contentOrNull ?: "" })
                    } else {
                        continue
                    }
                }
            }
            return Catalog(out)
        }
    }
}

/** CLDR plural category for a number (`"one"`, `"other"`, ...), per language. */
fun interface PluralSelector {
    fun select(n: Double): String
}

/**
 * `t()` with the web's semantics (web/js/i18n.js): active language first, English fallback,
 * the key itself when unknown; `count` picks the plural form (`zero` only when defined);
 * `{name}` placeholders are replaced and unknown ones left as is.
 */
class I18n(
    val language: Language,
    private val active: Catalog,
    private val english: Catalog,
    private val plurals: PluralSelector,
) {
    private fun lookup(key: String): Msg? = active[key] ?: english[key]

    fun has(key: String): Boolean = active.has(key) || english.has(key)

    fun t(key: String, vararg params: Pair<String, Any?>): String = t(key, params.toMap())

    fun t(key: String, params: Map<String, Any?>): String = when (val m = resolve(key, params)) {
        null -> key
        is Msg.Text -> interpolate(m.text, params)
        is Msg.Lines -> m.lines.joinToString("\n") { interpolate(it, params) }
        is Msg.Plural -> key // resolve() never returns a plural set
    }

    /** A message that is a list of lines (tips, steps), interpolated; a plain message gives one line. */
    fun lines(key: String, vararg params: Pair<String, Any?>): List<String> {
        val p = params.toMap()
        return when (val m = resolve(key, p)) {
            null -> listOf(key)
            is Msg.Lines -> m.lines.map { interpolate(it, p) }
            is Msg.Text -> listOf(interpolate(m.text, p))
            is Msg.Plural -> listOf(key)
        }
    }

    private fun resolve(key: String, params: Map<String, Any?>): Msg? {
        val m = lookup(key) ?: return null
        if (m !is Msg.Plural) return m
        val n = when (val c = params["count"]) {
            is Number -> c.toDouble()
            is String -> c.toDoubleOrNull() ?: 0.0
            else -> 0.0
        }
        val form = if (n == 0.0 && "zero" in m.forms) "zero" else plurals.select(n)
        return Msg.Text(m.forms[form] ?: m.forms["other"] ?: "")
    }

    companion object {
        private val PLACEHOLDER = Regex("""\{(\w+)\}""") // ICU (Android) needs the closing brace escaped

        fun interpolate(s: String, params: Map<String, Any?>): String {
            if (params.isEmpty() || '{' !in s) return s
            return PLACEHOLDER.replace(s) { mr -> params[mr.groupValues[1]]?.let(::display) ?: mr.value }
        }

        /** Like JS `String(x)`: whole doubles print without ".0". */
        private fun display(v: Any): String = when (v) {
            is Double -> if (v % 1.0 == 0.0 && v.isFinite() && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString()
            is Float -> display(v.toDouble())
            else -> v.toString()
        }

        /** English-only rules, for tests and as a last resort. */
        val EnglishPlurals = PluralSelector { n -> if (n == 1.0) "one" else "other" }
    }
}
