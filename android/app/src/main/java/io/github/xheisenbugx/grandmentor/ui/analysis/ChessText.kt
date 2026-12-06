package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.chess.Game
import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.ui.game.formatSan

// Text helpers shared by Analysis, Review and Editor (web analysis.js / review.js helpers).
// Chess rules always come from [Rules] (native); this file only reads and writes text.

/** `"e2e4"` → `("e2", "e4")`, or null. */
fun uciSquares(uci: String?): Pair<String, String>? =
    if (uci == null || uci.length < 4) null else uci.substring(0, 2) to uci.substring(2, 4)

/** Absolute half-move index of a FEN (0 = white to move on move 1). */
fun fenPly(fen: String): Int {
    val parts = fen.trim().split(Regex("\\s+"))
    val full = maxOf(1, parts.getOrNull(5)?.toIntOrNull() ?: 1)
    return (full - 1) * 2 + if (parts.getOrNull(1) == "b") 1 else 0
}

/** A SAN line with move numbers, starting at absolute ply [ply0] (web `numberedLine`). */
fun numberedLine(sans: List<String>, ply0: Int, notation: String = "san", max: Int = 12): String {
    val out = ArrayList<String>()
    for (i in 0 until minOf(sans.size, max)) {
        val p = ply0 + i
        val no = p / 2 + 1
        if (p % 2 == 0) out += "$no." else if (i == 0) out += "$no…"
        out += formatSan(sans[i], notation)
    }
    if (sans.size > max) out += "…"
    return out.joinToString(" ")
}

/** "12." / "12…" label of the move played at absolute ply [abs] (0-based half-move index). */
fun moveNumberLabel(abs: Int): String = "${abs / 2 + 1}${if (abs % 2 == 0) "." else "…"}"

/** Completes a 4- or 5-field FEN with the clocks (web `normalizeFen`). */
fun normalizeFen(fen: String): String {
    val parts = fen.trim().split(Regex("\\s+")).toMutableList()
    if (parts.size == 4) parts += listOf("0", "1")
    if (parts.size == 5) parts += "1"
    return parts.joinToString(" ")
}

/** First four FEN fields (a position key without clocks). */
fun fenKey(fen: String): String = fen.trim().split(Regex("\\s+")).take(4).joinToString(" ")

fun isStartPosition(fen: String): Boolean = fenKey(fen) == fenKey(START_FEN)

/** Castling rights the king/rook placement allows (web editor `possibleCastling`). */
fun possibleCastling(placement: String): Set<Char> {
    val b = io.github.xheisenbugx.grandmentor.chess.parsePlacement(placement)
    fun at(sq: Int) = b[sq]?.code
    val out = HashSet<Char>()
    if (at(4) == "wK" && at(7) == "wR") out += 'K'
    if (at(4) == "wK" && at(0) == "wR") out += 'Q'
    if (at(60) == "bK" && at(63) == "bR") out += 'k'
    if (at(60) == "bK" && at(56) == "bR") out += 'q'
    return out
}

/**
 * The FEN with castling rights the placement cannot have dropped. chess.js tolerates such
 * rights; the native rules (shakmaty) reject them, so positions from links and pastes are
 * cleaned before they are replayed.
 */
fun sanitizeCastling(fen: String): String {
    val p = fen.trim().split(Regex("\\s+")).toMutableList()
    if (p.size < 3) return fen
    val ok = possibleCastling(p[0])
    val c = p[2].filter { it in ok }.toSet()
    p[2] = "KQkq".filter { it in c }.ifEmpty { "-" }
    return p.joinToString(" ")
}

private val ROW_PIECE = Regex("^[prnbqkPRNBQK]$")

/**
 * chess.js `validateFen` as a translation-key suffix (`analysis.fen.<key>`), or null when the
 * text is well formed. Mirrors the library's checks in the same order.
 */
fun fenSyntaxError(fen: String): String? {
    val tokens = fen.trim().split(Regex("\\s+"))
    if (tokens.size != 6) return "sixFields"
    val moveNumber = tokens[5].toIntOrNull()
    if (moveNumber == null || moveNumber <= 0) return "moveNumber"
    val half = tokens[4].toIntOrNull()
    if (half == null || half < 0) return "halfMove"
    if (!Regex("^(-|[abcdefgh][36])$").matches(tokens[3])) return "enPassant"
    if (Regex("[^kKqQ-]").containsMatchIn(tokens[2])) return "castling"
    if (!Regex("^([wb])$").matches(tokens[1])) return "sideToMove"
    val rows = tokens[0].split('/')
    if (rows.size != 8) return "eightRows"
    for (row in rows) {
        var sum = 0
        var prevNumber = false
        for (ch in row) {
            if (ch.isDigit()) {
                if (prevNumber) return "pieceData"
                sum += ch - '0'
                prevNumber = true
            } else {
                if (!ROW_PIECE.matches(ch.toString())) return "pieceData"
                sum += 1
                prevNumber = false
            }
        }
        if (sum != 8) return "pieceData"
    }
    if ((tokens[3].getOrNull(1) == '3' && tokens[1] == "w") || (tokens[3].getOrNull(1) == '6' && tokens[1] == "b")) return "enPassant"
    for (k in listOf('K', 'k')) {
        val n = tokens[0].count { it == k }
        if (n == 0) return "missingKing"
        if (n > 1) return "tooManyKings"
    }
    if (Regex("[pP]").containsMatchIn(rows[0] + rows[7])) return "pawnsEdge"
    return null
}

