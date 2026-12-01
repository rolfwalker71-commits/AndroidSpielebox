package ch.rolfwalker.spielebox.puzzle

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.GameKind
import ch.rolfwalker.spielebox.core.ResumeEntry
import ch.rolfwalker.spielebox.core.SeededRandom
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.core.shuffledSwift
import kotlinx.serialization.Serializable
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Gespeicherter Stand eines laufenden Puzzles (das Bild liegt als Datei daneben: `Store.puzzleImageFile`). */
@Serializable
data class PuzzleSave(
    val layout: PuzzleLayout,
    val requestedPieces: Int,
    val motifTitle: String,
    val placed: List<Int>,
    val elapsed: Double,
    val mistakes: Int,
    val hints: Int,
    /** Frei abgelegte Teile, in Stapelreihenfolge (zuletzt bewegtes oben). */
    val loose: List<LoosePiece>? = null,
    /** Schlüssel des Tagespuzzles, z. B. «20261018». */
    val dailyKey: String? = null,
)

/** Lose Lage eines Teils, relativ zum Brett (0…1 von links oben). */
@Serializable
data class LoosePiece(val index: Int, val x: Double, val y: Double)

/** Lage des Bretts auf dem Bildschirm: wandelt Bildpixel in Bildschirmpixel um und findet die Felder der Teile. */
data class PuzzleBoardGeometry(
    val origin: Offset,
    /** Bildschirmpixel pro Bildpixel */
    val scale: Float,
    /** Zellengrösse in Bildpixeln */
    val cell: Size,
    val layout: PuzzleLayout,
    /** Mindestabstand fürs Einrasten (14 pt in iOS, auf Android 14 dp in Pixeln). */
    val minTolerance: Float = 14f,
) {
    val size: Size get() = Size(cell.width * layout.cols * scale, cell.height * layout.rows * scale)
    val rect: Rect get() = Rect(origin, size)
    val cellOnScreen: Size get() = Size(cell.width * scale, cell.height * scale)

    fun slotCenter(i: Int): Offset {
        val r = i / layout.cols
        val c = i % layout.cols
        return Offset(origin.x + (c + 0.5f) * cell.width * scale, origin.y + (r + 0.5f) * cell.height * scale)
    }

    /** Mittelpunkt eines losen Teils so verschieben, dass das Teil (ohne Zapfen) ganz im Brettrahmen liegt. */
    fun clampedToBoard(p: Offset): Offset {
        val r = rect
        val hw = min(cellOnScreen.width / 2, r.width / 2)
        val hh = min(cellOnScreen.height / 2, r.height / 2)
        return Offset(min(max(p.x, r.left + hw), r.right - hw), min(max(p.y, r.top + hh), r.bottom - hh))
    }

    val tolerance: Float get() = max(min(cell.width, cell.height) * scale * 0.55f, minTolerance)
}

enum class PuzzleDropResult {
    /** Teil sitzt auf seinem Feld. */
    PLACED,
    /** Teil liegt frei auf dem Brett. */
    LOOSE,
    /** Teil ist zurück in der Ablage. */
    RETURNED,
}

/**
 * Spielmodell eines Puzzles (ohne Bilder, damit es sich testen lässt). Die Teilebilder liefert [PuzzleRenderer].
 * Zustand als Compose-State, die Ansicht zeichnet bei jeder Änderung neu.
 */
