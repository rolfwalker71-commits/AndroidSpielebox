package ch.rolfwalker.spielebox.puzzle

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ch.rolfwalker.spielebox.core.Backdrop
import ch.rolfwalker.spielebox.core.Confetti
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.bounceClick
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Vollbild-Blatt mit eigener Kopfzeile (wie ein iOS-Sheet mit NavigationStack). */
@Composable
internal fun PuzzleFullDialog(
    title: String,
    onDismiss: () -> Unit,
    leading: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit = {
        TextButton(onClick = onDismiss) { Text("Fertig", fontWeight = FontWeight.SemiBold, color = Theme.puzzle) }
    },
    content: @Composable () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Theme.paper)) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp)) {
                    Box(Modifier.align(Alignment.CenterStart)) { leading?.invoke() }
                    Text(title, Modifier.align(Alignment.Center), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Theme.ink)
                    Box(Modifier.align(Alignment.CenterEnd)) { trailing() }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            }
        }
    }
}

/** Runder Farbknopf mit Symbol (Leiste unter dem Brett). */
@Composable
internal fun RoundButton(icon: ImageVector, label: String, color: Color, size: Int = 38, onClick: () -> Unit) {
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(Brush.linearGradient(listOf(color, color.copy(alpha = 0.75f))))
            .bounceClick(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size((size * 0.47f).dp))
    }
}

/** Siegesanzeige mit Strahlen, Funkeln und Konfetti (wie `WinView` in iOS). */
@Composable
internal fun PuzzleWinView(
    title: String,
    lines: List<String>,
    tint: Color,
    newTitle: String?,
    onNew: () -> Unit,
    onClose: () -> Unit,
) {
    BackHandler { onClose() }
    val pop = remember { Animatable(0f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 110f)) }
    val pink = Theme.pink
    Box(Modifier.fillMaxSize().clickable(enabled = false) {}) {
        Backdrop(tint = tint)
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.height(200.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                SunRays(tint, Modifier.size(300.dp).graphicsLayer { alpha = pop.value.coerceIn(0f, 1f) })
                Box(
                    Modifier.size(112.dp)
                        .graphicsLayer {
                            val s = 0.2f + 0.8f * pop.value
                            scaleX = s; scaleY = s; rotationZ = -25f * (1 - pop.value)
                        }
                        .shadow(14.dp, CircleShape, ambientColor = tint.copy(alpha = 0.5f), spotColor = tint.copy(alpha = 0.5f))
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(tint, pink)))
                        .border(4.dp, Color.White.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.Extension, null, tint = Color.White, modifier = Modifier.size(60.dp))
                }
            }
            Text(title, fontSize = 32.sp, fontWeight = FontWeight.Black, color = Theme.ink, textAlign = TextAlign.Center)
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (l in lines) Text(l, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.secondary, textAlign = TextAlign.Center)
            }
            Column(Modifier.padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (newTitle != null) {
                    Button(onClick = onNew, colors = ButtonDefaults.buttonColors(containerColor = tint), modifier = Modifier.height(50.dp)) {
                        Text(newTitle, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                OutlinedButton(onClick = onClose, border = BorderStroke(1.dp, tint.copy(alpha = 0.5f)), modifier = Modifier.height(50.dp)) {
                    Text("Zur Übersicht", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = tint)
                }
            }
        }
        Confetti()
    }
}

/** Langsam drehende Lichtstrahlen hinter dem Siegeszeichen. */
@Composable
private fun SunRays(color: Color, modifier: Modifier) {
    val t = ch.rolfwalker.spielebox.core.animationTime()
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.width / 2
        for (i in 0 until 14) {
            val a = i / 14.0 * 2 * PI + t * 0.25
            val w = PI / 28
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(c.x, c.y)
                lineTo(c.x + (cos(a - w) * r).toFloat(), c.y + (sin(a - w) * r).toFloat())
                lineTo(c.x + (cos(a + w) * r).toFloat(), c.y + (sin(a + w) * r).toFloat())
                close()
            }
            drawPath(path, Brush.radialGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent), center = c, radius = r))
        }
    }
}

