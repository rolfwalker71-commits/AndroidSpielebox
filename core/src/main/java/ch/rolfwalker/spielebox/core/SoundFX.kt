package ch.rolfwalker.spielebox.core

// STUB – wird vom Core-Agenten durch die echte Klangsynthese ersetzt (API bleibt gleich).

/** Klangeffekte, beim Start aus Wellenformen berechnet (keine Audiodateien). */
enum class SoundEffect { DROP, TAP, TURN, ERROR, FIRE, SPLASH, HIT, SUNK, WIN, LOSE, DRAW }

object SoundFX {
    /** Effekt abspielen, wenn [Prefs.sounds] eingeschaltet ist. */
    fun play(effect: SoundEffect) {}

    /** Kurzes Klicken beim Einrasten eines Puzzleteils (iOS: Systemklang 1104). */
    fun snap() {}
}
