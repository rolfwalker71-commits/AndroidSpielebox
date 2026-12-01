package ch.rolfwalker.spielebox.sudoku

import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.openFields
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Spielstand eines Sudokus oder Killer-Sudokus (komplett speicherbar).
 *
 * Wie das Swift-`struct` veränderbar; die Oberfläche arbeitet immer auf einer Kopie ([copyGame]).
 */
@Serializable
class SudokuGame(
    var difficulty: SudokuDifficulty,
    /** Gesetzt bei einem Tagesrätsel, z. B. «20261017». */
    var dailyKey: String? = null,
    val givens: IntArray,
    val solution: IntArray,
    var values: IntArray,
    var notes: IntArray,
    var elapsed: Double = 0.0,
    var mistakes: Int = 0,
    var hints: Int = 0,
    var completed: Boolean = false,
    /** Nur beim Killer-Sudoku: die Käfige mit ihren Summen. */
    var cages: List<KillerCage>? = null,
    /** Je Zug die vorherigen Zustände aller veränderten Felder. */
    var undoStack: MutableList<List<CellState>> = mutableListOf(),
) {
    @Serializable
    data class CellState(val index: Int, val value: Int, val notes: Int)

    val isKiller: Boolean get() = cages != null
    /** Statistik-Kategorie, z. B. «sudoku-mittel» oder «killer-leicht». */
    val category: String get() = "${if (isKiller) "killer" else "sudoku"}-${difficulty.raw}"
    val kind: GameKind get() = if (isKiller) GameKind.KILLER else GameKind.SUDOKU
    /** Anzahl leerer Felder. */
    val openCount: Int get() = values.count { it == 0 }

    /** Unabhängige Kopie (Swift-Wertsemantik). */
    fun copyGame(): SudokuGame = SudokuGame(
        difficulty, dailyKey, givens.copyOf(), solution.copyOf(), values.copyOf(), notes.copyOf(),
        elapsed, mistakes, hints, completed, cages, undoStack.toMutableList(),
    )

    fun isGiven(i: Int): Boolean = givens[i] != 0

    /** Felder, deren Zahl mit einem anderen Feld in Zeile, Spalte oder Block kollidiert. */
    val conflicts: Set<Int>
        get() {
            val result = HashSet<Int>()
            for (i in 0 until 81) {
                if (values[i] == 0) continue
                for (p in SudokuEngine.peers(i)) if (values[p] == values[i]) { result.add(i); result.add(p) }
            }
            for (cage in cages ?: emptyList()) {
                val seen = HashMap<Int, Int>()
                for (i in cage.cells) {
                    if (values[i] == 0) continue
                    seen[values[i]]?.let { other -> result.add(i); result.add(other) }
                    seen[values[i]] = i
                }
                // Käfig voll, aber Summe falsch
                if (cage.cells.all { values[it] != 0 } && cage.cells.sumOf { values[it] } != cage.sum) {
                    for (i in cage.cells) if (!isGiven(i)) result.add(i)
                }
            }
            return result
        }

    /** Eingetragene Zahl stimmt nicht mit der Lösung überein. */
    fun isWrong(i: Int): Boolean = !isGiven(i) && values[i] != 0 && values[i] != solution[i]

    fun count(digit: Int): Int = values.count { it == digit }

    // Eingaben

    /** Zahl oder Notiz setzen. Gibt `true` zurück, wenn eine falsche Zahl gesetzt wurde. */
    fun enter(digit: Int, at: Int, notesMode: Boolean, cleanNotes: Boolean = true): Boolean {
        val i = at
        if (completed || isGiven(i) || digit !in 1..9) return false
        val before = mutableListOf(CellState(i, values[i], notes[i]))
        var madeMistake = false

        if (notesMode) {
            if (values[i] != 0) return false
            notes[i] = notes[i] xor (1 shl digit)
        } else if (values[i] == digit) {
            values[i] = 0                       // gleiche Zahl nochmals: löschen
        } else {
            values[i] = digit
            notes[i] = 0
            if (values[i] != solution[i]) { mistakes += 1; madeMistake = true }
            if (cleanNotes) {
                for (p in SudokuEngine.peers(i)) {
                    if (notes[p] and (1 shl digit) != 0) {
                        before.add(CellState(p, values[p], notes[p]))
                        notes[p] = notes[p] and (1 shl digit).inv()
                    }
                }
            }
        }
        undoStack.add(before)
        checkCompleted()
        return madeMistake
    }

    fun erase(at: Int) {
        val i = at
        if (completed || isGiven(i) || (values[i] == 0 && notes[i] == 0)) return
        undoStack.add(listOf(CellState(i, values[i], notes[i])))
        values[i] = 0
        notes[i] = 0
    }

    fun undo() {
        if (completed || undoStack.isEmpty()) return
        val last = undoStack.removeAt(undoStack.size - 1)
        for (s in last) { values[s.index] = s.value; notes[s.index] = s.notes }
    }

    /** Richtige Zahl für ein Feld eintragen. Ohne Auswahl: leeres Feld mit den wenigsten Kandidaten. */
    fun hint(selected: Int?): Int? {
        if (completed) return null
        var target: Int? = selected?.let { if (isGiven(it) || values[it] == solution[it]) null else it }
        if (target == null) {
            target = (0 until 81).filter { values[it] == 0 }
                .minByOrNull { Integer.bitCount(SudokuEngine.candidates(values, it)) }
        }
        val t = target ?: return null
        undoStack.add(listOf(CellState(t, values[t], notes[t])))
        values[t] = solution[t]
        notes[t] = 0
        hints += 1
        for (p in SudokuEngine.peers(t)) notes[p] = notes[p] and (1 shl solution[t]).inv()
        checkCompleted()
        return t
    }

    private fun checkCompleted() {
        if (values.contentEquals(solution)) completed = true
    }

    companion object {
        fun fromPuzzle(difficulty: SudokuDifficulty, dailyKey: String? = null, puzzle: SudokuEngine.Puzzle) = SudokuGame(
            difficulty = difficulty, dailyKey = dailyKey,
            givens = puzzle.puzzle.copyOf(), solution = puzzle.solution.copyOf(),
            values = puzzle.puzzle.copyOf(), notes = IntArray(81),
        )

        fun fromKiller(difficulty: SudokuDifficulty, killer: KillerEngine.Puzzle) = SudokuGame(
            difficulty = difficulty,
            givens = killer.givens.copyOf(), solution = killer.solution.copyOf(),
            values = killer.givens.copyOf(), notes = IntArray(81), cages = killer.cages,
        )

        /** Startwert-Text des Tagesrätsels, z. B. «sudoku-mittel-20261017» (wie iOS). */
        fun dailySeedText(difficulty: SudokuDifficulty, dailyKey: String): String = "sudoku-${difficulty.raw}-$dailyKey"

        /** Klassisches Sudoku; mit [dailyKey] (z. B. «20261017») das Tagesrätsel, gleich wie auf iOS. Schnell. */
        fun new(difficulty: SudokuDifficulty, dailyKey: String? = null): SudokuGame {
            val seed = dailyKey?.let { SeededRandom.seed(dailySeedText(difficulty, it)) } ?: SeededRandom.randomSeed()
            val rng = SeededRandom(seed)
            return fromPuzzle(difficulty, dailyKey, SudokuEngine.generate(difficulty, rng))
        }

        /** Tagesrätsel (immer Stufe «Mittel», wie in iOS `openDaily`). */
        fun daily(dayKey: String): SudokuGame = new(SudokuDifficulty.MITTEL, dayKey)

        /** Killer-Sudoku. Langsam (bis einige Sekunden): nicht im Hauptthread aufrufen, siehe [newKillerAsync]. */
        fun newKiller(difficulty: SudokuDifficulty): SudokuGame {
            val rng = SeededRandom(SeededRandom.randomSeed())
            return fromKiller(difficulty, KillerEngine.generate(difficulty, rng))
        }

        /** Killer-Sudoku im Hintergrund erzeugen (Dispatchers.Default). */
        suspend fun newKillerAsync(difficulty: SudokuDifficulty): SudokuGame =
            withContext(Dispatchers.Default) { newKiller(difficulty) }

        /** Schlüssel in `Store.daily` für das Tagesrätsel, z. B. «sudoku-20261017» (wie iOS). */
        fun dailyStoreKey(dayKey: String): String = "sudoku-$dayKey"
    }
}

