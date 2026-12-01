package ch.rolfwalker.spielebox.sudoku

import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.nextInt
import ch.rolfwalker.spielebox.core.randomElement
import ch.rolfwalker.spielebox.core.shuffledSwift
import kotlinx.serialization.Serializable

/** Käfig beim Killer-Sudoku: zusammenhängende Felder, Summe der Zahlen vorgegeben, keine Zahl doppelt. */
@Serializable
data class KillerCage(val cells: List<Int>, val sum: Int) {
    /** Feld oben links (Ort der Summenanzeige). */
    val anchor: Int get() = cells.minOrNull() ?: 0
}

/** Erzeugt und löst Killer-Sudokus. Jedes Rätsel hat genau eine Lösung. */
object KillerEngine {
    class Puzzle(
        val cages: List<KillerCage>,
        /** Wenige zusätzlich vorgegebene Zahlen (0 = keine), falls die Käfige allein nicht eindeutig sind. */
        val givens: IntArray,
        val solution: IntArray,
    )

    /** Stufen, die beim Killer-Sudoku angeboten werden. */
    val levels: List<SudokuDifficulty> = listOf(SudokuDifficulty.LEICHT, SudokuDifficulty.MITTEL, SudokuDifficulty.SCHWER)

    // Erzeugen

    /** Langsam (bis einige Sekunden): im Hintergrund aufrufen. */
    fun generate(difficulty: SudokuDifficulty, rng: RandomSource): Puzzle {
        var fallback: Puzzle? = null
        repeat(12) {
            val solution = SudokuEngine.randomSolution(rng)
            val cages = makeCages(solution, difficulty, rng)
            val givens = IntArray(81)
            // Leichte Rätsel starten mit ein paar Vorgaben.
            for (i in (0 until 81).toList().shuffledSwift(rng).take(startGivens(difficulty))) givens[i] = solution[i]

            var unique = false
            for (attempt in 0 until 60) {
                val r = solutions(cages, givens, limit = 2, nodeLimit = 40_000)
                if (!r.aborted && r.found.size == 1) { unique = true; break }
                if (!r.aborted && r.found.isEmpty()) break          // sollte nie passieren
                // Eine Zahl verraten, in der sich eine andere Lösung unterscheidet.
                var diff = ArrayList<Int>()
                for (s in r.found) for (i in 0 until 81) if (s[i] != solution[i] && givens[i] == 0) diff.add(i)
                if (diff.isEmpty()) diff = ArrayList((0 until 81).filter { givens[it] == 0 })
                val i = diff.randomElement(rng) ?: break
                givens[i] = solution[i]
            }
            val p = Puzzle(cages, givens, solution)
            if (unique) {
                if (givens.count { it != 0 } <= maxGivens(difficulty)) return p
                fallback = p
            }
        }
        // Notfalls ein Rätsel mit etwas mehr Vorgaben (immer eindeutig).
        fallback?.let { return it }
        val solution = SudokuEngine.randomSolution(rng)
        val cages = makeCages(solution, SudokuDifficulty.LEICHT, rng)
        return Puzzle(cages, solution.copyOf(), solution)
    }

    private fun startGivens(d: SudokuDifficulty): Int = when (d) {
        SudokuDifficulty.LEICHT -> 10
        SudokuDifficulty.MITTEL -> 3
        else -> 0
    }

    private fun maxGivens(d: SudokuDifficulty): Int = when (d) {
        SudokuDifficulty.LEICHT -> 22
        SudokuDifficulty.MITTEL -> 14
        else -> 10
    }

    /** Käfiggrössen 1…5, nach Stufe unterschiedlich gewichtet (grössere Käfige = schwerer). */
    private fun pickSize(d: SudokuDifficulty, rng: RandomSource): Int {
        val weights = when (d) {   // Gewichte für Grösse 2, 3, 4, 5
            SudokuDifficulty.LEICHT -> intArrayOf(50, 38, 12, 0)
            SudokuDifficulty.MITTEL -> intArrayOf(24, 40, 28, 8)
            else -> intArrayOf(10, 30, 36, 24)
        }
        var roll = rng.nextInt(0, weights.sum())
        for ((k, w) in weights.withIndex()) {
            if (roll < w) return k + 2
            roll -= w
        }
        return 3
    }

    fun neighbors(i: Int): List<Int> {
        val n = ArrayList<Int>(4)
        val r = i / 9
        val c = i % 9
        if (r > 0) n.add(i - 9)
        if (r < 8) n.add(i + 9)
        if (c > 0) n.add(i - 1)
        if (c < 8) n.add(i + 1)
        return n
    }

    private fun makeCages(solution: IntArray, difficulty: SudokuDifficulty, rng: RandomSource): List<KillerCage> {
        val cageOf = IntArray(81) { -1 }
        val groups = ArrayList<MutableList<Int>>()
        for (start in (0 until 81).toList().shuffledSwift(rng)) {
            if (cageOf[start] >= 0) continue
            val target = pickSize(difficulty, rng)
            val cells = mutableListOf(start)
            cageOf[start] = groups.size
            var digits = 1 shl solution[start]
            while (cells.size < target) {
                val options = ArrayList<Int>()
                for (c in cells) {
                    for (n in neighbors(c)) if (cageOf[n] < 0 && digits and (1 shl solution[n]) == 0) options.add(n)
                }
                val pick = options.randomElement(rng) ?: break
                cells.add(pick)
                cageOf[pick] = groups.size
                digits = digits or (1 shl solution[pick])
            }
            groups.add(cells)
        }
        // Einzelfelder an einen Nachbarkäfig anhängen, wenn möglich.
        for (g in 0 until groups.size) {
            if (groups[g].size != 1) continue
            val cell = groups[g][0]
            val d = solution[cell]
            for (n in neighbors(cell).shuffledSwift(rng)) {
                val other = cageOf[n]
                if (other == g || groups[other].size >= 5 || groups[other].any { solution[it] == d }) continue
                groups[other].add(cell)
                cageOf[cell] = other
                groups[g] = mutableListOf()
                break
            }
        }
        return groups.filter { it.isNotEmpty() }.map { cells ->
            KillerCage(cells.sorted(), cells.sumOf { solution[it] })
        }
    }

