package io.github.xheisenbugx.grandmentor.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.xheisenbugx.grandmentor.ui.FixedPage
import io.github.xheisenbugx.grandmentor.ui.theme.Space

/** Board area metrics handed to the slots of [BoardPageLayout]. */
data class BoardMetrics(val wide: Boolean, val boardSize: Dp)

/**
 * Side-by-side layout from this content width (landscape tablets and phones). A landscape phone
 * (914dp window) shows the sidebar and a display cutout, which leave the page only ~630dp.
 */
fun isWideLayout(width: Dp, height: Dp): Boolean = (width >= 560.dp && width > height) || width >= 1000.dp

/**
 * The web's `.game-layout` for board screens. Wide: board column (bar, eval bar + board, bar) and
 * a side panel of [panelWidth] (`--panel-w`) with the [toolbar] under it. Narrow (phones): the
 * board spans the width under a horizontal eval bar, the panel fills the rest of the height and
 * the toolbar stays at the bottom, like the web's sticky narrow toolbar. The board shrinks when
 * the screen is short so the panel keeps [minPanel] of height. With [narrowScroll] the narrow page
 * scrolls as a whole instead (board full width, panel at its natural height, like the web's
 * narrow review page) and only the toolbar stays fixed; the panel then gets unbounded height.
 */
@Composable
fun BoardPageLayout(
    showEval: Boolean,
    evalBar: @Composable (Modifier, Boolean) -> Unit,
    top: @Composable (BoardMetrics) -> Unit,
    board: @Composable (Modifier, BoardMetrics) -> Unit,
    bottom: @Composable (BoardMetrics) -> Unit,
    panel: @Composable ColumnScope.(BoardMetrics) -> Unit,
    toolbar: @Composable (BoardMetrics) -> Unit,
    panelWidth: Dp = 400.dp,
    barHeight: Dp = 44.dp,
    minPanel: Dp = 210.dp,
    narrowScroll: Boolean = false,
) {
    FixedPage {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = isWideLayout(maxWidth, maxHeight)
            if (wide) {
                val pad = Space.s4
                val evalW = if (showEval) 22.dp else 0.dp
                val gap = if (showEval) 6.dp else 0.dp
                val panelW = minOf(panelWidth, maxWidth * 0.42f)
                val byHeight = maxHeight - pad * 2 - barHeight * 2 - Space.s2 * 2
                val byWidth = maxWidth - pad * 2 - Space.s6 - panelW - evalW - gap
                val size = minOf(byHeight, byWidth).coerceAtLeast(220.dp)
                val m = BoardMetrics(true, size)
                Row(
                    Modifier.fillMaxSize().padding(pad),
                    horizontalArrangement = Arrangement.spacedBy(Space.s6, Alignment.CenterHorizontally),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                        Box(Modifier.width(size + evalW + gap).height(barHeight), contentAlignment = Alignment.CenterStart) { top(m) }
                        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                            if (showEval) evalBar(Modifier.width(evalW).height(size), false)
                            board(Modifier.size(size), m)
                        }
                        Box(Modifier.width(size + evalW + gap).height(barHeight), contentAlignment = Alignment.CenterStart) { bottom(m) }
                    }
                    Column(Modifier.width(panelW).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(Space.s3)) {
                        panel(m)
                        toolbar(m)
                    }
                }
            } else if (narrowScroll) {
                val evalH = if (showEval) 12.dp else 0.dp
                val size = maxWidth
                val m = BoardMetrics(false, size)
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        Box(Modifier.fillMaxWidth().height(barHeight).padding(horizontal = Space.s3), contentAlignment = Alignment.CenterStart) { top(m) }
                        if (showEval) {
                            evalBar(Modifier.width(size).height(evalH), true)
                            Spacer(Modifier.height(2.dp))
                        }
                        board(Modifier.size(size), m)
                        Box(Modifier.fillMaxWidth().height(barHeight).padding(horizontal = Space.s3), contentAlignment = Alignment.CenterStart) { bottom(m) }
                        Column(Modifier.fillMaxWidth().padding(start = Space.s2, end = Space.s2, bottom = Space.s2)) { panel(m) }
                    }
                    Box(Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s2)) { toolbar(m) }
                }
            } else {
                val evalH = if (showEval) 12.dp else 0.dp
                val chrome = barHeight * 2 + evalH + Space.s2 * 3 + 56.dp
                val size = minOf(maxWidth, maxHeight - chrome - minPanel).coerceAtLeast(200.dp)
                val m = BoardMetrics(false, size)
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(barHeight).padding(horizontal = Space.s3), contentAlignment = Alignment.CenterStart) { top(m) }
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (showEval) {
                            evalBar(Modifier.width(size).height(evalH), true)
                            Spacer(Modifier.height(2.dp))
                        }
                        board(Modifier.size(size), m)
                    }
                    Box(Modifier.fillMaxWidth().height(barHeight).padding(horizontal = Space.s3), contentAlignment = Alignment.CenterStart) { bottom(m) }
                    Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Space.s2)) { panel(m) }
                    Box(Modifier.fillMaxWidth().padding(horizontal = Space.s2, vertical = Space.s2)) { toolbar(m) }
                }
            }
        }
    }
}
