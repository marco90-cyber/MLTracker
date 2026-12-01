package com.marco.mltracker

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Impostazioni di MLTracker (il tema ha le sue, dentro MLTheme). */
class AppPrefs private constructor(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("mltracker", Context.MODE_PRIVATE)

    /** "metric" (km, m) o "imperial" (mi, ft). */
    var units by mutableStateOf(sp.getString("units", "metric") ?: "metric")
        private set

    /** osm, topo, sat */
    var mapStyle by mutableStateOf(sp.getString("mapStyle", "osm") ?: "osm")
        private set

    var saveEnergy by mutableStateOf(sp.getBoolean("saveEnergy", false))
        private set

    var keepScreenOn by mutableStateOf(sp.getBoolean("keepScreenOn", true))
        private set

    /** La mappa ruota nel senso di marcia. */
    var rotateMap by mutableStateOf(sp.getBoolean("rotateMap", false))
        private set

    var followMe by mutableStateOf(sp.getBoolean("followMe", true))
        private set

    /** Punti con precisione peggiore di questa (metri) vengono scartati. */
    var maxAccuracy by mutableStateOf(sp.getInt("maxAccuracy", 50))
        private set

    /** Il benvenuto con la richiesta dei permessi si vede solo la prima volta. */
    var onboarded by mutableStateOf(sp.getBoolean("onboarded", false))
        private set

    fun markOnboarded() { onboarded = true; sp.edit().putBoolean("onboarded", true).apply() }

    fun updateUnits(v: String) { units = v; sp.edit().putString("units", v).apply() }
    fun updateMapStyle(v: String) { mapStyle = v; sp.edit().putString("mapStyle", v).apply() }
    fun updateSaveEnergy(v: Boolean) { saveEnergy = v; sp.edit().putBoolean("saveEnergy", v).apply() }
    fun updateKeepScreenOn(v: Boolean) { keepScreenOn = v; sp.edit().putBoolean("keepScreenOn", v).apply() }
    fun updateRotateMap(v: Boolean) { rotateMap = v; sp.edit().putBoolean("rotateMap", v).apply() }
    fun updateFollowMe(v: Boolean) { followMe = v; sp.edit().putBoolean("followMe", v).apply() }
    fun updateMaxAccuracy(v: Int) { maxAccuracy = v; sp.edit().putInt("maxAccuracy", v).apply() }

    companion object {
        @Volatile private var instance: AppPrefs? = null
        fun get(ctx: Context): AppPrefs =
            instance ?: synchronized(this) {
                instance ?: AppPrefs(ctx.applicationContext).also { instance = it }
            }
    }
}
