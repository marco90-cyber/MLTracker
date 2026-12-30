package com.marco.mltracker

/** Un punto della traccia. [t] in millisecondi (0 = ora sconosciuta), [seg] = tratto (cambia dopo una pausa). */
data class TrackPoint(
    val t: Long,
    val lat: Double,
    val lon: Double,
    val alt: Double,      // metri, NaN se sconosciuta
    val speed: Float,     // m/s, -1 se sconosciuta
    val acc: Float,       // precisione in metri, -1 se sconosciuta
    val seg: Int = 0
)

/** Punto di interesse segnato lungo il percorso. */
data class Poi(
    val t: Long,
    val lat: Double,
    val lon: Double,
    val name: String
)

/** Riga dell'elenco tracce. */
data class TrackInfo(
    val id: Long,
    val name: String,
    val startedAt: Long,
    val distanceM: Double,
    val durationMs: Long,
    val points: Int,
    val movingMs: Long = 0,
    val ascent: Double = 0.0,
    val maxSpeed: Double = 0.0,
    val maxAlt: Double = Double.NaN,
    /** Falso per i file importati senza orario: non si sa in che giorno sono stati fatti. */
    val hasTime: Boolean = true,
    /** Tempo del chilometro (o miglio) intero più veloce, 0 se non c'è. */
    val bestKmMs: Long = 0,
    val bestMiMs: Long = 0,
    /** Sagoma per la miniatura, vedi [Stats.shape]. */
    val shape: List<Float> = emptyList()
)

/** Un chilometro (o miglio) della traccia; [full] è falso per l'ultimo pezzo più corto. */
data class Split(
    val index: Int,
    val distM: Double,
    val ms: Long,
    val ascent: Double,
    val descent: Double,
    val full: Boolean
) {
    /** Velocità media in m/s, 0 se non c'è l'orario. */
    val speed: Double get() = if (ms > 0) distM / (ms / 1000.0) else 0.0
}

/** Traccia completa (punti + punti di interesse). */
data class Track(
    val id: Long,
    val name: String,
    val points: List<TrackPoint>,
    val pois: List<Poi>
)

/** Numeri di una traccia. */
data class TrackStats(
    val distanceM: Double = 0.0,
    val durationMs: Long = 0,          // tempo di registrazione (senza le pause)
    val movingMs: Long = 0,            // tempo in movimento
    val maxSpeed: Double = 0.0,        // m/s
    val avgSpeed: Double = 0.0,        // m/s su tutto il tempo
    val avgMovingSpeed: Double = 0.0,  // m/s solo in movimento
    val minAlt: Double = Double.NaN,
    val maxAlt: Double = Double.NaN,
    val ascent: Double = 0.0,
    val descent: Double = 0.0,
    val gradeMin: Double = 0.0,        // %
    val gradeMax: Double = 0.0,
    val gradeAvg: Double = 0.0,
    val hasTime: Boolean = false,
    val hasAlt: Boolean = false
) {
    val altDiff: Double get() = if (hasAlt) maxAlt - minAlt else 0.0
}
