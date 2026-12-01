package ch.rolfwalker.spielebox.core

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Klangeffekte, beim Start aus Wellenformen berechnet (keine Audiodateien). */
enum class SoundEffect { DROP, TAP, TURN, ERROR, FIRE, SPLASH, HIT, SUNK, WIN, LOSE, DRAW }

/**
 * Reine Klangsynthese, getrennt vom Abspielen (testbar). 1:1 wie `Synth` in der iOS-App:
 * gleiche Rechenschritte in Double bzw. Float, damit dieselben Samples entstehen.
 */
object Synth {
    const val RATE = 44100.0

    private fun count(dur: Double): Int = (dur * RATE).toInt()

    fun sine(freq: Double, dur: Double, harmonics: DoubleArray = DoubleArray(0)): FloatArray =
        FloatArray(count(dur)) { i ->
            val t = i.toDouble() / RATE
            var v = sin(2 * PI * freq * t)
            for (k in harmonics.indices) v += harmonics[k] * sin(2 * PI * freq * (k + 2).toDouble() * t)
            v.toFloat()
        }

    /** Ton mit gleitender Frequenz (Phase wird aufsummiert). */
    fun sweep(f0: Double, f1: Double, dur: Double): FloatArray {
        val n = count(dur)
        var phase = 0.0
        return FloatArray(n) { i ->
            val f = f0 + (f1 - f0) * i.toDouble() / max(1, n).toDouble()
            phase += 2 * PI * f / RATE
            sin(phase).toFloat()
        }
    }

    fun noise(dur: Double, seed: ULong = 7uL): FloatArray {
        val rng = SeededRandom(seed)
        return FloatArray(count(dur)) { rng.nextDoubleClosed(-1.0, 1.0).toFloat() }
    }

    /** Einfacher Tiefpass (ein Pol). */
    fun lowpass(x: FloatArray, cutoff: Double): FloatArray {
        val a = (1 - exp(-2 * PI * cutoff / RATE)).toFloat()
        var y = 0f
        return FloatArray(x.size) { i -> y += a * (x[i] - y); y }
    }

    fun highpass(x: FloatArray, cutoff: Double): FloatArray {
        val l = lowpass(x, cutoff)
        return FloatArray(x.size) { i -> x[i] - l[i] }
    }

    /** Einschwingen (`attack`) und exponentielles Ausklingen (`tau`). */
    fun env(x: FloatArray, attack: Double = 0.004, tau: Double): FloatArray =
        FloatArray(x.size) { i ->
            val t = i.toDouble() / RATE
            x[i] * (min(1.0, t / max(attack, 1e-6)) * exp(-t / tau)).toFloat()
        }

    fun gain(x: FloatArray, g: Float): FloatArray = FloatArray(x.size) { x[it] * g }

    /** Überlagert Klänge, jeweils mit Verzögerung in Sekunden. */
    fun mix(vararg parts: Pair<FloatArray, Double>): FloatArray {
        val total = parts.maxOfOrNull { count(it.second) + it.first.size } ?: 0
        val out = FloatArray(total)
        for ((samples, delay) in parts) {
            val o = count(delay)
            for (i in samples.indices) out[o + i] += samples[i]
        }
        return out
    }

    fun normalize(x: FloatArray, peak: Float = 0.8f): FloatArray {
        var m = 0f
        for (v in x) m = max(m, abs(v))
        if (m <= 0f) return x
        return FloatArray(x.size) { x[it] / m * peak }
    }

    private fun note(f: Double, dur: Double, tau: Double = 0.14): FloatArray =
        env(sine(f, dur, doubleArrayOf(0.35, 0.12)), tau = tau)

    private fun boom(size: Double): FloatArray = mix(
        env(lowpass(noise(0.8, seed = 3uL), cutoff = 650.0), tau = 0.18 * size) to 0.0,
        gain(env(sweep(120.0, 35.0, 0.6), tau = 0.15 * size), 1.3f) to 0.0,
        gain(env(highpass(noise(0.4, seed = 9uL), cutoff = 2500.0), tau = 0.05), 0.35f) to 0.01,
    )

    fun render(e: SoundEffect): FloatArray {
        val x: FloatArray = when (e) {
            SoundEffect.DROP -> mix(
                env(sweep(300.0, 95.0, 0.12), tau = 0.035) to 0.0,
                gain(env(lowpass(noise(0.03, seed = 5uL), cutoff = 3000.0), tau = 0.01), 0.5f) to 0.0,
                gain(env(sweep(240.0, 90.0, 0.1), tau = 0.03), 0.4f) to 0.13,
            )
            SoundEffect.TAP -> env(sine(880.0, 0.06), tau = 0.02)
            SoundEffect.TURN -> mix(env(sine(660.0, 0.1), tau = 0.04) to 0.0, env(sine(880.0, 0.14), tau = 0.05) to 0.09)
            SoundEffect.ERROR -> env(sweep(170.0, 110.0, 0.2), tau = 0.12).let { s ->
                FloatArray(s.size) { if (s[it] > 0f) 0.6f else -0.6f }
            }
            SoundEffect.FIRE -> mix(
                env(lowpass(noise(0.4, seed = 11uL), cutoff = 1500.0), tau = 0.07) to 0.0,
                gain(env(sweep(140.0, 45.0, 0.3), tau = 0.09), 1.1f) to 0.0,
            )
            SoundEffect.SPLASH -> {
                val hiss = lowpass(highpass(noise(0.6, seed = 21uL), cutoff = 400.0), cutoff = 3200.0)
                mix(env(hiss, attack = 0.01, tau = 0.13) to 0.0, gain(env(sweep(450.0, 950.0, 0.14), tau = 0.05), 0.3f) to 0.05)
            }
            SoundEffect.HIT -> boom(1.0)
            SoundEffect.SUNK -> mix(
                boom(1.2) to 0.0,
                gain(boom(0.8), 0.7f) to 0.28,
                gain(env(sweep(420.0, 70.0, 1.0), tau = 0.45), 0.45f) to 0.35,
            )
            SoundEffect.WIN -> {
                var t = 0.0
                val parts = listOf(523.25 to 0.13, 659.25 to 0.13, 783.99 to 0.13, 1046.5 to 0.5).map { (f, d) ->
                    (note(f, d + 0.25, tau = if (d > 0.3) 0.3 else 0.12) to t).also { t += d }
                }
                mix(*parts.toTypedArray())
            }
            SoundEffect.LOSE -> {
                var t = 0.0
                val parts = listOf(440.0 to 0.2, 349.2 to 0.2, 293.7 to 0.2, 220.0 to 0.55).map { (f, d) ->
                    (note(f, d + 0.2, tau = 0.16) to t).also { t += d }
                }
                mix(*parts.toTypedArray())
            }
            SoundEffect.DRAW -> mix(note(392.0, 0.3) to 0.0, note(392.0, 0.4) to 0.2)
        }
        return normalize(x)
    }

