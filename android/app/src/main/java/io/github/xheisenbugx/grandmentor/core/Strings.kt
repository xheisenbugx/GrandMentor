package io.github.xheisenbugx.grandmentor.core

import android.content.res.AssetManager
import android.icu.text.PluralRules
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Loads the bundled web catalogs (assets/i18n/<lang>.json) and builds [I18n] instances. */
class Strings(private val assets: AssetManager) {
    private val catalogs = ConcurrentHashMap<Language, Catalog>()

    fun catalog(lang: Language): Catalog = catalogs.getOrPut(lang) {
        assets.open("i18n/${lang.code}.json").bufferedReader().use { Catalog.parse(it.readText()) }
    }

    fun i18n(lang: Language): I18n {
        val rules = PluralRules.forLocale(Locale.forLanguageTag(lang.locale))
        return I18n(lang, catalog(lang), catalog(Language.En)) { n -> rules.select(n) }
    }
}
