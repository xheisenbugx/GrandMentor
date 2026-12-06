package io.github.xheisenbugx.grandmentor.ui.puzzles

import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Replay
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.core.Api
import io.github.xheisenbugx.grandmentor.core.ApiResponse
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language

/** Records calls and answers by path prefix (longest match wins); unknown paths are 404. */
class FakeApi(private val routes: Map<String, Pair<Int, String>>) : Api {
    val calls = mutableListOf<Triple<String, String, String?>>()

    override suspend fun call(method: String, path: String, body: String?): ApiResponse {
        calls += Triple(method, path, body)
        val hit = routes.entries.filter { (k, _) -> "$method $path".startsWith(k) || path.startsWith(k) }.maxByOrNull { it.key.length }
        return hit?.value?.let { ApiResponse(it.first, it.second) } ?: ApiResponse(404, """{"error":"not found"}""")
    }
}

/**
 * Scripted rules for a tiny "puzzle world": every listed move is legal at every ply, positions are
 * the start placement with a ply counter, the side to move alternates starting with [firstTurn],
 * and a game ending in one of [mates] is checkmate. Enough to drive [PuzzleRunner].
 */
class FakeRules(
    private val universe: List<String>,
    private val mates: Set<String> = emptySet(),
    private val firstTurn: Char = 'b',
) : Rules {
    private fun fenAt(n: Int): String {
        val side = if ((n % 2 == 0) == (firstTurn == 'w')) 'w' else 'b'
        return "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR $side KQkq - 0 ${n + 1}"
    }

    private fun info(uci: String) = MoveInfo(uci = uci, san = uci, from = uci.take(2), to = uci.substring(2, 4))

    override fun replay(fen: String, moves: List<String>): Replay {
        val bad = moves.indexOfFirst { it !in universe }
        val ok = if (bad < 0) moves else moves.take(bad)
        val n = ok.size
        val mate = ok.lastOrNull() in mates
        return Replay(
            startFen = fen,
            fen = fenAt(n),
            fens = (0..n).map(::fenAt),
            played = ok.map(::info),
            legal = if (mate) emptyList() else universe.map(::info),
            turn = fenAt(n).split(' ')[1][0],
            check = mate,
            checkmate = mate,
            gameOver = mate,
            error = if (bad >= 0) "illegal move: ${moves[bad]}" else null,
        )
    }
}

/** English test strings for the keys the tests read (other keys show raw). */
fun testI18n(): I18n = I18n(
    Language.En,
    Catalog.parse(
        """{
        "puzzles.title":"Puzzles","puzzles.hub.rated.title":"Rated puzzles","puzzles.hub.rated.solved":{"one":"{count} solved","other":"{count} solved"},
        "puzzles.hub.mistakes.ctaDue":{"one":"Review {count} card","other":"Review {count} cards"},
        "themes.fork":"Fork","themes.mateIn2":"Mate in 2",
        "puzzles.white":"White","puzzles.black":"Black",
        "weekly.hub.notStarted":"Fresh set ready","weekly.hub.cta":"Open","weekly.hub.ctaContinue":"Continue","weekly.hub.ctaDone":"Review",
        "weekly.progress":"{done} of {total} done","weekly.solvedCount":{"one":"{count} solved","other":"{count} solved"},
        "weekly.start":"Start","weekly.continue":"Continue","weekly.newSet":"New set","weekly.newSetTitle":"Get a new set?",
        "weekly.reason.games":{"one":"You missed this {count} time in your games this month.","other":"You missed this {count} times in your games this month."},
        "weekly.reason.puzzles":"You missed {fails} of {attempts} recent puzzles like this.",
        "weekly.reason.starter":"A key pattern every player needs. A great place to start.",
        "weekly.errorTitle":"Couldn’t load your weekly set","weekly.retry":"Try again",
        "weekly.summary.title":"Week complete!","weekly.summary.mixed":"Mixed themes","weekly.summary.ownGames":"From your games",
        "weekly.card.title":"Weekly set","weekly.card.none":"Finish a weekly set to see how your themes improve over time.",
        "puzzles.rush.modes.3.label":"3 minutes","puzzles.rush.modes.survival.label":"Survival",
        "puzzles.mistakes.emptyTitle":"No mistakes yet"
        }""",
    ),
    Catalog(emptyMap()),
    I18n.EnglishPlurals,
)
