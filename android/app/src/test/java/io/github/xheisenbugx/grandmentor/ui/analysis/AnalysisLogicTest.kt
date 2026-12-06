package io.github.xheisenbugx.grandmentor.ui.analysis

import io.github.xheisenbugx.grandmentor.chess.MoveInfo
import io.github.xheisenbugx.grandmentor.chess.Replay
import io.github.xheisenbugx.grandmentor.chess.Rules
import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scripted rules: every UCI is legal, SAN = the UCI upper-cased, FENs are "<fen>|<uci>…". */
internal val scriptRules = Rules { fen, moves ->
    if (moves.any { it == "zzzz" }) {
        val ok = moves.takeWhile { it != "zzzz" }
        Replay(
            startFen = fen,
            fen = fen + ok.joinToString("") { "|$it" },
            fens = listOf(fen) + ok.indices.map { i -> fen + ok.take(i + 1).joinToString("") { "|$it" } },
            played = ok.map { MoveInfo(it, it.uppercase(), it.take(2), it.substring(2, 4)) },
            error = "illegal move zzzz at ply ${ok.size + 1}",
        )
    } else {
        Replay(
            startFen = fen,
            fen = fen + moves.joinToString("") { "|$it" },
            fens = listOf(fen) + moves.indices.map { i -> fen + moves.take(i + 1).joinToString("") { "|$it" } },
            played = moves.map { MoveInfo(it, it.uppercase(), it.take(2), it.substring(2, 4)) },
        )
    }
}

class AnalysisLogicTest {
    private val i18n = I18n(
        Language.En,
        Catalog.parse("""{"analysis.load.resultWin":"W","analysis.load.resultLoss":"L","analysis.fen.empty":"Empty","analysis.fen.sixFields":"Six fields"}"""),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )

    @Test fun fenHelpers() {
        assertEquals(0, fenPly(START_FEN))
        assertEquals(1, fenPly("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"))
        assertEquals(20, fenPly("8/8/8/8/8/8/8/K6k w - - 0 11"))
        assertEquals("8/8/8/8/8/8/8/K6k w - - 0 1", normalizeFen("8/8/8/8/8/8/8/K6k w - -"))
        assertTrue(isStartPosition("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 3 9"))
        assertEquals("e2" to "e4", uciSquares("e2e4"))
        assertNull(uciSquares("e2"))
        assertEquals("12.", moveNumberLabel(22))
        assertEquals("12…", moveNumberLabel(23))
        assertTrue(looksLikeFen("8/8/8/8/8/8/8/K6k w - - 0 1"))
        assertFalse(looksLikeFen("1. e4 e5"))
    }

    @Test fun fenSyntaxErrorsMirrorChessJs() {
        assertNull(fenSyntaxError(START_FEN))
        assertEquals("sixFields", fenSyntaxError("8/8/8/8/8/8/8/K6k w - -"))
        assertEquals("moveNumber", fenSyntaxError("8/8/8/8/8/8/8/K6k w - - 0 0"))
        assertEquals("halfMove", fenSyntaxError("8/8/8/8/8/8/8/K6k w - - x 1"))
        assertEquals("enPassant", fenSyntaxError("8/8/8/8/8/8/8/K6k w - e5 0 1"))
        assertEquals("castling", fenSyntaxError("8/8/8/8/8/8/8/K6k w X - 0 1"))
        assertEquals("sideToMove", fenSyntaxError("8/8/8/8/8/8/8/K6k x - - 0 1"))
        assertEquals("eightRows", fenSyntaxError("8/8/8/8/8/8/K6k w - - 0 1"))
        assertEquals("pieceData", fenSyntaxError("8/8/8/8/8/8/8/K5k w - - 0 1"))
        assertEquals("pieceData", fenSyntaxError("8/8/8/8/8/8/8/K15k w - - 0 1"))
        assertEquals("missingKing", fenSyntaxError("8/8/8/8/8/8/8/K7 w - - 0 1"))
        assertEquals("tooManyKings", fenSyntaxError("8/8/8/8/8/8/8/KK5k w - - 0 1"))
        assertEquals("pawnsEdge", fenSyntaxError("P7/8/8/8/8/8/8/K6k w - - 0 1"))
        assertEquals("enPassant", fenSyntaxError("8/8/8/8/8/8/8/K6k w - e3 0 1"))
    }

