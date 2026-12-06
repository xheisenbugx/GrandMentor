package io.github.xheisenbugx.grandmentor.ui.library

import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.ui.analysis.GameSummary
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

// Pure helpers of the Library page (web `pages/library.js`), unit tested.

const val PAGE_SIZE = 100
const val MAX_LOADED = 2000
const val MAX_PGN_BYTES = 4 * 1024 * 1024
const val MAX_TAGS = 12

/** Filters remembered while the app is open (web `remembered`). */
object LibraryFilters {
    var search = ""
    var outcome = "all"
    var botId = ""
    var favorite = false
    var sort = "newest"

    fun clear() {
        search = ""
        outcome = "all"
        botId = ""
        favorite = false
    }
}

val SORT_KEYS = listOf("newest", "oldest", "longest", "accuracy")

/** Outcome from the user's side: win / loss / draw / ongoing, or white / black for other games. */
fun gameOutcome(g: GameSummary): String {
    val r = g.result
    if (r == "1/2-1/2") return "draw"
    if (r != "1-0" && r != "0-1") return "ongoing"
    val uc = g.userColor
    if (uc != "white" && uc != "black") return if (r == "1-0") "white" else "black"
    return if ((r == "1-0") == (uc == "white")) "win" else "loss"
}

/** The user's accuracy in a game, or null. */
fun userAccuracy(g: GameSummary): Float? {
    val v = when (g.userColor) {
        "black" -> g.accuracyBlack
        "white" -> g.accuracyWhite
        else -> null
    }
    return v?.takeIf { it.isFinite() }
}

/** "You vs Martin" / "Anand vs Carlsen". */
fun gameTitle(g: GameSummary, bots: Map<String, Bot>, i18n: I18n): String {
    val uc = g.userColor
    if (uc == "white" || uc == "black") {
        val opp = if (uc == "white") g.black else g.white
        val bot = g.botId?.let { bots[it] }
        return i18n.t("library.gameTitle.you", "opponent" to (bot?.name?.takeIf { it.isNotEmpty() } ?: opp.ifEmpty { i18n.t("library.gameTitle.opponent") }))
    }
    return i18n.t(
        "library.gameTitle.players",
        "white" to g.white.ifEmpty { i18n.t("library.gameTitle.white") },
        "black" to g.black.ifEmpty { i18n.t("library.gameTitle.black") },
    )
}

fun fullMoves(g: GameSummary): Int = (g.moveCount + 1) / 2

/** Comma-separated tags: trimmed, no leading #, spaces → dashes, lower case, ≤ 24 chars, ≤ 12 tags. */
fun parseTags(text: String): List<String> {
    val out = ArrayList<String>()
    for (raw in text.split(',')) {
        val tag = raw.trim().replace(Regex("^#+"), "").replace(Regex("\\s+"), "-").lowercase(Locale.ROOT).take(24)
        if (tag.isNotEmpty() && tag !in out) out += tag
        if (out.size >= MAX_TAGS) break
    }
    return out
}

fun sortComparator(key: String): Comparator<GameSummary> = when (key) {
    "oldest" -> compareBy<GameSummary> { it.createdAt }.thenBy { it.id }
    "longest" -> compareByDescending { it.moveCount }
    "accuracy" -> compareByDescending { userAccuracy(it) ?: -1f }
    else -> compareByDescending<GameSummary> { it.createdAt }.thenByDescending { it.id }
}

/** Games shown for the outcome filter and sort (web `visibleGames`). */
fun visibleGames(games: List<GameSummary>, outcome: String, sort: String): List<GameSummary> {
    val list = if (outcome == "all") games else games.filter { gameOutcome(it) == outcome }
    return list.sortedWith(sortComparator(sort))
}

/** `/api/games` query (web `qs`: empty values left out). */
fun gamesQuery(search: String, botId: String, favorite: Boolean, offset: Int): String {
    val q = StringBuilder("/api/games?")
    if (search.isNotEmpty()) q.append("search=").append(android.net.Uri.encode(search)).append('&')
    if (botId.isNotEmpty()) q.append("bot_id=").append(android.net.Uri.encode(botId)).append('&')
    if (favorite) q.append("favorite=true&")
    q.append("limit=").append(PAGE_SIZE).append("&offset=").append(offset)
    return q.toString()
}

fun parseInstant(s: String): Instant? = runCatching { Instant.parse(s) }.getOrNull()
    ?: runCatching { Instant.parse(s.trim().replace(' ', 'T') + if (s.endsWith("Z")) "" else "Z") }.getOrNull()

/** "Mar 3, 2026" in [locale]. */
fun formatGameDate(created: String, locale: Locale): String {
    val i = parseInstant(created) ?: return ""
    return runCatching {
        android.icu.text.DateFormat.getInstanceForSkeleton("yMMMd", locale).format(java.util.Date.from(i))
    }.getOrDefault(i.atZone(ZoneId.systemDefault()).toLocalDate().toString())
}

/** "5 minutes ago" / "yesterday" / "Mar 3" (web `formatRelativeIntl`). */
fun formatRelative(created: String, i18n: I18n, locale: Locale, now: Instant = Instant.now()): String {
    val i = parseInstant(created) ?: return ""
    val diff = (now.toEpochMilli() - i.toEpochMilli()) / 1000.0
    if (diff < 45) return i18n.t("library.time.justNow")
    return runCatching {
        val f = android.icu.text.RelativeDateTimeFormatter.getInstance(locale)
        val past = android.icu.text.RelativeDateTimeFormatter.Direction.LAST
        when {
            diff < 3600 -> f.format(maxOf(1, (diff / 60).roundToInt()).toDouble(), past, android.icu.text.RelativeDateTimeFormatter.RelativeUnit.MINUTES)
            diff < 86400 -> f.format((diff / 3600).roundToInt().toDouble(), past, android.icu.text.RelativeDateTimeFormatter.RelativeUnit.HOURS)
            diff < 604800 -> {
                val days = maxOf(1, (diff / 86400).roundToInt())
                if (days == 1) f.format(past, android.icu.text.RelativeDateTimeFormatter.AbsoluteUnit.DAY)
                else f.format(days.toDouble(), past, android.icu.text.RelativeDateTimeFormatter.RelativeUnit.DAYS)
            }
            else -> {
                val sameYear = i.atZone(ZoneId.systemDefault()).year == now.atZone(ZoneId.systemDefault()).year
                android.icu.text.DateFormat.getInstanceForSkeleton(if (sameYear) "MMMd" else "yMMMd", locale).format(java.util.Date.from(i))
            }
        }
    }.getOrDefault(formatGameDate(created, locale))
}
