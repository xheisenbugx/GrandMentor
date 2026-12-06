package io.github.xheisenbugx.grandmentor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language

/** The active translations. Screens call [t]; a language switch recomposes everything. */
val LocalI18n = staticCompositionLocalOf {
    I18n(Language.En, Catalog(emptyMap()), Catalog(emptyMap()), I18n.EnglishPlurals)
}

@Composable
@ReadOnlyComposable
fun t(key: String, vararg params: Pair<String, Any?>): String = LocalI18n.current.t(key, *params)
