package ch.rolfwalker.spielebox.binairo

import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BinairoTests {
    private fun tri(a: IntArray) = a.joinToString("") { if (it == -1) "." else it.toString() }

    @Test
    fun generatorLogicSolvableAndUnique() {
        for (size in BinairoSize.entries) {
            val start = System.nanoTime()
            for (i in 0 until 5) {
                val p = BinairoEngine.generate(size, SeededRandom((500 + i).toULong()))
                val n = size.raw
                assertTrue(BinairoEngine.valid(p.solution, n))
                assertFalse(p.solution.contains(-1))
                assertTrue("$size #$i nicht logisch lösbar", BinairoEngine.solvableByLogic(p.givens, n))
                assertEquals("$size #$i nicht eindeutig", 1, BinairoEngine.countSolutions(p.givens, n))
                val solved = p.givens.copyOf()
                assertNotNull(BinairoEngine.propagate(solved, n))
                assertArrayEquals(p.solution, solved)
            }
            println("Binairo ${size.title}: 5 Stück in ${"%.2f".format((System.nanoTime() - start) / 1e9)} s")
        }
    }

    /** Gleicher Startwert ergibt dasselbe Rätsel wie in Swift (Referenzwerte aus dem iOS-Code). */
    @Test
    fun generatorMatchesSwift() {
        val rows = javaClass.classLoader!!.getResource("swift-reference.txt")!!.readText()
            .lines().filter { it.startsWith("BIN ") }.map { it.split(" ") }
        assertEquals(12, rows.size)
        for (r in rows) {
            val size = BinairoSize.entries.first { it.raw == r[1].toInt() }
            val p = BinairoEngine.generate(size, SeededRandom(r[2].toULong()))
            assertEquals("Seed ${r[2]} ${size.title} Lösung", r[4], tri(p.solution))
            assertEquals("Seed ${r[2]} ${size.title} Vorgaben", r[3], tri(p.givens))
        }
    }

    @Test
    fun rulesPropagation() {
        // 0 0 _ _ _ _ -> Feld 2 muss 1 sein
        val g = IntArray(36) { -1 }
        g[0] = 0; g[1] = 0
        assertNotNull(BinairoEngine.propagate(g, 6))
        assertEquals(1, g[2])
        // Drei gleiche sind ungültig
        val bad = IntArray(36) { -1 }
        bad[0] = 1; bad[1] = 1; bad[2] = 1
        assertFalse(BinairoEngine.valid(bad, 6))
    }

    @Test
    fun gameCycleUndoHintAndCompletion() {
        val p = BinairoEngine.generate(BinairoSize.S6, SeededRandom(3uL))
        val g = BinairoGame(BinairoSize.S6, p)
        val i = (0 until 36).first { !g.isGiven(it) }
        val right = p.solution[i]
        // leer -> 0 -> 1 -> leer
        g.cycle(i)
        assertEquals(0, g.cells[i])
        g.cycle(i)
        assertEquals(1, g.cells[i])
        assertEquals(right != 1, g.isWrong(i))
        g.cycle(i)
        assertEquals(-1, g.cells[i])
        g.undo()
        assertEquals(1, g.cells[i])
        // Vorgaben bleiben
        val given = (0 until 36).first { g.isGiven(it) }
        g.cycle(given)
        assertEquals(p.givens[given], g.cells[given])
        while (!g.completed) assertNotNull(g.hint())
        assertArrayEquals(g.solution, g.cells)
        assertTrue(g.conflicts.isEmpty())
    }

    @Test
    fun conflictsDetectDuplicateLinesAndTriples() {
        val p = BinairoEngine.generate(BinairoSize.S6, SeededRandom(8uL))
        val g = BinairoGame(BinairoSize.S6, p.givens.copyOf().also { it.fill(-1) }, p.solution)
        for (c in 0 until 3) g.set(c, 0)
        assertEquals(setOf(0, 1, 2), g.conflicts)
    }

    @Test
    fun serializationRoundTrip() {
        val g = BinairoGame(BinairoSize.S8, BinairoEngine.generate(BinairoSize.S8, SeededRandom(1uL)))
        val i = (0 until 64).first { !g.isGiven(it) }
        g.cycle(i)
        g.mistakes = 2
        val text = Store.json.encodeToString(BinairoGame.serializer(), g)
        val back = Store.json.decodeFromString(BinairoGame.serializer(), text)
        assertArrayEquals(g.cells, back.cells)
        assertArrayEquals(g.givens, back.givens)
        assertEquals(2, back.mistakes)
        assertEquals(g.undoStack, back.undoStack)
    }
}
