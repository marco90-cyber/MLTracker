package com.marco.mltracker

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Impostazioni di MLTracker (il tema ha le sue, dentro MLTheme). */
class AppPrefs private constructor(ctx: Context) {
    private val sp: SharedPreferences = ctx.getSharedPreferences("mltracker", Context.MODE_PRIVATE)

    private fun s(key: String, def: String) = sp.getString(key, def) ?: def
    private fun putS(key: String, v: String) { sp.edit().putString(key, v).apply() }
    private fun putB(key: String, v: Boolean) { sp.edit().putBoolean(key, v).apply() }
    private fun putI(key: String, v: Int) { sp.edit().putInt(key, v).apply() }

    // ------------------------------------------------------------ generali

    /** "metric" (km, m) o "imperial" (mi, ft). */
    var units by mutableStateOf(s("units", "metric"))
        private set

    /** Il benvenuto con la richiesta dei permessi si vede solo la prima volta. */
    var onboarded by mutableStateOf(sp.getBoolean("onboarded", false))
        private set

    // ------------------------------------------------------------ registrazione

    var saveEnergy by mutableStateOf(sp.getBoolean("saveEnergy", false))
        private set

    var keepScreenOn by mutableStateOf(sp.getBoolean("keepScreenOn", true))
        private set

    /** Punti con precisione peggiore di questa (metri) vengono scartati. */
    var maxAccuracy by mutableIntStateOf(sp.getInt("maxAccuracy", 50))
        private set

    /** Secondi tra un punto e il successivo. */
    var recInterval by mutableIntStateOf(sp.getInt("recInterval", 1))
        private set

    /** Distanza minima (metri) tra due punti. */
    var minDistance by mutableIntStateOf(sp.getInt("minDistance", 0))
        private set

    var autoPause by mutableStateOf(sp.getBoolean("autoPause", false))
        private set

    var markStops by mutableStateOf(sp.getBoolean("markStops", false))
        private set

    var kmAlerts by mutableStateOf(sp.getBoolean("kmAlerts", false))
        private set

    var voiceAlerts by mutableStateOf(sp.getBoolean("voiceAlerts", false))
        private set

    /** datetime, date, custom */
    var nameMode by mutableStateOf(s("nameMode", "datetime"))
        private set

    var namePrefix by mutableStateOf(s("namePrefix", "Traccia"))
        private set

    // ------------------------------------------------------------ posizione

    /** msl = livello del mare, wgs84 = ellissoide. */
    var altBase by mutableStateOf(s("altBase", "msl"))
        private set

    /** Correzione della quota in metri. */
    var altOffset by mutableIntStateOf(sp.getInt("altOffset", 0))
        private set

    var useCompass by mutableStateOf(sp.getBoolean("useCompass", true))
        private set

    /** device = GPS del telefono, bluetooth = ricevitore esterno. */
    var gnssSource by mutableStateOf(s("gnssSource", "device"))
        private set

    /** Indirizzo del ricevitore Bluetooth scelto. */
    var gnssDevice by mutableStateOf(s("gnssDevice", ""))
        private set

    // ------------------------------------------------------------ mappa

    /** osm, topo, sat */
    var mapStyle by mutableStateOf(s("mapStyle", "osm"))
        private set

    /** auto = segue il tema, on, off */
    var nightMap by mutableStateOf(s("nightMap", "auto"))
        private set

    /** invert = colori invertiti, carto = mappa scura dedicata */
    var nightMethod by mutableStateOf(s("nightMethod", "invert"))
        private set

    /** La mappa ruota nel senso di marcia. */
    var rotateMap by mutableStateOf(sp.getBoolean("rotateMap", false))
        private set

    var followMe by mutableStateOf(sp.getBoolean("followMe", true))
        private set

    var trackColor by mutableStateOf(s("trackColor", "blue"))
        private set

    var trackWidth by mutableIntStateOf(sp.getInt("trackWidth", 5))
        private set

    /** Come colorare la traccia: off, speed, alt, grade (con la legenda sulla mappa). */
    var colorBy by mutableStateOf(s("colorBy", if (sp.getBoolean("speedColors", true)) "speed" else "off"))
        private set