/** Speicherplätze für klassisches Sudoku und Killer-Sudoku (wie `store.sudoku` / `store.killer` in iOS). */
object SudokuSaves {
    const val SUDOKU_KEY = "sudoku"
    const val KILLER_KEY = "killer"

    fun sudoku(store: Store): SudokuGame? = store.slot(SUDOKU_KEY, SudokuGame.serializer())
    fun killer(store: Store): SudokuGame? = store.slot(KILLER_KEY, SudokuGame.serializer())

    /** Wie `store.update(sudoku:)`: speichert im passenden Platz und markiert das Spiel als zuletzt gespielt. */
    fun save(store: Store, game: SudokuGame) {
        store.put(if (game.isKiller) KILLER_KEY else SUDOKU_KEY, SudokuGame.serializer(), game, game.kind)
    }

    /** Wie `store.clear(sudoku:)`. */
    fun clear(store: Store, game: SudokuGame) {
        store.put(if (game.isKiller) KILLER_KEY else SUDOKU_KEY, SudokuGame.serializer(), null)
    }

    /** Fortsetzen-Einträge, Texte wie iOS `WidgetSync.makeSnapshot` (Sudoku zuerst, dann Killer). */
    fun resumeEntries(store: Store): List<ResumeEntry> {
        val entries = ArrayList<ResumeEntry>()
        sudoku(store)?.let { g ->
            entries.add(ResumeEntry(
                GameKind.SUDOKU.raw,
                if (g.dailyKey == null) "Sudoku · ${g.difficulty.title}" else "Tagesrätsel Sudoku",
                openFields(g.openCount), g.elapsed,
            ))
        }
        killer(store)?.let { g ->
            entries.add(ResumeEntry(GameKind.KILLER.raw, "Killer-Sudoku · ${g.difficulty.title}", openFields(g.openCount), g.elapsed))
        }
        return entries
    }
}
