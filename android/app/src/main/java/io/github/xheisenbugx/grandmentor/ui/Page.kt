package io.github.xheisenbugx.grandmentor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.ui.nav.SidebarBreakpoint
import io.github.xheisenbugx.grandmentor.ui.theme.Space

/** `--page-pad`: 24dp, 16dp below the 860 breakpoint. */
@Composable
fun pagePad(width: Dp): Dp = if (width < SidebarBreakpoint) Space.s4 else Space.s6

/**
 * A scrolling page (the web's `.main > .page`): status-bar inset, page padding, content capped
 * at 1240dp and centred.
 */
@Composable
fun ScrollPage(modifier: Modifier = Modifier, maxWidth: Dp = 1240.dp, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val pad = pagePad(this.maxWidth)
        Column(
            Modifier
                .fillMaxSize()
                // Inset first: content scrolls under nothing (the status bar stays clear).
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(start = pad, end = pad, top = pad, bottom = pad + Space.s6)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = maxWidth).fillMaxWidth(), content = content)
        }
    }
}

/** A full-bleed page that handles its own scrolling (game screens). */
@Composable
fun FixedPage(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) { content() }
}
