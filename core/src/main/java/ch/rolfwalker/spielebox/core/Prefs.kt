package ch.rolfwalker.spielebox.core

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** Einstellungen (wie `UserDefaults.standard` in iOS). Wird in `MainActivity` mit [init] vorbereitet. */
object Prefs {
    lateinit var prefs: SharedPreferences
        private set
    lateinit var appContext: Context
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("spielebox", Context.MODE_PRIVATE)
    }

    val ready: Boolean get() = ::prefs.isInitialized

    fun bool(key: String, default: Boolean): Boolean = if (ready) prefs.getBoolean(key, default) else default
    fun setBool(key: String, value: Boolean) { if (ready) prefs.edit().putBoolean(key, value).apply() }
    fun string(key: String): String? = if (ready) prefs.getString(key, null) else null
    fun setString(key: String, value: String?) { if (ready) prefs.edit().putString(key, value).apply() }
    fun int(key: String, default: Int): Int = if (ready) prefs.getInt(key, default) else default
    fun setInt(key: String, value: Int) { if (ready) prefs.edit().putInt(key, value).apply() }

    /** Name beim Spiel übers Internet (Schlüssel wie in iOS), leer = noch keiner. */
    var onlineName: String
        get() = string("onlineName").orEmpty()
        set(v) = setString("onlineName", v.trim().take(HubSession.MAX_NAME))

    /** Schalter «Ton» (Schlüssel wie in iOS). */
    var sounds: Boolean
        get() = bool("sounds", true)
        set(v) = setBool("sounds", v)

    /** Schalter «Vibration». */
    var haptics: Boolean
        get() = bool("haptics", true)
        set(v) = setBool("haptics", v)
}

/** Haptisches Feedback, abschaltbar über [Prefs.haptics]. */
object Haptics {
    private fun vibrator(): Vibrator? {
        if (!Prefs.ready) return null
        val c = Prefs.appContext
        return if (Build.VERSION.SDK_INT >= 31) (c.getSystemService(VibratorManager::class.java))?.defaultVibrator
        else @Suppress("DEPRECATION") c.getSystemService(Vibrator::class.java)
    }

    private fun play(predefined: Int, fallbackMs: Long, amplitude: Int) {
        if (!Prefs.haptics) return
        val v = vibrator() ?: return
        if (!v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= 29) v.vibrate(VibrationEffect.createPredefined(predefined))
            else v.vibrate(VibrationEffect.createOneShot(fallbackMs, amplitude))
        } catch (_: Exception) { }
    }

    fun tap() = play(VibrationEffect.EFFECT_TICK, 10, 60)
    fun heavy() = play(VibrationEffect.EFFECT_HEAVY_CLICK, 30, 255)
    fun success() = play(VibrationEffect.EFFECT_DOUBLE_CLICK, 25, 160)
    fun error() = play(VibrationEffect.EFFECT_HEAVY_CLICK, 50, 255)
}
