package ch.rolfwalker.spielebox.core

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** Die Spiele mit Anleitung (wie `Rules.Kind` in der iOS-App). */
enum class RulesKind {
    SUDOKU, KILLER, NONOGRAM, BINAIRO, SOLITAIRE, PUZZLE, VIER_GEWINNT, SCHIFFE;

    /** Zugehöriges Spiel (Name, Symbol, Farbe). */
    val game: GameKind
        get() = when (this) {
            SUDOKU -> GameKind.SUDOKU
            KILLER -> GameKind.KILLER
            NONOGRAM -> GameKind.NONOGRAM
            BINAIRO -> GameKind.BINAIRO
            SOLITAIRE -> GameKind.SOLITAIRE
            PUZZLE -> GameKind.PUZZLE
            VIER_GEWINNT -> GameKind.VIER
            SCHIFFE -> GameKind.SCHIFFE
        }

    /** Überschrift der Anleitung, z. B. «Solitaire (Klondike)». */
    val title: String get() = Rules.page(this).title

    val icon: ImageVector get() = game.icon

    /** Farbe des Spiels (hell/dunkel), wie `tint` der iOS-Anleitung. */
    val dynColor: DynColor
        get() = when (this) {
            SUDOKU -> Theme.Dyn.sudoku
            KILLER -> Theme.Dyn.killer
            NONOGRAM -> Theme.Dyn.nonogram
            BINAIRO -> Theme.Dyn.binairo
            SOLITAIRE -> Theme.Dyn.solitaire
            PUZZLE -> Theme.Dyn.puzzle
            VIER_GEWINNT -> Theme.Dyn.vier
            SCHIFFE -> Theme.Dyn.schiffe
        }

    val tint: Color @Composable @ReadOnlyComposable get() = dynColor.color

    companion object {
        fun of(game: GameKind): RulesKind = entries.first { it.game == game }
    }
}

/** Inhalt einer Anleitung. */
data class RulesPage(
    val title: String,
    val intro: String,
    val rules: List<String>,
    val controls: List<String> = emptyList(),
    val tips: List<String> = emptyList(),
)

/**
 * Spielregeln als ganzseitiges Blatt, aus dem Menü jedes Spiels erreichbar.
 * Titel «Spielregeln», Knopf «Fertig»; die Zurück-Taste schliesst ebenfalls.
 */
@Composable
fun RulesSheet(kind: RulesKind, onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val view = androidx.compose.ui.platform.LocalView.current
        val dark = LocalDark.current
        androidx.compose.runtime.SideEffect {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
                androidx.core.view.WindowCompat.getInsetsController(w, view).isAppearanceLightStatusBars = !dark
            }
        }
        RulesContent(kind, onDismiss)
    }
}

/** Die Anleitung selbst (ohne Dialog), z. B. für eine eigene Navigation. */
@Composable
fun RulesContent(kind: RulesKind, onDismiss: () -> Unit) {
    val page = Rules.page(kind)
    val tint = kind.tint
    Box(Modifier.fillMaxSize()) {
        Backdrop(tint = tint)
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            // Titelleiste wie `.navigationBarTitleDisplayMode(.inline)` mit «Fertig» rechts.
            Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp)) {
                Text(
                    "Spielregeln", Modifier.align(Alignment.Center),
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink,
                )
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Text("Fertig", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = tint)
                }
            }
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        IconBadge(kind.icon, tint, size = 54.dp)
                        Text(page.title, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, color = Theme.ink)
                    }
                    Text(page.intro, fontSize = 17.sp, lineHeight = 23.sp, color = Theme.ink)
                    RulesSection("Regeln", page.rules, numbered = true, tint = tint)
                    if (page.controls.isNotEmpty()) RulesSection("So bedienst du das Spiel", page.controls, numbered = false, tint = tint)
                    if (page.tips.isNotEmpty()) RulesSection("Tipps", page.tips, numbered = false, tint = tint)
                }
            }
        }
    }
}

@Composable
private fun RulesSection(head: String, items: List<String>, numbered: Boolean, tint: Color) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.fillMaxWidth()
            .background(Theme.cell.copy(alpha = 0.92f), shape)
            .border(1.5.dp, tint.copy(alpha = 0.35f), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(head, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = tint)
        items.forEachIndexed { i, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(24.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) {
                    Text(
                        if (numbered) "${i + 1}" else "•",
                        fontSize = 15.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold,
                        color = Color.White, textAlign = TextAlign.Center,
                    )
                }
                Text(text, Modifier.weight(1f), fontSize = 17.sp, lineHeight = 23.sp, color = Theme.ink)
            }
        }
    }
}

