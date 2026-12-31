package io.github.xheisenbugx.grandmentor.ui.nav

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.R
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/** Width at which the sidebar replaces the bottom tab bar (the web's 860px breakpoint). */
val SidebarBreakpoint: Dp = 860.dp

// Scoped to the current entry so an outgoing screen cannot hide the next screen's navigation.
private val LocalHideNavigation = staticCompositionLocalOf<MutableState<Boolean>?> { null }

@Composable
internal fun HideAppNavigation() {
    val hidden = LocalHideNavigation.current ?: return
    DisposableEffect(hidden) {
        hidden.value = true
        onDispose { hidden.value = false }
    }
}

/** Page content for a matched route. Provided by the app (see `ui/Screens.kt`). */
typealias ScreenContent = @Composable (match: Match, route: Route) -> Unit

/**
 * The app frame: sidebar on wide screens, bottom tab bar + "More" on phones (web/js/app.js), one
 * screen at a time with a light cross-fade. Each back-stack entry keeps its saveable state.
 */
@Composable
fun AppShell(nav: Navigator, screen: ScreenContent) {
    val c = gm
    val holder = rememberSaveableStateHolder()
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }
    // Drop the saved state of entries that left the back stack, so it does not pile up in the
    // activity's saved state over a long session.
    val liveIds = nav.stack.map { it.id }
    val seenIds = remember { mutableSetOf<Long>() }
    SideEffect {
        val live = liveIds.toSet()
        seenIds.filter { it !in live }.forEach { holder.removeState(it) }
        seenIds.retainAll(live)
        seenIds.addAll(live)
    }
    CompositionLocalProvider(LocalNavigator provides nav) {
        BoxWithConstraints(Modifier.fillMaxSize().background(c.bg)) {
            val wide = maxWidth >= SidebarBreakpoint
            // Use the full window here. Measuring after removing the sidebar can flip the
            // page's layout breakpoint and cause navigation to appear and disappear.
            val phone = minOf(maxWidth, maxHeight) < 560.dp
            val route = nav.current
            val hidden = remember(route.id) { mutableStateOf(false) }
            val m = match(route)
            val activeNav = m?.nav ?: ""
            Row(Modifier.fillMaxSize()) {
                if (wide && !hidden.value) Sidebar(activeNav) { nav.tab(it) }
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = route,
                            transitionSpec = {
                                (fadeIn(tween(160)) + slideInHorizontally(tween(200)) { it / 24 }) togetherWith fadeOut(tween(90))
                            },
                            contentKey = { it.id },
                            label = "screen",
                        ) { r ->
                            holder.SaveableStateProvider(r.id) {
                                val mm = match(r)
                                CompositionLocalProvider(LocalHideNavigation provides hidden.takeIf { phone && r.id == route.id }) {
                                    if (mm == null) NotFound(r) else screen(mm, r)
                                }
                            }
                        }
                    }
                    if (!wide && !hidden.value) BottomBar(activeNav) { nav.tab(it) }
                }
            }
        }
    }
}

@Composable
private fun Sidebar(active: String, onGo: (String) -> Unit) {
    val c = gm
    Column(
        Modifier
            .fillMaxHeight()
            .background(c.bgElev)
            .drawBehind { drawRect(c.divider, Offset(size.width - 1.dp.toPx(), 0f), Size(1.dp.toPx(), size.height)) }
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
            // 228 dp of content plus the inset (a display cutout on a landscape phone), so the
            // cutout never squeezes the wordmark and the labels.
            .width(228.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Space.s3, vertical = Space.s4),
    ) {
        Row(
            Modifier
                .clip(RoundedCornerShape(Radius.md))
                .clickable(role = Role.Button) { onGo("/") }
                .semantics(mergeDescendants = true) {}
                .padding(start = Space.s2, end = Space.s2, top = Space.s1, bottom = Space.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(R.drawable.brand_mark), null, Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(Space.s3))
            Text(
                buildAnnotatedString {
                    append("Grand")
                    withStyle(SpanStyle(color = c.primaryText)) { append("Mentor") }
                },
                fontWeight = FontWeight.Black,
                color = c.text,
                fontSize = FontSize.lg,
                maxLines = 1,
            )
        }
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            for (item in NAV.filter { it.section == null }) SideItem(item, item.key == active, onGo)
            Text(
                t("nav.you").uppercase(),
                fontSize = FontSize.xs,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.08.sp * 12,
                color = c.textSubtle,
                modifier = Modifier.padding(start = Space.s3, top = Space.s4, bottom = Space.s1),
            )
            for (item in NAV.filter { it.section == "you" }) SideItem(item, item.key == active, onGo)
        }
    }
}