class PuzzleSession(
    val imageWidth: Int,
    val imageHeight: Int,
    /** Bild als JPEG (für Speicherstand und Wettlauf). */
    val jpeg: ByteArray,
    val requestedPieces: Int,
    val motifTitle: String,
    seed: ULong = SeededRandom.randomSeed(),
    layout: PuzzleLayout? = null,
    restore: PuzzleSave? = null,
    dailyKey: String? = null,
) {
    val layout: PuzzleLayout = restore?.layout ?: layout
        ?: PuzzleLayout.make(requestedPieces, imageWidth.toDouble() / imageHeight.toDouble(), seed)
    val dailyKey: String? = restore?.dailyKey ?: dailyKey

    var placed by mutableStateOf<Set<Int>>(emptySet()); private set
    var tray by mutableStateOf<List<Int>>(emptyList()); private set
    /** Frei abgelegte Teile: Mittelpunkt relativ zum Brett (0…1). */
    var loose by mutableStateOf<Map<Int, Offset>>(emptyMap()); private set
    /** Stapelreihenfolge, zuletzt bewegtes oben. */
    var looseOrder by mutableStateOf<List<Int>>(emptyList()); private set
    private val trayBase: List<Int>
    var elapsed by mutableDoubleStateOf(0.0)
    var mistakes by mutableIntStateOf(0); private set
    var hints by mutableIntStateOf(0); private set
    var completed by mutableStateOf(false); private set
    var score by mutableIntStateOf(0); private set

    /** Rückmeldungen für Mehrspieler und Speicherung. */
    var onPlaced: ((Int) -> Unit)? = null
    var onChange: (() -> Unit)? = null

    val aspect: Double get() = imageWidth.toDouble() / imageHeight.toDouble()
    val count: Int get() = layout.count
    val progress: Double get() = placed.size.toDouble() / max(1, count)
    val category: String get() = "puzzle-$requestedPieces"

    /** Zellengrösse in Bildpixeln und Rand der Teilebilder. */
    val cell: Size get() = Size(imageWidth.toFloat() / layout.cols, imageHeight.toFloat() / layout.rows)
    val pad: Float get() = PuzzleShape.padding(cell.width.toDouble(), cell.height.toDouble()).toFloat()

    init {
        if (restore != null) {
            placed = restore.placed.toSet()
            elapsed = restore.elapsed
            mistakes = restore.mistakes
            hints = restore.hints
        }
        trayBase = trayOrder(this.layout)
        if (restore != null) {
            val l = LinkedHashMap<Int, Offset>()
            val order = ArrayList<Int>()
            for (p in restore.loose ?: emptyList()) {
                if (p.index in placed || p.index !in 0 until count || p.index in l) continue
                l[p.index] = Offset(p.x.toFloat(), p.y.toFloat())
                order += p.index
            }
            loose = l
            looseOrder = order
        }
        refreshTray()
    }

    fun geometry(area: Rect, minTolerance: Float = 14f): PuzzleBoardGeometry {
        val imgW = cell.width * layout.cols
        val imgH = cell.height * layout.rows
        val k = min(area.width / imgW, area.height / imgH)
        val size = Size(imgW * k, imgH * k)
        return PuzzleBoardGeometry(Offset(area.center.x - size.width / 2, area.top), k, cell, layout, minTolerance)
    }

    // Spielzüge

    private fun refreshTray() {
        val p = placed
        val l = loose
        tray = trayBase.filter { it !in p && it !in l }
    }

    /** Lage eines losen Teils auf dem Bildschirm. */
    fun looseCenter(i: Int, g: PuzzleBoardGeometry): Offset? {
        val n = loose[i] ?: return null
        // Auch ältere Spielstände mit Teilen am Rand: das Teil bleibt ganz im Rahmen.
        return g.clampedToBoard(Offset(g.origin.x + n.x * g.size.width, g.origin.y + n.y * g.size.height))
    }

    /**
     * Teil loslassen (Mittelpunkt `center`). Liegt es nahe an seinem Feld, rastet es ein; über der Ablage
     * geht es zurück in die Ablage; sonst bleibt es frei auf dem Brett liegen.
     */
    fun drop(piece: Int, center: Offset, g: PuzzleBoardGeometry, toTray: Boolean = false): PuzzleDropResult {
        if (completed || piece in placed) return PuzzleDropResult.RETURNED
        // Am richtigen Platz einrasten hat immer Vorrang, auch gleich beim ersten Ablegen aus der Ablage.
        val slot = g.slotCenter(piece)
        if (hypot(center.x - slot.x, center.y - slot.y) <= g.tolerance) {
            place(piece)
            return PuzzleDropResult.PLACED
        }
        if (toTray) {
            loose = loose - piece
            looseOrder = looseOrder - piece
            refreshTray()
            onChange?.invoke()
            return PuzzleDropResult.RETURNED
        }
        // Das ganze Teil bleibt im Rahmen des Bretts.
        val c = g.clampedToBoard(center)
        loose = loose + (piece to Offset((c.x - g.origin.x) / g.size.width, (c.y - g.origin.y) / g.size.height))
        looseOrder = (looseOrder - piece) + piece
        refreshTray()
        onChange?.invoke()
        return PuzzleDropResult.LOOSE
    }

    /** Alle frei liegenden Teile zurück in die Ablage. */
    fun returnAllLoose() {
        if (loose.isEmpty()) return
        loose = emptyMap()
        looseOrder = emptyList()
        refreshTray()
        onChange?.invoke()
    }

    fun hint() {
        if (completed) return
        val i = (tray + looseOrder).randomOrNull() ?: return
        hints += 1
        place(i)
    }

    private fun place(i: Int) {
        placed = placed + i
        loose = loose - i
        looseOrder = looseOrder - i
        tray = tray - i
        onPlaced?.invoke(i)
        if (placed.size == count) finish()
        onChange?.invoke()
    }

    private fun finish() {
        completed = true
        score = PuzzleScoring.score(count, elapsed, mistakes, hints)
    }

    fun makeSave(): PuzzleSave = PuzzleSave(
        layout = layout, requestedPieces = requestedPieces, motifTitle = motifTitle,
        placed = placed.sorted(), elapsed = elapsed, mistakes = mistakes, hints = hints,
        loose = looseOrder.mapNotNull { i -> loose[i]?.let { LoosePiece(i, it.x.toDouble(), it.y.toDouble()) } },
        dailyKey = dailyKey,
    )

    companion object {
        fun trayOrder(layout: PuzzleLayout): List<Int> {
            val rng = SeededRandom(layout.seed xor 0xA5A51234uL)
            return (0 until layout.count).toList().shuffledSwift(rng)
        }
    }
}

