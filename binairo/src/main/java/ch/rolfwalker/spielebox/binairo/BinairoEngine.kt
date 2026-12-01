package ch.rolfwalker.spielebox.binairo

import ch.rolfwalker.spielebox.core.RandomSource
import ch.rolfwalker.spielebox.core.shuffledSwift
import kotlinx.serialization.Serializable

@Serializable
enum class BinairoSize(val raw: Int) {
    S6(6), S8(8), S10(10), S12(12);

    val title: String get() = "$raw × $raw"

    val level: String
        get() = when (this) {
            S6 -> "Klein"
            S8 -> "Mittel"
            S10 -> "Gross"
            S12 -> "Sehr gross"
        }
}

/**
 * Binairo (Takuzu): Felder sind -1 (leer), 0 oder 1.
 * Regeln: nie drei gleiche Zeichen nebeneinander, in jeder Zeile und Spalte gleich viele 0 und 1,
 * keine zwei gleichen Zeilen und keine zwei gleichen Spalten.
 */
object BinairoEngine {
    class Puzzle(val givens: IntArray, val solution: IntArray)

    private val linesCache = HashMap<Int, List<IntArray>>()

    /** Zuerst die n Zeilen, dann die n Spalten (Feldindizes). */
    fun lines(n: Int): List<IntArray> = synchronized(linesCache) {
        linesCache.getOrPut(n) {
            (0 until n).map { r -> IntArray(n) { r * n + it } } + (0 until n).map { c -> IntArray(n) { it * n + c } }
        }
    }

    // Regeln

    /**
     * Wendet die Regeln an, bis nichts mehr folgt (verändert `g`). Gibt die der Reihe nach gesetzten Felder zurück,
     * oder `null` bei einem Widerspruch.
     */
    fun propagate(g: IntArray, n: Int): List<Int>? {
        val all = lines(n)
        val log = ArrayList<Int>()
        var changed = true
        val half = n / 2

        fun set(i: Int, v: Int): Boolean {
            if (g[i] == -1) { g[i] = v; log.add(i); changed = true; return true }
            return g[i] == v
        }

        val a = IntArray(n)
        while (changed) {
            changed = false
            for (line in all) {
                for (k in 0 until n) a[k] = g[line[k]]
                // Zwei gleiche nebeneinander: beide Enden sind das Gegenteil.
                for (k in 0 until n - 1) {
                    if (a[k] == -1 || a[k] != a[k + 1]) continue
                    if (k > 0 && !set(line[k - 1], 1 - a[k])) return null
                    if (k + 2 < n && !set(line[k + 2], 1 - a[k])) return null
                }
                // Gleich - leer - gleich: die Mitte ist das Gegenteil.
                for (k in 0 until n - 2) {
                    if (a[k] == -1 || a[k] != a[k + 2]) continue
                    if (!set(line[k + 1], 1 - a[k])) return null
                }
                // Je Zeichen höchstens n/2; ist die Hälfte erreicht, ist der Rest das andere.
                var zeros = 0
                var ones = 0
                for (i in line) { if (g[i] == 0) zeros++ else if (g[i] == 1) ones++ }
                if (zeros > half || ones > half) return null
                if (zeros == half) for (i in line) if (g[i] == -1 && !set(i, 1)) return null
                if (ones == half) for (i in line) if (g[i] == -1 && !set(i, 0)) return null
            }
            // Keine zwei gleichen Zeilen/Spalten: Fehlen einer Linie noch zwei Felder und stimmt der Rest mit einer
            // fertigen Linie überein, dann müssen die zwei Felder anders belegt werden als dort.
            for (group in listOf(all.subList(0, n), all.subList(n, 2 * n))) {
                for (line in group) {
                    if (line.count { g[it] == -1 } != 2) continue
                    for (other in group) {
                        if (other === line || !other.all { g[it] != -1 }) continue
                        val matches = (0 until n).all { g[line[it]] == -1 || g[line[it]] == g[other[it]] }
                        if (!matches) continue
                        val p = (0 until n).filter { g[line[it]] == -1 }
                        // In Swift würde hier bei einer inzwischen vollen, gleichen Linie abgebrochen; `valid` meldet das.
                        if (p.size < 2) continue
                        val x = g[other[p[0]]]
                        val y = g[other[p[1]]]
                        if (x != y) {
                            // Gleich belegen wäre dieselbe Linie: also vertauschen.
                            if (!set(line[p[0]], y) || !set(line[p[1]], x)) return null
                        }
                    }
                }
            }
        }
        return if (valid(g, n)) log else null
    }

