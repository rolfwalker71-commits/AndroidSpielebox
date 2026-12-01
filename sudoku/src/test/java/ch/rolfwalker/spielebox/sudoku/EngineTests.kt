package ch.rolfwalker.spielebox.sudoku

import ch.rolfwalker.spielebox.core.SeededRandom
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Portiert aus EngineTests.swift und KillerTests.swift der iOS-App. */
class EngineTests {
    @Test
    fun sudokuGeneratorIsValidAndUnique() {
        for (d in SudokuDifficulty.entries) {
            val p = SudokuEngine.generate(d, SeededRandom(SeededRandom.seed("test-${d.raw}")))
            assertEquals("$d nicht eindeutig", 1, SudokuEngine.countSolutions(p.puzzle))
            assertArrayEquals("$d Lösung weicht ab", p.solution, SudokuEngine.solve(p.puzzle))
            val clues = p.puzzle.count { it != 0 }
            assertEquals("$d Schwierigkeit", d.requiresSinglesOnly, SudokuEngine.solvableBySingles(p.puzzle))
            assertTrue(clues <= d.targetClues + 8)
        }
    }

    @Test
    fun sudokuIsDeterministic() {
        assertArrayEquals(
            SudokuEngine.generate(SudokuDifficulty.MITTEL, SeededRandom(42uL)).puzzle,
            SudokuEngine.generate(SudokuDifficulty.MITTEL, SeededRandom(42uL)).puzzle,
        )
    }

    @Test
    fun sudokuEnterUndoHintAndCompletion() {
        val p = SudokuEngine.generate(SudokuDifficulty.LEICHT, SeededRandom(7uL))
        val g = SudokuGame.fromPuzzle(SudokuDifficulty.LEICHT, puzzle = p)
        val empty = (0 until 81).filter { g.values[it] == 0 }
        val i = empty[0]
        val right = g.solution[i]
        val wrong = if (right == 1) 2 else 1

        assertTrue(g.enter(wrong, i, notesMode = false))
        assertEquals(1, g.mistakes)
        assertTrue(g.isWrong(i))
        g.undo()
        assertEquals(0, g.values[i])

        // Notizen setzen und beim Eintragen der Zahl in Nachbarfeldern entfernen
        val peer = SudokuEngine.peers(i).first { g.values[it] == 0 }
        g.enter(right, peer, notesMode = true)
        assertNotEquals(0, g.notes[peer])
        assertFalse(g.enter(right, i, notesMode = false))
        assertEquals(0, g.notes[peer] and (1 shl right))

        // Givens sind unveränderlich
        val given = (0 until 81).first { g.isGiven(it) }
        g.enter(5, given, notesMode = false)
        assertEquals(g.givens[given], g.values[given])

        // Rest per Tipp lösen
        while (!g.completed) assertNotNull(g.hint(null))
        assertArrayEquals(g.solution, g.values)
        assertTrue(g.hints > 0)
    }

    @Test
    fun killerGeneratorIsValidAndUnique() {
        for (d in KillerEngine.levels) {
            for (i in 0 until 4) {
                val start = System.nanoTime()
                val p = KillerEngine.generate(d, SeededRandom(SeededRandom.seed("killer-${d.raw}-$i")))
                val t = (System.nanoTime() - start) / 1e9
                // Käfige decken alle Felder genau einmal ab
                assertEquals((0 until 81).toList(), p.cages.flatMap { it.cells }.sorted())
                for (c in p.cages) {
                    assertEquals(c.sum, c.cells.sumOf { p.solution[it] })
                    assertEquals("Zahl doppelt im Käfig", c.cells.size, c.cells.map { p.solution[it] }.toSet().size)
                    assertTrue(c.cells.size <= 5)
                }
                assertEquals("$d nicht eindeutig", 1, KillerEngine.solutionCount(p.cages, p.givens))
                println("Killer ${d.raw} #$i: ${p.cages.size} Käfige, ${p.givens.count { it != 0 }} Vorgaben, ${"%.2f".format(t)} s")
                assertTrue(t < 8)
            }
        }
    }

    @Test
    fun killerGameConflictsAndCompletion() {
        val g = SudokuGame.newKiller(SudokuDifficulty.LEICHT)
        assertTrue(g.isKiller)
        assertEquals("killer-leicht", g.category)
        while (!g.completed) assertNotNull(g.hint(null))
        assertArrayEquals(g.solution, g.values)
        assertTrue(g.conflicts.isEmpty())
    }

    @Test
    fun gameSerializationRoundTrip() {
        val g = SudokuGame.newKiller(SudokuDifficulty.MITTEL)
        g.enter(g.solution[(0 until 81).first { g.values[it] == 0 }], (0 until 81).first { g.values[it] == 0 }, notesMode = false)
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val back = json.decodeFromString(SudokuGame.serializer(), json.encodeToString(SudokuGame.serializer(), g))
        assertArrayEquals(g.values, back.values)
        assertEquals(g.cages, back.cages)
        assertEquals(g.undoStack, back.undoStack)
        assertEquals(SudokuDifficulty.MITTEL, back.difficulty)
        assertTrue(back.isKiller)
    }

    @Test
    fun conflictsDetectRowAndCageSum() {
        val g = SudokuGame.fromPuzzle(SudokuDifficulty.LEICHT, puzzle = SudokuEngine.generate(SudokuDifficulty.LEICHT, SeededRandom(3uL)))
        val i = (0 until 81).first { g.values[it] == 0 }
        val clash = SudokuEngine.peers(i).first { g.values[it] != 0 }
        g.enter(g.values[clash], i, notesMode = false)
        assertTrue(i in g.conflicts && clash in g.conflicts)
    }
}
