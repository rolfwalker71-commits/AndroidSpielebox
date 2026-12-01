package ch.rolfwalker.spielebox

import android.content.Context
import ch.rolfwalker.spielebox.binairo.BinairoSaves
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.nonogram.NonogramSaves
import ch.rolfwalker.spielebox.puzzle.PuzzleSaves
import ch.rolfwalker.spielebox.solitaire.SolitaireSaves
import ch.rolfwalker.spielebox.sudoku.SudokuSaves
import kotlinx.serialization.Serializable
import java.time.LocalDate

/**
 * Stand für die Widgets (und die Erinnerung), wird von der App bei jeder Speicherung aktualisiert.
 * Wie `WidgetSnapshot` in der iOS-App (`Sources/Shared/SharedState.swift`).
 */
@Serializable
data class WidgetSnapshot(
    /** Geschaffte Tagesrätsel: Tagesschlüssel «yyyymmdd» → Spielarten (`GameKind.raw`). */
    val dailyDone: Map<String, List<String>> = emptyMap(),
    /** Angefangene Spiele, zuletzt gespieltes zuerst. */
    val resume: List<ResumeEntry> = emptyList(),
    val won: Int = 0,
) {
    fun doneToday(on: LocalDate = LocalDate.now()): List<GameKind> =
        dailyDone[Format.dayKey(on)].orEmpty().mapNotNull { GameKind.from(it) }

    /**
     * Tage in Folge mit mindestens einem geschafften Tagesrätsel. Läuft der Heutige noch,
     * zählt die Serie bis gestern weiter.
     */
    fun streak(on: LocalDate = LocalDate.now()): Int {
        var day = on
        if (doneToday(day).isEmpty()) day = day.minusDays(1)
        var n = 0
        while (dailyDone[Format.dayKey(day)].orEmpty().isNotEmpty()) {
            n += 1
            day = day.minusDays(1)
        }
        return n
    }

    /** Ohne Zeiten: Die Zeit ändert sich laufend und zählt für die Widgets nicht als Änderung. */
    fun withoutTimes(): WidgetSnapshot = copy(resume = resume.map { it.copy(elapsed = 0.0) })

    fun save(context: Context) {
        prefs(context).edit().putString(KEY, Store.json.encodeToString(serializer(), this)).apply()
    }

    companion object {
        private const val KEY = "widget-snapshot"
        private fun prefs(context: Context) = context.getSharedPreferences("spielebox-widgets", Context.MODE_PRIVATE)

        fun load(context: Context): WidgetSnapshot {
            val text = prefs(context).getString(KEY, null) ?: return WidgetSnapshot()
            return runCatching { Store.json.decodeFromString(serializer(), text) }.getOrDefault(WidgetSnapshot())
        }

        /**
         * Stand aus den Rohdaten zusammenstellen (wie iOS `Store.makeSnapshot`).
         * `entries` in der festen Reihenfolge Sudoku, Killer, Binairo, Solitaire, Puzzle, Nonogramm;
         * sortiert wird nach `recent` (zuletzt gespielt zuerst).
         */
        fun build(daily: Map<String, Double>, won: Map<String, Int>, recent: List<String>, entries: List<ResumeEntry>): WidgetSnapshot {
            val done = LinkedHashMap<String, MutableList<String>>()
            for (key in daily.keys) {
                val parts = key.split("-")
                if (parts.size != 2 || GameKind.from(parts[0]) == null) continue
                done.getOrPut(parts[1]) { mutableListOf() }.add(parts[0])
            }
            val sorted = entries.sortedBy { e -> recent.indexOf(e.kind).let { if (it < 0) Int.MAX_VALUE else it } }
            return WidgetSnapshot(dailyDone = done, resume = sorted, won = won.values.sum())
        }
    }
}

/** Angefangene Spiele in der Reihenfolge der iOS-Startseite (Sudoku, Killer, Binairo, Solitaire, Puzzle, Nonogramm). */
fun Store.resumeEntries(): List<ResumeEntry> =
    SudokuSaves.resumeEntries(this) +
        listOfNotNull(
            BinairoSaves.resumeEntry(this),
            SolitaireSaves.resumeEntry(this),
            PuzzleSaves.resumeEntry(this),
            NonogramSaves.resumeEntry(this),
        )

/** Stand für Widgets aus den Spielständen zusammenstellen. */
fun Store.makeSnapshot(): WidgetSnapshot = WidgetSnapshot.build(daily, stats.won, recent, resumeEntries())
