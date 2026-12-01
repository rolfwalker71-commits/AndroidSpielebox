package ch.rolfwalker.spielebox.sudoku

import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.shuffleSwift
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Schwierigkeitsstufe (Sudoku und Killer-Sudoku), 1:1 aus `SudokuDifficulty` der iOS-App. */
@Serializable
enum class SudokuDifficulty(val raw: String) {
    @SerialName("leicht") LEICHT("leicht"),
    @SerialName("mittel") MITTEL("mittel"),
    @SerialName("schwer") SCHWER("schwer"),
    @SerialName("experte") EXPERTE("experte");

    val title: String
        get() = when (this) {
            LEICHT -> "Leicht"
            MITTEL -> "Mittel"
            SCHWER -> "Schwer"
            EXPERTE -> "Experte"
        }

    /** Ziel für die Anzahl vorgegebener Zahlen (weniger = schwerer). */
    val targetClues: Int
        get() = when (this) {
            LEICHT -> 42
            MITTEL -> 35
            SCHWER -> 29
            EXPERTE -> 24
        }

    /** Leichte und mittlere Rätsel müssen allein mit «einzig möglich»-Schritten lösbar sein, schwere nicht. */
    val requiresSinglesOnly: Boolean get() = this == LEICHT || this == MITTEL

    /** Statistik-Kategorie des klassischen Sudokus, z. B. «sudoku-mittel». */
    val sudokuCategory: String get() = "sudoku-$raw"

    /** Statistik-Kategorie des Killer-Sudokus, z. B. «killer-leicht». */
    val killerCategory: String get() = "killer-$raw"

    companion object {
        fun from(raw: String): SudokuDifficulty? = entries.firstOrNull { it.raw == raw }
    }
}

/** Löser und Generator. Felder sind 81 Werte (0 = leer), Zeile für Zeile. */
object SudokuEngine {
    private val peers: Array<IntArray> = Array(81) { i ->
        val set = HashSet<Int>()
        val r = i / 9
        val c = i % 9
        for (k in 0 until 9) {
            set.add(r * 9 + k)
            set.add(k * 9 + c)
        }
        val br = r / 3 * 3
        val bc = c / 3 * 3
        for (dr in 0 until 3) for (dc in 0 until 3) set.add((br + dr) * 9 + bc + dc)
        set.remove(i)
        set.sorted().toIntArray()
    }

    fun peers(index: Int): IntArray = peers[index]

    /** Bitmaske möglicher Zahlen (Bit 1…9) für ein leeres Feld. */
    fun candidates(grid: IntArray, i: Int): Int {
        var used = 0
        for (p in peers[i]) if (grid[p] != 0) used = used or (1 shl grid[p])
        return used.inv() and 0b11_1111_1110
    }

    // Lösen

    private class SearchState(val limit: Int, val rng: RandomSource?, val wantFirst: Boolean) {
        var count = 0
        var first: IntArray? = null
    }

    /** Zählt Lösungen (bricht bei [limit] ab). Leeres Feld mit den wenigsten Kandidaten zuerst. */
    fun countSolutions(grid: IntArray, limit: Int = 2): Int {
        val g = grid.copyOf()
        val s = SearchState(limit, null, false)
        search(g, s)
        return s.count
    }

    /** Liefert eine Lösung oder `null`. */
    fun solve(grid: IntArray): IntArray? {
        val g = grid.copyOf()
        val s = SearchState(1, null, true)
        search(g, s)
        return s.first
    }

