package io.github.xheisenbugx.grandmentor.ui.play

import io.github.xheisenbugx.grandmentor.chess.START_FEN
import io.github.xheisenbugx.grandmentor.core.Bot
import io.github.xheisenbugx.grandmentor.core.Catalog
import io.github.xheisenbugx.grandmentor.core.GmJson
import io.github.xheisenbugx.grandmentor.core.I18n
import io.github.xheisenbugx.grandmentor.core.Language
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayModelsTest {
    private val i18n = I18n(
        Language.En,
        Catalog.parse(
            """{"play.tc.none":"No clock","play.tc.minutes":{"one":"{count} min","other":"{count} min"},"local.tc.none":"No clock (local)",
               "play.termination.checkmate":"Checkmate","local.termination.agreement":"Draw agreed"}""",
        ),
        Catalog(emptyMap()),
        I18n.EnglishPlurals,
    )
    private val rules = FakeRules()

    @Test fun timeControlLabelsLikeTheWeb() {
        assertEquals("No clock", tcLabel(i18n, tcById("none")!!))
        assertEquals("No clock (local)", tcLabel(i18n, tcById("none")!!, "local"))
        assertEquals("5 min", tcLabel(i18n, tcById("5+0")!!))
        assertEquals("3 | 2", tcLabel(i18n, tcById("3+2")!!))
        assertEquals("15 | 10", tcLabel(i18n, tcById("15+10")!!))
        assertNull(tcById("2+1"))
        assertEquals(7, TIME_CONTROLS.size)
    }

    @Test fun terminationTextFallsBackToTheRawId() {
        assertEquals("Checkmate", terminationText(i18n, "checkmate"))
        assertEquals("Draw agreed", terminationText(i18n, "agreement", "local"))
        assertEquals("something odd", terminationText(i18n, "something odd"))
    }

    @Test fun modesMatchTheirOptions() {
        assertEquals("challenge", matchMode(HelpOpts(hints = false, takebacks = false, evalBar = false, coach = false)))
        assertEquals("friendly", matchMode(HelpOpts(hints = true, takebacks = true, evalBar = true, coach = true)))
        assertEquals("custom", matchMode(HelpOpts(hints = true, takebacks = false, evalBar = true, coach = false)))
        assertTrue(HelpOpts(false, false, false, false).none)
        assertEquals(HelpOpts(coach = true), HelpOpts().with("coach", true))
        assertTrue(Extras().with("blindfold", true).get("blindfold"))
    }

    @Test fun playPrefsReadTheWebShapeAndFallBack() {
        val store = tempStore()
        // Nothing stored: friendly with the global eval-bar setting.
        val d = loadPlayPrefs(store, showEvalBar = true)
        assertEquals("friendly", d.mode)
        assertEquals("random", d.color)
        assertEquals("none", d.tc)
        store.set(PLAY_PREFS_KEY, GmJson.parseToJsonElement("""{"botId":"martin","color":"black","mode":"custom","opts":{"hints":false,"takebacks":true,"evalBar":false,"coach":true},"extras":{"premoves":false,"confirmMove":true,"typeMoves":true,"blindfold":false},"tc":"5+0"}"""))
        val p = loadPlayPrefs(store, showEvalBar = true)
        assertEquals("martin", p.botId)
        assertEquals("black", p.color)
        assertEquals("custom", p.mode)
        assertEquals(HelpOpts(hints = false, takebacks = true, evalBar = false, coach = true), p.opts)
        assertTrue(p.extras.confirmMove && p.extras.typeMoves && !p.extras.premoves)
        assertEquals("5+0", p.tc)
        // Invalid values fall back.
        store.set(PLAY_PREFS_KEY, GmJson.parseToJsonElement("""{"color":"green","mode":"nope","tc":"9+9"}"""))
        val q = loadPlayPrefs(store, showEvalBar = false)
        assertEquals("random", q.color)
        assertEquals("friendly", q.mode)
        assertEquals("none", q.tc)
    }

    @Test fun storedPrefsUseTheWebKeys() {
        val store = tempStore()
        store.write(PLAY_PREFS_KEY, StoredPlayPrefs.serializer(), StoredPlayPrefs("martin", "white", "challenge", HelpOpts(), Extras(), "3+2"))
        val o = store[PLAY_PREFS_KEY]!!.jsonObject
        assertEquals(setOf("botId", "color", "mode", "opts", "extras", "tc"), o.keys)
        assertEquals("3+2", o["tc"]!!.jsonPrimitive.content)
    }

    @Test fun recommendedIsTheWeakestUnbeatenLadderBot() {
        val bots = listOf(
            Bot(id = "coachy", elo = 100, category = "coach"),
            Bot(id = "a", elo = 300, category = "beginner"),
            Bot(id = "b", elo = 600, category = "beginner"),
            adaptiveBot,
        )
        assertEquals("a", recommendedBotId(bots, emptyList()))
        assertEquals("b", recommendedBotId(bots, listOf(BotRecord("a", played = 2, won = 1))))
        assertEquals("b", recommendedBotId(bots, listOf(BotRecord("a", won = 1), BotRecord("b", won = 3))))
    }

    @Test fun savedGameNeedsAValidRecord() {
        val store = tempStore()
        assertNull(loadSavedPlayGame(store))
        store.write(PLAY_SAVE_KEY, SavedPlayGame.serializer(), SavedPlayGame(v = 1, bot = martin, userColor = "w", moves = listOf("e2e4")))
        assertEquals("martin", loadSavedPlayGame(store)!!.bot!!.id)
        store.write(PLAY_SAVE_KEY, SavedPlayGame.serializer(), SavedPlayGame(v = 1, bot = martin, userColor = "x", moves = listOf("e2e4")))
        assertNull(loadSavedPlayGame(store))
        store.write(PLAY_SAVE_KEY, SavedPlayGame.serializer(), SavedPlayGame(v = 1, bot = martin, userColor = "w"))
        assertNull(loadSavedPlayGame(store))
    }

    @Test fun practiceRecordsAreSanitized() {
        assertNull(sanitizePractice(null, 4))
        assertNull(sanitizePractice(SavedPractice(moves = listOf("e2e4", "e7e5")), 1))
        val p = sanitizePractice(SavedPractice(id = "x", name = "Italian", moves = listOf("e2e4", "zz", "e7e5"), color = "b"), 4)!!
        assertEquals(listOf("e2e4", "e7e5"), p.moves)
        assertEquals("b", p.color)
    }

    @Test fun numberedSansAndQueryEncoding() {
        assertEquals("1. e4 e5 2. Nf3", numberedSans(listOf("e4", "e5", "Nf3")))
        assertEquals("", numberedSans(emptyList()))
        assertEquals("a%20b%2Fc", encodeQuery("a b/c"))
    }

    @Test fun customFenChecks() {
        assertNull(checkCustomFen("", rules))
        assertNull(checkCustomFen(START_FEN, rules))
        assertEquals(CustomFen.Error("play.custom.invalid"), checkCustomFen("bad fen", rules))
        assertEquals(CustomFen.Error("play.custom.invalid"), checkCustomFen("x".repeat(121), rules))
        val ok = checkCustomFen("8/8/8/8/8/8/8/K6k b - - 0 1", rules)
        assertEquals(CustomFen.Ok("8/8/8/8/8/8/8/K6k b - - 0 1", 'b'), ok)
        val over = FakeRules(overFens = setOf("8/8/8/8/8/8/8/K6k w - - 0 1"))
        assertEquals(CustomFen.Error("play.custom.finished"), checkCustomFen("8/8/8/8/8/8/8/K6k w - - 0 1", over))
    }

    @Test fun practiceLinesParse() {
        assertNull(parseLine("", rules))
        val ok = parseLine("e2e4, e7e5 g1f3", rules) as LineParse.Ok
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), ok.moves)
        assertEquals(listOf("e4", "e5", "Nf3"), ok.sans)
        assertEquals(LineParse.Error("invalid"), parseLine("e2e4 zz", rules))
        assertEquals(LineParse.Error("invalid"), parseLine("e2e4 b1b3", rules))
        assertEquals(LineParse.Error("tooLong"), parseLine(List(41) { "e2e4" }.joinToString(" "), rules))
        assertEquals(LineParse.Error("finished"), parseLine("e2e4 e7e5 d1h5 b8c6 h5f7", rules))
    }

    @Test fun resolvePracticeFromTheUrl() = runTest {
        val api = FakeApi(
            mapOf(
                "GET /api/openings/italian" to (200 to """{"id":"italian","name":"Italian Game","side":"white","uci":["e2e4","e7e5","g1f3","b8c6","f1c4"]}"""),
                "GET /api/openings/lookup" to (200 to "null"),
            ),
        )
        assertNull(resolvePractice(api, rules, emptyMap()))
        val (p, err) = resolvePractice(api, rules, mapOf("opening" to "italian"))!!
        assertNull(err)
        assertEquals("Italian Game", p!!.name)
        assertEquals("w", p.color)
        assertEquals(5, p.moves.size)
        // A custom line that leaves the book, played as black.
        val (q, _) = resolvePractice(api, rules, mapOf("opening" to "italian", "line" to "e2e4 e7e5 d2d4", "color" to "b"))!!
        assertEquals(listOf("e2e4", "e7e5", "d2d4"), q!!.moves)
        assertEquals(q.moves, q.book)
        assertEquals("b", q.color)
        assertEquals("practice.error.notFound", resolvePractice(api, rules, mapOf("opening" to "../etc"))!!.second)
        assertEquals("practice.error.notFound", resolvePractice(api, rules, mapOf("opening" to "missing"))!!.second)
        assertEquals("practice.error.invalid", resolvePractice(api, rules, mapOf("line" to "e2e5"))!!.second)
    }

    @Test fun localNamesFensAndPrefs() {
        assertEquals("Ann Lee", cleanName("  Ann \n  Lee "))
        assertEquals(40, cleanName("x".repeat(60)).length)
        assertEquals("8/8/8/8/8/8/8/K6k w - - 0 1", normalizeFen("8/8/8/8/8/8/8/K6k w - -", rules))
        assertEquals("8/8/8/8/8/8/8/K6k b - - 3 1", normalizeFen("8/8/8/8/8/8/8/K6k  b - - 3", rules))
        assertNull(normalizeFen("bad", rules))
        assertNull(normalizeFen("x".repeat(121), rules))
        assertEquals(FenCheck.Empty, checkLocalFen("  ", rules))
        assertEquals(FenCheck.Invalid, checkLocalFen("bad", rules))
        assertEquals(FenCheck.Ok("8/8/8/8/8/8/8/K6k b - - 0 1", true), checkLocalFen("8/8/8/8/8/8/8/K6k b - - 0 1", rules))
        assertEquals(FenCheck.Over, checkLocalFen("8/8/8/8/8/8/8/K6k w - - 0 1", FakeRules(overFens = setOf("8/8/8/8/8/8/8/K6k w - - 0 1"))))

        val store = tempStore()
        val d = loadLocalPrefs(store, touch = true, showLegal = false)
        assertFalse(d.stored)
        assertEquals(LocalOpts(autoFlip = true, showLegal = false, evalBar = false), d.opts)
        store.set(LOCAL_PREFS_KEY, GmJson.parseToJsonElement("""{"white":" Ann ","black":"Bob","tc":"10+0","autoFlip":false,"showLegal":true,"evalBar":true}"""))
        val p = loadLocalPrefs(store, touch = true, showLegal = false)
        assertTrue(p.stored)
        assertEquals("Ann", p.white)
        assertEquals("10+0", p.tc)
        assertEquals(LocalOpts(autoFlip = false, showLegal = true, evalBar = true), p.opts)
    }

    @Test fun localSavedGameValidation() {
        val store = tempStore()
        assertNull(loadSavedLocalGame(store, rules))
        val ok = SavedLocalGame(v = 1, white = "A", black = "B", startFen = START_FEN, moves = listOf("e2e4"))
        store.write(LOCAL_SAVE_KEY, SavedLocalGame.serializer(), ok)
        assertEquals(ok, loadSavedLocalGame(store, rules))
        store.write(LOCAL_SAVE_KEY, SavedLocalGame.serializer(), ok.copy(startFen = "bad"))
        assertNull(loadSavedLocalGame(store, rules))
        store.write(LOCAL_SAVE_KEY, SavedLocalGame.serializer(), ok.copy(moves = List(1001) { "e2e4" }))
        assertNull(loadSavedLocalGame(store, rules))
        store.write(LOCAL_SAVE_KEY, SavedLocalGame.serializer(), ok.copy(v = 2))
        assertNull(loadSavedLocalGame(store, rules))
    }
}