/** Ein spielbereites Puzzle: Modell plus vorbereitetes Bild (höchstens 1600 px). */
class PuzzleStart(val session: PuzzleSession, val bitmap: Bitmap) {
    companion object {
        /** Neues Puzzle aus einem Bild (wird verkleinert und als JPEG gespeichert). Im Hintergrund aufrufen. */
        fun create(
            image: Bitmap, requestedPieces: Int, motifTitle: String,
            seed: ULong = SeededRandom.randomSeed(), layout: PuzzleLayout? = null,
            restore: PuzzleSave? = null, dailyKey: String? = null,
        ): PuzzleStart? {
            val bmp = PuzzleRenderer.prepare(image) ?: return null
            val jpeg = PuzzleImages.jpeg(bmp)
            val s = PuzzleSession(bmp.width, bmp.height, jpeg, requestedPieces, motifTitle, seed, layout, restore, dailyKey)
            return PuzzleStart(s, bmp)
        }
    }
}

/** Tagespuzzle: Motiv, Teileform und Reihenfolge ergeben sich aus dem Datum (gleich auf allen Geräten, auch iOS). */
object PuzzleDaily {
    const val PIECES = 48

    fun seed(dayKey: String): ULong = SeededRandom.seed("puzzle-$dayKey")

    fun <T> pick(dayKey: String, pool: List<T>): T = pool[(seed(dayKey) % pool.size.toULong()).toInt()]

    /** Schlüssel für `Store.isDailyDone` / `Store.finished`, z. B. «puzzle-20261201». */
    fun storeKey(dayKey: String): String = "puzzle-$dayKey"

    /** Baut das Tagespuzzle. Im Hintergrund aufrufen. */
    fun create(context: Context, dayKey: String): PuzzleStart? {
        val photos = PuzzleMotif.photos(context)
        val pool = photos.ifEmpty { PuzzleMotif.drawn }
        val motif = pick(dayKey, pool)
        return PuzzleStart.create(motif.image(context), PIECES, motif.title, seed = seed(dayKey), dailyKey = dayKey)
    }
}

/** Speicherstand des Puzzles im gemeinsamen [Store] (Platz «puzzle», Bild in `Store.puzzleImageFile`). */
object PuzzleSaves {
    const val KEY = "puzzle"

    fun load(store: Store): PuzzleSave? = store.slot(KEY, PuzzleSave.serializer())

    /** Laufendes Puzzle speichern (`null` löscht). `jpeg` nur beim ersten Mal nötig. */
    fun save(store: Store, save: PuzzleSave?, jpeg: ByteArray? = null) {
        if (jpeg != null) runCatching {
            val f = store.puzzleImageFile
            val tmp = java.io.File(f.parentFile, f.name + ".tmp")
            tmp.writeBytes(jpeg)
            tmp.renameTo(f)
        }
        store.put(KEY, PuzzleSave.serializer(), save, GameKind.PUZZLE)
        if (save == null) runCatching { store.puzzleImageFile.delete() }
    }

    fun clear(store: Store) = save(store, null)

    /** Spielstand vorhanden, aber nicht lesbar oder ohne Bild: Startseite fragt «Verwerfen»/«Behalten». */
    fun isCorrupt(store: Store): Boolean {
        if (store.isSlotCorrupt(KEY, PuzzleSave.serializer())) return true
        val save = load(store) ?: return false
        return PuzzleImages.fileSize(store.puzzleImageFile) == null || save.layout.count <= 0
    }

    /** Ist ein Tagespuzzle für `dayKey` gespeichert? Dann setzt «Tagespuzzle» es fort statt nachzufragen. */
    fun isDaily(store: Store, dayKey: String): Boolean = load(store)?.dailyKey == dayKey

    /** Eintrag «Weiterspielen» (Text wie iOS `WidgetSync`). */
    fun resumeEntry(store: Store): ResumeEntry? {
        val pz = load(store) ?: return null
        return resumeEntry(pz)
    }

    fun resumeEntry(pz: PuzzleSave): ResumeEntry = ResumeEntry(
        kind = GameKind.PUZZLE.raw,
        title = if (pz.dailyKey == null) "Puzzle · ${pz.layout.count} Teile" else "Tagespuzzle · ${pz.layout.count} Teile",
        detail = "${pz.placed.size} von ${pz.layout.count} gesetzt",
        elapsed = pz.elapsed,
    )

    /** Heutiger Tagesschlüssel (wie die Startseite). */
    fun todayKey(): String = Format.dayKey()
}
