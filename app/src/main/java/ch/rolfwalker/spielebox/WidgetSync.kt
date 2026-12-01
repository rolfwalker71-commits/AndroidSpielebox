package ch.rolfwalker.spielebox

import android.app.AlarmManager
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.glance.appwidget.updateAll
import ch.rolfwalker.spielebox.core.Prefs
import ch.rolfwalker.spielebox.core.Store
import ch.rolfwalker.spielebox.widgets.DailyWidget
import ch.rolfwalker.spielebox.widgets.QuickStartWidget
import ch.rolfwalker.spielebox.widgets.ResumeWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** App: ein gemeinsamer [Store] für alle Ansichten; jede Speicherung aktualisiert die Widgets. */
class SpieleboxApp : Application() {
    val store: Store by lazy {
        Store(this).also { s -> s.onSaved = { WidgetSync.schedule(this, s) } }
    }

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
    }
}

/**
 * Gibt den Spielstand an die Widgets weiter und lädt sie neu, wenn sich etwas Sichtbares geändert hat
 * (wie `WidgetSync` in der iOS-App). Speicherungen werden kurz gesammelt (entprellt).
 */
object WidgetSync {
    const val ACTION_MIDNIGHT = "ch.rolfwalker.spielebox.MIDNIGHT"

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pending: Runnable? = null

    /** Zuletzt weitergegebener Stand, ohne Zeiten. */
    private var last: WidgetSnapshot? = null

    /** Nach einer Speicherung (auch aus einem Hintergrund-Thread): entprellt [push] auslösen. */
    fun schedule(context: Context, store: Store) {
        val app = context.applicationContext
        handler.post {
            pending?.let { handler.removeCallbacks(it) }
            val r = Runnable { pending = null; push(app, store) }
            pending = r
            handler.postDelayed(r, 400)
        }
    }

    /** Sofort weitergeben (Hauptthread). */
    fun push(context: Context, store: Store) {
        val snap = runCatching { store.makeSnapshot() }.getOrNull() ?: return
        snap.save(context)
        val shown = snap.withoutTimes()
        if (shown == last) return
        val dailyChanged = last?.dailyDone != snap.dailyDone
        last = shown
        reloadWidgets(context)
        if (dailyChanged) Reminders.reschedule(context, snap)
        scheduleMidnight(context)
    }

    fun reloadWidgets(context: Context, done: (() -> Unit)? = null) {
        val app = context.applicationContext
        scope.launch {
            runCatching { DailyWidget().updateAll(app) }
            runCatching { ResumeWidget().updateAll(app) }
            runCatching { QuickStartWidget().updateAll(app) }
            done?.invoke()
        }
    }

    /** Um 00:01 die Widgets neu zeichnen, damit die Tagesrätsel zurückgesetzt werden (wie die iOS-Zeitlinie). */
    fun scheduleMidnight(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val at = LocalDate.now().plusDays(1).atTime(LocalTime.of(0, 1)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            context, 7600, Intent(context, ReminderReceiver::class.java).setAction(ACTION_MIDNIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching { am.set(AlarmManager.RTC, at, pi) }
    }

    internal fun midnight(context: Context, done: () -> Unit) {
        scheduleMidnight(context)
        Reminders.reschedule(context, WidgetSnapshot.load(context))
        reloadWidgets(context, done)
    }
}
