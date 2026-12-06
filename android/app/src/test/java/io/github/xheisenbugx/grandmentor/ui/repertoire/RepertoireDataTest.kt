package io.github.xheisenbugx.grandmentor.ui.repertoire

import io.github.xheisenbugx.grandmentor.core.GmJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RepertoireDataTest {
    private fun node(id: Long, parent: Long, ply: Int, san: String, mine: Boolean, reps: Int = 0, due: Long = 0, isDue: Boolean = false) =
        RepNode(id = id, parentId = parent, ply = ply, san = san, uci = "a2a3", mine = mine, reps = reps, due = due, isDue = isDue)

    private val nodes = listOf(
        node(1, 0, 1, "e4", true),
        node(2, 1, 2, "e5", false),
        node(3, 1, 2, "c5", false),
        node(4, 2, 3, "Nf3", true),
        node(5, 3, 3, "Nf3", true),
    )

    @Test fun treeIndexPathsAndCounts() {
        val idx = TreeIndex(nodes)
        assertEquals(listOf(1L), idx.children(0).map { it.id })
        assertEquals(listOf(2L, 3L), idx.children(1).map { it.id })
        assertEquals(listOf("e4", "e5", "Nf3"), idx.pathTo(4).map { it.san })
        assertTrue(idx.pathTo(0).isEmpty())
        assertEquals(1, idx.nextPly(0))
        assertEquals(3, idx.nextPly(2))
        assertEquals(5, idx.countSubtree(1))
        assertEquals(2, idx.countSubtree(3))
    }

    @Test fun moveNumbersAndLabels() {
        assertEquals("1.", moveNo(1))
        assertEquals("1…", moveNo(2))
        assertEquals("7.", moveNo(13))
        assertEquals("1… e5", moveLabel(2, "e5"))
        assertEquals("1. e4 e5 2. Nf3", numbered(listOf(1 to "e4", 2 to "e5", 3 to "Nf3")))
        assertEquals("1… e5 2. Nf3", numbered(listOf(2 to "e5", 3 to "Nf3")))
        assertTrue(isMyPly(1, "white"))
        assertFalse(isMyPly(1, "black"))
        assertTrue(isMyPly(2, "black"))
    }

    @Test fun dueTexts() {
        val now = 1_000_000L
        assertNull(dueTextKey(node(1, 0, 2, "e5", false), now))
        assertEquals("repertoire.card.new" to 0, dueTextKey(node(1, 0, 1, "e4", true), now))
        assertEquals("repertoire.card.dueNow" to 0, dueTextKey(node(1, 0, 1, "e4", true, reps = 1, due = now - 5), now))
        assertEquals("repertoire.card.dueToday" to 0, dueTextKey(node(1, 0, 1, "e4", true, reps = 1, due = now + 3600), now))
        assertEquals("repertoire.card.dueIn" to 3, dueTextKey(node(1, 0, 1, "e4", true, reps = 1, due = now + 3 * 86_400), now))
    }

    @Test fun resultsFromTheRepertoireSide() {
        assertEquals("win", deviationResult("1-0", "white"))
        assertEquals("loss", deviationResult("1-0", "black"))
        assertEquals("win", deviationResult("0-1", "black"))
        assertEquals("draw", deviationResult("1/2-1/2", "white"))
        assertEquals("draw", deviationResult("*", "white"))
        assertTrue(sameUci("E2E4", "e2e4"))
    }

    @Test fun decodesServerJson() {
        val tree = GmJson.decodeFromString<RepTree>(
            """{"side":"white","max_nodes":10,"stats":{"nodes":2,"cards":1,"lines":1,"due":1,"new":0,"learned":0,"depth":2},
               "nodes":[{"id":7,"parent_id":0,"side":"white","ply":1,"uci":"e2e4","san":"e4","fen":"x","note":"hi","mine":true,
               "ease":2.5,"interval_days":1.0,"reps":1,"lapses":0,"due":5,"is_due":true,"last_review":3}]}""",
        )
        assertEquals(10, tree.maxNodes)
        assertEquals(1, tree.stats.due)
        assertTrue(tree.nodes.single().isDue)
        assertEquals("hi", tree.nodes.single().note)
        val add = GmJson.decodeFromString<AddOutcome>("""{"added":0,"removed":0,"path":[],"conflict":{"ply":1,"existing_uci":"e2e4","existing_san":"e4","new_uci":"d2d4","new_san":"d4"}}""")
        assertEquals("d4", add.conflict!!.newSan)
    }
}
