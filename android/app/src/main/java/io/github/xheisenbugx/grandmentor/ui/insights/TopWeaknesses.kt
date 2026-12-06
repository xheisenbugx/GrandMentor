package io.github.xheisenbugx.grandmentor.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.xheisenbugx.grandmentor.LocalServices
import io.github.xheisenbugx.grandmentor.ui.components.ButtonKind
import io.github.xheisenbugx.grandmentor.ui.components.ButtonSize
import io.github.xheisenbugx.grandmentor.ui.components.CardTitle
import io.github.xheisenbugx.grandmentor.ui.components.GmButton
import io.github.xheisenbugx.grandmentor.ui.components.GmCard
import io.github.xheisenbugx.grandmentor.ui.home.Settled
import io.github.xheisenbugx.grandmentor.ui.home.Skeleton
import io.github.xheisenbugx.grandmentor.ui.home.settle
import io.github.xheisenbugx.grandmentor.ui.icons.GmIcons
import io.github.xheisenbugx.grandmentor.ui.nav.LocalNavigator
import io.github.xheisenbugx.grandmentor.ui.t
import io.github.xheisenbugx.grandmentor.ui.theme.FontSize
import io.github.xheisenbugx.grandmentor.ui.theme.Radius
import io.github.xheisenbugx.grandmentor.ui.theme.Space
import io.github.xheisenbugx.grandmentor.ui.theme.gm

/** insights.js `topWeaknessesCard()` for the Profile page: loads `/api/insights`; hidden on error. */
@Composable
fun TopWeaknessesCard(modifier: Modifier = Modifier) {
    val api = LocalServices.current.api
    val state by produceState<Settled<Insights>?>(null) { value = api.settle<Insights>("/api/insights") }
    val s = state
    if (s is Settled.Err) return
    TopWeaknessesContent(s?.valueOrNull, loading = s == null, modifier = modifier)
}

/** The card body: skeleton while [loading], the "on the way" note until ready, else up to 3 rows. */
@Composable
fun TopWeaknessesContent(d: Insights?, loading: Boolean, modifier: Modifier = Modifier) {
    val c = gm
    val nav = LocalNavigator.current
    GmCard(modifier.fillMaxWidth()) {
        CardTitle(t("insights.profile.title"), GmIcons.icon("chart")) {
            GmButton(t("insights.profile.all"), { nav.go("#/insights") }, kind = ButtonKind.Ghost, size = ButtonSize.Small, icon = GmIcons.icon("chevron-right"))
        }
        when {
            loading || d == null -> Column(verticalArrangement = Arrangement.spacedBy(Space.s2)) {
                Skeleton(Modifier.fillMaxWidth().height(12.dp))
                Skeleton(Modifier.fillMaxWidth(0.7f).height(12.dp))
            }
            !d.ready -> {
                val min = d.minOrDefault
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.s3)) {
                    Text("🔍", fontSize = 28.sp, modifier = Modifier.clearAndSetSemantics {})
                    Column(Modifier.weight(1f)) {
                        Text(t("insights.empty.title"), fontWeight = FontWeight.SemiBold, color = c.text)
                        Text(t("insights.empty.progress", "count" to minOf(d.gamesAnalyzed, min), "min" to min), fontSize = FontSize.sm, color = c.textMuted)
                    }
                }
            }
            d.weaknesses.isEmpty() -> Text(t("insights.weak.noneText"), fontSize = FontSize.sm, color = c.textMuted)
            else -> BoxWithConstraints(Modifier.fillMaxWidth()) {
                val showDrill = maxWidth >= 480.dp
                Column(verticalArrangement = Arrangement.spacedBy(Space.s1)) {
                    d.weaknesses.take(3).forEachIndexed { i, w ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radius.md))
                                .clickable(role = Role.Button) { nav.go(w.drill?.href?.takeIf { it.isNotBlank() } ?: "#/insights") }
                                .padding(Space.s2),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Space.s3),
                        ) {
                            Box(
                                Modifier.size(26.dp).clip(CircleShape).background(if (i == 0) c.dangerSoft else c.surface3),
                                contentAlignment = Alignment.Center,
                            ) { Text("${i + 1}", fontWeight = FontWeight.Black, fontSize = FontSize.xs, color = if (i == 0) c.dangerText else c.text) }
                            Column(Modifier.weight(1f)) {
                                Text(w.title, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    t("insights.weak.evidence", "count" to w.count, "games" to t("insights.weak.games", "count" to w.games)),
                                    fontSize = FontSize.xs, color = c.textSubtle,
                                )
                            }
                            if (showDrill) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        w.drill?.label.orEmpty(), fontSize = FontSize.sm, fontWeight = FontWeight.SemiBold, color = c.link,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 220.dp),
                                    )
                                    Icon(GmIcons.icon("chevron-right"), null, tint = c.link, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
