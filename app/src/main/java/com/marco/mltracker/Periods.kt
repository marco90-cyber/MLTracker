package com.marco.mltracker

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Una colonna del grafico del riepilogo. */
data class PeriodBar(val label: String, val title: String, val distM: Double)

/** Totali di una settimana, un mese o un anno. */
data class PeriodSummary(
    val title: String,
    val bars: List<PeriodBar>,
    val distM: Double,
    val movingMs: Long,
    val ascent: Double,
    val count: Int
)

/** Raggruppa le tracce per settimana, mese o anno. */
object Periods {

    private fun cap(s: String) = s.replaceFirstChar { it.uppercase() }

    /**
     * [mode] = "week", "month" o "year"; [back] = quanti periodi indietro (0 = quello in corso).
     * Le tracce senza orario non entrano nei totali.
     */
    fun summary(
        tracks: List<TrackInfo>, mode: String, back: Int,
        today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.ITALIAN
    ): PeriodSummary {
        val b = back.toLong()
        val from: LocalDate
        val to: LocalDate // escluso
        when (mode) {
            "week" -> {
                from = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(b)
                to = from.plusWeeks(1)
            }
            "month" -> { from = today.withDayOfMonth(1).minusMonths(b); to = from.plusMonths(1) }
            else -> { from = today.withDayOfYear(1).minusYears(b); to = from.plusYears(1) }
        }
        val dated = tracks.filter { it.hasTime }
            .map { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() to it }
            .filter { (d, _) -> !d.isBefore(from) && d.isBefore(to) }

        val bars = if (mode == "year") {
            (1..12).map { m ->
                val name = java.time.Month.of(m).getDisplayName(TextStyle.FULL_STANDALONE, locale)
                PeriodBar(
                    name.take(1).uppercase(), cap(name),
                    dated.filter { it.first.monthValue == m }.sumOf { it.second.distanceM }
                )
            }
        } else {
            val days = ChronoUnit.DAYS.between(from, to).toInt()
            val full = DateTimeFormatter.ofPattern("EEE d MMM", locale)
            (0 until days).map { i ->
                val day = from.plusDays(i.toLong())
                val label = if (mode == "week") day.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).take(3)
                else if (day.dayOfMonth == 1 || day.dayOfMonth % 5 == 0 && day.dayOfMonth <= 25 || i == days - 1) "${day.dayOfMonth}" else ""
                PeriodBar(label, cap(day.format(full)), dated.filter { it.first == day }.sumOf { it.second.distanceM })
            }
        }
        val title = when (mode) {
            "week" -> {
                val f = DateTimeFormatter.ofPattern("d MMM", locale)
                if (back == 0) "Questa settimana"
                else from.format(f) + " – " + to.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
            }
            "month" -> monthTitle(from, locale)
            else -> from.year.toString()
        }
        return PeriodSummary(
            title, bars,
            distM = dated.sumOf { it.second.distanceM },
            movingMs = dated.sumOf { it.second.movingMs },
            ascent = dated.sumOf { it.second.ascent },
            count = dated.size
        )
    }

    /** "Dicembre 2026" */
    fun monthTitle(d: LocalDate, locale: Locale = Locale.ITALIAN): String =
        cap(d.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)))

    fun dateOf(t: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
}
