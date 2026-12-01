package ch.rolfwalker.spielebox.core

import androidx.compose.runtime.Composable

// STUB – wird vom Core-Agenten durch die echte Spielregeln-Seite ersetzt (API bleibt gleich).

enum class RulesKind { SUDOKU, KILLER, NONOGRAM, BINAIRO, SOLITAIRE, PUZZLE, VIER_GEWINNT, SCHIFFE }

/** Spielregeln als Blatt (Bottom Sheet / Dialog), aus dem Menü jedes Spiels erreichbar. */
@Composable
fun RulesSheet(kind: RulesKind, onDismiss: () -> Unit) {}
