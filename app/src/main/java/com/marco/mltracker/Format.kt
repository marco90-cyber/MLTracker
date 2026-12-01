package com.marco.mltracker

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Testi dei numeri, in unità metriche o imperiali. */
object Format {
    private const val KM_MI = 0.621371
    private const val M_FT = 3.28084

    fun distance(m: Double, units: String): String =
        if (units == "imperial") {
            val mi = m / 1000.0 * KM_MI
            if (mi < 0.1) String.format(Locale.getDefault(), "%.0f ft", m * M_FT)
            else String.format(Locale.getDefault(), "%.2f mi", mi)
        } else {
            if (m < 1000) String.format(Locale.getDefault(), "%.0f m", m)
            else String.format(Locale.getDefault(), "%.2f km", m / 1000.0)
        }

    /** Velocità in numero (km/h o mph) e unità separate, per il valore grande. */
    fun speedValue(ms: Double, units: String): String {
        val v = if (units == "imperial") ms * 3.6 * KM_MI else ms * 3.6
        return String.format(Locale.getDefault(), "%.1f", v)
    }

    fun speedUnit(units: String) = if (units == "imperial") "mph" else "km/h"

    fun speed(ms: Double, units: String) = speedValue(ms, units) + " " + speedUnit(units)

    fun altitude(m: Double, units: String): String =
        if (m.isNaN()) "–"
        else if (units == "imperial") String.format(Locale.getDefault(), "%.0f ft", m * M_FT)
        else String.format(Locale.getDefault(), "%.0f m", m)

    fun length(m: Double, units: String): String =
        if (units == "imperial") String.format(Locale.getDefault(), "%.0f ft", m * M_FT)
        else String.format(Locale.getDefault(), "%.0f m", m)

    fun grade(g: Double) = String.format(Locale.getDefault(), "%.1f %%", g)

    fun duration(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.getDefault(), "%d:%02d:%02d", h, m, sec)
        else String.format(Locale.getDefault(), "%02d:%02d", m, sec)
    }

    fun date(t: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(t))

    fun coords(lat: Double, lon: Double) = String.format(Locale.US, "%.5f, %.5f", lat, lon)
}