/**
 * Validates a FEN for analysis (web `fenError`): a translated reason, or null when the position
 * can be analysed. [rules] decides legality (check of the side not to move, etc.).
 */
fun fenError(fen: String, i18n: I18n, rules: Rules = NativeRules): String? {
    val f = fen.trim()
    if (f.isEmpty()) return i18n.t("analysis.fen.empty")
    fenSyntaxError(f)?.let { return i18n.t("analysis.fen.$it") }
    val placement = f.split(Regex("\\s+"))[0]
    val rows = placement.split('/')
    if (Regex("[pP]").containsMatchIn(rows[0]) || Regex("[pP]").containsMatchIn(rows[7])) return i18n.t("analysis.fen.pawnsBackRank")
    if (placement.count { it == 'K' } != 1 || placement.count { it == 'k' } != 1) return i18n.t("analysis.fen.kings")
    if (placement.count { it in "PNBRQK" } > 16 || placement.count { it in "pnbrqk" } > 16) return i18n.t("analysis.fen.tooManyPieces")
    if (placement.count { it == 'P' } > 8 || placement.count { it == 'p' } > 8) return i18n.t("analysis.fen.tooManyPawns")
    val clean = sanitizeCastling(f)
    val parts = clean.split(' ').toMutableList()
    parts[1] = if (parts[1] == "w") "b" else "w"
    parts[3] = "-"
    if (rules.replay(parts.joinToString(" "), emptyList()).let { it.error == null && it.check }) return i18n.t("analysis.fen.wrongSideInCheck")
    val r = rules.replay(clean, emptyList())
    val err = r.error ?: return null
    val msg = err.substringAfter(": ", err)
    return msg.replaceFirstChar { it.uppercaseChar() } + if (msg.endsWith('.')) "" else "."
}

/** A FEN ready for the rules: normalised clocks, castling cleaned; null if it does not replay. */
fun playableFen(raw: String, rules: Rules = NativeRules): String? {
    val f = sanitizeCastling(normalizeFen(raw))
    return Game.of(f, rules = rules)?.startFen
}

/** Rough "is this a FEN?" test used by the Load dialog (web regex). */
fun looksLikeFen(text: String): Boolean =
    Regex("^[pnbrqkPNBRQK1-8]+(/[pnbrqkPNBRQK1-8]+){7}(\\s|$)").containsMatchIn(text.trim())

// ---------------------------------------------------------------------------------------------
// PGN
// ---------------------------------------------------------------------------------------------

/** The main line of one PGN game: its tags and SAN moves (comments, NAGs and variations dropped). */
data class PgnGame(val headers: Map<String, String>, val sans: List<String>)

private val TAG = Regex("""^\s*\[\s*([A-Za-z0-9_]+)\s+"((?:[^"\\]|\\.)*)"\s*]\s*$""")
private val RESULT = setOf("1-0", "0-1", "1/2-1/2", "½-½", "*")

/**
 * Reads the first game of [text] (web: chess.js `loadPgn` on the first game only). Only the
 * tokens are parsed here; the moves are checked by the rules when they are replayed.
 */
fun parsePgn(text: String): PgnGame {
    val raw = text.trim()
    // Only the first game of a multi-game PGN.
    val first = raw.split(Regex("""\n\s*\n(?=\s*\[Event\s)""")).first()
    val headers = LinkedHashMap<String, String>()
    val movetext = StringBuilder()
    var inHeader = true
    for (line in first.lines()) {
        val m = TAG.find(line)
        if (inHeader && m != null) {
            headers[m.groupValues[1]] = m.groupValues[2].replace("\\\"", "\"").replace("\\\\", "\\")
            continue
        }
        if (line.isNotBlank()) inHeader = false
        if (line.startsWith("%")) continue // escape lines
        movetext.append(line).append('\n')
    }
    val sans = ArrayList<String>()
    val s = movetext.toString()
    var i = 0
    var depth = 0
    while (i < s.length) {
        val c = s[i]
        when {
            c == '{' -> { val end = s.indexOf('}', i + 1); i = if (end < 0) s.length else end + 1; continue }
            c == ';' -> { val end = s.indexOf('\n', i + 1); i = if (end < 0) s.length else end + 1; continue }
            c == '(' -> { depth++; i++; continue }
            c == ')' -> { depth = maxOf(0, depth - 1); i++; continue }
            c.isWhitespace() -> { i++; continue }
        }
        var j = i
        while (j < s.length && !s[j].isWhitespace() && s[j] !in "{}();") j++
        val tok = s.substring(i, j)
        i = if (j == i) i + 1 else j
        if (depth > 0) continue
        var t = tok
        if (t.startsWith("$")) continue
        // "12." / "12..." / "12...e5" / "12.e4"
        val num = Regex("^\\d+\\.+").find(t)
        if (num != null) t = t.substring(num.value.length)
        if (t.isEmpty() || t in RESULT) continue
        t = t.trimEnd('!', '?')
        if (t.isEmpty() || t == "..") continue
        sans += t
    }
    return PgnGame(headers, sans)
}
