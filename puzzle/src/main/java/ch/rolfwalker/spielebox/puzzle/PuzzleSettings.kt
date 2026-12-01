package ch.rolfwalker.spielebox.puzzle

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import ch.rolfwalker.spielebox.core.LocalDark
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.Theme
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/** Tischfarbe des Puzzles. */
enum class PuzzleTable(val raw: String, val title: String) {
    FLIEDER("flieder", "Flieder"),
    MEER("meer", "Meer"),
    BEERE("beere", "Beere"),
    WIESE("wiese", "Wiese"),
    SONNE("sonne", "Sonne"),
    NACHT("nacht", "Nacht");

    fun color(dark: Boolean): Color = when (this) {
        FLIEDER -> Theme.Dyn.puzzle.resolve(dark)
        MEER -> Theme.Dyn.sky.resolve(dark)
        BEERE -> Theme.Dyn.pink.resolve(dark)
        WIESE -> Theme.Dyn.mint.resolve(dark)
        SONNE -> Theme.Dyn.sun.resolve(dark)
        NACHT -> Color(0.16f, 0.17f, 0.36f)
    }

    val color: Color @Composable @ReadOnlyComposable get() = color(LocalDark.current)

    companion object {
        fun from(raw: String?): PuzzleTable = entries.firstOrNull { it.raw == raw } ?: FLIEDER
    }
}

/** Filter der Ablage: alle Teile, nur Rand- und Eckteile oder nur innere Teile. */
enum class TrayFilter(val title: String) { ALLE("Alle"), RAND("Rand"), INNEN("Innen") }

private class PrefBool(private val key: String, private val default: Boolean) : ReadWriteProperty<Any?, Boolean> {
    private var state: MutableState<Boolean>? = null
    private fun s(): MutableState<Boolean> = state ?: mutableStateOf(Prefs.bool(key, default)).also { state = it }
    override fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = s().value
    override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) { s().value = value; Prefs.setBool(key, value) }
}

/** Einstellungen des Puzzles (Schlüssel wie `@AppStorage` in iOS), beobachtbar für Compose. */
object PuzzleSettings {
    var showImage by PrefBool("puzzleShowImage", true)
    var snapHint by PrefBool("puzzleSnapHint", true)
    var shadows by PrefBool("puzzleShadow", true)
    var sounds by PrefBool("puzzleSound", true)
    var haptics by PrefBool("haptics", true)

    private var tableState: MutableState<String>? = null
    private fun tableS(): MutableState<String> =
        tableState ?: mutableStateOf(Prefs.string("puzzleTable") ?: PuzzleTable.FLIEDER.raw).also { tableState = it }

    var table: PuzzleTable
        get() = PuzzleTable.from(tableS().value)
        set(v) { tableS().value = v.raw; Prefs.setString("puzzleTable", v.raw) }
}