/** Bildnachweis der mitgelieferten Fotos. */
@Composable
fun PuzzlePhotoCreditsDialog(onDismiss: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val photos = remember { PuzzleMotif.photos(context) }
    val uri = LocalUriHandler.current
    PuzzleFullDialog("Bildnachweis", onDismiss) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
            item {
                Text(
                    "Die Fotos stammen von Wikimedia Commons und stehen unter freien Lizenzen (gemeinfrei, CC0 oder CC BY). Danke an die Fotografinnen und Fotografen.",
                    fontSize = 13.sp, color = Theme.secondary, modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            itemsIndexed(photos) { _, m ->
                val c = m.credit ?: return@itemsIndexed
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(c.title, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Theme.ink)
                    Text("${c.author} · ${c.license}", fontSize = 15.sp, color = Theme.secondary)
                    Text(
                        "Quelle im Browser öffnen (braucht Internet)", fontSize = 12.sp, color = Theme.puzzle,
                        modifier = Modifier.clickable { runCatching { uri.openUri(c.source) } },
                    )
                }
                HorizontalDivider(color = Theme.line.copy(alpha = 0.5f))
            }
        }
    }
}

/** Bestenliste (Top 10 je Teilezahl). */
@Composable
fun PuzzleScoresDialog(onDismiss: () -> Unit, initialCount: Int = 24) {
    val store = LocalStore.current
    var count by remember { mutableIntStateOf(initialCount) }
    PuzzleFullDialog("Bestenliste", onDismiss) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp).horizontalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(9.dp)).background(Theme.line.copy(alpha = 0.25f)).padding(2.dp),
            ) {
                for (n in PUZZLE_COUNTS) {
                    val sel = n == count
                    Box(
                        Modifier.widthIn(min = 44.dp).height(32.dp).clip(RoundedCornerShape(7.dp))
                            .background(if (sel) Theme.cell else Color.Transparent)
                            .clickable { count = n }.padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text("$n", fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, color = Theme.ink) }
                }
            }
            val list = store.scores["puzzle-$count"] ?: emptyList()
            if (list.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Noch keine Einträge für $count Teile.", color = Theme.secondary)
                }
            } else {
                LazyColumn(Modifier.fillMaxSize()) {
                    itemsIndexed(list, key = { _, e -> e.id }) { idx, e ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${idx + 1}", Modifier.width(28.dp), fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                                color = if (idx == 0) Theme.puzzle else Theme.secondary,
                            )
                            Spacer(Modifier.width(14.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${Format.number(e.score)} Punkte", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = Theme.ink)
                                Text(Format.time(e.time) + (if (e.hints > 0) " · ${e.hints} Tipps" else ""), fontSize = 15.sp, color = Theme.secondary)
                                Text(
                                    "${e.motif} · ${Format.day(e.date)}" + (e.opponent?.let { " · gegen $it" } ?: ""),
                                    fontSize = 12.sp, color = Theme.ink.copy(alpha = 0.4f),
                                )
                            }
                        }
                        HorizontalDivider(color = Theme.line.copy(alpha = 0.4f), modifier = Modifier.padding(start = 62.dp))
                    }
                }
            }
        }
    }
}

/** Beschädigter Spielstand (Startseite): «Verwerfen» löscht ihn, «Behalten» lässt ihn liegen. */
@Composable
fun PuzzleLoadFailedDialog(onDiscard: () -> Unit, onKeep: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onKeep,
        title = { Text("Puzzle konnte nicht geöffnet werden") },
        text = { Text("Der gespeicherte Puzzle-Stand ist beschädigt. Du kannst ihn behalten und es später nochmals versuchen oder verwerfen.") },
        confirmButton = { TextButton(onClick = onDiscard) { Text("Verwerfen", color = Theme.wrong) } },
        dismissButton = { TextButton(onClick = onKeep) { Text("Behalten") } },
    )
}

/** Rückfrage, bevor ein laufendes Puzzle ersetzt wird (neues Puzzle oder Tagespuzzle). */
@Composable
fun PuzzleReplaceDialog(daily: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Laufendes Puzzle ersetzen?") },
        text = { Text("Der gespeicherte Puzzle-Stand geht verloren.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (daily) "Tagespuzzle starten" else "Neues Puzzle", color = Theme.wrong) } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Abbrechen") } },
    )
}

/** Teilezahlen zur Auswahl. */
val PUZZLE_COUNTS = listOf(12, 24, 48, 96, 150, 225, 400)