/** Anleitungen aller Spiele (Texte aus der iOS-App, für Android angepasst: Spiel zu zweit im selben WLAN oder übers Internet). */
object Rules {
    fun page(kind: RulesKind): RulesPage = when (kind) {
        RulesKind.SUDOKU -> RulesPage(
            title = "Sudoku",
            intro = "Fülle das Gitter mit den Zahlen 1 bis 9.",
            rules = listOf(
                "In jeder Zeile steht jede Zahl genau einmal.",
                "In jeder Spalte steht jede Zahl genau einmal.",
                "In jedem der neun 3 × 3-Blöcke steht jede Zahl genau einmal.",
            ),
            controls = listOf(
                "Tippe ein Feld an und dann unten eine Zahl. Tippst du dieselbe Zahl nochmals, verschwindet sie.",
                "Mit dem Stift-Knopf («Notizen») schreibst du mögliche Zahlen klein in ein Feld.",
                "«Löschen» leert das Feld, «Rückgängig» nimmt den letzten Zug zurück, «Tipp» trägt eine richtige Zahl ein.",
                "Rote Zahlen sind falsch oder stehen doppelt. Im Menü kannst du die Fehleranzeige abschalten und das Spiel pausieren.",
                "Mit einer Tastatur geht es auch: Ziffern, Pfeile und Löschtaste.",
            ),
            tips = listOf(
                "Mit dem Stift-Knopf schreibst du Notizen: mögliche Zahlen in ein Feld.",
                "Jedes Rätsel hat genau eine Lösung.",
            ),
        )
        RulesKind.KILLER -> RulesPage(
            title = "Killer-Sudoku",
            intro = "Wie Sudoku, aber mit gestrichelten Käfigen. Kleine Zahlen oben links nennen die Summe des Käfigs.",
            rules = listOf(
                "Es gelten die Sudoku-Regeln: 1 bis 9 je einmal in jeder Zeile, Spalte und jedem 3 × 3-Block.",
                "Die Zahlen eines Käfigs ergeben zusammen die kleine Summe im Käfig.",
                "In einem Käfig kommt keine Zahl doppelt vor.",
            ),
            controls = listOf(
                "Bedienung wie beim Sudoku: Feld antippen, Zahl wählen, Notizen, Löschen, Rückgängig, Tipp.",
                "Die kleine Zahl oben links im gestrichelten Käfig ist seine Summe.",
                "Ist ein Käfig voll und die Summe stimmt nicht, werden seine Felder rot.",
            ),
            tips = listOf(
                "Ein Käfig mit 2 Feldern und Summe 3 kann nur 1 und 2 enthalten, Summe 17 nur 8 und 9.",
                "Die Summe aller Zahlen einer Zeile, Spalte oder eines Blocks ist 45. Damit lässt sich ein einzelnes Feld ableiten.",
                "Ein paar Zahlen sind vorgegeben, damit das Rätsel eindeutig bleibt.",
            ),
        )
        RulesKind.NONOGRAM -> RulesPage(
            title = "Nonogramm",
            intro = "Male Felder aus, bis ein Bild entsteht. Die Zahlen am Rand verraten, wo gefüllte Felder liegen.",
            rules = listOf(
                "Eine Zahl neben einer Zeile (oder über einer Spalte) sagt, wie viele gefüllte Felder dort direkt hintereinander stehen.",
                "Stehen mehrere Zahlen da, z. B. 2 1, gibt es mehrere Blöcke in dieser Reihenfolge, getrennt durch mindestens ein leeres Feld.",
                "Eine 0 bedeutet: In dieser Linie bleibt alles leer.",
            ),
            controls = listOf(
                "Ziehe mit dem Finger über Felder, um sie auszufüllen. Beginnt der Strich auf einem ausgefüllten Feld, löschst du damit.",
                "Mit dem Kreuz-Knopf markierst du Felder, die sicher leer bleiben.",
                "Hat eine Zeile oder Spalte alle Zahlen erfüllt, werden ihre Hinweise blass und die Linie wird gesperrt.",
                "«Prüfen» zeigt Fehler, «Tipp» füllt ein Feld, «Rückgängig» nimmt den letzten Strich zurück.",
            ),
            tips = listOf(
                "Beginne bei Linien, deren Zahlen fast die ganze Länge füllen, z. B. eine 5 in 5 Feldern oder 3 1 in 5 Feldern.",
                "Markiere sichere leere Felder mit einem Kreuz. Das hilft in den Nachbarlinien.",
                "Du musst nie raten: Jedes Bild ist durch Überlegen lösbar.",
            ),
        )
        RulesKind.BINAIRO -> RulesPage(
            title = "Binairo",
            intro = "Fülle das Gitter mit Nullen und Einsen. Tippe ein Feld: 0, nochmals: 1, nochmals: leer.",
            rules = listOf(
                "Nie drei gleiche Zahlen direkt nebeneinander, weder waagrecht noch senkrecht.",
                "In jeder Zeile und Spalte stehen gleich viele Nullen und Einsen.",
                "Keine zwei Zeilen sind gleich und keine zwei Spalten sind gleich.",
            ),
            controls = listOf(
                "Tippe ein Feld: erst wird es zur 0, beim nächsten Tippen zur 1, dann wieder leer.",
                "Rote Felder verletzen eine Regel (drei gleiche nebeneinander, zu viele gleiche oder zwei gleiche Linien).",
                "«Tipp» setzt ein Feld, das sich sicher ableiten lässt. «Rückgängig» nimmt den letzten Zug zurück.",
            ),
            tips = listOf(
                "Stehen zwei gleiche Zahlen nebeneinander, müssen links und rechts davon die andere Zahl stehen.",
                "Zwischen zwei gleichen Zahlen mit einem Feld Abstand steht die andere Zahl.",
                "Hat eine Zeile schon die Hälfte aller Nullen, sind alle freien Felder Einsen (und umgekehrt).",
                "Jedes Rätsel ist durch Überlegen lösbar, ohne Raten.",
            ),
        )
        RulesKind.SOLITAIRE -> RulesPage(
            title = "Solitaire (Klondike)",
            intro = "Bringe alle Karten nach Farben geordnet vom Ass bis zum König auf die vier Ablagen oben rechts.",
            rules = listOf(
                "Auf den sieben Stapeln unten legst du Karten absteigend und abwechselnd rot und schwarz aufeinander, z. B. eine rote 6 auf eine schwarze 7.",
                "Du kannst mehrere passende Karten gemeinsam verschieben. Auf einen leeren Stapel darf nur ein König (mit allen Karten darauf).",
                "Verdeckte Karten werden aufgedeckt, sobald die Karten darauf weg sind.",
                "Tippe auf den Nachziehstapel, um Karten aufzudecken. Ist er leer, tippst du darauf und der Ablagestapel wandert zurück.",
                "Die Ablagen oben rechts füllst du je Farbe aufsteigend, beginnend mit dem Ass.",
            ),
            controls = listOf(
                "Tippe eine Karte an: sie geht auf die Ablage oder an die passende Stelle. Gibt es keinen passenden Platz, passiert nichts.",
                "Du kannst Karten auch mit dem Finger ziehen, auch mehrere zusammen. Lässt du sie los, gehen sie zurück, wenn der Platz nicht passt.",
                "Unten: «Zurück» nimmt den letzten Zug zurück, «Tipp» zeigt einen sinnvollen Zug, «Neu» mischt neu.",
                "Sind alle Karten aufgedeckt, erscheint «Automatisch fertigstellen».",
            ),
            tips = listOf(
                "Tippe eine Karte an: sie geht automatisch auf die Ablage oder an eine passende Stelle.",
                "Ziehen funktioniert auch. Mit «Zurück» nimmst du den letzten Zug zurück.",
                "Mit Aufdecken von 1 Karte ist das Spiel leichter, mit 3 Karten schwerer.",
                "Nicht jedes Spiel ist lösbar. Mit «Neu» gibt es ein frisch gemischtes.",
            ),
        )
        RulesKind.PUZZLE -> RulesPage(
            title = "Puzzle",
            intro = "Setze ein Bild aus Teilen zusammen, vom kleinen Puzzle mit 12 Teilen bis zu 400 Teilen.",
            rules = listOf(
                "Wähle die Anzahl Teile und ein Motiv: ein eingebautes Foto, eine Zeichnung oder ein eigenes Foto.",
                "Die Teile liegen in der Ablage unten. Ziehe ein Teil nach oben auf den Tisch und lege es irgendwo ab. Wischst du seitwärts über die Teile, scrollt die Ablage und zeigt weitere Teile. Im Querformat liegt die Ablage rechts: Dort scrollst du auf und ab und ziehst ein Teil nach links auf den Tisch oder hältst es kurz gedrückt.",
                "Passt ein Teil an seinen richtigen Platz, rastet es von selbst ein. Du musst keine Reihenfolge einhalten.",
                "Das Puzzle ist fertig, wenn alle Teile eingerastet sind.",
            ),
            controls = listOf(
                "Zoomen: mit zwei Fingern auseinander- oder zusammenziehen, mit den Knöpfen + und − oder per Doppeltipp. Verschieben mit einem Finger auf dem leeren Tisch.",
                "Die Ablage lässt sich nach Randteilen und Innenteilen filtern.",
                "Im Menü: Pause, lose Teile zurück in die Ablage, Hilfen (blasses Bild, Einrast-Hinweis), Tischfarbe, Schatten, Töne.",
                "Die Vorschau zeigt das fertige Bild, «Tipp» setzt ein Teil, kostet aber Punkte.",
            ),
            tips = listOf(
                "Beginne mit den Randteilen: Sie haben eine gerade Kante und rahmen das Bild ein.",
                "Punkte: 100 je Teil plus Zeitbonus, Abzug für Tipps. Die Besten stehen in der Bestenliste.",
                "Mit «Mit Freund spielen» lösen zwei Geräte im selben WLAN dasselbe Puzzle im Wettlauf, ohne Internet.",
                "Übers Internet geht der Wettlauf auch, sogar zwischen iPhone und Android: Der eine wählt «Online eröffnen» und gibt den 6-stelligen Code weiter, der andere wählt «Online beitreten».",
                "Das Tagespuzzle ist für alle am selben Tag gleich.",
            ),
        )
        RulesKind.VIER_GEWINNT -> RulesPage(
            title = "Vier gewinnt",
            intro = "Zwei Spieler werfen abwechselnd je eine Scheibe in eine Spalte. Sie fällt ganz nach unten.",
            rules = listOf(
                "Wer zuerst vier eigene Scheiben in einer Reihe hat, gewinnt: waagrecht, senkrecht oder diagonal.",
                "Ist das Brett voll und niemand hat vier in einer Reihe, endet das Spiel unentschieden.",
            ),
            controls = listOf(
                "Tippe auf eine Spalte, um dort eine Scheibe einzuwerfen.",
                "Gegen das Gerät wählst du die Stufe Leicht, Mittel oder Schwer.",
                "«Ein Gerät»: ihr spielt abwechselnd auf demselben Gerät. «Eröffnen» und «Beitreten»: ihr spielt auf zwei Geräten, beide im selben WLAN, ohne Internet.",
                "«Online eröffnen» und «Online beitreten»: ihr spielt übers Internet, auch zwischen iPhone und Android. Wer eröffnet, gibt den 6-stelligen Code weiter.",
                "Nach jeder Runde startet «Nochmal spielen». Es beginnt abwechselnd Rot und Gelb.",
                "Im Menü schaltest du den Ton ab.",
            ),
            tips = listOf(
                "Die mittlere Spalte ist am wertvollsten.",
                "Achte auf Drillinge mit offenen Enden: Das sind doppelte Drohungen.",
            ),
        )
        RulesKind.SCHIFFE -> RulesPage(
            title = "Schiffe versenken",
            intro = "Jeder versteckt eine Flotte auf einem 10 × 10-Feld. Abwechselnd schiesst ihr auf Felder des Gegners.",
            rules = listOf(
                "Zuerst verteilst du deine fünf Schiffe: Tippe ein Schiff in der Leiste an, dann ein Feld. «Drehen» wechselt waagrecht/senkrecht, «Zufällig» verteilt alles selbst.",
                "Beim Schiessen tippst du ein Feld des Gegners an. Du erfährst: Wasser, Treffer oder Schiff versenkt.",
                "Nach einem Treffer darfst du nochmals schiessen (einstellbar).",
                "Wer zuerst alle Schiffe des Gegners versenkt hat, gewinnt.",
            ),
            controls = listOf(
                "Gegen das Gerät wählst du die Stufe, zu zweit eröffnet einer das Spiel und der andere tritt bei (beide Geräte im selben WLAN, ohne Internet).",
                "«Online eröffnen» und «Online beitreten»: ihr spielt übers Internet, auch zwischen iPhone und Android. Wer eröffnet, gibt den 6-stelligen Code weiter.",
                "Im Menü schaltest du den Ton ab und bestimmst, ob du nach einem Treffer nochmals schiessen darfst.",
                "Das grosse Feld oben gehört dem Gegner: Tippe dort ein Feld an, um zu schiessen. Das kleine Feld unten ist deine Flotte.",
            ),
            tips = listOf(
                "Hast du ein Schiff getroffen, probiere die vier Nachbarfelder.",
                "Schiffe dürfen nebeneinander liegen. Ein versenktes Schiff zeigt dir, wo Wasser sein muss.",
                "Gegen das Gerät kannst du allein üben. Zu zweit im selben WLAN braucht ihr keine Internetverbindung.",
            ),
        )
    }
}
