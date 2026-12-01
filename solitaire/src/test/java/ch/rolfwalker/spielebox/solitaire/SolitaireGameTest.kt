package ch.rolfwalker.spielebox.solitaire

import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolitaireGameTest {
    private fun T(i: Int) = SolitairePile.Tableau(i)
    private fun F(i: Int) = SolitairePile.Foundation(i)

    @Test
    fun dealAndMoves() {
        val g = SolitaireGame.deal(3, SeededRandom(11uL))
        assertEquals(24, g.stock.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), g.tableau.map { it.size })
        assertEquals(52, (g.stock + g.tableau.flatten()).toSet().size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6), g.down)

        // Aufdecken: 3 Karten, dann Rückgängig
        assertTrue(g.drawFromStock())
        assertEquals(3, g.waste.size)
        assertEquals(21, g.stock.size)
        g.undo()
        assertEquals(0, g.waste.size)
        assertEquals(24, g.stock.size)
        // Ganzer Stapel durch und wieder zurück
        repeat(8) { g.drawFromStock() }
        assertTrue(g.stock.isEmpty())
        assertTrue(g.drawFromStock())
        assertEquals(24, g.stock.size)
        assertTrue(g.waste.isEmpty())
    }

    @Test
    fun foundationAndTableauRules() {
        val g = SolitaireGame.deal(1, SeededRandom(1uL))
        g.tableau = mutableListOf(mutableListOf(0), mutableListOf(13), mutableListOf(1), mutableListOf(14), mutableListOf(26 + 12), mutableListOf(), mutableListOf())
        g.down = MutableList(7) { 0 }
        g.stock = mutableListOf()
        assertTrue(g.canMove(T(0), 1, F(0)))
        assertFalse(g.canMove(T(2), 1, F(0)))      // Pik 2 vor Pik Ass nicht
        assertTrue(g.move(T(0), 1, F(0)))
        assertTrue(g.move(T(2), 1, F(0)))
        assertFalse(g.canMove(T(3), 1, F(0)))      // falsche Farbe
        // König nur auf leeren Stapel
        assertTrue(g.canMove(T(4), 1, T(5)))
        assertFalse(g.canMove(T(3), 1, T(6)))
        // Rote Dame auf schwarzen König
        g.tableau[3] = mutableListOf(13 + 11)
        assertTrue(g.canMove(T(3), 1, T(4)))
        assertTrue(g.move(T(3), 1, T(4)))
        assertEquals(2, g.tableau[4].size)
    }

    @Test
    fun flipAfterMoveAndAutoComplete() {
        val rng = SeededRandom(2uL)
        val g = SolitaireGame.deal(1, rng)
        g.tableau = mutableListOf(mutableListOf(5, 0), mutableListOf(), mutableListOf(), mutableListOf(), mutableListOf(), mutableListOf(), mutableListOf())
        g.down = mutableListOf(1, 0, 0, 0, 0, 0, 0)
        assertTrue(g.move(T(0), 1, F(0)))
        assertEquals("oberste Karte muss aufgedeckt werden", 0, g.down[0])

        // Alles aufgedeckt, Stapel leer -> Auto-Fertigstellen führt zum Sieg
        val full = SolitaireGame.deal(1, rng)
        full.stock = mutableListOf(); full.waste = mutableListOf()
        full.foundations = MutableList(4) { mutableListOf() }
        full.tableau = MutableList(7) { mutableListOf() }
        for (s in 0 until 4) full.tableau[s] = (12 downTo 0).map { s * 13 + it }.toMutableList()
        full.down = MutableList(7) { 0 }
        assertTrue(full.canAutoComplete)
        while (true) {
            val step = full.autoStep() ?: break
            assertTrue(full.move(step.first, 1, step.second))
        }
        assertTrue(full.completed)
        assertEquals(52, full.foundationCount)
    }

    @Test
    fun hintIsLegalAndSaveRoundTrip() {
        for (seed in 0 until 20) {
            val g = SolitaireGame.deal(if (seed % 2 == 0) 1 else 3, SeededRandom(seed.toULong()))
            // 200 Hinweise nacheinander ausführen: nie ein unerlaubter Zug
            for (i in 0 until 200) {
                if (g.completed) break
                val h = g.hint() ?: break
                val to = h.to
                if (to != null) {
                    assertTrue("Tipp unerlaubt (seed $seed)", g.canMove(h.from, h.count, to))
                    g.move(h.from, h.count, to)
                } else {
                    assertTrue(g.drawFromStock())
                }
            }
            assertEquals(52, (g.stock + g.waste + g.foundations.flatten() + g.tableau.flatten()).toSet().size)
        }
        val g = SolitaireGame.deal(3, SeededRandom(5uL))
        g.drawFromStock()
        val text = Store.json.encodeToString(SolitaireGame.serializer(), g)
        val back = Store.json.decodeFromString(SolitaireGame.serializer(), text)
        assertEquals(g.tableau, back.tableau)
        assertEquals(g.stock, back.stock)
        assertEquals(g.waste, back.waste)
        assertEquals(g.undoStack, back.undoStack)
        assertEquals(3, back.drawCount)
        // Rückgängig nach dem Laden
        back.undo()
        assertEquals(24, back.stock.size)
        assertNotNull(Json.parseToJsonElement(text))
    }

    /** Ausgabe des Swift-Codes (SolitaireGame.swift + SeededRandom.swift mit swiftc kompiliert). */
    @Test
    fun dealMatchesSwift() {
        val g = SolitaireGame.deal(1, SeededRandom(11uL))
        assertEquals(
            listOf(listOf(13), listOf(33, 27), listOf(11, 30, 9), listOf(41, 22, 50, 16), listOf(20, 48, 8, 12, 23),
                listOf(37, 3, 42, 44, 24, 46), listOf(18, 35, 6, 0, 5, 45, 36)),
            g.tableau,
        )
        assertEquals(listOf(49, 43, 34, 17, 21, 14, 19, 38, 40, 26, 39, 32, 2, 51, 28, 25, 10, 1, 4, 15, 31, 47, 7, 29), g.stock)

        val g2 = SolitaireGame.deal(1, SeededRandom(12345uL))
        assertEquals(
            listOf(listOf(10), listOf(7, 0), listOf(27, 20, 2), listOf(25, 28, 46, 16), listOf(6, 42, 47, 50, 1),
                listOf(44, 34, 45, 30, 23, 29), listOf(26, 4, 14, 33, 5, 19, 32)),
            g2.tableau,
        )
        assertEquals(listOf(3, 12, 49, 48, 35, 8, 36, 39, 41, 43, 31, 18, 24, 13, 40, 37, 22, 38, 9, 21, 15, 17, 51, 11), g2.stock)
    }

    /** 40 Tipps nacheinander ergeben denselben Stand wie in Swift. */
    @Test
    fun hintSequenceMatchesSwift() {
        val g = SolitaireGame.deal(1, SeededRandom(11uL))
        val log = mutableListOf<String>()
        repeat(40) {
            val h = g.hint() ?: return@repeat
            log.add(describe(h))
            val to = h.to
            if (to != null) g.move(h.from, h.count, to) else g.drawFromStock()
        }
        assertEquals(40, g.moves)
        assertEquals(10, g.foundationCount)
        assertEquals(listOf(29, 31, 15, 4, 10, 51, 32, 38), g.waste)
        assertEquals(5, g.stock.size)
        assertEquals(
            "tableau(0)/1/foundation(1),tableau(2)/1/tableau(4),tableau(3)/1/tableau(2),tableau(6)/1/tableau(3),stock/1/nil,stock/1/nil,stock/1/nil," +
                "waste/1/tableau(4),waste/1/tableau(4),tableau(6)/1/tableau(4),tableau(6)/1/tableau(4),tableau(6)/1/foundation(0),tableau(6)/1/tableau(5)",
            log.take(13).joinToString(","),
        )
    }

    private fun name(p: SolitairePile?): String = when (p) {
        null -> "nil"
        SolitairePile.Stock -> "stock"
        SolitairePile.Waste -> "waste"
        is SolitairePile.Foundation -> "foundation(${p.suit})"
        is SolitairePile.Tableau -> "tableau(${p.index})"
    }

    private fun describe(h: SolitaireHint) = "${name(h.from)}/${h.count}/${name(h.to)}"

    @Test
    fun cardsAndLayout() {
        assertEquals("Pik Ass", Cards.name(0))
        assertEquals("Herz König", Cards.name(25))
        assertEquals("Karo Dame", Cards.name(50))
        assertEquals("B", Cards.rankText(10))
        assertTrue(Cards.isRed(13)); assertFalse(Cards.isRed(26))

        // Handy hochkant, Handy quer und Tablet: sieben Spalten passen immer in die Breite.
        for ((w, h) in listOf(360f to 600f, 780f to 290f, 1280f to 700f, 800f to 1100f)) {
            val L = SolitaireLayout(w, h)
            assertTrue(L.colX(6) + L.cardW <= w + 0.01f)
            assertTrue(L.cardW <= 150f)
            assertTrue(L.cardH <= h * 0.16f * 1.42f + 0.01f || L.cardW == 20f)
            val g = SolitaireGame.deal(3, SeededRandom(7uL))
            val places = L.places(g)
            assertEquals(52, places.size)
            // Tableau: oberste Karte aufgedeckt, Rest verdeckt
            assertTrue(places[g.tableau[6].last()].faceUp)
            assertFalse(places[g.tableau[6].first()].faceUp)
        }
    }
}