    /** Keine Regel verletzt (leere Felder sind erlaubt). */
    fun valid(g: IntArray, n: Int): Boolean {
        val all = lines(n)
        for (line in all) {
            for (k in 0 until n - 2) {
                val v = g[line[k]]
                if (v != -1 && v == g[line[k + 1]] && v == g[line[k + 2]]) return false
            }
            if (line.count { g[it] == 0 } > n / 2 || line.count { g[it] == 1 } > n / 2) return false
        }
        for (group in listOf(all.subList(0, n), all.subList(n, 2 * n))) {
            val done = group.filter { l -> l.all { g[it] != -1 } }.map { l -> l.map { g[it] } }
            if (done.toSet().size != done.size) return false
        }
        return true
    }

    /** Lässt sich das Rätsel allein mit den Regeln (ohne Raten) lösen? */
    fun solvableByLogic(puzzle: IntArray, n: Int): Boolean {
        val g = puzzle.copyOf()
        if (propagate(g, n) == null) return false
        return g.none { it == -1 }
    }

    /** Zählt Lösungen mit Ausprobieren (für Tests und Eindeutigkeit). */
    fun countSolutions(puzzle: IntArray, n: Int, limit: Int = 2): Int {
        var count = 0
        fun go(grid: IntArray) {
            if (count >= limit) return
            val g = grid.copyOf()
            if (propagate(g, n) == null) return
            val i = g.indexOfFirst { it == -1 }
            if (i < 0) { count += 1; return }
            for (v in 0..1) {
                val h = g.copyOf()
                h[i] = v
                go(h)
            }
        }
        go(puzzle)
        return count
    }

    // Erzeugen

    fun generate(size: BinairoSize, rng: RandomSource): Puzzle {
        val n = size.raw
        val solution = randomSolution(n, rng)
        val puzzle = solution.copyOf()
        for (i in (0 until n * n).toList().shuffledSwift(rng)) {
            val old = puzzle[i]
            puzzle[i] = -1
            if (!solvableByLogic(puzzle, n)) puzzle[i] = old
        }
        return Puzzle(puzzle, solution)
    }

    /** Zufällig gefülltes, gültiges Gitter (Rückverfolgung mit Neustart bei zu vielen Schritten). */
    fun randomSolution(n: Int, rng: RandomSource): IntArray {
        while (true) {
            val g = IntArray(n * n) { -1 }
            val nodes = intArrayOf(0)
            if (fill(g, 0, n, rng, nodes)) return g
        }
    }

    private fun fill(g: IntArray, i: Int, n: Int, rng: RandomSource, nodes: IntArray): Boolean {
        if (i == n * n) return true
        nodes[0] += 1
        if (nodes[0] > 20_000) return false
        val r = i / n
        val c = i % n
        for (v in listOf(0, 1).shuffledSwift(rng)) {
            if (c >= 2 && g[i - 1] == v && g[i - 2] == v) continue
            if (r >= 2 && g[i - n] == v && g[i - 2 * n] == v) continue
            var rowCount = 0
            var colCount = 0
            for (k in 0 until c) if (g[r * n + k] == v) rowCount += 1
            for (k in 0 until r) if (g[k * n + c] == v) colCount += 1
            if (rowCount + 1 > n / 2 || colCount + 1 > n / 2) continue
            g[i] = v
            var ok = true
            if (c == n - 1) {      // Zeile fertig: nicht gleich einer früheren
                for (k in 0 until r) {
                    if ((0 until n).all { g[k * n + it] == g[r * n + it] }) ok = false
                }
            }
            if (ok && r == n - 1) {  // Spalte fertig: nicht gleich einer früheren
                for (k in 0 until c) {
                    if ((0 until n).all { g[it * n + k] == g[it * n + c] }) ok = false
                }
            }
            if (ok && fill(g, i + 1, n, rng, nodes)) return true
            if (nodes[0] > 20_000) { g[i] = -1; return false }
        }
        g[i] = -1
        return false
    }
}
