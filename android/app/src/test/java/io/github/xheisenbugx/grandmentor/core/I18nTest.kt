package io.github.xheisenbugx.grandmentor.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class I18nTest {
    private val en = Catalog.parse(
        """
        {
          "play.hint": "Hint",
          "play.only": "English only",
          "home.greeting": "Hi {name}!",
          "library.gamesCount": {"one": "{count} game", "other": "{count} games"},
          "puzzles.streak": {"zero": "No streak", "one": "{count} day", "other": "{count} days"},
          "tips.list": ["First {n}", "Second"],
          "nested.object": {"a": "not a plural"}
        }
        """.trimIndent(),
    )
    private val es = Catalog.parse("""{"play.hint": "Pista", "library.gamesCount": {"one": "{count} partida", "other": "{count} partidas"}}""")

    private fun i18n(active: Catalog = es) = I18n(Language.Es, active, en, I18n.EnglishPlurals)

    @Test fun activeLanguageThenEnglishThenKey() {
        assertEquals("Pista", i18n().t("play.hint"))
        assertEquals("English only", i18n().t("play.only"))
        assertEquals("missing.key", i18n().t("missing.key"))
        assertTrue(i18n().has("play.only"))
        assertFalse(i18n().has("missing.key"))
    }

    @Test fun placeholders() {
        assertEquals("Hi Ana!", i18n().t("home.greeting", "name" to "Ana"))
        // Unknown or null params stay as written, like the web.
        assertEquals("Hi {name}!", i18n().t("home.greeting"))
        assertEquals("Hi {name}!", i18n().t("home.greeting", "name" to null))
    }

    @Test fun plurals() {
        assertEquals("1 partida", i18n().t("library.gamesCount", "count" to 1))
        assertEquals("3 partidas", i18n().t("library.gamesCount", "count" to 3))
        assertEquals("0 partidas", i18n().t("library.gamesCount", "count" to 0))
        // `zero` is used only when the entry defines it.
        assertEquals("No streak", i18n().t("puzzles.streak", "count" to 0))
        assertEquals("2 days", i18n().t("puzzles.streak", "count" to 2))
        // Like the web: a missing count selects the form for 0 but leaves {count} as written.
        assertEquals("{count} partidas", i18n().t("library.gamesCount"))
        // Doubles print like JS numbers.
        assertEquals("2 partidas", i18n().t("library.gamesCount", "count" to 2.0))
    }

    @Test fun lines() {
        assertEquals(listOf("First 1", "Second"), i18n().lines("tips.list", "n" to 1))
        assertEquals(listOf("Pista"), i18n().lines("play.hint"))
    }

    @Test fun nonPluralObjectsAreNotEntries() {
        assertFalse(en.has("nested.object"))
    }

    @Test fun languageFromSystem() {
        assertEquals(Language.Es, Language.fromSystem(listOf("es-MX", "en-US")))
        assertEquals(Language.Pt, Language.fromSystem(listOf("ja-JP", "pt_BR")))
        assertEquals(Language.En, Language.fromSystem(listOf("ja-JP")))
        assertEquals(Language.En, Language.fromSystem(emptyList()))
    }
}
