package ch.rolfwalker.spielebox.nonogram

import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.SystemRandom
import ch.rolfwalker.spielebox.core.randomElement
import kotlinx.serialization.Serializable

/** Spielstand eines Nonogramms (veränderlich wie das Swift-`struct` mit `mutating`-Funktionen). */
@Serializable
class NonogramGame(
    var size: NonogramSize,
    var dailyKey: String? = null,
    val puzzle: NonogramPuzzle,
    var cells: IntArray = IntArray(size.raw * size.raw),
    var elapsed: Double = 0.0,
    var hints: Int = 0,
    var completed: Boolean = false,
    var undoStack: MutableList<List<CellChange>> = mutableListOf(),
) {
    @Serializable
    data class CellChange(val index: Int, val old: Int)

    /** Ergebnis von [strokeTarget]. */
    data class StrokeTarget(val target: Int, val clearing: Int?)

    val category: String get() = "nonogram-${size.raw}"
    val n: Int get() = size.raw

    // Linienprüfung

    fun rowState(r: Int): List<Boolean> = (0 until n).map { cells[r * n + it] == FILLED }
    fun colState(c: Int): List<Boolean> = (0 until n).map { cells[it * n + c] == FILLED }

    fun rowSatisfied(r: Int): Boolean = NonogramEngine.clues(rowState(r)) == puzzle.rowClues[r]
    fun colSatisfied(c: Int): Boolean = NonogramEngine.clues(colState(c)) == puzzle.colClues[c]

    /** Ausgefülltes Feld stimmt nicht mit der Lösung überein, oder als leer markiertes Feld ist eigentlich ausgefüllt. */
    fun isWrong(i: Int): Boolean =
        (cells[i] == FILLED && !puzzle.solution[i]) || (cells[i] == EMPTY && puzzle.solution[i])

    val wrongCount: Int get() = cells.indices.count { isWrong(it) }

    val filledCount: Int get() = cells.count { it == FILLED }

    // Eingaben

    /** Zielzustand für einen Strich, der bei Feld `first` beginnt. */
    fun strokeTarget(first: Int, markMode: Boolean): StrokeTarget {
        val mine = if (markMode) EMPTY else FILLED
        if (cells[first] == mine) return StrokeTarget(UNKNOWN, mine)
        return StrokeTarget(mine, null)
    }

    /** Wendet einen Strich über mehrere Felder an. Eine Rückgängig-Einheit. */
    fun apply(indices: List<Int>, target: Int, clearing: Int?, autoComplete: Boolean) {
        if (completed) return
        val changes = ArrayList<CellChange>()
        for (i in indices) {
            val cur = cells[i]
            val allowed = if (target == UNKNOWN) cur == clearing else cur == UNKNOWN
            if (allowed && cur != target) {
                changes.add(CellChange(i, cur))
                cells[i] = target
            }
        }
        if (changes.isEmpty()) return
        if (autoComplete && target == FILLED) {
            val rows = LinkedHashSet(changes.map { it.index / n })
            val cols = LinkedHashSet(changes.map { it.index % n })
            for (r in rows) {
                if (!rowSatisfied(r)) continue
                for (c in 0 until n) if (cells[r * n + c] == UNKNOWN) {
                    changes.add(CellChange(r * n + c, 0)); cells[r * n + c] = EMPTY
                }
            }
            for (c in cols) {
                if (!colSatisfied(c)) continue
                for (r in 0 until n) if (cells[r * n + c] == UNKNOWN) {
                    changes.add(CellChange(r * n + c, 0)); cells[r * n + c] = EMPTY
                }
            }
        }
        undoStack.add(changes)
        checkCompleted()
    }

    fun undo() {
        if (completed || undoStack.isEmpty()) return
        val last = undoStack.removeAt(undoStack.size - 1)
        for (c in last.asReversed()) cells[c.index] = c.old
    }

    /** Deckt ein zufälliges noch falsches oder offenes Feld richtig auf. */
    fun hint(): Int? {
        if (completed) return null
        val open = cells.indices.filter { i ->
            val correct = if (puzzle.solution[i]) FILLED else EMPTY
            cells[i] != correct
        }
        val i = open.randomElement(SystemRandom) ?: return null
        undoStack.add(listOf(CellChange(i, cells[i])))
        cells[i] = if (puzzle.solution[i]) FILLED else EMPTY
        hints += 1
        checkCompleted()
        return i
    }

    private fun checkCompleted() {
        val ok = cells.indices.all { (cells[it] == FILLED) == puzzle.solution[it] }
        if (ok) completed = true
    }

    companion object {
        const val UNKNOWN = 0
        const val FILLED = 1
        const val EMPTY = 2

        /** Neues Spiel; mit `dailyKey` (z. B. «20261201») das Tagesrätsel, gleich wie auf iOS. */
        fun new(size: NonogramSize, dailyKey: String? = null): NonogramGame {
            val seed = dailyKey?.let { SeededRandom.seed("nonogram-${size.raw}-$it") } ?: SeededRandom.randomSeed()
            val rng = SeededRandom(seed)
            return NonogramGame(size = size, dailyKey = dailyKey, puzzle = NonogramEngine.generate(size, rng))
        }
    }
}

/** Speicherplatz «nonogram» im [Store]. */
object NonogramSaves {
    const val KEY = "nonogram"

    fun load(store: Store): NonogramGame? = store.slot(KEY, NonogramGame.serializer())

    /** Speichert (und markiert Nonogramm als zuletzt gespielt) oder löscht mit `null`. */
    fun save(store: Store, game: NonogramGame?) =
        store.put(KEY, NonogramGame.serializer(), game, GameKind.NONOGRAM)

    /** Titel wie auf der iOS-Startseite / im Widget. */
    fun title(game: NonogramGame): String =
        if (game.dailyKey == null) "Nonogramm · ${game.size.title}" else "Tagesrätsel Nonogramm"

    /** Eintrag «Weiterspielen» wie iOS `WidgetSync.makeSnapshot`. Die Startseite zeigt dort «Zeit · Detail». */
    fun resumeEntry(store: Store): ResumeEntry? = load(store)?.let { g ->
        ResumeEntry(GameKind.NONOGRAM.raw, title(g), "${g.filledCount} Felder gefüllt", g.elapsed)
    }

    /** Detailzeile der Startseite wie iOS `HomeView` («03:12 · 17 Felder gefüllt»). */
    fun homeDetail(game: NonogramGame): String = "${Format.time(game.elapsed)} · ${game.filledCount} Felder gefüllt"
}