    private fun search(g: IntArray, s: SearchState) {
        if (s.count >= s.limit) return
        var best = -1
        var bestMask = 0
        var bestCount = 10
        for (i in 0 until 81) {
            if (g[i] != 0) continue
            val m = candidates(g, i)
            val n = Integer.bitCount(m)
            if (n == 0) return
            if (n < bestCount) {
                best = i; bestMask = m; bestCount = n
                if (n == 1) break
            }
        }
        if (best < 0) {
            s.count += 1
            if (s.wantFirst && s.first == null) s.first = g.copyOf()
            return
        }
        val digits = (1..9).filter { bestMask and (1 shl it) != 0 }.toMutableList()
        s.rng?.let { digits.shuffleSwift(it) }
        for (d in digits) {
            g[best] = d
            search(g, s)
            if (s.count >= s.limit) { g[best] = 0; return }
        }
        g[best] = 0
    }

    /** Lösbar nur mit «einzig möglich» (nackte und versteckte Einzelzahlen)? */
    fun solvableBySingles(grid: IntArray): Boolean {
        val g = grid.copyOf()
        var progress = true
        while (progress) {
            progress = false
            for (i in 0 until 81) {
                if (g[i] != 0) continue
                val m = candidates(g, i)
                if (Integer.bitCount(m) == 1) {
                    g[i] = Integer.numberOfTrailingZeros(m)
                    progress = true
                }
            }
            if (progress) continue
            // Versteckte Einzelzahl: Zahl kommt in einer Einheit nur in einem Feld in Frage.
            for (unit in units) {
                for (d in 1..9) {
                    val bit = 1 shl d
                    if (unit.any { g[it] == d }) continue
                    val spots = unit.filter { g[it] == 0 && candidates(g, it) and bit != 0 }
                    if (spots.size == 1) {
                        g[spots[0]] = d
                        progress = true
                    }
                }
            }
        }
        return g.none { it == 0 }
    }

    /** Zeilen 0…8, Spalten 9…17, Blöcke 18…26. */
    val units: List<IntArray> = buildList {
        for (r in 0 until 9) add(IntArray(9) { r * 9 + it })
        for (c in 0 until 9) add(IntArray(9) { it * 9 + c })
        for (b in 0 until 9) {
            val br = b / 3 * 3
            val bc = b % 3 * 3
            add(IntArray(9) { (br + it / 3) * 9 + bc + it % 3 })
        }
    }

    // Erzeugen

    class Puzzle(val puzzle: IntArray, val solution: IntArray)

    fun generate(difficulty: SudokuDifficulty, rng: RandomSource): Puzzle {
        var bestAttempt: Puzzle? = null
        repeat(40) {
            val attempt = makeAttempt(difficulty, rng)
            val singles = solvableBySingles(attempt.puzzle)
            // Leicht/Mittel: nur Einzelzahlen nötig. Schwer/Experte: mindestens ein Schritt darüber hinaus.
            if (singles == difficulty.requiresSinglesOnly) return attempt
            bestAttempt = attempt
        }
        return bestAttempt!!
    }

    /** Vollständig gelöstes Gitter mit zufälliger Zahlenreihenfolge. */
    fun randomSolution(rng: RandomSource): IntArray {
        val full = IntArray(81)
        val s = SearchState(1, rng, true)
        search(full, s)
        return s.first ?: full
    }

    private fun makeAttempt(difficulty: SudokuDifficulty, rng: RandomSource): Puzzle {
        // 1. Vollständiges Gitter mit zufälliger Zahlenreihenfolge.
        val solution = randomSolution(rng)

        // 2. Felder paarweise (Punktspiegelung) entfernen, solange die Lösung eindeutig bleibt.
        val puzzle = solution.copyOf()
        val order = MutableList(41) { it }
        order.shuffleSwift(rng)
        var clues = 81
        for (pos in order) {
            if (clues <= difficulty.targetClues) break
            val a = pos
            val b = 80 - pos
            val va = puzzle[a]
            val vb = puzzle[b]
            puzzle[a] = 0; puzzle[b] = 0
            if (countSolutions(puzzle) == 1) {
                clues -= if (a == b) 1 else 2
            } else {
                puzzle[a] = va; puzzle[b] = vb
            }
        }
        return Puzzle(puzzle, solution)
    }
}