    @Test fun fenErrorTranslates() {
        assertEquals("Empty", fenError("  ", i18n, scriptRules))
        assertEquals("Six fields", fenError("8/8 w", i18n, scriptRules))
        assertNull(fenError(START_FEN, i18n, scriptRules))
    }

    @Test fun numberedLines() {
        assertEquals("1. e4 e5 2. Nf3", numberedLine(listOf("e4", "e5", "Nf3"), 0))
        assertEquals("1… e5 2. Nf3", numberedLine(listOf("e5", "Nf3"), 1))
        assertEquals("1. e4 e5 …", numberedLine(listOf("e4", "e5", "Nf3"), 0, max = 2))
    }

    @Test fun pgnParsingKeepsTheMainLine() {
        val pgn = """
            [Event "Casual"]
            [White "Anand"]
            [Black "Carlsen \"Magnus\""]
            [Result "1-0"]

            1. e4 {best by test} e5 2. Nf3 (2. f4 exf4) Nc6 3. Bb5!? a6 $1 ; comment
            4. Ba4 1-0

            [Event "Second"]
            1. d4 *
        """.trimIndent()
        val g = parsePgn(pgn)
        assertEquals("Anand", g.headers["White"])
        assertEquals("Carlsen \"Magnus\"", g.headers["Black"])
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6", "Ba4"), g.sans)
    }

    @Test fun moveTreeAddsVariationsPromotesAndRemoves() {
        val t = MoveTree()
        val (e4, new1) = t.add(t.root, "e4", "e2e4", "f1")!!
        assertTrue(new1)
        val (again, new2) = t.add(t.root, "e4", "e2e4", "f1")!!
        assertSame(e4, again)
        assertFalse(new2)
        val (e5, _) = t.add(e4, "e5", "e7e5", "f2")!!
        val (c5, _) = t.add(e4, "c5", "c7c5", "f3")!!
        val (nf3, _) = t.add(c5, "Nf3", "g1f3", "f4")!!
        assertEquals(listOf(e4, e5), t.mainline())
        assertTrue(t.isMainline(e5))
        assertFalse(t.isMainline(nf3))
        assertEquals(listOf(e4, c5, nf3), t.path(nf3))
        assertSame(nf3, t.lineEnd(c5))
        assertEquals(3, t.subtreeSize(e4) - 1)
        assertEquals(3, nf3.ply)

        assertTrue(t.promote(nf3))
        assertEquals(listOf(e4, c5, nf3), t.mainline())
        assertFalse(t.promote(nf3))

        val parent = t.remove(c5)
        assertSame(e4, parent)
        assertNull(t.node(nf3.id))
        assertEquals(listOf(e4, e5), t.mainline())
        assertSame(t.root, t.remove(t.root))
    }

    @Test fun moveTreeSerializesLikeTheWeb() {
        val t = MoveTree.fromMoves(START_FEN, listOf("e2e4", "e7e5"), scriptRules)
        t.add(t.root.children[0], "C5", "c7c5", "x")
        val json = t.serialize()
        val tree = json["tree"]!!.jsonArray
        assertEquals(1, tree.size)
        assertEquals("[\"e2e4\",[[\"e7e5\",[]],[\"c7c5\",[]]]]", tree[0].toString())
        val back = MoveTree.deserialize(json, scriptRules)!!
        assertEquals(listOf("E2E4", "E7E5"), back.mainline().map { it.san })
        assertEquals(2, back.root.children[0].children.size)
        // Illegal moves and their subtrees are skipped.
        val bad = MoveTree.fromMoves(START_FEN, listOf("e2e4", "zzzz", "e7e5"), scriptRules)
        assertEquals(1, bad.mainline().size)
        assertEquals(0, (MoveTree(START_FEN).serialize()["tree"] as JsonArray).size)
    }

