package ch.rolfwalker.spielebox.core

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Grid3x3
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Sailing
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.ViewModule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector

/** Hell oder dunkel, wird von [SpieleboxTheme] gesetzt. */
val LocalDark = staticCompositionLocalOf { false }

/** Farbe mit Hell- und Dunkelvariante (RGB 0..1, wie `Theme.dynamic` in der iOS-App). */
class DynColor(private val light: Color, private val dark: Color) {
    constructor(l: Triple<Double, Double, Double>, d: Triple<Double, Double, Double>) : this(rgb(l), rgb(d))

    fun resolve(dark: Boolean): Color = if (dark) this.dark else light

    val color: Color
        @Composable @ReadOnlyComposable get() = resolve(LocalDark.current)
}

private fun rgb(c: Triple<Double, Double, Double>) = Color(c.first.toFloat(), c.second.toFloat(), c.third.toFloat())
private fun t(r: Double, g: Double, b: Double) = Triple(r, g, b)

/**
 * Farben der App, 1:1 aus `Theme` in der iOS-App. Verwendung in Composables: `Theme.accent`.
 * Ausserhalb von Composables: `Theme.Dyn.accent.resolve(dark)`.
 */
object Theme {
    object Dyn {
        val accent = DynColor(t(0.10, 0.42, 0.52), t(0.36, 0.72, 0.80))
        val paper = DynColor(t(0.99, 0.96, 0.92), t(0.09, 0.10, 0.16))
        val cell = DynColor(t(1.0, 1.0, 1.0), t(0.16, 0.17, 0.19))
        val ink = DynColor(t(0.12, 0.14, 0.17), t(0.93, 0.94, 0.95))
        val given = DynColor(t(0.08, 0.10, 0.13), t(0.98, 0.98, 0.98))
        val entered = DynColor(t(0.18, 0.42, 0.95), t(0.55, 0.72, 1.0))
        val wrong = DynColor(t(0.80, 0.16, 0.16), t(1.0, 0.45, 0.42))
        val line = DynColor(t(0.72, 0.72, 0.72), t(0.32, 0.33, 0.35))
        val strongLine = DynColor(t(0.20, 0.22, 0.25), t(0.70, 0.72, 0.75))

        val sudoku = DynColor(t(0.18, 0.42, 0.95), t(0.45, 0.66, 1.0))
        val nonogram = DynColor(t(0.97, 0.36, 0.32), t(1.0, 0.55, 0.50))
        val puzzle = DynColor(t(0.58, 0.33, 0.95), t(0.72, 0.56, 1.0))
        val sun = DynColor(t(1.0, 0.70, 0.10), t(1.0, 0.80, 0.35))
        val mint = DynColor(t(0.10, 0.72, 0.55), t(0.35, 0.85, 0.70))
        val pink = DynColor(t(0.96, 0.30, 0.62), t(1.0, 0.55, 0.75))
        val sky = DynColor(t(0.20, 0.72, 0.95), t(0.45, 0.82, 1.0))

        val killer = DynColor(t(0.36, 0.34, 0.86), t(0.62, 0.60, 1.0))
        val binairo = DynColor(t(0.0, 0.62, 0.68), t(0.30, 0.82, 0.86))
        val solitaire = DynColor(t(0.10, 0.56, 0.34), t(0.35, 0.78, 0.55))
        val vier = DynColor(t(0.90, 0.25, 0.30), t(1.0, 0.50, 0.52))
        val schiffe = DynColor(t(0.10, 0.42, 0.74), t(0.40, 0.68, 1.0))

        val confetti = listOf(sudoku, nonogram, puzzle, sun, mint, pink, sky)
    }

    val accent: Color @Composable @ReadOnlyComposable get() = Dyn.accent.color
    val paper: Color @Composable @ReadOnlyComposable get() = Dyn.paper.color
    val cell: Color @Composable @ReadOnlyComposable get() = Dyn.cell.color
    val ink: Color @Composable @ReadOnlyComposable get() = Dyn.ink.color
    val given: Color @Composable @ReadOnlyComposable get() = Dyn.given.color
    val entered: Color @Composable @ReadOnlyComposable get() = Dyn.entered.color
    val wrong: Color @Composable @ReadOnlyComposable get() = Dyn.wrong.color
    val line: Color @Composable @ReadOnlyComposable get() = Dyn.line.color
    val strongLine: Color @Composable @ReadOnlyComposable get() = Dyn.strongLine.color
    val sudoku: Color @Composable @ReadOnlyComposable get() = Dyn.sudoku.color
    val nonogram: Color @Composable @ReadOnlyComposable get() = Dyn.nonogram.color
    val puzzle: Color @Composable @ReadOnlyComposable get() = Dyn.puzzle.color
    val sun: Color @Composable @ReadOnlyComposable get() = Dyn.sun.color
    val mint: Color @Composable @ReadOnlyComposable get() = Dyn.mint.color
    val pink: Color @Composable @ReadOnlyComposable get() = Dyn.pink.color
    val sky: Color @Composable @ReadOnlyComposable get() = Dyn.sky.color
    val killer: Color @Composable @ReadOnlyComposable get() = Dyn.killer.color
    val binairo: Color @Composable @ReadOnlyComposable get() = Dyn.binairo.color
    val solitaire: Color @Composable @ReadOnlyComposable get() = Dyn.solitaire.color
    val vier: Color @Composable @ReadOnlyComposable get() = Dyn.vier.color
    val schiffe: Color @Composable @ReadOnlyComposable get() = Dyn.schiffe.color
    val confetti: List<Color> @Composable @ReadOnlyComposable get() = Dyn.confetti.map { it.color }

