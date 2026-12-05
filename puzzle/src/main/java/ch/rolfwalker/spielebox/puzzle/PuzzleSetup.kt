package ch.rolfwalker.spielebox.puzzle

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ch.rolfwalker.spielebox.core.LocalStore
import ch.rolfwalker.spielebox.core.RulesKind
import ch.rolfwalker.spielebox.core.RulesSheet
import ch.rolfwalker.spielebox.core.Theme
import ch.rolfwalker.spielebox.core.bounceClick
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun difficultyHint(pieces: Int): String = when (pieces) {
    12 -> "Zum Aufwärmen, ein paar Minuten."
    24 -> "Entspannt, etwa eine Viertelstunde."
    48 -> "Mittel, gut für eine Kaffeepause."
    96 -> "Knifflig, besser mit einem ruhigen Moment."
    150 -> "Gross, zum Verweilen. Teile werden klein, am besten auf dem Tablet."
    225 -> "Sehr gross, für ruhige Stunden. Am besten auf dem Tablet."
    else -> "Riesig, ein Projekt für mehrere Tage. Nur auf dem Tablet sinnvoll, die Teile sind winzig."
}

/**
 * Auswahl für ein neues Puzzle (Teilezahl, Hilfen, Tischfarbe, Motiv oder eigenes Foto).
 * «Puzzle starten» speichert das neue Puzzle und ruft `onStart(PuzzleRequest.New)` auf,
 * «Mit Freund spielen» ruft `onStart(PuzzleRequest.RaceHost)` auf (nur wenn `allowRace`), in der Nähe oder
 * übers Internet. Mit `onlineOnly` (Startseite «Online eröffnen») gibt es nur den Knopf «Online eröffnen».
 * Danach `PuzzleScreen(request, onClose)` zeigen.
 */
