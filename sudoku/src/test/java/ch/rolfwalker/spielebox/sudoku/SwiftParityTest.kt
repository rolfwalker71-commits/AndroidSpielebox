package ch.rolfwalker.spielebox.sudoku

import ch.rolfwalker.spielebox.core.SeededRandom
import org.junit.Assert.assertEquals
import org.junit.Test

/** Vergleich mit Werten, die der Swift-Code der iOS-App erzeugt (swiftc, gleiche Engine-Dateien). */
class SwiftParityTest {
    private val swift = listOf(
        "sudoku-mittel-20261017 040009001509040270012008900003002007080164030600900800008700690075020103400800020 846279351539641278712358946193582467287164539654937812328715694975426183461893725",
        "sudoku-leicht-20261201 061480502024005006785090100000008960506902407097300000009040728200600340403029610 361487592924135876785296134142758963536912487897364251619543728258671349473829615",
        "sudoku-schwer-20261201 960100200400000016000706004000051300010000060006380000700509000680000001001002073 967148235428935716153726984879651342315294867246387159734519628682473591591862473",
        "sudoku-experte-20261201 900000600000003124000700000060300800401090203009001040000004000123600000005000008 912458637578963124634712985267345891451896273389271546896534712123687459745129368",
        "killer-leicht-0 000700000000005000000000004500000000000008000000650000005000000004800000000000000 453762981892145673176983254568214739247398516319657842735426198924871365681539427 19:26,35,44;11:37,38;12:39,40;8:34,43,52;17:9,10;12:49,50;7:5,14;3:11,12;20:33,41,42;6:57,58;24:51,59,60,61;16:20,29,30;19:7,8,16,17;10:23,24,25;34:3,4,13,21,22;16:27,28,36,45;25:63,64,72,73;5:31,32;20:47,48,56;15:53,62,71;11:46,54,55;32:66,67,75,76,77;10:68,69,70;12:0,1,2;5:65,74;15:6,15;13:78,79,80;8:18,19",
        "killer-mittel-1 000000748000000200020000000005000000098000000000000000000000000000800000000000000 651239748837514296924687351175392864398461527462758139546173982219845673783926415 24:23,24,33,42,51;17:37,38;11:35,44;8:76,77;15:1,2,3,11;20:61,62,70,71;25:47,56,57,58,65;23:66,67,68,69;25:49,50,59,60;19:4,5,13,14,15;24:46,54,55,64,73;19:29,30,31,32;19:12,21,22;17:0,9,10;10:78,79,80;28:6,7,8,16;7:36,45;13:25,34,43;15:18,19,20;9:63,72;8:27,28;18:39,40,41,48;12:52,53;7:17,26;12:74,75",
        "killer-schwer-2 000000000700009600600000000000000050000000000000095000000000000000000000000006000 518364927743289615629157834387621459951438276264795183875942361196873542432516798 27:45,46,47,54,55;19:15,16,25,26,34;8:18,19;33:35,43,44,52,53;13:29,37,38;17:0,1,9,10;20:27,28,36;9:3,4;31:69,70,77,78,79;23:6,7,8,17;22:20,21,30,31,39;20:58,67,68,75,76;15:33,41,42,51;17:61,62,71,80;16:23,24,32;24:40,48,49,50;28:64,65,66,73,74;26:5,13,14,22;14:56,57;13:2,11,12;5:59,60;5:63,72",
    )

    private fun str(a: IntArray) = a.joinToString("")

    @Test
    fun sudokuMatchesSwift() {
        for (line in swift.filter { it.startsWith("sudoku-") }) {
            val (key, puzzle, solution) = line.split(" ")
            val d = SudokuDifficulty.from(key.split("-")[1])!!
            val p = SudokuEngine.generate(d, SeededRandom(SeededRandom.seed(key)))
            assertEquals("$key Rätsel", puzzle, str(p.puzzle))
            assertEquals("$key Lösung", solution, str(p.solution))
        }
    }

    @Test
    fun dailySudokuMatchesSwift() {
        // Tagesrätsel wie in der App: Stufe Mittel, Startwert «sudoku-mittel-<Tag>».
        val g = SudokuGame.daily("20261017")
        val (_, puzzle, solution) = swift.first { it.startsWith("sudoku-mittel-20261017") }.split(" ")
        assertEquals(puzzle, str(g.givens))
        assertEquals(solution, str(g.solution))
        assertEquals("20261017", g.dailyKey)
        assertEquals("sudoku-20261017", SudokuGame.dailyStoreKey("20261017"))
    }

    @Test
    fun killerMatchesSwift() {
        for (line in swift.filter { it.startsWith("killer-") }) {
            val (key, givens, solution, cages) = line.split(" ")
            val d = SudokuDifficulty.from(key.split("-")[1])!!
            val p = KillerEngine.generate(d, SeededRandom(SeededRandom.seed(key)))
            assertEquals("$key Vorgaben", givens, str(p.givens))
            assertEquals("$key Lösung", solution, str(p.solution))
            assertEquals("$key Käfige", cages, p.cages.joinToString(";") { "${it.sum}:" + it.cells.joinToString(",") })
        }
    }
}
