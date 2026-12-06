package io.github.xheisenbugx.grandmentor.ui.openings

import io.github.xheisenbugx.grandmentor.chess.START_FEN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningsDataTest {
    @Test fun practiceHrefMatchesTheWebQueryFormat() {
        assertEquals("#/play?opening=italian-game&color=w", practiceHref(opening = "italian-game", color = "w"))
        assertEquals("#/play?line=e2e4%20e7e5&color=b", practiceHref(line = listOf("e2e4", "e7e5"), color = "b"))
        assertEquals("#/play", practiceHref())
        // Bad colours are dropped; lines are capped at 40 plies.
        assertEquals("#/play?opening=x", practiceHref(opening = "x", color = "white"))
        val long = practiceHref(line = List(50) { "e2e4" })
        assertEquals(MAX_LINE_PLIES, long.substringAfter("line=").split("%20").size)
        assertEquals("#/play/stockfish-1?opening=a%20b", practiceHref(opening = "a b", botId = "stockfish-1"))
    }

    @Test fun numberedLineFromWhiteOrBlack() {
        assertEquals("1. e4 e5 2. Nf3", numberedLine(listOf("e4", "e5", "Nf3")))
        assertEquals("1… e5 2. Nf3", numberedLine(listOf("e5", "Nf3"), startBlack = true))
        assertEquals("1. ♘f3", numberedLine(listOf("Nf3")) { it.replace("N", "♘") })
        assertEquals("", numberedLine(emptyList()))
    }

    @Test fun trainingScheduleGrowsWithPerfectRuns() {
        val now = 1_000_000L
        val r1 = nextTrainRecord(null, perfect = true, scorePct = 100, now = now)
        assertEquals(1, r1.streak)
        assertEquals(now + DAY_MS, r1.due)
        val r2 = nextTrainRecord(r1, true, 100, now)
        assertEquals(now + 3 * DAY_MS, r2.due)
        val r3 = nextTrainRecord(r2, true, 100, now)
        assertTrue(r3.isLearned)
        val miss = nextTrainRecord(r3, false, 40, now)
        assertEquals(0, miss.streak)
        assertEquals(100, miss.best)
        assertEquals(4, miss.runs)
        assertEquals(now, miss.due)
        assertTrue(miss.isDue(now))
        // Long streaks cap at 30 days.
        var r = r3
        repeat(10) { r = nextTrainRecord(r, true, 100, now) }
        assertEquals(now + 30 * DAY_MS, r.due)
    }

    @Test fun dueLabels() {
        val now = 10 * DAY_MS
        assertNull(dueLabelKey(null, now))
        assertEquals("openings.due.now" to 0, dueLabelKey(TrainRecord(due = now), now))
        assertEquals("openings.due.tomorrow" to 1, dueLabelKey(TrainRecord(due = now + 3_600_000), now))
        assertEquals("openings.due.inDays" to 3, dueLabelKey(TrainRecord(due = now + 3 * DAY_MS), now))
    }

    @Test fun trainMemoryPersistsInTheLocalStore() {
        val store = memStore()
        val mem = TrainMemory(store)
        mem.save("a", true, 100, 5L)
        mem.save("b", false, 50, 5L)
        assertEquals(setOf("a", "b"), mem.all().keys)
        // Unknown openings are pruned when the valid ids are known.
        mem.save("a", true, 100, 6L, validIds = setOf("a"))
        assertEquals(setOf("a"), TrainMemory(store).all().keys)
        assertEquals(2, mem.get("a")!!.streak)
    }

    private fun op(id: String, name: String, side: String = "white", level: String = "beginner", family: String = "", pop: Int = 5, eco: String = "C00", moves: String = "") =
        libraryItem(Opening(id = id, name = name, side = side, level = level, family = family, popularity = pop, eco = eco, moves = moves), START_FEN)

    @Test fun libraryFiltersAndSorts() {
        val items = listOf(
            op("italian", "Italian Game", family = "Italian", pop = 9, eco = "C50", moves = "1. e4 e5 2. Nf3 Nc6 3. Bc4"),
            op("sicilian", "Sicilian Defense", side = "black", family = "Sicilian", pop = 10, eco = "B20", moves = "1. e4 c5"),
            op("najdorf", "Sicilian: Najdorf", side = "black", level = "advanced", family = "Sicilian", pop = 8, eco = "B90"),
            op("london", "London System", family = "", pop = 7, eco = "D02"),
        )
        assertEquals(listOf("sicilian", "italian", "najdorf", "london"), filterOpenings(items, LibraryFilter()).map { it.o.id })
        assertEquals(listOf("sicilian", "najdorf"), filterOpenings(items, LibraryFilter(q = "sicil")).map { it.o.id })
        assertEquals(listOf("italian"), filterOpenings(items, LibraryFilter(q = "c50")).map { it.o.id })
        assertEquals(listOf("sicilian"), filterOpenings(items, LibraryFilter(q = "defense e4")).map { it.o.id })
        assertEquals(listOf("italian", "london"), filterOpenings(items, LibraryFilter(side = "white")).map { it.o.id })
        assertEquals(listOf("najdorf"), filterOpenings(items, LibraryFilter(level = "advanced")).map { it.o.id })
        assertEquals(listOf("italian", "london", "sicilian", "najdorf"), filterOpenings(items, LibraryFilter(sort = "name")).map { it.o.id })
        assertEquals(listOf("sicilian", "najdorf", "italian", "london"), filterOpenings(items, LibraryFilter(sort = "eco")).map { it.o.id })

        val groups = groupByFamily(filterOpenings(items, LibraryFilter()), "Other")
        assertEquals(listOf("Sicilian", "Italian", "Other"), groups.map { it.first })
        assertEquals(2, groups[0].second.size)
    }

    @Test fun popularityDotsRange() {
        assertEquals(1, popularityDots(0))
        assertEquals(3, popularityDots(5))
        assertEquals(5, popularityDots(10))
    }

    @Test fun localBookWeightsAndNames() {
        val f0 = START_FEN
        val f1 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"
        val f2 = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2"
        val f2b = "rnbqkbnr/pp1ppppp/8/2p5/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 2"
        val kp = Opening(id = "kp", name = "King's Pawn", popularity = 6, eco = "B00")
        val open = Opening(id = "open", name = "Open Game", popularity = 8, eco = "C20")
        val sic = Opening(id = "sic", name = "Sicilian", popularity = 10, eco = "B20")
        val book = buildLocalBook(
            listOf(
                kp to Line(listOf(f0, f1), listOf("e4"), listOf("e2e4")),
                open to Line(listOf(f0, f1, f2), listOf("e4", "e5"), listOf("e2e4", "e7e5")),
                sic to Line(listOf(f0, f1, f2b), listOf("e4", "c5"), listOf("e2e4", "c7c5")),
            ),
        )
        val start = book[fenKey(f0)]!!
        assertEquals(6 + 8 + 10, start.next["e2e4"]!!.weight)
        val afterE4 = book[fenKey(f1)]!!
        assertEquals("kp", afterE4.named!!.first.id)
        assertEquals(listOf("c7c5", "e7e5"), explorerRows(afterE4.next.values.toList()).map { it.first.uci })
        val rows = explorerRows(afterE4.next.values.toList())
        assertEquals(10.0 / 18 * 100, rows[0].second, 0.001)

        // The server answer wins when it has continuations; else the local book fills in.
        val server = OpeningMatch(OpeningRef("srv", "B00", "Server"), listOf(BookMove("d7d5", "d5", null, 3)))
        assertEquals(server, mergeLookup(f1, server, book))
        val merged = mergeLookup(f1, OpeningMatch(OpeningRef("srv", "B00", "Server")), book)!!
        assertEquals("srv", merged.opening!!.id)
        assertEquals(2, merged.continuations.size)
        assertNull(mergeLookup("8/8/8/8/8/8/8/8 w - - 0 1", null, book))
        assertTrue(explorerRows(emptyList()).isEmpty())
    }

    @Test fun equalWeightsSplitEvenly() {
        val rows = explorerRows(listOf(BookMove("a2a3", "a3", null, 0), BookMove("b2b3", "b3", null, 0)))
        assertEquals(50.0, rows[0].second, 0.001)
        assertFalse(rows.isEmpty())
    }
}
