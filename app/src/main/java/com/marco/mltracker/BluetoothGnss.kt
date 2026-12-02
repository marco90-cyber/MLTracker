package com.marco.mltracker

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.location.Location
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.UUID

/** Legge le frasi NMEA (GGA e RMC) da un ricevitore GNSS Bluetooth esterno. */
class BluetoothGnss(
    private val ctx: Context,
    private val address: String,
    private val onLocation: (Location) -> Unit,
    private val onSats: (Int) -> Unit
) {
    @Volatile private var running = false
    private var socket: BluetoothSocket? = null
    private var thread: Thread? = null

    private var lat = Double.NaN
    private var lon = Double.NaN
    private var alt = Double.NaN
    private var hdop = -1f
    private var speed = -1f
    private var course = Float.NaN

    @SuppressLint("MissingPermission")
    fun start() {
        if (running) return
        running = true
        thread = Thread {
            while (running) {
                try {
                    val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
                    val ad: BluetoothAdapter = mgr.adapter ?: break
                    val dev = ad.getRemoteDevice(address)
                    ad.cancelDiscovery()
                    val sock = dev.createRfcommSocketToServiceRecord(SPP)
                    socket = sock
                    sock.connect()
                    BufferedReader(InputStreamReader(sock.inputStream)).use { r ->
                        while (running) {
                            val line = r.readLine() ?: break
                            parse(line.trim())
                        }
                    }
                } catch (_: Exception) {
                    // connessione persa: riprova tra poco
                } finally {
                    try { socket?.close() } catch (_: Exception) {}
                }
                if (running) try { Thread.sleep(3000) } catch (_: InterruptedException) { break }
            }
        }.also { it.isDaemon = true; it.start() }
    }

    fun stop() {
        running = false
        try { socket?.close() } catch (_: Exception) {}
        thread?.interrupt()
        thread = null
    }

    private fun parse(line: String) {
        if (!line.startsWith("$") || line.length < 7) return
        val body = line.substring(1).substringBefore('*')
        val f = body.split(',')
        val type = f[0].takeLast(3)
        when (type) {
            "GGA" -> if (f.size > 9) {
                val q = f[6].toIntOrNull() ?: 0
                onSats(f[7].toIntOrNull() ?: 0)
                if (q == 0) return
                val la = nmeaCoord(f[2], f[3]); val lo = nmeaCoord(f[4], f[5])
                if (la.isNaN() || lo.isNaN()) return
                lat = la; lon = lo
                alt = f[9].toDoubleOrNull() ?: Double.NaN
                hdop = (f[8].toFloatOrNull() ?: -1f) * 5f // stima grezza in metri
                emit()
            }
            "RMC" -> if (f.size > 8 && f[2] == "A") {
                val kn = f[7].toFloatOrNull()
                speed = if (kn != null) kn * 0.514444f else -1f
                course = f[8].toFloatOrNull() ?: Float.NaN
            }
        }
    }

    private fun emit() {
        val l = Location("bluetooth")
        l.latitude = lat
        l.longitude = lon
        l.time = System.currentTimeMillis()
        if (!alt.isNaN()) l.altitude = alt
        if (hdop >= 0) l.accuracy = hdop
        if (speed >= 0) l.speed = speed
        if (!course.isNaN()) l.bearing = course
        onLocation(l)
    }

    private fun nmeaCoord(v: String, hemi: String): Double {
        if (v.length < 4) return Double.NaN
        val dot = v.indexOf('.')
        if (dot < 3) return Double.NaN
        val deg = v.substring(0, dot - 2).toDoubleOrNull() ?: return Double.NaN
        val min = v.substring(dot - 2).toDoubleOrNull() ?: return Double.NaN
        val r = deg + min / 60.0
        return if (hemi == "S" || hemi == "W") -r else r
    }

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}
