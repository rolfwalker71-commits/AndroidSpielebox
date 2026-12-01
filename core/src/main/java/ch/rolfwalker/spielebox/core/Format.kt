package ch.rolfwalker.spielebox.core

import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

object Format {
    val swiss: Locale = Locale.forLanguageTag("de-CH")

    /** mm:ss, ab einer Stunde h:mm:ss. */
    fun time(seconds: Double): String {
        val s = maxOf(0.0, seconds).toInt()
        return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s % 3600 / 60, s % 60)
        else String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
    }

    private val dayFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy", swiss)

    /** Datum dd.mm.yyyy. */
    fun day(date: LocalDate = LocalDate.now()): String = date.format(dayFormatter)

    /** Datum dd.mm.yyyy aus Epoch-Millisekunden. */
    fun day(epochMillis: Long): String =
        java.time.Instant.ofEpochMilli(epochMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(dayFormatter)

    /** Schlüssel des Tagesrätsels, z. B. «20261017». */
    fun dayKey(date: LocalDate = LocalDate.now()): String =
        String.format(Locale.ROOT, "%04d%02d%02d", date.year, date.monthValue, date.dayOfMonth)

    /** Zahl nach de-CH, z. B. 12’345. */
    fun number(n: Int): String = NumberFormat.getIntegerInstance(swiss).format(n)
}