@Composable
fun PuzzleSetupSheet(
    onStart: (PuzzleRequest) -> Unit,
    onDismiss: () -> Unit,
    allowRace: Boolean = true,
    onlineOnly: Boolean = false,
) {
    val store = LocalStore.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val motifs = remember { PuzzleMotif.all(context) }
    var pieces by remember { mutableIntStateOf(24) }
    var motifID by remember { mutableStateOf(motifs.firstOrNull()?.id ?: "sonnenuntergang") }
    var category by remember { mutableStateOf("Alle") }
    var showCredits by remember { mutableStateOf(false) }
    var showScores by remember { mutableStateOf(false) }
    var showRules by remember { mutableStateOf(false) }
    var photoUnavailable by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var photoThumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }

    LaunchedEffect(Unit) {
        for (m in motifs) {
            if (thumbs.containsKey(m.id)) continue
            val t = withContext(Dispatchers.IO) { runCatching { m.thumbnail(context, 420)?.asImageBitmap() }.getOrNull() }
            if (t != null) thumbs[m.id] = t
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { PuzzleImages.decodeUri(context, uri) }
            if (bmp != null) {
                photo = bmp
                photoThumb = withContext(Dispatchers.Default) {
                    val f = 420.0 / maxOf(bmp.width, bmp.height)
                    (if (f < 1) Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true) else bmp).asImageBitmap()
                }
                motifID = "foto"
            } else {
                // Typisch offline: Das Foto liegt nur in der Cloud und ist nicht auf dem Gerät.
                photoUnavailable = true
            }
        }
    }

    fun launch(race: Boolean, online: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            val start = withContext(Dispatchers.Default) {
                val (img, title) = if (motifID == "foto") {
                    val p = photo ?: return@withContext null
                    p to "Eigenes Foto"
                } else {
                    val m = PuzzleMotif.motif(motifID, context) ?: return@withContext null
                    m.image(context) to m.title
                }
                PuzzleStart.create(img, pieces, title)
            }
            busy = false
            if (start == null) return@launch
            store.started(start.session.category)
            if (race) {
                onStart(PuzzleRequest.RaceHost(start, online))
            } else {
                PuzzleSaves.save(store, start.session.makeSave(), start.session.jpeg)
                onStart(PuzzleRequest.New(start))
            }
        }
    }

    val canStart = !(motifID == "foto" && photo == null) && !busy

    PuzzleFullDialog(
        title = if (onlineOnly) "Puzzle online" else "Neues Puzzle",
        onDismiss = onDismiss,
        leading = { TextButton(onClick = onDismiss) { Text("Abbrechen", color = Theme.puzzle) } },
        trailing = {
            Row {
                IconButton(onClick = { showScores = true }) { Icon(Icons.Rounded.EmojiEvents, "Bestenliste", tint = Theme.puzzle) }
                IconButton(onClick = { showRules = true }) { Icon(Icons.AutoMirrored.Rounded.HelpOutline, "Spielregeln", tint = Theme.puzzle) }
            }
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    // Anzahl Teile
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Anzahl Teile", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            for (n in PUZZLE_COUNTS) {
                                val sel = pieces == n
                                val shape = RoundedCornerShape(14.dp)
                                Box(
                                    Modifier.weight(1f).heightIn(min = 46.dp).clip(shape)
                                        .then(
                                            if (sel) Modifier.background(Brush.linearGradient(listOf(Theme.puzzle, Theme.pink)))
                                            else Modifier.background(Theme.puzzle.copy(alpha = 0.14f)).border(1.5.dp, Theme.puzzle.copy(alpha = 0.45f), shape),
                                        )
                                        .bounceClick { pieces = n },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("$n", fontSize = 16.sp, fontWeight = FontWeight.Black, color = if (sel) Color.White else Theme.puzzle, maxLines = 1)
                                }
                            }
                        }
                        Text(difficultyHint(pieces), fontSize = 13.sp, color = Theme.secondary)
                    }

                    // Hilfen
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Hilfen", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Theme.ink)
                        ToggleRow("Blasses Hintergrundbild auf dem Brett", PuzzleSettings.showImage) { PuzzleSettings.showImage = it }
                        ToggleRow("Hinweis beim Einrasten", PuzzleSettings.snapHint) { PuzzleSettings.snapHint = it }
                        ToggleRow("Schatten und Töne", PuzzleSettings.shadows && PuzzleSettings.sounds) {
                            PuzzleSettings.shadows = it; PuzzleSettings.sounds = it
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Tischfarbe", fontSize = 16.sp, color = Theme.ink)
                            Spacer(Modifier.weight(1f))
                            TableColorRow(Modifier.horizontalScroll(rememberScrollState()), size = 28)
                        }
                        Text(
                            "Teile lassen sich frei auf dem Brett ablegen und später verschieben. Sie rasten ein, sobald du sie am richtigen Platz loslässt. Mit den Hilfen aus wird nichts angezeigt, wo ein Teil hingehört.",
                            fontSize = 13.sp, color = Theme.secondary,
                        )
                    }

                    // Motiv
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Motiv", fontSize = 20.sp, fontWeight = FontWeight.Black, color = Theme.ink)
                            Spacer(Modifier.weight(1f))
                            Row(
                                Modifier.clip(RoundedCornerShape(8.dp)).bounceClick { showCredits = true }.padding(4.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Rounded.Info, null, tint = Theme.puzzle, modifier = Modifier.size(16.dp))
                                Text("Bildnachweis", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Theme.puzzle)
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (c in listOf("Alle") + PuzzleMotif.categories) {
                                val sel = category == c
                                Box(
                                    Modifier.height(34.dp).clip(RoundedCornerShape(50))
                                        .background(if (sel) Theme.puzzle else Theme.puzzle.copy(alpha = 0.14f))
                                        .bounceClick { category = c }.padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) { Text(c, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else Theme.puzzle) }
                            }
                        }
                        val tiles = buildList<@Composable () -> Unit> {
                            add {
                                MotifTile("Eigenes Foto", motifID == "foto", onClick = {
                                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }) {
                                    val t = photoThumb
                                    if (t != null) Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    else Icon(Icons.Rounded.AddPhotoAlternate, null, tint = Theme.puzzle, modifier = Modifier.size(36.dp))
                                }
                            }
                            for (m in motifs.filter { category == "Alle" || it.category == category }) {
                                add {
                                    MotifTile(m.title, motifID == m.id, onClick = { motifID = m.id }) {
                                        val t = thumbs[m.id]
                                        if (t != null) Image(t, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                        else CircularProgressIndicator(Modifier.size(24.dp), color = Theme.puzzle, strokeWidth = 2.dp)
                                    }
                                }
                            }
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val cols = maxOf(2, ((maxWidth.value + 10) / (150 + 10)).toInt())
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                for (row in tiles.chunked(cols)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        for (t in row) Box(Modifier.weight(1f)) { t() }
                                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            // Startknöpfe
            Column(
                Modifier.fillMaxWidth().background(Theme.paper).padding(horizontal = 20.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (onlineOnly) {
                    Button(
                        onClick = { launch(true, online = true) }, enabled = canStart,
                        colors = ButtonDefaults.buttonColors(containerColor = Theme.puzzle),
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().height(50.dp),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Rounded.Public, null)
                            Spacer(Modifier.size(6.dp))
                            Text("Online eröffnen", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                } else {
                    Button(
                        onClick = { launch(false) }, enabled = canStart,
                        colors = ButtonDefaults.buttonColors(containerColor = Theme.puzzle),
                        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().height(50.dp),
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Rounded.PlayArrow, null)
                            Spacer(Modifier.size(6.dp))
                            Text("Puzzle starten", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (allowRace) {
                        RaceButton("Mit Freund spielen (WLAN)", Icons.Rounded.Groups, canStart) { launch(true) }
                        RaceButton("Mit Freund spielen (Internet)", Icons.Rounded.Public, canStart) { launch(true, online = true) }
                    }
                }
            }
        }
    }

    if (showCredits) PuzzlePhotoCreditsDialog { showCredits = false }
    if (showScores) PuzzleScoresDialog(onDismiss = { showScores = false })
    if (showRules) RulesSheet(RulesKind.PUZZLE) { showRules = false }
    if (photoUnavailable) {
        AlertDialog(
            onDismissRequest = { photoUnavailable = false },
            title = { Text("Foto nicht verfügbar") },
            text = {
                Text("Das Foto konnte nicht geladen werden. Liegt es nur in der Cloud, brauchst du Internet. Wähle offline ein Foto, das auf dem Gerät gespeichert ist, oder eines der eingebauten Motive.")
            },
            confirmButton = { TextButton(onClick = { photoUnavailable = false }) { Text("OK") } },
        )
    }
}

@Composable
private fun RaceButton(title: String, icon: ImageVector, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick, enabled = enabled,
        border = BorderStroke(1.dp, Theme.puzzle.copy(alpha = 0.5f)),
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().height(50.dp),
    ) {
        Icon(icon, null, tint = Theme.puzzle)
        Spacer(Modifier.size(6.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Theme.puzzle, maxLines = 1)
    }
}

@Composable
private fun ToggleRow(title: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 16.sp, color = Theme.ink, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = set, colors = SwitchDefaults.colors(checkedTrackColor = Theme.puzzle))
    }
}

@Composable
private fun MotifTile(title: String, selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().bounceClick(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        val shape = RoundedCornerShape(10.dp)
        Box(
            Modifier.fillMaxWidth().height(100.dp).clip(shape).background(Theme.cell)
                .border(if (selected) 3.dp else 1.dp, if (selected) Theme.puzzle else Theme.line, shape),
            contentAlignment = Alignment.Center,
        ) { content() }
        Text(title, fontSize = 13.sp, color = Theme.ink, textAlign = TextAlign.Center, maxLines = 2)
    }
}