    /** Traccia salvata che sto seguendo (0 = nessuna). */
    var followId by mutableStateOf(sp.getLong("followId", 0L))
        private set

    /** Distanza dal percorso oltre cui scatta l'avviso (m). */
    var offRouteM by mutableIntStateOf(sp.getInt("offRouteM", 50))
        private set

    var showZoom by mutableStateOf(sp.getBoolean("showZoom", true))
        private set

    var showLocate by mutableStateOf(sp.getBoolean("showLocate", true))
        private set

    var showPanel by mutableStateOf(sp.getBoolean("showPanel", true))
        private set

    var autoHideControls by mutableStateOf(sp.getBoolean("autoHideControls", false))
        private set

    /** Limite della cache delle mappe, in MB. */
    var mapCacheMb by mutableIntStateOf(sp.getInt("mapCacheMb", 1024))
        private set

    // ------------------------------------------------------------ formati e pannello

    /** speed = km/h, pace = min/km */
    var speedMode by mutableStateOf(s("speedMode", "speed"))
        private set

    /** dd = gradi decimali, dms = gradi primi secondi, ddm = gradi e primi decimali */
    var coordFormat by mutableStateOf(s("coordFormat", "dd"))
        private set

    /** distance o time */
    var chartAxis by mutableStateOf(s("chartAxis", "distance"))
        private set

    var panelSpeed by mutableStateOf(sp.getBoolean("panelSpeed", true))
        private set
    var panelAltitude by mutableStateOf(sp.getBoolean("panelAltitude", true))
        private set
    var panelBearing by mutableStateOf(sp.getBoolean("panelBearing", true))
        private set
    var panelDistance by mutableStateOf(sp.getBoolean("panelDistance", false))
        private set
    var panelTime by mutableStateOf(sp.getBoolean("panelTime", false))
        private set
    var panelAvg by mutableStateOf(sp.getBoolean("panelAvg", false))
        private set
    var panelCoords by mutableStateOf(sp.getBoolean("panelCoords", true))
        private set

    /** Dimensione dei numeri del pannello (1 = normale). */
    var panelScale by mutableFloatStateOf(sp.getFloat("panelScale", 1f))
        private set

    // ------------------------------------------------------------ dati

    /** gpx, kml, kmz */
    var exportFormat by mutableStateOf(s("exportFormat", "gpx"))
        private set

    /** Aggiunge velocità e precisione ai file GPX. */
    var extendedExport by mutableStateOf(sp.getBoolean("extendedExport", false))
        private set

    var autoExport by mutableStateOf(sp.getBoolean("autoExport", false))
        private set

    /** Cartella (URI) dove salvare gli export automatici. */
    var exportFolder by mutableStateOf(s("exportFolder", ""))
        private set

    /** Cerca nuove versioni all'avvio. */
    var autoUpdate by mutableStateOf(sp.getBoolean("autoUpdate", true))
        private set

    init {
        Format.speedMode = speedMode
        Format.coordFormat = coordFormat
    }

    // ------------------------------------------------------------ modifica

    fun markOnboarded() { onboarded = true; putB("onboarded", true) }

    fun updateUnits(v: String) { units = v; putS("units", v) }
    fun updateSaveEnergy(v: Boolean) { saveEnergy = v; putB("saveEnergy", v) }
    fun updateKeepScreenOn(v: Boolean) { keepScreenOn = v; putB("keepScreenOn", v) }
    fun updateMaxAccuracy(v: Int) { maxAccuracy = v; putI("maxAccuracy", v) }
    fun updateRecInterval(v: Int) { recInterval = v; putI("recInterval", v) }
    fun updateMinDistance(v: Int) { minDistance = v; putI("minDistance", v) }
    fun updateAutoPause(v: Boolean) { autoPause = v; putB("autoPause", v) }
    fun updateMarkStops(v: Boolean) { markStops = v; putB("markStops", v) }
    fun updateKmAlerts(v: Boolean) { kmAlerts = v; putB("kmAlerts", v) }
    fun updateVoiceAlerts(v: Boolean) { voiceAlerts = v; putB("voiceAlerts", v) }
    fun updateNameMode(v: String) { nameMode = v; putS("nameMode", v) }
    fun updateNamePrefix(v: String) { namePrefix = v; putS("namePrefix", v) }

