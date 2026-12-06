package io.github.xheisenbugx.grandmentor.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Every literal `t("key")` in the app exists in the English strings (a missing key shows raw). */
class StringKeysTest {
    @Test fun literalKeysExist() {
        val en = File("build/generated/gm/assets/i18n/en.json")
        assumeTrue("run :app:gmAssets first", en.exists())
        val keys = Json.parseToJsonElement(en.readText()).jsonObject.keys
        val call = Regex("""\bt\(\s*"([A-Za-z0-9_.]+)"""")
        val missing = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            call.findAll(f.readText()).map { it.groupValues[1] }.filter { it !in keys }.map { "${f.name}: $it" }
        }.toList()
        assertTrue("missing string keys:\n" + missing.joinToString("\n"), missing.isEmpty())
    }

    /** List strings (web arrays) read whole through lines(), and line by line as key.N. */
    @Test fun listStringsKeepAllForms() {
        val en = File("build/generated/gm/assets/i18n/en.json")
        assumeTrue("run :app:gmAssets first", en.exists())
        val cat = Catalog.parse(en.readText())
        val i18n = I18n(Language.En, cat, cat, I18n.EnglishPlurals)
        val steps = i18n.lines("review.loading.steps")
        assertTrue("expected several lines, got $steps", steps.size > 1)
        assertEquals(steps[0], i18n.t("review.loading.steps.0"))
        assertEquals(steps.size, generateSequence(0) { it + 1 }.takeWhile { i18n.has("review.loading.steps.$it") }.count())
    }
}
