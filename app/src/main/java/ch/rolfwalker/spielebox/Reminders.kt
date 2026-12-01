package ch.rolfwalker.spielebox

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ch.rolfwalker.spielebox.core.Format
import ch.rolfwalker.spielebox.core.Prefs
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/**
 * Tägliche Erinnerung an die Tagesrätsel (18:30), nur wenn eingeschaltet und erlaubt.
 * Wie `Reminders` in der iOS-App: die nächsten sieben Tage werden geplant; heute entfällt,
 * wenn schon ein Tagesrätsel gelöst ist oder 18:30 vorbei ist.
 */
object Reminders {
    const val KEY = "reminders"
    private const val CHANNEL = "daily"
    private const val ACTION_FIRE = "ch.rolfwalker.spielebox.REMINDER"
    private const val EXTRA_TITLE = "title"
    private const val EXTRA_BODY = "body"
    private const val EXTRA_DAY = "day"
    val time: LocalTime = LocalTime.of(18, 30)

    val enabled: Boolean get() = Prefs.bool(KEY, false)

    /** Darf die App Mitteilungen zeigen (Berechtigung ab Android 13 und Schalter in den Einstellungen)? */
    fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Einschalten (die Berechtigung muss vorher erteilt sein). `false`, wenn Mitteilungen nicht erlaubt sind. */
    fun enable(context: Context, snapshot: WidgetSnapshot): Boolean {
        val ok = allowed(context)
        Prefs.setBool(KEY, ok)
        if (ok) reschedule(context, snapshot)
        return ok
    }

    fun disable(context: Context) {
        Prefs.setBool(KEY, false)
        cancelAll(context)
    }

    /** Eine geplante Erinnerung. */
    data class Planned(val dayKey: String, val fire: LocalDateTime, val title: String, val body: String)

    /** Plan für die nächsten sieben Tage (Texte wie iOS). */
    fun plan(snapshot: WidgetSnapshot, now: LocalDateTime): List<Planned> {
        val today = now.toLocalDate()
        val streak = snapshot.streak(today)
        val doneToday = snapshot.doneToday(today).isNotEmpty()
        val result = ArrayList<Planned>()
        for (offset in 0 until 7) {
            val day: LocalDate = today.plusDays(offset.toLong())
            val fire = day.atTime(time)
            if (!fire.isAfter(now)) continue
            if (offset == 0 && doneToday) continue
            val body = when {
                offset == 0 && streak > 0 ->
                    "Halte deine Serie von $streak ${if (streak == 1) "Tag" else "Tagen"} am Leben: Sudoku, Nonogramm oder Puzzle."
                offset == 1 && doneToday && streak > 0 ->
                    "Schon $streak ${if (streak == 1) "Tag" else "Tage"} in Folge. Sudoku, Nonogramm und Puzzle des Tages sind bereit."
                else -> "Sudoku, Nonogramm und Puzzle des Tages sind bereit."
            }
            result.add(Planned(Format.dayKey(day), fire, "Dein Tagesrätsel wartet", body))
        }
        return result
    }

    /** Nächste sieben Tage neu planen. */
    fun reschedule(context: Context, snapshot: WidgetSnapshot) {
        if (!enabled) return
        cancelAll(context)
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        for (p in plan(snapshot, LocalDateTime.now())) {
            val millis = p.fire.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            val pi = pending(context, requestCode(p.fire.toLocalDate()), p) ?: continue
            // Ohne Berechtigung für exakte Wecker: kleines Zeitfenster ab 18:30.
            runCatching { am.setWindow(AlarmManager.RTC_WAKEUP, millis, 10 * 60 * 1000L, pi) }
        }
    }

    /** Je Wochentag-Rest ein Platz: sieben aufeinanderfolgende Tage haben verschiedene Codes. */
    private fun requestCode(day: LocalDate): Int = 7300 + Math.floorMod(day.toEpochDay(), 7L).toInt()

    private fun intent(context: Context) = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE)

    private fun pending(context: Context, code: Int, p: Planned?): PendingIntent? {
        val i = intent(context)
        if (p != null) i.putExtra(EXTRA_TITLE, p.title).putExtra(EXTRA_BODY, p.body).putExtra(EXTRA_DAY, p.dayKey)
        return PendingIntent.getBroadcast(context, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun cancelAll(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        for (k in 0 until 7) {
            val pi = PendingIntent.getBroadcast(context, 7300 + k, intent(context), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
            if (pi != null) { am.cancel(pi); pi.cancel() }
        }
    }

    private fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Tagesrätsel-Erinnerung", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Erinnert abends um 18:30 an Sudoku, Nonogramm und Puzzle des Tages."
                }
            )
        }
    }

    /** Mitteilung zeigen (vom [ReminderReceiver] aufgerufen). */
    internal fun fire(context: Context, intent: Intent) {
        if (!enabled || !allowed(context)) return
        val day = intent.getStringExtra(EXTRA_DAY)
        val snap = WidgetSnapshot.load(context)
        // Inzwischen gelöst? Dann nicht mehr erinnern (iOS plant in diesem Fall neu und entfernt die Erinnerung).
        if (day == Format.dayKey() && snap.doneToday().isNotEmpty()) return
        ensureChannel(context)
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent = PendingIntent.getActivity(context, 7400, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(intent.getStringExtra(EXTRA_TITLE) ?: "Dein Tagesrätsel wartet")
            .setContentText(intent.getStringExtra(EXTRA_BODY) ?: "Sudoku, Nonogramm und Puzzle des Tages sind bereit.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(intent.getStringExtra(EXTRA_BODY)))
            .setColor(0xFF9454F2.toInt())
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(7500, n) }
        // Plan rollend sieben Tage voraus halten.
        reschedule(context, snap)
    }
}

/** Erinnerung zeigen; nach Neustart, Update oder Zeitumstellung Erinnerungen und Mitternachts-Aktualisierung neu planen. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Prefs.init(context)
        when (intent.action) {
            "ch.rolfwalker.spielebox.REMINDER" -> Reminders.fire(context, intent)
            WidgetSync.ACTION_MIDNIGHT -> {
                val pending = goAsync()
                WidgetSync.midnight(context) { pending.finish() }
            }
            else -> {
                // BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED
                Reminders.reschedule(context, WidgetSnapshot.load(context))
                WidgetSync.scheduleMidnight(context)
            }
        }
    }
}