@Composable
private fun SideItem(item: NavItem, active: Boolean, onGo: (String) -> Unit) {
    val c = gm
    val primary = c.primary
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .drawBehind {
                if (active) drawRoundRect(primary, Offset(-12.dp.toPx(), 8.dp.toPx()), Size(4.dp.toPx(), size.height - 16.dp.toPx()), CornerRadius(4.dp.toPx()))
            }
            .clip(RoundedCornerShape(Radius.md))
            .background(if (active) c.primarySoft else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Tab) { onGo(item.path) }
            .semantics { selected = active }
            .padding(horizontal = Space.s3, vertical = Space.s2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(GmIcons.byName(item.icon) ?: GmIcons.fallback, null, tint = if (active) c.primaryText else c.textMuted, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Space.s3))
        Text(t("nav.${item.key}"), fontWeight = FontWeight.SemiBold, fontSize = FontSize.md, color = if (active) c.text else c.textMuted)
    }
}

@Composable
private fun BottomBar(active: String, onGo: (String) -> Unit) {
    val c = gm
    val primary = NAV.filter { it.primary }
    val moreActive = primary.none { it.key == active }
    Column(Modifier.fillMaxWidth().background(c.bgElev)) {
        HorizontalDivider(color = c.divider, thickness = 1.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .height(64.dp)
                .selectableGroup(),
        ) {
            for (item in primary) TabItem(t("nav.${item.key}"), item.icon, item.key == active, Modifier.weight(1f)) { onGo(item.path) }
            TabItem(t("nav.more"), "more", moreActive, Modifier.weight(1f)) { onGo("/more") }
        }
    }
}

@Composable
private fun TabItem(label: String, icon: String, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = gm
    val color = if (active) c.primaryText else c.textSubtle
    Column(
        modifier
            .fillMaxHeight()
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = active },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            GmIcons.byName(icon) ?: GmIcons.fallback,
            null,
            tint = color,
            modifier = Modifier.size(22.dp).graphicsLayer {
                if (active) {
                    translationY = -1.dp.toPx()
                    scaleX = 1.06f
                    scaleY = 1.06f
                }
            },
        )
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
    }
}

/** Phone "More": the secondary destinations as tiles (the web's more-sheet grid). */
@Composable
fun MoreScreen() {
    val c = gm
    val nav = LocalNavigator.current
    val items = NAV.filter { !it.primary }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(Space.s4),
        horizontalArrangement = Arrangement.spacedBy(Space.s2),
        verticalArrangement = Arrangement.spacedBy(Space.s2),
    ) {
        items(items, key = { it.key }) { item ->
            Column(
                Modifier
                    .heightIn(min = 76.dp)
                    .clip(RoundedCornerShape(Radius.md))
                    .background(c.surface)
                    .clickable(role = Role.Button) { nav.tab(item.path) }
                    .padding(Space.s3),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(GmIcons.byName(item.icon) ?: GmIcons.fallback, null, tint = c.textMuted, modifier = Modifier.size(22.dp))
                Spacer(Modifier.height(Space.s1))
                Text(t("nav.${item.key}"), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1)
            }
        }
    }
}

@Composable
private fun NotFound(route: Route) {
    val c = gm
    val nav = LocalNavigator.current
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)).padding(Space.s6),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(t("nav.notFound.title"), fontSize = FontSize.x2l, fontWeight = FontWeight.Black, color = c.text)
        Spacer(Modifier.height(Space.s2))
        Text(t("nav.notFound.text", "path" to route.path), color = c.textMuted, fontSize = FontSize.md)
        Spacer(Modifier.height(Space.s4))
        io.github.xheisenbugx.grandmentor.ui.components.GmButton(t("nav.goHome"), { nav.go("/") }, kind = io.github.xheisenbugx.grandmentor.ui.components.ButtonKind.Primary)
    }
}
