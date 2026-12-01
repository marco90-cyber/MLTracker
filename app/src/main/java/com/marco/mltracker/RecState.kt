package com.marco.mltracker

import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class RecStatus { IDLE, RECORDING, PAUSED }

/** Stato della registrazione, condiviso tra il servizio e lo schermo. */
data class RecSnapshot(
    val status: RecStatus = RecStatus.IDLE,
    val trackId: Long = 0,
    /** Tempo di registrazione già accumulato (ms), pause escluse. */
    val accumMs: Long = 0,
    /** Istante (SystemClock.elapsedRealtime) in cui è ripresa la registrazione; 0 se in pausa. */
    val resumedAt: Long = 0,
    val version: Int = 0,
    val lastLat: Double = Double.NaN,
    val lastLon: Double = Double.NaN,
    val lastBearing: Float = Float.NaN,
    val lastSpeed: Float = 0f,
    val lastAcc: Float = -1f,
    val satsUsed: Int = 0,
    val satsTotal: Int = 0,
    val hasFix: Boolean = false,
    /** Quando (System.currentTimeMillis) è arrivato l'ultimo segnale GPS; 0 = mai. */
    val lastFixAt: Long = 0
) {
    fun elapsedMs(): Long =
        accumMs + if (status == RecStatus.RECORDING && resumedAt > 0) SystemClock.elapsedRealtime() - resumedAt else 0L
}

object RecState {
    private val _state = MutableStateFlow(RecSnapshot())
    val state: StateFlow<RecSnapshot> = _state

    private val lock = Any()
    private val pts = ArrayList<TrackPoint>()

    fun snapshotPoints(): List<TrackPoint> = synchronized(lock) { ArrayList(pts) }

    fun set(f: (RecSnapshot) -> RecSnapshot) {
        _state.value = f(_state.value)
    }

    fun reset(id: Long, initial: List<TrackPoint>) {
        synchronized(lock) { pts.clear(); pts.addAll(initial) }
    }

    fun addPoint(p: TrackPoint) {
        synchronized(lock) { pts.add(p) }
    }

    fun clearPoints() {
        synchronized(lock) { pts.clear() }
    }
}
