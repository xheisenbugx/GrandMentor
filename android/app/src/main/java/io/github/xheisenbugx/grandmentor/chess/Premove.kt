package io.github.xheisenbugx.grandmentor.chess

/** A queued move for when it is the user's turn again. */
data class Premove(val from: String, val to: String, val promotion: Char? = null) {
    val uci: String get() = from + to + (promotion?.toString() ?: "")
}

/**
 * Where a piece could go once the opponent has moved (the web's premove rules): rays ignore
 * blockers, pawns may push or capture diagonally, castling squares while the rights exist; never
 * onto one's own piece.
 */
fun premoveTargets(fen: String, from: String): Set<String> {
    val board = parsePlacement(fen)
    val sq = Sq.of(from) ?: return emptySet()
    val p = board[sq] ?: return emptySet()
    val f = Sq.file(sq)
    val r = Sq.rank(sq)
    val out = mutableSetOf<Int>()
    fun add(ff: Int, rr: Int) {
        if (ff in 0..7 && rr in 0..7) out += rr * 8 + ff
    }
    fun ray(df: Int, dr: Int) {
        var ff = f + df
        var rr = r + dr
        while (ff in 0..7 && rr in 0..7) {
            out += rr * 8 + ff
            ff += df
            rr += dr
        }
    }
    val diag = listOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    val ortho = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
    when (p.type) {
        'p' -> {
            val dir = if (p.side == Side.White) 1 else -1
            add(f, r + dir)
            if ((p.side == Side.White && r == 1) || (p.side == Side.Black && r == 6)) add(f, r + 2 * dir)
            add(f - 1, r + dir)
            add(f + 1, r + dir)
        }
        'n' -> listOf(1 to 2, 2 to 1, -1 to 2, -2 to 1, 1 to -2, 2 to -1, -1 to -2, -2 to -1).forEach { (a, b) -> add(f + a, r + b) }
        'b' -> diag.forEach { (a, b) -> ray(a, b) }
        'r' -> ortho.forEach { (a, b) -> ray(a, b) }
        'q' -> (diag + ortho).forEach { (a, b) -> ray(a, b) }
        'k' -> {
            (diag + ortho).forEach { (a, b) -> add(f + a, r + b) }
            val rights = fen.trim().split(' ').getOrNull(2) ?: "-"
            val home = if (p.side == Side.White) 0 else 7
            if (r == home && f == 4) {
                val (k, q) = if (p.side == Side.White) 'K' to 'Q' else 'k' to 'q'
                if (k in rights) add(6, home)
                if (q in rights) add(2, home)
            }
        }
    }
    return out.filter { board[it]?.side != p.side }.map(Sq::name).toSet()
}

/** True when a pawn move from [from] to [to] would promote. */
fun isPromotionSquare(piece: Piece?, to: String): Boolean =
    piece?.type == 'p' && ((piece.side == Side.White && to[1] == '8') || (piece.side == Side.Black && to[1] == '1'))
