package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.chess.NativeRules
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.core.I18n

// The position editor's model (web `components/editor.js`). Squares are indexed like the web:
// a8 = 0 … h1 = 63; pieces are codes such as "wK" / "bp" → "bP".

const val EMPTY_PLACEMENT = "8/8/8/8/8/8/8/8"
private const val MAX_FEN = 120
private const val FILES = "abcdefgh"
val EDITOR_PIECES = listOf("K", "Q", "R", "B", "N", "P")

fun edIndex(sq: String): Int = (8 - (sq[1] - '0')) * 8 + (sq[0] - 'a')
fun edName(idx: Int): String = "${FILES[idx % 8]}${8 - idx / 8}"
private fun codeOf(ch: Char): String = (if (ch.isUpperCase()) "w" else "b") + ch.uppercaseChar()
private fun charOf(code: String): Char = if (code[0] == 'w') code[1] else code[1].lowercaseChar()

/** A FEN placement as 64 codes (a8 first); null if unreadable. */
fun edParsePlacement(placement: String): Array<String?>? {
    val rows = placement.split('/')
    if (rows.size != 8) return null
    val arr = arrayOfNulls<String>(64)
    for (r in 0 until 8) {
        var f = 0
        for (ch in rows[r]) {
            when {
                ch in '1'..'8' -> f += ch - '0'
                ch in "KQRBNPkqrbnp" -> { if (f < 8) arr[r * 8 + f] = codeOf(ch); f++ }
                else -> return null
            }
        }
        if (f != 8) return null
    }
    return arr
}

fun edPlacementOf(arr: Array<String?>): String {
    val rows = ArrayList<String>(8)
    for (r in 0 until 8) {
        val s = StringBuilder()
        var empty = 0
        for (f in 0 until 8) {
            val p = arr[r * 8 + f]
            if (p == null) { empty++; continue }
            if (empty > 0) { s.append(empty); empty = 0 }
            s.append(charOf(p))
        }
        if (empty > 0) s.append(empty)
        rows += s.toString()
    }
    return rows.joinToString("/")
}

/** Castling rights the king / rook placement allows. */
fun edPossibleCastling(arr: Array<String?>): Map<Char, Boolean> = mapOf(
    'K' to (arr[60] == "wK" && arr[63] == "wR"),
    'Q' to (arr[60] == "wK" && arr[56] == "wR"),
    'k' to (arr[4] == "bK" && arr[7] == "bR"),
    'q' to (arr[4] == "bK" && arr[0] == "bR"),
)

/** En-passant targets that make sense for this placement and side to move. */
fun epCandidates(arr: Array<String?>, turn: Char): List<String> {
    val out = ArrayList<String>()
    val white = turn == 'w'
    val targetRow = if (white) 2 else 5
    val pawnRow = if (white) 3 else 4
    val fromRow = if (white) 1 else 6
    val pawn = if (white) "bP" else "wP"
    val capturer = if (white) "wP" else "bP"
    for (f in 0 until 8) {
        if (arr[pawnRow * 8 + f] != pawn || arr[targetRow * 8 + f] != null || arr[fromRow * 8 + f] != null) continue
        val left = f > 0 && arr[pawnRow * 8 + f - 1] == capturer
        val right = f < 7 && arr[pawnRow * 8 + f + 1] == capturer
        if (left || right) out += edName(targetRow * 8 + f)
    }
    return out
}

/** The editor's state (web `st`). Immutable: every edit makes a copy. */
data class EditorPos(
    val arr: List<String?>,
    val turn: Char = 'w',
    val castling: Set<Char> = emptySet(),
    val ep: String = "-",
    val half: Int = 0,
    val full: Int = 1,
) {
    private val board: Array<String?> get() = arr.toTypedArray()

    fun castlingStr(): String {
        val ok = edPossibleCastling(board)
        return listOf('K', 'Q', 'k', 'q').filter { ok[it] == true && it in castling }.joinToString("").ifEmpty { "-" }
    }

    fun epStr(): String = if (ep in epCandidates(board, turn)) ep else "-"

    /** The FEN the editor describes (castling and en passant already sanitised). */
    fun fen(): String = "${edPlacementOf(board)} $turn ${castlingStr()} ${epStr()} $half $full"

    fun displayFen(): String = "${edPlacementOf(board)} $turn - - 0 1"

    fun at(sq: String): String? = arr[edIndex(sq)]

    /** Puts [code] on [sq] (null empties it); a king moves the side's other king off the board. */
    fun put(sq: String, code: String?): EditorPos {
        val a = arr.toMutableList()
        val i = edIndex(sq)
        if (code != null && code[1] == 'K') {
            val prev = a.indexOf(code)
            if (prev >= 0 && prev != i) a[prev] = null
        }
        a[i] = code
        return copy(arr = a).normalized()
    }

    fun withTurn(c: Char): EditorPos = if (turn == c) this else copy(turn = c, ep = "-")

    fun toggleCastle(c: Char): EditorPos = copy(castling = if (c in castling) castling - c else castling + c)

    /** Drops an en-passant square that no longer applies (web `_update`). */
    fun normalized(): EditorPos = if (ep != "-" && ep !in epCandidates(board, turn)) copy(ep = "-") else this

    companion object {
        fun empty(turn: Char = 'w') = EditorPos(List(64) { null }, turn)
    }
}