    // Lösen

    /** Ergebnis der Lösungssuche. `aborted` = Suche wegen zu vieler Schritte abgebrochen. */
    class Result(val found: List<IntArray>, val aborted: Boolean)

    /** Zählt Lösungen (bis [limit]). */
    fun solutions(cages: List<KillerCage>, givens: IntArray, limit: Int, nodeLimit: Int = 2_000_000): Result {
        val s = Solver(cages, givens, limit, nodeLimit)
        s.run()
        return Result(s.found, s.aborted)
    }

    fun solutionCount(cages: List<KillerCage>, givens: IntArray, limit: Int = 2): Int =
        solutions(cages, givens, limit).found.size

    /** Kleinste/grösste Summe von `k` verschiedenen Zahlen aus der Maske (Bit 0…8 = Zahl 1…9); -1 = unmöglich. */
    private val sumMin = IntArray(512 * 10)
    private val sumMax = IntArray(512 * 10)

    init {
        for (m in 0 until 512) {
            val digits = (1..9).filter { m and (1 shl (it - 1)) != 0 }
            for (k in 0..9) {
                if (k <= digits.size) {
                    sumMin[m * 10 + k] = digits.take(k).sum()
                    sumMax[m * 10 + k] = digits.takeLast(k).sum()
                } else {
                    sumMin[m * 10 + k] = -1
                    sumMax[m * 10 + k] = -1
                }
            }
        }
    }

    private class Solver(cages: List<KillerCage>, givens: IntArray, val limit: Int, val nodeLimit: Int) {
        val grid = IntArray(81)
        val row = IntArray(9)
        val col = IntArray(9)
        val box = IntArray(9)
        val cageOf = IntArray(81) { -1 }
        val cageUsed = IntArray(cages.size)
        val cageRem = IntArray(cages.size) { cages[it].sum }
        val cageLeft = IntArray(cages.size) { cages[it].cells.size }
        val found = ArrayList<IntArray>()
        var aborted = false
        var nodes = 0
        var ok = true

        init {
            for ((g, c) in cages.withIndex()) for (i in c.cells) cageOf[i] = g
            for (i in 0 until 81) {
                if (givens[i] == 0) continue
                val d = givens[i]
                if (candidates(i) and (1 shl d) == 0) ok = false
                place(i, d)
            }
        }

        private fun boxOf(i: Int) = i / 27 * 3 + i % 9 / 3

        fun place(i: Int, d: Int) {
            val bit = 1 shl d
            grid[i] = d
            row[i / 9] = row[i / 9] or bit
            col[i % 9] = col[i % 9] or bit
            box[boxOf(i)] = box[boxOf(i)] or bit
            val g = cageOf[i]
            cageUsed[g] = cageUsed[g] or bit
            cageRem[g] -= d
            cageLeft[g] -= 1
        }

        fun unplace(i: Int) {
            val d = grid[i]
            val bit = (1 shl d).inv()
            grid[i] = 0
            row[i / 9] = row[i / 9] and bit
            col[i % 9] = col[i % 9] and bit
            box[boxOf(i)] = box[boxOf(i)] and bit
            val g = cageOf[i]
            cageUsed[g] = cageUsed[g] and bit
            cageRem[g] += d
            cageLeft[g] += 1
        }

        /** Mögliche Zahlen (Bit 1…9) unter Beachtung von Zeile, Spalte, Block und Käfigsumme. */
        fun candidates(i: Int): Int {
            val g = cageOf[i]
            var m = (row[i / 9] or col[i % 9] or box[boxOf(i)] or cageUsed[g]).inv() and 0b11_1111_1110
            val left = cageLeft[g] - 1
            var bits = m
            while (bits != 0) {
                val d = Integer.numberOfTrailingZeros(bits)
                bits = bits and (bits - 1)
                val rest = cageRem[g] - d
                if (left == 0) {
                    if (rest != 0) m = m and (1 shl d).inv()
                } else {
                    val avail = (cageUsed[g] or (1 shl d)).inv() and 0b11_1111_1110
                    val idx = (avail shr 1) * 10 + left
                    val lo = if (left in 0..9) sumMin[idx] else -1
                    if (lo < 0 || rest < lo || rest > sumMax[idx]) {
                        m = m and (1 shl d).inv()
                    }
                }
            }
            return m
        }

        fun run() {
            if (!ok) return
            search()
        }

        fun search() {
            if (found.size >= limit || aborted) return
            nodes += 1
            if (nodes > nodeLimit) { aborted = true; return }
            var best = -1
            var bestMask = 0
            var bestCount = 10
            for (i in 0 until 81) {
                if (grid[i] != 0) continue
                val m = candidates(i)
                val n = Integer.bitCount(m)
                if (n == 0) return
                if (n < bestCount) {
                    best = i; bestMask = m; bestCount = n
                    if (n == 1) break
                }
            }
            if (best < 0) {
                found.add(grid.copyOf())
                return
            }
            var bits = bestMask
            while (bits != 0) {
                val d = Integer.numberOfTrailingZeros(bits)
                bits = bits and (bits - 1)
                place(best, d)
                search()
                unplace(best)
                if (found.size >= limit || aborted) return
            }
        }
    }
}
