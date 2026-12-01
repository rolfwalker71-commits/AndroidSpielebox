package ch.rolfwalker.spielebox

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import ch.rolfwalker.spielebox.core.LocalDark
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ch.rolfwalker.spielebox.binairo.BinairoSize
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.IconBadge
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.nonogram.NonogramSize
import ch.rolfwalker.spielebox.puzzle.PUZZLE_COUNTS
import ch.rolfwalker.spielebox.schiffe.BattleLevel
import ch.rolfwalker.spielebox.sudoku.KillerEngine
import ch.rolfwalker.spielebox.sudoku.SudokuDifficulty
import ch.rolfwalker.spielebox.viergewinnt.Connect4Level

private class StatsRow(val id: String, val title: String, val kind: GameKind)

private fun statsRows(): List<StatsRow> =
    SudokuDifficulty.entries.map { StatsRow("sudoku-${it.raw}", "Sudoku · ${it.title}", GameKind.SUDOKU) } +
        NonogramSize.entries.map { StatsRow("nonogram-${it.raw}", "Nonogramm · ${it.title}", GameKind.NONOGRAM) } +
        KillerEngine.levels.map { StatsRow("killer-${it.raw}", "Killer-Sudoku · ${it.title}", GameKind.KILLER) } +
        BinairoSize.entries.map { StatsRow("binairo-${it.raw}", "Binairo · ${it.title}", GameKind.BINAIRO) } +
        listOf(1, 3).map { StatsRow("solitaire-$it", "Solitaire · ${if (it == 1) "1 Karte" else "3 Karten"}", GameKind.SOLITAIRE) } +
        Connect4Level.entries.map { StatsRow("vier-${it.raw}", "Vier gewinnt · ${it.title}", GameKind.VIER) } +
        BattleLevel.entries.map { StatsRow("schiffe-${it.raw}", "Schiffe versenken · ${it.title}", GameKind.SCHIFFE) } +
        PUZZLE_COUNTS.map { StatsRow("puzzle-$it", "Puzzle · $it Teile", GameKind.PUZZLE) }

/** Statistik: gespielt, gelöst, Bestzeit und Durchschnitt je Rätselart (wie `StatsView` in iOS). */
@Composable
fun StatsSheet(onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Statusleiste im Dialogfenster passend zu Hell/Dunkel.
        val view = LocalView.current
        val dark = LocalDark.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                WindowCompat.getInsetsController(w, view).isAppearanceLightStatusBars = !dark
            }
        }
        StatsContent(onDismiss)
    }
}

@Composable
private fun StatsContent(onDismiss: () -> Unit) {
    val store = LocalStore.current
    val stats = store.stats
    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = Theme.sun)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp)) {
                Text("Statistik", Modifier.align(Alignment.Center), fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Text("Fertig", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.puzzle)
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (r in statsRows()) {
                        val color = RulesKindColor(r.kind)
                        val won = stats.won[r.id] ?: 0
                        val avg = if (won > 0) (stats.totalTime[r.id] ?: 0.0) / won else null
                        val shape = RoundedCornerShape(18.dp)
                        Row(
                            Modifier.fillMaxWidth().background(Theme.cell.copy(alpha = 0.92f), shape)
                                .border(1.5.dp, color.copy(alpha = 0.35f), shape).padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconBadge(r.kind.icon, color, 42.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(r.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    StatLabel(Icons.Rounded.SportsEsports, Format.number(stats.played[r.id] ?: 0))
                                    StatLabel(Icons.Rounded.CheckCircle, Format.number(won))
                                    StatLabel(Icons.Rounded.EmojiEvents, stats.bestTime[r.id]?.let { Format.time(it) } ?: "–")
                                    if (avg != null) StatLabel(Icons.Rounded.Schedule, "Ø ${Format.time(avg)}")
                                }
                            }
                        }
                    }
                    Text(
                        "Gespielt, gelöst, Bestzeit. Bestzeiten zählen nur für Spiele ohne Tipps. " +
                            "Bei Vier gewinnt und Schiffe versenken zählen Siege gegen das Gerät.",
                        fontSize = 13.sp, color = Theme.secondary, modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RulesKindColor(kind: GameKind): Color = ch.rolfwalker.spielebox.core.RulesKind.of(kind).tint

@Composable
private fun StatLabel(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Theme.secondary, modifier = Modifier.size(13.dp))
        Spacer(Modifier.width(3.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Theme.secondary)
    }
}
