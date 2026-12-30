package com.marco.mltracker

import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** Testi dei numeri, in unità metriche o imperiali. */
object Format {
    /** "speed" = km/h, "pace" = min/km; impostati da AppPrefs. */
    @Volatile var speedMode: String = "speed"
    /** "dd", "dms", "ddm"; impostato da AppPrefs. */
    @Volatile var coordFormat: String = "dd"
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
        if (speedMode == "pace") return pace(ms, units)
        val v = if (units == "imperial") ms * 3.6 * KM_MI else ms * 3.6
        return String.format(Locale.getDefault(), "%.1f", v)
    }

    fun speedUnit(units: String) =
        if (speedMode == "pace") (if (units == "imperial") "min/mi" else "min/km")
        else if (units == "imperial") "mph" else "km/h"

    /** Passo: minuti per km (o per miglio). */
    fun pace(ms: Double, units: String): String {
        if (ms < 0.3) return "–"
        val perUnit = if (units == "imperial") 1609.344 / ms else 1000.0 / ms
        val total = perUnit.toInt()
        if (total > 99 * 60) return "–"
        return String.format(Locale.getDefault(), "%d:%02d", total / 60, total % 60)
    }

    fun speed(ms: Double, units: String) = speedValue(ms, units) + " " + speedUnit(units)

    /** Sempre km/h (o mph), anche quando altrove si mostra il passo. */
    fun kmh(ms: Double, units: String): String =
        String.format(Locale.getDefault(), "%.1f ", if (units == "imperial") ms * 3.6 * KM_MI else ms * 3.6) +
            (if (units == "imperial") "mph" else "km/h")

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

    fun coords(lat: Double, lon: Double): String = when (coordFormat) {
        "dms" -> dms(lat, true) + " " + dms(lon, false)
        "ddm" -> ddm(lat, true) + " " + ddm(lon, false)
        else -> String.format(Locale.US, "%.5f, %.5f", lat, lon)
    }

    private fun hemi(v: Double, lat: Boolean) =
        if (lat) (if (v >= 0) "N" else "S") else (if (v >= 0) "E" else "W")

    private fun dms(v: Double, lat: Boolean): String {
        val a = Math.abs(v)
        val d = a.toInt()
        val mf = (a - d) * 60
        val m = mf.toInt()
        val sec = (mf - m) * 60
        return String.format(Locale.US, "%d°%02d'%04.1f\"%s", d, m, sec, hemi(v, lat))
    }

    private fun ddm(v: Double, lat: Boolean): String {
        val a = Math.abs(v)
        val d = a.toInt()
        val m = (a - d) * 60
        return String.format(Locale.US, "%d°%06.3f'%s", d, m, hemi(v, lat))
    }
}
