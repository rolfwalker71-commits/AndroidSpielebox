package ch.rolfwalker.spielebox.update

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.Theme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** Karte auf der Startseite, nur sichtbar, solange eine neuere Version bereitliegt oder installiert wird. */
@Composable
fun UpdateCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        scope.launch { Updater.check() }
        onPauseOrDispose { }
    }
    val canInstall = remember(resumed) { Updater.canInstall(context) }
    val state = Updater.state
    val release = when (state) {
        is Updater.State.Available -> state.release
        is Updater.State.Downloading -> state.release
        is Updater.State.Installing -> state.release
        is Updater.State.Failed -> state.release
        else -> return
    }

    fun start() {
        if (!Updater.canInstall(context)) Updater.openInstallPermission(context)
        else scope.launch { Updater.downloadAndInstall(context.applicationContext, release) }
    }

    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.fillMaxWidth().background(Theme.cell.copy(alpha = 0.95f), shape)
            .border(1.5.dp, Theme.mint.copy(alpha = 0.6f), shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Neue Version: ${release.name}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Theme.ink)
        val date = release.publishedAt?.let { runCatching { Format.day(Instant.parse(it).atZone(ZoneId.systemDefault()).toLocalDate()) }.getOrNull() }
        val megabytes = release.size.takeIf { it > 0 }?.let { String.format(Format.swiss, "%.1f MB", it / 1_000_000.0) }
        Text(
            listOfNotNull("Installiert: ${Updater.currentVersion}", date?.let { "neu vom $it" }, megabytes).joinToString(" · "),
            fontSize = 13.sp, color = Theme.secondary,
        )
        when (state) {
            is Updater.State.Downloading -> LinearProgressIndicator(progress = { state.progress }, Modifier.fillMaxWidth(), color = Theme.mint)
            is Updater.State.Installing -> Text("Wird installiert … Bitte die Abfrage von Android bestätigen.", fontSize = 15.sp, color = Theme.ink)
            else -> {
                if (state is Updater.State.Failed) Text(state.message, fontSize = 15.sp, color = Theme.wrong)
                if (!canInstall) Text(
                    "Android fragt einmal, ob die Spielebox Updates installieren darf. Erlauben und dann zurückkehren.",
                    fontSize = 13.sp, color = Theme.secondary,
                )
                Button(onClick = ::start, colors = ButtonDefaults.buttonColors(containerColor = Theme.mint)) {
                    Text(if (canInstall) "Herunterladen und installieren" else "Installation erlauben")
                }
            }
        }
    }
}

/** Fusszeile der Startseite: Version und Prüfen von Hand. */
@Composable
fun UpdateFooter(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Version ${Updater.currentVersion}", fontSize = 13.sp, color = Theme.secondary)
        TextButton(onClick = { scope.launch { Updater.check(manual = true) } }) { Text("Nach Updates suchen", color = Theme.puzzle) }
        val message = when (Updater.state) {
            Updater.State.Checking -> "Suche …"
            Updater.State.UpToDate -> "Du hast die neuste Version."
            Updater.State.CheckFailed -> "Prüfen nicht möglich. Bist du mit dem Internet verbunden?"
            is Updater.State.Available -> "Neue Version verfügbar, siehe oben."
            else -> null
        }
        if (message != null) Text(message, fontSize = 13.sp, color = Theme.secondary, textAlign = TextAlign.Center)
    }
}