    fun updateAltBase(v: String) { altBase = v; putS("altBase", v) }
    fun updateAltOffset(v: Int) { altOffset = v; putI("altOffset", v) }
    fun updateUseCompass(v: Boolean) { useCompass = v; putB("useCompass", v) }
    fun updateGnssSource(v: String) { gnssSource = v; putS("gnssSource", v) }
    fun updateGnssDevice(v: String) { gnssDevice = v; putS("gnssDevice", v) }

    fun updateMapStyle(v: String) { mapStyle = v; putS("mapStyle", v) }
    fun updateNightMap(v: String) { nightMap = v; putS("nightMap", v) }
    fun updateNightMethod(v: String) { nightMethod = v; putS("nightMethod", v) }
    fun updateRotateMap(v: Boolean) { rotateMap = v; putB("rotateMap", v) }
    fun updateFollowMe(v: Boolean) { followMe = v; putB("followMe", v) }
    fun updateTrackColor(v: String) { trackColor = v; putS("trackColor", v) }
    fun updateTrackWidth(v: Int) { trackWidth = v; putI("trackWidth", v) }
    fun updateColorBy(v: String) { colorBy = v; putS("colorBy", v) }
    /** Passa al modo di colore successivo (velocità → quota → pendenza). */
    fun cycleColorBy() = updateColorBy(when (colorBy) { "speed" -> "alt"; "alt" -> "grade"; else -> "speed" })
    fun updateFollowId(v: Long) { followId = v; sp.edit().putLong("followId", v).apply() }
    fun updateOffRouteM(v: Int) { offRouteM = v; putI("offRouteM", v) }
    fun updateShowZoom(v: Boolean) { showZoom = v; putB("showZoom", v) }
    fun updateShowLocate(v: Boolean) { showLocate = v; putB("showLocate", v) }
    fun updateShowPanel(v: Boolean) { showPanel = v; putB("showPanel", v) }
    fun updateAutoHideControls(v: Boolean) { autoHideControls = v; putB("autoHideControls", v) }
    fun updateMapCacheMb(v: Int) { mapCacheMb = v; putI("mapCacheMb", v) }

    fun updateSpeedMode(v: String) { speedMode = v; Format.speedMode = v; putS("speedMode", v) }
    fun updateCoordFormat(v: String) { coordFormat = v; Format.coordFormat = v; putS("coordFormat", v) }
    fun updateChartAxis(v: String) { chartAxis = v; putS("chartAxis", v) }
    fun updatePanelSpeed(v: Boolean) { panelSpeed = v; putB("panelSpeed", v) }
    fun updatePanelAltitude(v: Boolean) { panelAltitude = v; putB("panelAltitude", v) }
    fun updatePanelBearing(v: Boolean) { panelBearing = v; putB("panelBearing", v) }
    fun updatePanelDistance(v: Boolean) { panelDistance = v; putB("panelDistance", v) }
    fun updatePanelTime(v: Boolean) { panelTime = v; putB("panelTime", v) }
    fun updatePanelAvg(v: Boolean) { panelAvg = v; putB("panelAvg", v) }
    fun updatePanelCoords(v: Boolean) { panelCoords = v; putB("panelCoords", v) }
    fun updatePanelScale(v: Float) { panelScale = v; sp.edit().putFloat("panelScale", v).apply() }

    fun updateExportFormat(v: String) { exportFormat = v; putS("exportFormat", v) }
    fun updateExtendedExport(v: Boolean) { extendedExport = v; putB("extendedExport", v) }
    fun updateAutoExport(v: Boolean) { autoExport = v; putB("autoExport", v) }
    fun updateAutoUpdate(v: Boolean) { autoUpdate = v; putB("autoUpdate", v) }
    fun updateExportFolder(v: String) { exportFolder = v; putS("exportFolder", v) }

    companion object {
        @Volatile private var instance: AppPrefs? = null
        fun get(ctx: Context): AppPrefs =
            instance ?: synchronized(this) {
                instance ?: AppPrefs(ctx.applicationContext).also { instance = it }
            }
    }
}
