package ch.rolfwalker.spielebox.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** Referenzwerte aus der iOS-App (Swift), damit Tagesrätsel auf beiden Plattformen gleich sind. */
class SeededRandomTest {
    @Test
    fun matchesSwift() {
        val seed = SeededRandom.seed("sudoku-leicht-20261017")
        assertEquals(10780010494278759060uL, seed)
        val r = SeededRandom(seed)
        assertEquals(listOf(13588389937348115630uL, 17102805716148499466uL, 11592828178231788025uL), List(3) { r.next() })
        assertEquals(listOf(0, 7, 8, 0, 3, 6, 3, 5), List(8) { r.nextInt(0, 9) })
        assertEquals(listOf(9, 16, 14, 9), List(4) { r.nextIntClosed(3, 17) })
        assertEquals(listOf(0.9040107758022823, 0.23570086101364374, 0.616654775192464), List(3) { r.nextDouble(0.0, 1.0) })
        assertEquals(listOf(0.4426131475184687, -0.2614392052768444, 0.5561674571721174), List(3) { r.nextDoubleClosed(-1.0, 1.0) })
        assertEquals(listOf(true, false, true, true, true, false, true, false), List(8) { r.nextBool() })
        val a = (0 until 12).toMutableList(); a.shuffleSwift(r)
        assertEquals(listOf(10, 9, 2, 8, 11, 1, 7, 0, 4, 3, 5, 6), a)
        assertEquals(30, listOf(10, 20, 30, 40, 50).randomElement(r))
    }
}