    @Test fun pgnExportWithVariations() {
        val t = MoveTree()
        val (e4, _) = t.add(t.root, "e4", "e2e4", "a")!!
        t.add(e4, "e5", "e7e5", "b")
        val (c5, _) = t.add(e4, "c5", "c7c5", "c")!!
        t.add(c5, "Nf3", "g1f3", "d")
        val pgn = t.toPgn(mapOf("White" to "Me"), "2026.12.06")
        assertTrue(pgn.contains("[Event \"Analysis\"]"))
        assertTrue(pgn.contains("[White \"Me\"]"))
        assertTrue(pgn.contains("[Date \"2026.12.06\"]"))
        assertFalse(pgn.contains("[FEN"))
        assertTrue(pgn, pgn.trimEnd().endsWith("1. e4 e5 (1... c5 2. Nf3) *"))
        val custom = MoveTree("8/8/8/8/8/8/8/K6k b - - 0 1").toPgn(emptyMap(), "2026.01.01")
        assertTrue(custom.contains("[SetUp \"1\"]") && custom.contains("[FEN \"8/8/8/8/8/8/8/K6k b - - 0 1\"]"))
    }

    @Test fun treeBlocksNestVariations() {
        val t = MoveTree()
        val (e4, _) = t.add(t.root, "e4", "e2e4", "a")!!
        val (e5, _) = t.add(e4, "e5", "e7e5", "b")!!
        val (c5, _) = t.add(e4, "c5", "c7c5", "c")!!
        t.add(e5, "Nf3", "g1f3", "d")
        val blocks = treeBlocks(t)
        assertEquals(3, blocks.size)
        val first = blocks[0] as TreeBlock.Flow
        assertEquals(listOf(TreeToken.Num("1."), TreeToken.Move(e4.id, "e4"), TreeToken.Move(e5.id, "e5")), first.tokens)
        val v = blocks[1] as TreeBlock.Variation
        assertEquals(1, v.depth)
        assertEquals(listOf(TreeToken.Num("1…"), TreeToken.Move(c5.id, "c5")), (v.blocks[0] as TreeBlock.Flow).tokens)
        val resumed = blocks[2] as TreeBlock.Flow
        assertEquals(TreeToken.Num("2."), resumed.tokens[0])
        assertTrue(treeBlocks(MoveTree()).isEmpty())
    }

    @Test fun loadResultLetters() {
        val base = GameSummary(id = 1)
        assertEquals("W" to 1, loadResult(base.copy(result = "1-0", userColor = "white"), i18n))
        assertEquals("L" to -1, loadResult(base.copy(result = "1-0", userColor = "black"), i18n))
        assertEquals("½" to 0, loadResult(base.copy(result = "1/2-1/2", userColor = "black"), i18n))
        assertEquals("–" to 0, loadResult(base.copy(result = "*", userColor = "white"), i18n))
        assertEquals("½" to 0, loadResult(base.copy(result = "0-1"), i18n))
    }

    @Test fun liveEngineWithoutASlotReportsNull() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val engine = LiveEngine(scope, open = { null })
        var error: String? = "unset"
        var infos = 0
        engine.analyze(START_FEN, onInfo = { _, _ -> infos++ }, onError = { error = it })
        assertNull(error)
        assertEquals(0, infos)
        engine.close()
        error = "unset"
        engine.analyze(START_FEN, onInfo = { _, _ -> infos++ }, onError = { error = it })
        assertEquals("closed engines ignore requests", "unset", error)
    }
}
