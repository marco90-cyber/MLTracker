package com.marco.mltracker

import android.content.Context

/**
 * Appunti della registrazione in corso, salvati sul telefono: se Android chiude l'app
 * (memoria, batteria, aggiornamento) si riparte dalla stessa traccia invece di perderla.
 */
data class RecSession(val trackId: Long, val paused: Boolean, val accumMs: Long, val savedAt: Long) {

    /** Ferma da troppo tempo per riprendere da sola: si riapre in pausa e decide l'utente. */
    val stale: Boolean get() = System.currentTimeMillis() - savedAt > 2 * 60 * 60 * 1000L

    companion object {
        private fun sp(ctx: Context) = ctx.getSharedPreferences("rec_session", Context.MODE_PRIVATE)

        fun load(ctx: Context): RecSession? {
            val s = sp(ctx)
            val id = s.getLong("id", 0L)
            if (id == 0L) return null
            return RecSession(id, s.getBoolean("paused", false), s.getLong("accum", 0L), s.getLong("savedAt", 0L))
        }

        fun save(ctx: Context, snap: RecSnapshot) {
            sp(ctx).edit()
                .putLong("id", snap.trackId)
                .putBoolean("paused", snap.status == RecStatus.PAUSED)
                .putLong("accum", snap.elapsedMs())
                .putLong("savedAt", System.currentTimeMillis())
                .apply()
        }

        fun clear(ctx: Context) { sp(ctx).edit().clear().apply() }
    }
}