/** A typed or linked FEN (1–6 fields) as editor state; null when unreadable (web `parseFen`). */
fun parseEditorFen(raw: String?): EditorPos? {
    val s = (raw ?: "").trim().replace(Regex("\\s+"), " ")
    if (s.isEmpty() || s.length > MAX_FEN) return null
    val p = s.split(' ')
    val arr = edParsePlacement(p[0]) ?: return null
    val turn = if (p.getOrNull(1) == "b") 'b' else 'w'
    val c = p.getOrNull(2).orEmpty()
    val castling = if (Regex("^[KQkq]+$").matches(c)) c.toSet() else emptySet()
    val ep = p.getOrNull(3)?.takeIf { Regex("^[a-h][36]$").matches(it) } ?: "-"
    val half = (p.getOrNull(4)?.toIntOrNull() ?: 0).coerceIn(0, 150)
    val full = (p.getOrNull(5)?.toIntOrNull() ?: 1).coerceIn(1, 999)
    return EditorPos(arr.toList(), turn, castling, ep, half, full).normalized()
}

/** Friendly reasons why the position can't be played; empty = playable (web `positionErrors`). */
fun positionErrors(st: EditorPos, i18n: I18n, rules: Rules = NativeRules, formatList: (List<String>) -> String = { it.joinToString(", ") }): List<String> {
    val errs = ArrayList<String>()
    fun count(code: String) = st.arr.count { it == code }
    for (c in listOf("w", "b")) {
        val k = count("${c}K")
        if (k == 0) errs += i18n.t("editor.errors.noKing.$c") else if (k > 1) errs += i18n.t("editor.errors.tooManyKings.$c")
    }
    val back = ArrayList<String>()
    for (i in 0 until 64) if ((i < 8 || i >= 56) && (st.arr[i] == "wP" || st.arr[i] == "bP")) back += edName(i)
    if (back.isNotEmpty()) errs += i18n.t("editor.errors.pawnsBackRank", "squares" to formatList(back))
    for (c in listOf("w", "b")) {
        if (count("${c}P") > 8) errs += i18n.t("editor.errors.tooManyPawns.$c")
        if (st.arr.count { it != null && it[0] == c[0] } > 16) errs += i18n.t("editor.errors.tooManyPieces.$c")
    }
    if (errs.isNotEmpty()) return errs
    val fen = st.fen()
    // The side that is NOT to move must not be in check.
    val other = if (st.turn == 'w') 'b' else 'w'
    val probe = runCatching { rules.replay("${fen.substringBefore(' ')} $other - - 0 1", emptyList()) }.getOrNull()
    if (probe != null && probe.error == null && probe.check) errs += i18n.t("editor.errors.wrongSideInCheck.$other")
    if (errs.isEmpty()) {
        val ok = fenSyntaxError(fen) == null && runCatching { rules.replay(fen, emptyList()).error == null }.getOrDefault(false)
        if (!ok) errs += i18n.t("editor.errors.generic")
    }
    return errs
}

/** "checkmate" / "stalemate" / "insufficient" when the (valid) position is already over. */
fun editorGameOver(fen: String, rules: Rules = NativeRules): String? {
    val r = runCatching { rules.replay(fen, emptyList()) }.getOrNull() ?: return null
    if (r.error != null) return null
    return when {
        r.checkmate -> "checkmate"
        r.stalemate -> "stalemate"
        r.insufficient -> "insufficient"
        else -> null
    }
}

/** "white king" etc. (web `coloredPiece`). */
fun coloredPiece(i18n: I18n, code: String): String =
    if (Regex("^[wb][KQRBNP]$").matches(code)) i18n.t("a11y.coloredPieces.$code") else ""
