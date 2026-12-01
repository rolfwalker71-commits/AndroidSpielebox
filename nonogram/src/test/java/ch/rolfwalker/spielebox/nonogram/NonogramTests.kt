package ch.rolfwalker.spielebox.nonogram

import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NonogramTests {
    private fun bits(a: List<Boolean>) = a.joinToString("") { if (it) "1" else "0" }

    /** Referenzwerte aus dem Swift-Code (siehe Bericht): `DAILY <key> <size> <bits>` und `NONO <size> <seed> <bits>`. */
    private val reference: List<List<String>> by lazy {
        javaClass.classLoader!!.getResource("swift-reference.txt")!!.readText()
            .lines().filter { it.isNotBlank() }.map { it.split(" ") }
    }

    @Test
    fun cluesAndLineSolver() {
        assertEquals(listOf(2, 1), NonogramEngine.clues(listOf(true, true, false, true)))
        assertEquals(listOf(0), NonogramEngine.clues(listOf(false, false)))
        // 5 Felder, Block 4: mittlere drei sicher gefüllt.
        assertArrayEquals(intArrayOf(0, 1, 1, 1, 0), NonogramEngine.solveLine(listOf(4), intArrayOf(0, 0, 0, 0, 0)))
        // Widerspruch erkennen
        assertNull(NonogramEngine.solveLine(listOf(3), intArrayOf(1, 2, 2, 1, 0)))
        // Leere Linie
        assertArrayEquals(intArrayOf(2, 2, 2), NonogramEngine.solveLine(listOf(0), intArrayOf(0, 0, 0)))
        // 1 1 in 3 Feldern: eindeutig X.X
        assertArrayEquals(intArrayOf(1, 2, 1), NonogramEngine.solveLine(listOf(1, 1), intArrayOf(0, 0, 0)))
    }

    @Test
    fun generatorSolvable() {
        for (size in NonogramSize.entries) {
            val start = System.nanoTime()
            for (i in 0 until 5) {
                val p = NonogramEngine.generate(size, SeededRandom((1000 + i).toULong()))
                assertTrue("$size Nr. $i nicht logisch lösbar", NonogramEngine.isLineSolvable(p))
                assertTrue(p.solution.contains(true))
            }
            println("Nonogramm ${size.title}: 5 Stück in ${"%.2f".format((System.nanoTime() - start) / 1e9)} s")
        }
    }

    @Test
    fun generatorMatchesSwift() {
        val rows = reference.filter { it[0] == "NONO" }
        assertEquals(15, rows.size)
        for (r in rows) {
            val size = NonogramSize.entries.first { it.raw == r[1].toInt() }
            val p = NonogramEngine.generate(size, SeededRandom(r[2].toULong()))
            assertEquals("Seed ${r[2]}, ${size.title}", r[3], bits(p.solution))
        }
    }

    @Test
    fun dailyMatchesSwift() {
        val rows = reference.filter { it[0] == "DAILY" }
        assertEquals(9, rows.size)
        for (r in rows) {
            val size = NonogramSize.entries.first { it.raw == r[2].toInt() }
            val g = NonogramGame.new(size, dailyKey = r[1])
            assertEquals("Tagesrätsel ${r[1]} ${size.title}", r[3], bits(g.puzzle.solution))
            assertEquals(r[1], g.dailyKey)
        }
        // Fester Wert für den 01.12.2026 (10 × 10, wie auf der iOS-Startseite).
        assertEquals(
            "1111110000011111000000111100100001110011010011001101001001011110111000110000000011011010000000010000",
            bits(NonogramGame.new(NonogramSize.S10, "20261201").puzzle.solution),
        )
    }

    @Test
    fun strokeUndoAndCompletion() {
        val p = NonogramEngine.generate(NonogramSize.S5, SeededRandom(5uL))
        val g = NonogramGame(size = NonogramSize.S5, dailyKey = null, puzzle = p)
        val target = g.strokeTarget(first = 0, markMode = false)
        assertEquals(NonogramGame.FILLED, target.target)
        g.apply(listOf(0, 1, 2), target.target, target.clearing, autoComplete = false)
        assertEquals(3, (0..2).count { g.cells[it] == NonogramGame.FILLED })
        g.undo()
        assertEquals(0, g.cells.count { it != 0 })

        // Alle richtigen Felder füllen -> gelöst
        val solution = (0 until 25).filter { p.solution[it] }
        g.apply(solution, NonogramGame.FILLED, null, autoComplete = false)
        assertTrue(g.completed)
        assertEquals(0, g.wrongCount)
    }

    @Test
    fun autoCrossAndHint() {
        val sol = listOf(true, true, false, false, false, true) + List(19) { false }
        val p = NonogramEngine.puzzle(sol, 5)
        val g = NonogramGame(size = NonogramSize.S5, dailyKey = null, puzzle = p)
        g.apply(listOf(0, 1), NonogramGame.FILLED, null, autoComplete = true)
        // Zeile 0 erfüllt -> Rest der Zeile als leer markiert
        assertEquals(NonogramGame.EMPTY, g.cells[2])
        assertNotNull(g.hint())
        assertEquals(1, g.hints)
    }

    @Test
    fun clearingStrokeOnlyClearsOwnMarks() {
        val p = NonogramEngine.generate(NonogramSize.S5, SeededRandom(9uL))
        val g = NonogramGame(size = NonogramSize.S5, puzzle = p)
        g.apply(listOf(0), NonogramGame.EMPTY, null, autoComplete = false)
        g.apply(listOf(1), NonogramGame.FILLED, null, autoComplete = false)
        val t = g.strokeTarget(first = 0, markMode = true)
        assertEquals(NonogramGame.UNKNOWN, t.target)
        g.apply(listOf(0, 1), t.target, t.clearing, autoComplete = false)
        assertEquals(NonogramGame.UNKNOWN, g.cells[0])
        assertEquals(NonogramGame.FILLED, g.cells[1])
    }

    @Test
    fun serializationRoundTrip() {
        val g = NonogramGame.new(NonogramSize.S10)
        g.apply(listOf(0, 1, 2), NonogramGame.FILLED, null, autoComplete = true)
        g.elapsed = 42.0
        val text = Store.json.encodeToString(NonogramGame.serializer(), g)
        val back = Json { ignoreUnknownKeys = true }.decodeFromString(NonogramGame.serializer(), text)
        assertEquals(g.puzzle, back.puzzle)
        assertArrayEquals(g.cells, back.cells)
        assertEquals(42.0, back.elapsed, 0.0)
        assertEquals(g.undoStack, back.undoStack)
    }
}