    /** Gedämpfte Textfarbe (wie `.secondary` in SwiftUI). */
    val secondary: Color @Composable @ReadOnlyComposable get() = Dyn.ink.color.copy(alpha = 0.6f)
}

/** Die acht Spiele mit Name, Symbol, Farbe und Verknüpfung (`spielebox://…`). */
enum class GameKind(val raw: String) {
    SUDOKU("sudoku"), KILLER("killer"), BINAIRO("binairo"), NONOGRAM("nonogram"),
    SOLITAIRE("solitaire"), PUZZLE("puzzle"), VIER("vier"), SCHIFFE("schiffe");

    val title: String
        get() = when (this) {
            SUDOKU -> "Sudoku"
            KILLER -> "Killer-Sudoku"
            BINAIRO -> "Binairo"
            NONOGRAM -> "Nonogramm"
            SOLITAIRE -> "Solitaire"
            PUZZLE -> "Puzzle"
            VIER -> "Vier gewinnt"
            SCHIFFE -> "Schiffe versenken"
        }

    val shortTitle: String
        get() = when (this) {
            KILLER -> "Killer"
            VIER -> "Vier"
            SCHIFFE -> "Schiffe"
            else -> title
        }

    val icon: ImageVector
        get() = when (this) {
            SUDOKU -> Icons.Rounded.GridOn
            KILLER -> Icons.Rounded.Grid3x3
            BINAIRO -> Icons.Rounded.BlurOn
            NONOGRAM -> Icons.Rounded.ViewModule
            SOLITAIRE -> Icons.Rounded.Style
            PUZZLE -> Icons.Rounded.Extension
            VIER -> Icons.Rounded.Apps
            SCHIFFE -> Icons.Rounded.Sailing
        }

    /** Feste Farbe (Widgets, Verläufe), wie `GameKind.color` in iOS. */
    val color: Color
        get() = when (this) {
            SUDOKU -> Color(0.18f, 0.42f, 0.95f)
            KILLER -> Color(0.36f, 0.34f, 0.86f)
            BINAIRO -> Color(0.0f, 0.62f, 0.68f)
            NONOGRAM -> Color(0.97f, 0.36f, 0.32f)
            SOLITAIRE -> Color(0.10f, 0.56f, 0.34f)
            PUZZLE -> Color(0.58f, 0.33f, 0.95f)
            VIER -> Color(0.90f, 0.25f, 0.30f)
            SCHIFFE -> Color(0.10f, 0.42f, 0.74f)
        }

    /** Zweite Farbe für Verläufe. */
    val color2: Color
        get() = when (this) {
            SUDOKU -> Color(0.20f, 0.72f, 0.95f)
            NONOGRAM -> Color(1.0f, 0.70f, 0.10f)
            PUZZLE -> Color(0.96f, 0.30f, 0.62f)
            else -> color.copy(alpha = 0.7f)
        }

    val url: String get() = "spielebox://new/$raw"
    val resumeUrl: String get() = "spielebox://resume/$raw"
    val dailyUrl: String get() = "spielebox://daily/$raw"

    companion object {
        fun from(raw: String): GameKind? = entries.firstOrNull { it.raw == raw }

        /** Spiele mit Tagesrätsel. */
        val dailies = listOf(SUDOKU, NONOGRAM, PUZZLE)
    }
}

/** Material-Thema der App mit den Spielebox-Farben; Akzent wie `.tint(Theme.puzzle)` in iOS. */
@Composable
fun SpieleboxTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Theme.Dyn.puzzle.resolve(true),
        background = Theme.Dyn.paper.resolve(true),
        surface = Theme.Dyn.cell.resolve(true),
        onSurface = Theme.Dyn.ink.resolve(true),
        onBackground = Theme.Dyn.ink.resolve(true),
    ) else lightColorScheme(
        primary = Theme.Dyn.puzzle.resolve(false),
        background = Theme.Dyn.paper.resolve(false),
        surface = Theme.Dyn.cell.resolve(false),
        onSurface = Theme.Dyn.ink.resolve(false),
        onBackground = Theme.Dyn.ink.resolve(false),
    )
    CompositionLocalProvider(LocalDark provides dark) {
        MaterialTheme(colorScheme = scheme, typography = Typography(), content = content)
    }
}
