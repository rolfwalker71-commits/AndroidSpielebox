package ch.rolfwalker.spielebox

import android.content.ContextWrapper
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.nonogram.NonogramGame
import ch.rolfwalker.spielebox.nonogram.NonogramSaves
import ch.rolfwalker.spielebox.nonogram.NonogramSize
import ch.rolfwalker.spielebox.sudoku.SudokuDifficulty
import ch.rolfwalker.spielebox.sudoku.SudokuGame
import ch.rolfwalker.spielebox.sudoku.SudokuSaves
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import java.time.LocalDateTime

/** Wie `Tests/WidgetTests.swift` der iOS-App, dazu die Planung der Erinnerung. */
class WidgetTests {
    private val base = LocalDate.of(2026, 10, 14)
    private fun day(offset: Long) = base.plusDays(offset)

    private fun snapshot(vararg days: Pair<Long, String>) =
        WidgetSnapshot(dailyDone = days.associate { (o, k) -> Format.dayKey(day(o)) to listOf(k) })

    @Test fun streakCountsConsecutiveDays() {
        val s = snapshot(0L to "sudoku", -1L to "sudoku", -2L to "sudoku", -4L to "sudoku")
        assertEquals(3, s.streak(day(0)))
    }

    @Test fun streakSurvivesUntilEndOfDay() {
        val s = snapshot(-1L to "puzzle", -2L to "puzzle")
        assertEquals(2, s.streak(day(0)))
        assertEquals(0, s.streak(day(1)))
    }

    @Test fun buildGroupsDailiesAndSortsByRecent() {
        val snap = WidgetSnapshot.build(
            daily = mapOf("sudoku-20261018" to 300.0, "puzzle-20261018" to 900.0, "kaputt" to 1.0, "foo-20261018" to 2.0),
            won = mapOf("sudoku-leicht" to 2, "vier-mittel" to 3),
            recent = listOf("nonogram", "sudoku"),
            entries = listOf(
                ResumeEntry("sudoku", "Sudoku · Leicht", "noch 40 Felder offen", 10.0),
                ResumeEntry("solitaire", "Solitaire · 1 Karte", "0 von 52 Karten abgelegt", 5.0),
                ResumeEntry("nonogram", "Nonogramm · 5 × 5", "0 Felder gefüllt", 3.0),
            ),
        )
        assertEquals(setOf("sudoku", "puzzle"), snap.dailyDone["20261018"]!!.toSet())
        assertEquals(1, snap.dailyDone.size)
        assertEquals(5, snap.won)
        assertEquals(listOf("nonogram", "sudoku", "solitaire"), snap.resume.map { it.kind })
    }

    @Test fun snapshotFromStore() {
        val dir: File = Files.createTempDirectory("widget-test").toFile()
        val context = object : ContextWrapper(null) { override fun getFilesDir(): File = dir }
        val store = Store(context)
        store.finished("sudoku-mittel", 300.0, countsForBest = true, dailyKey = "sudoku-20261018")
        store.finished("puzzle-48", 900.0, countsForBest = true, dailyKey = "puzzle-20261018")
        SudokuSaves.save(store, SudokuGame.new(SudokuDifficulty.LEICHT))
        NonogramSaves.save(store, NonogramGame.new(NonogramSize.S5))
        val snap = store.makeSnapshot()
        assertEquals(setOf("sudoku", "puzzle"), snap.dailyDone["20261018"]!!.toSet())
        assertEquals(listOf("nonogram", "sudoku"), snap.resume.map { it.kind })   // zuletzt gespielt zuerst
        assertEquals("Sudoku · Leicht", snap.resume.last().title)
        assertEquals(2, snap.won)
        dir.deleteRecursively()
    }

    @Test fun snapshotRoundTrip() {
        val s = WidgetSnapshot(dailyDone = mapOf("20261018" to listOf("sudoku")), resume = listOf(ResumeEntry("vier", "t", "d", 5.0)), won = 3)
        val back = Store.json.decodeFromString(WidgetSnapshot.serializer(), Store.json.encodeToString(WidgetSnapshot.serializer(), s))
        assertEquals(s, back)
    }

    @Test fun timesDoNotCountAsChange() {
        val a = WidgetSnapshot(resume = listOf(ResumeEntry("sudoku", "t", "d", 5.0)))
        val b = WidgetSnapshot(resume = listOf(ResumeEntry("sudoku", "t", "d", 95.0)))
        assertEquals(a.withoutTimes(), b.withoutTimes())
    }

    @Test fun reminderPlanSkipsTodayWhenDone() {
        val s = snapshot(0L to "sudoku", -1L to "nonogram")
        val plan = Reminders.plan(s, day(0).atTime(10, 0))
        assertEquals(6, plan.size)
        assertEquals(Format.dayKey(day(1)), plan.first().dayKey)
        assertEquals("Schon 2 Tage in Folge. Sudoku, Nonogramm und Puzzle des Tages sind bereit.", plan.first().body)
        assertTrue(plan.drop(1).all { it.body == "Sudoku, Nonogramm und Puzzle des Tages sind bereit." })
        assertTrue(plan.all { it.title == "Dein Tagesrätsel wartet" && it.fire.hour == 18 && it.fire.minute == 30 })
    }

    @Test fun reminderPlanKeepsStreakAlive() {
        val s = snapshot(-1L to "puzzle")
        val plan = Reminders.plan(s, day(0).atTime(9, 0))
        assertEquals(7, plan.size)
        assertEquals("Halte deine Serie von 1 Tag am Leben: Sudoku, Nonogramm oder Puzzle.", plan.first().body)
    }

    @Test fun reminderPlanSkipsTodayAfterTime() {
        val plan = Reminders.plan(WidgetSnapshot(), LocalDateTime.of(day(0), java.time.LocalTime.of(18, 31)))
        assertEquals(6, plan.size)
        assertEquals(Format.dayKey(day(1)), plan.first().dayKey)
    }
}
