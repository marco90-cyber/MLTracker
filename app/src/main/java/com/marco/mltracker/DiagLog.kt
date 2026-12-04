package com.marco.mltracker

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Registro diagnostico in memoria (vista 3D), consultabile da Impostazioni › Avanzate. */
object DiagLog {
    private val buf = StringBuilder()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    var version by mutableIntStateOf(0)
        private set

    @Synchronized
    fun add(tag: String, msg: String) {
        buf.append(fmt.format(Date())).append(' ').append(tag).append(' ').append(msg).append('\n')
        if (buf.length > 40000) buf.delete(0, buf.length - 30000)
        version++
    }

    @Synchronized
    fun text(): String = buf.toString()

    @Synchronized
    fun clear() { buf.setLength(0); version++ }
}
