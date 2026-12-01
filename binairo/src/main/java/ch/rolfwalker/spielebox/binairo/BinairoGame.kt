package ch.rolfwalker.spielebox.binairo

import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.openFields
import kotlinx.serialization.Serializable

/** Spielstand eines Binairo (veränderlich wie das Swift-`struct` mit `mutating`-Funktionen). */
@Serializable
class BinairoGame(
    var size: BinairoSize,
    val givens: IntArray,
    val solution: IntArray,
    var cells: IntArray = givens.copyOf(),
    var elapsed: Double = 0.0,
    var mistakes: Int = 0,
    var hints: Int = 0,
    var completed: Boolean = false,
    var undoStack: MutableList<Change> = mutableListOf(),
) {
    @Serializable
    data class Change(val index: Int, val old: Int)

    constructor(size: BinairoSize, puzzle: BinairoEngine.Puzzle) : this(size, puzzle.givens, puzzle.solution)

    val category: String get() = "binairo-${size.raw}"
    val n: Int get() = size.raw

    fun isGiven(i: Int): Boolean = givens[i] != -1

    /** Eingetragenes Zeichen stimmt nicht mit der Lösung überein. */
    fun isWrong(i: Int): Boolean = !isGiven(i) && cells[i] != -1 && cells[i] != solution[i]

    val emptyCount: Int get() = cells.count { it == -1 }

    /** Felder, die eine Regel verletzen: drei gleiche nebeneinander, zu viele gleiche, doppelte Linie. */
    val conflicts: Set<Int>
        get() {
            val bad = HashSet<Int>()
            val all = BinairoEngine.lines(n)
            for (line in all) {
                val a = line.map { cells[it] }
                for (k in 0 until n - 2) {
                    if (a[k] != -1 && a[k] == a[k + 1] && a[k] == a[k + 2]) {
                        bad.add(line[k]); bad.add(line[k + 1]); bad.add(line[k + 2])
                    }
                }
                for (v in 0..1) {
                    if (a.count { it == v } > n / 2) for (i in line) if (cells[i] == v) bad.add(i)
                }
            }
            for (group in listOf(all.subList(0, n), all.subList(n, 2 * n))) {
                val done = group.filter { l -> l.all { cells[it] != -1 } }
                for (x in done.indices) {
                    for (y in x + 1 until done.size) {
                        if (done[x].map { cells[it] } == done[y].map { cells[it] }) {
                            for (i in done[x]) bad.add(i)
                            for (i in done[y]) bad.add(i)
                        }
                    }
                }
            }
            return bad
        }

    // Eingaben

    /** Feld antippen: leer → 0 → 1 → leer. Gibt `true` zurück, wenn das neue Zeichen falsch ist. */
    fun cycle(i: Int): Boolean {
        if (completed || isGiven(i)) return false
        val next = if (cells[i] == -1) 0 else if (cells[i] == 0) 1 else -1
        return set(i, next)
    }

    fun set(i: Int, value: Int): Boolean {
        if (completed || isGiven(i) || cells[i] == value) return false
        undoStack.add(Change(i, cells[i]))
        cells[i] = value
        checkCompleted()
        return value != -1 && value != solution[i]
    }

    fun undo() {
        if (completed || undoStack.isEmpty()) return
        val last = undoStack.removeAt(undoStack.size - 1)
        cells[last.index] = last.old
    }

    /** Verrät ein Feld, das sich aus den bisher richtigen Feldern ableiten lässt (sonst ein beliebiges leeres). */
    fun hint(): Int? {
        if (completed) return null
        // Falsche Zeichen ausblenden, dann die Regeln anwenden.
        val g = cells.copyOf()
        for (i in g.indices) if (g[i] != -1 && g[i] != solution[i]) g[i] = -1
        val before = g.copyOf()
        var target: Int? = BinairoEngine.propagate(g, n)?.firstOrNull { before[it] == -1 }
        if (target == null) target = cells.indices.firstOrNull { cells[it] != solution[it] }
        val t = target ?: return null
        undoStack.add(Change(t, cells[t]))
        cells[t] = solution[t]
        hints += 1
        checkCompleted()
        return t
    }

    private fun checkCompleted() {
        if (cells.contentEquals(solution)) completed = true
    }

    companion object {
        /** Neues Spiel mit zufälligem Startwert. Kann bei 12 × 12 etwas dauern: im Hintergrund aufrufen. */
        fun new(size: BinairoSize): BinairoGame =
            BinairoGame(size, BinairoEngine.generate(size, SeededRandom(SeededRandom.randomSeed())))
    }
}

/** Speicherplatz «binairo» im [Store]. */
object BinairoSaves {
    const val KEY = "binairo"

    fun load(store: Store): BinairoGame? = store.slot(KEY, BinairoGame.serializer())

    /** Speichert (und markiert Binairo als zuletzt gespielt) oder löscht mit `null`. */
    fun save(store: Store, game: BinairoGame?) =
        store.put(KEY, BinairoGame.serializer(), game, GameKind.BINAIRO)

    fun title(game: BinairoGame): String = "Binairo · ${game.size.title}"

    /** Eintrag «Weiterspielen» wie iOS `WidgetSync.makeSnapshot`. */
    fun resumeEntry(store: Store): ResumeEntry? = load(store)?.let { g ->
        ResumeEntry(GameKind.BINAIRO.raw, title(g), openFields(g.emptyCount), g.elapsed)
    }
}