    /**
     * Kurzes, trockenes Klicken (Ersatz für den iOS-Systemklang 1104, «Tastaturklick»):
     * sehr kurzer, hochpassgefilterter Rauschimpuls mit einem leisen hellen Anteil.
     */
    fun click(): FloatArray = normalize(
        mix(
            env(highpass(noise(0.03, seed = 13uL), cutoff = 1800.0), attack = 0.0004, tau = 0.004) to 0.0,
            gain(env(sine(2400.0, 0.025), attack = 0.0004, tau = 0.006), 0.6f) to 0.0,
        ),
        peak = 0.55f,
    )
}

/**
 * Spielt die berechneten Klänge mit [AudioTrack] ab (statischer Puffer je Effekt, Spiel-Audio, geringe Latenz).
 * Berechnen und Starten laufen auf einem eigenen Hintergrund-Thread; der UI-Thread wird nie blockiert.
 * Beim ersten Abspielen werden alle Klänge einmal berechnet. Mehrere Klänge dürfen sich überlagern
 * (bis zu [VOICES] gleichzeitige Wiedergaben desselben Effekts).
 */
object SoundFX {
    private const val VOICES = 3
    private const val SNAP = "snap"

    private val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "SoundFX").apply { isDaemon = true }
    }

    // Nur auf dem Audio-Thread benutzt.
    private val samples = HashMap<Any, FloatArray>()
    private val tracks = HashMap<Any, MutableList<AudioTrack>>()
    private var warmed = false
    private var broken = false

    /** Effekt abspielen, wenn [Prefs.sounds] eingeschaltet ist. */
    fun play(effect: SoundEffect) {
        if (!Prefs.sounds) return
        submit(effect)
    }

    /**
     * Kurzes Klicken beim Einrasten eines Puzzleteils (iOS: Systemklang 1104).
     * Wie in iOS unabhängig vom Schalter «Ton»; das Spiel entscheidet selbst, ob es klickt.
     */
    fun snap() = submit(SNAP)

    /** Alle Klänge im Voraus berechnen (optional, z. B. beim Öffnen eines Spiels). */
    fun prepare() {
        try { executor.execute { warmUp() } } catch (_: Throwable) { }
    }

    private fun submit(key: Any) {
        try {
            executor.execute {
                try { playNow(key) } catch (_: Throwable) { }
                try { warmUp() } catch (_: Throwable) { }
            }
        } catch (_: Throwable) { }
    }

    private fun samplesFor(key: Any): FloatArray =
        samples.getOrPut(key) { if (key is SoundEffect) Synth.render(key) else Synth.click() }

    private fun warmUp() {
        if (warmed) return
        warmed = true
        for (e in SoundEffect.entries) samplesFor(e)
        samplesFor(SNAP)
    }

    private fun playNow(key: Any) {
        if (broken) return
        val data = samplesFor(key)
        val list = tracks.getOrPut(key) { mutableListOf() }
        // Freie Stimme (fertig abgespielt) suchen, sonst eine neue anlegen, sonst die älteste neu starten.
        var track = list.firstOrNull {
            it.playState != AudioTrack.PLAYSTATE_PLAYING || it.playbackHeadPosition >= data.size
        }
        if (track == null && list.size < VOICES) {
            track = makeTrack(data) ?: return
            list.add(track)
        }
        if (track == null) track = list.first()
        list.remove(track); list.add(track)    // zuletzt benutzte nach hinten
        try {
            if (track.playState != AudioTrack.PLAYSTATE_STOPPED) track.stop()
            track.reloadStaticData()
            track.play()
        } catch (_: Throwable) {
            list.remove(track)
            try { track.release() } catch (_: Throwable) { }
        }
    }

    private fun makeTrack(data: FloatArray): AudioTrack? = try {
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(Synth.RATE.toInt())
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(data.size * 4)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        if (t.state == AudioTrack.STATE_UNINITIALIZED) {
            t.release(); null
        } else {
            t.write(data, 0, data.size, AudioTrack.WRITE_BLOCKING)
            if (t.state != AudioTrack.STATE_INITIALIZED) { t.release(); null } else t
        }
    } catch (_: UnsupportedOperationException) {
        broken = true; null
    } catch (_: Throwable) {
        null
    }
}
