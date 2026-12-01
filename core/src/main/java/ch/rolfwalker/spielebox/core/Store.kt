package ch.rolfwalker.spielebox.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** Bestzeiten und Zähler je Rätselart, z. B. «sudoku-leicht» oder «nonogram-10». */
@Serializable
data class Stats(
    val bestTime: Map<String, Double> = emptyMap(),
    val played: Map<String, Int> = emptyMap(),
    val won: Map<String, Int> = emptyMap(),
    val totalTime: Map<String, Double> = emptyMap(),
)

/** Eintrag der Bestenliste (Puzzle). `date` in Epoch-Millisekunden. */
@Serializable
data class ScoreEntry(
    val id: String = UUID.randomUUID().toString(),
    val score: Int,
    val time: Double,
    val mistakes: Int,
    val hints: Int,
    val motif: String,
    val date: Long = System.currentTimeMillis(),
    /** Name des Mitspielers bei einem Wettlauf, sonst `null`. */
    val opponent: String? = null,
)

/**
 * Speichert Spielstände lokal (App-Verzeichnis, JSON). Kein Netz, kein Konto.
 *
 * Jedes Spielmodul legt seinen Spielstand in einem eigenen Platz ab (`slot`/`put`) mit seinem
 * eigenen kotlinx-Serializer, z. B. `store.put("sudoku", SudokuGame.serializer(), game, GameKind.SUDOKU)`.
 * Statistik, Tagesrätsel, Bestenlisten und «zuletzt gespielt» liegen hier zentral.
 * Compose-Ansichten lesen [version], um bei jeder Speicherung neu zu zeichnen.
 */
class Store(context: Context, dirName: String = "spielebox") {
    val directory: File = File(context.filesDir, dirName).apply { mkdirs() }

    var stats by mutableStateOf(Stats())
        private set
    var daily by mutableStateOf<Map<String, Double>>(emptyMap())
        private set
    var scores by mutableStateOf<Map<String, List<ScoreEntry>>>(emptyMap())
        private set
    /** Zuletzt gespielte Spiele (`GameKind.raw`), das neueste zuerst. */
    var recent by mutableStateOf<List<String>>(emptyList())
        private set
    /** Zählt bei jeder Speicherung hoch. */
    var version by mutableIntStateOf(0)
        private set

    /** Wird nach jeder Speicherung aufgerufen (Widgets aktualisieren). */
    var onSaved: (() -> Unit)? = null

    private val cache = HashMap<String, Any?>()

    /** Bild des laufenden Puzzles (JPEG). */
    val puzzleImageFile: File get() = File(directory, "puzzle-current.jpg")

    init {
        load()
    }

    private fun file(name: String) = File(directory, "$name.json")

    private fun load() {
        runCatching { stats = json.decodeFromString(Stats.serializer(), file("stats").readText()) }
        runCatching { daily = json.decodeFromString(dailySer, file("daily").readText()) }
        runCatching { scores = json.decodeFromString(scoresSer, file("scores").readText()) }
        runCatching { recent = json.decodeFromString(recentSer, file("recent").readText()) }
    }

    private fun <T> write(name: String, ser: KSerializer<T>, value: T) {
        val f = file(name)
        val tmp = File(directory, "$name.json.tmp")
        tmp.writeText(json.encodeToString(ser, value))
        tmp.renameTo(f)
    }

    private fun changed() {
        version += 1
        onSaved?.invoke()
    }

    /** Spielstand eines Platzes lesen, `null` wenn keiner da oder unlesbar. */
    @Suppress("UNCHECKED_CAST")
    fun <T> slot(key: String, serializer: KSerializer<T>): T? {
        if (cache.containsKey(key)) return cache[key] as T?
        val v = runCatching { json.decodeFromString(serializer, file("slot-$key").readText()) }.getOrNull()
        cache[key] = v
        return v
    }

    /** Ist der Platz vorhanden, aber nicht lesbar (beschädigter Spielstand)? */
    fun isSlotCorrupt(key: String, serializer: KSerializer<*>): Boolean {
        val f = file("slot-$key")
        if (!f.exists()) return false
        return runCatching { json.decodeFromString(serializer, f.readText()) }.isFailure
    }

    /** Spielstand speichern oder mit `null` löschen. Mit `kind` wird das Spiel als zuletzt gespielt markiert. */
    fun <T> put(key: String, serializer: KSerializer<T>, value: T?, kind: GameKind? = null) {
        cache[key] = value
        if (value == null) file("slot-$key").delete() else write("slot-$key", serializer, value)
        if (kind != null && value != null) touch(kind)
        changed()
    }

    private fun touch(kind: GameKind) {
        if (recent.firstOrNull() != kind.raw) {
            recent = listOf(kind.raw) + recent.filter { it != kind.raw }
            write("recent", recentSer, recent)
        }
    }

    /** Eintrag in die Bestenliste (Top 10 je Kategorie). Gibt den Rang (1 = Beste) oder `null` zurück. */
    fun addScore(entry: ScoreEntry, category: String): Int? {
        val list = (scores[category] ?: emptyList()) + entry
        val sorted = list.sortedWith { a, b ->
            if (a.score != b.score) b.score.compareTo(a.score) else a.time.compareTo(b.time)
        }
        val rank = sorted.indexOfFirst { it.id == entry.id }.takeIf { it >= 0 }?.plus(1)
        scores = scores + (category to sorted.take(10))
        write("scores", scoresSer, scores)
        changed()
        return rank?.takeIf { it <= 10 }
    }

    fun started(category: String) {
        stats = stats.copy(played = stats.played + (category to ((stats.played[category] ?: 0) + 1)))
        write("stats", Stats.serializer(), stats)
        changed()
    }

    /** Gewonnenes Spiel verbuchen. Mit Tipps zählt die Zeit nicht für die Bestzeit. */
    fun finished(category: String, time: Double, countsForBest: Boolean, dailyKey: String?) {
        var s = stats.copy(
            won = stats.won + (category to ((stats.won[category] ?: 0) + 1)),
            totalTime = stats.totalTime + (category to ((stats.totalTime[category] ?: 0.0) + time)),
        )
        if (countsForBest && time < (s.bestTime[category] ?: Double.POSITIVE_INFINITY)) {
            s = s.copy(bestTime = s.bestTime + (category to time))
        }
        stats = s
        write("stats", Stats.serializer(), stats)
        if (dailyKey != null) {
            daily = daily + (dailyKey to time)
            write("daily", dailySer, daily)
        }
        changed()
    }

    fun isDailyDone(key: String): Boolean = daily.containsKey(key)

    companion object {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; allowSpecialFloatingPointValues = true }
        private val dailySer = MapSerializer(String.serializer(), Double.serializer())
        private val scoresSer = MapSerializer(String.serializer(), ListSerializer(ScoreEntry.serializer()))
        private val recentSer = ListSerializer(String.serializer())
    }
}

/** Ein angefangenes Spiel, das weitergespielt werden kann (Startseite, Widgets). */
@Serializable
data class ResumeEntry(val kind: String, val title: String, val detail: String, val elapsed: Double) {
    val gameKind: GameKind? get() = GameKind.from(kind)
}

/** «noch 1 Feld offen» / «noch n Felder offen», wie in iOS `WidgetSync`. */
fun openFields(n: Int): String = if (n == 1) "noch 1 Feld offen" else "noch $n Felder offen"
