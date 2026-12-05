package ch.rolfwalker.spielebox.viergewinnt

import ch.rolfwalker.spielebox.core.PeerLink
import ch.rolfwalker.spielebox.core.SystemRandom
import ch.rolfwalker.spielebox.core.randomElement
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Connect4Tests {
    @Test
    fun winDetection() {
        val b = Connect4Board()
        repeat(3) { b.play(0); b.play(1) }
        assertEquals(0, b.winner)
        b.play(0)
        assertEquals(1, b.winner)
        assertEquals(4, b.winLine.size)
        assertFalse(b.canPlay(3))                 // vorbei
        // Diagonale
        val d = Connect4Board()
        for (c in listOf(0, 1, 1, 2, 2, 3, 2, 3, 3, 6, 3)) d.play(c)
        assertEquals("Diagonale 1", 1, d.winner)
    }

    @Test
    fun columnFillsAndBoardFull() {
        val b = Connect4Board()
        repeat(6) { assertNotNull(b.play(2)) }
        assertNull(b.play(2))
        assertNull(b.dropRow(2))
    }

    @Test
    fun aiBlocksAndWins() {
        // Rot hat drei in Spalte 0 -> Gelb (am Zug) muss blocken, Rot (am Zug) gewinnen.
        val b = Connect4Board()
        b.play(0); b.play(1); b.play(0); b.play(1); b.play(0)
        assertEquals("muss blocken", 0, Connect4AI.bestMove(b, Connect4Level.SCHWER))
        val w = Connect4Board()
        w.play(3); w.play(0); w.play(3); w.play(0); w.play(3); w.play(1)
        assertEquals("muss gewinnen", 3, Connect4AI.bestMove(w, Connect4Level.SCHWER))
    }

    @Test
    fun hardAIBeatsRandom() {
        var wins = 0
        repeat(6) {
            val b = Connect4Board()
            while (!b.isOver) {
                if (b.turn == 1) b.play(Connect4AI.bestMove(b, Connect4Level.MITTEL)!!)
                else b.play((0 until 7).filter { b.canPlay(it) }.randomElement(SystemRandom)!!)
            }
            if (b.winner == 1) wins += 1
        }
        assertTrue(wins >= 5)
    }

    @Test
    fun aiGameAgainstDeviceRuns() = runBlocking {
        val m = Connect4Model(Connect4Model.Mode.Ai(Connect4Level.LEICHT), this)
        var guard = 0
        while (!m.board.isOver && guard < 200) {
            guard++
            if (m.canTap) m.tap((0 until 7).first { m.board.canPlay(it) })
            delay(50)
        }
        assertTrue(m.board.isOver)
        assertEquals(1, m.wins.sum())
        coroutineContext.cancelChildren()
    }
}

class Connect4MessageTests {
    /** Beispiele wörtlich aus docs/ONLINE.md (gleich wie in der iOS-App). */
    @Test
    fun messageFormatMatchesContract() {
        val examples = listOf(
            """{"m":"move","col":3}""" to Connect4Message.Move(3),
            """{"m":"rematch"}""" to Connect4Message.Rematch,
            """{"m":"leave"}""" to Connect4Message.Leave,
        )
        for ((text, message) in examples) {
            assertEquals(message, Connect4Message.decode(text))
            assertEquals(text, message.encode().toString())
        }
        assertEquals(Connect4Message.Move(0), Connect4Message.decode("""{"m":"move","col":0,"extra":true}"""))
        for (bad in listOf("""{"m":"chat"}""", """{"type":"move","col":1}""", """{"m":"move","col":7}""", """{"m":"move","col":"1"}""", "x")) {
            assertNull(bad, Connect4Message.decode(bad))
        }
    }
}

class Connect4LinkedTests {
    private fun pair(): Pair<PeerLink, PeerLink> {
        val h = PeerLink(PeerLink.Role.HOST, "t")
        val g = PeerLink(PeerLink.Role.GUEST, "t")
        h.testSend = { d -> g.onData?.invoke(d) }
        g.testSend = { d -> h.onData?.invoke(d) }
        return h to g
    }

    @Test
    fun connect4OverLinkStaysInSyncAndRematches() = runBlocking {
        val (hl, gl) = pair()
        val h = Connect4Model(Connect4Model.Mode.Link(hl), this)
        val g = Connect4Model(Connect4Model.Mode.Link(gl), this)
        assertEquals(1, h.me)
        assertEquals(2, g.me)
        assertTrue(h.canTap)
        assertFalse(g.canTap)
        // Rot (Gastgeber) baut Spalte 0, Gelb Spalte 1 -> Rot gewinnt in 7 Zügen.
        repeat(3) {
            h.tap(0)
            assertEquals(h.board, g.board)
            g.tap(1)
            assertEquals(h.board, g.board)
        }
        g.tap(0)                      // Gelb ist nicht dran: ignoriert
        assertEquals(6, g.board.moves)
        h.tap(0)
        assertEquals(1, h.board.winner)
        assertEquals(1, g.board.winner)
        assertEquals(h.board, g.board)
        assertEquals(listOf(1, 0, 0), h.wins)
        assertEquals(listOf(1, 0, 0), g.wins)
        // Nochmal: erst wenn beide wollen
        h.rematch()
        assertTrue(h.board.isOver)
        g.rematch()
        assertFalse(h.board.isOver)
        assertFalse(g.board.isOver)
        assertEquals("in der zweiten Runde beginnt Gelb", 2, h.board.turn)
        assertEquals(2, g.board.turn)
        assertTrue(g.canTap)
        coroutineContext.cancelChildren()
    }

    @Test
    fun leaveIsSentOnce() = runBlocking {
        val (hl, gl) = pair()
        val h = Connect4Model(Connect4Model.Mode.Link(hl), this)
        val g = Connect4Model(Connect4Model.Mode.Link(gl), this)
        h.leave()
        assertTrue(g.opponentLeft)
        assertFalse(g.canTap)
    }
}
