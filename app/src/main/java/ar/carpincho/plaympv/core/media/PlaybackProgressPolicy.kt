/**
 * PlaybackProgressPolicy.kt — Reglas puras de persistencia y reanudación de reproducción.
 *
 * Centraliza los umbrales de inicio mínimo (5s), duración mínima (30s) y finalización (95%)
 * para que ambos reproductores integrados y el ViewModel apliquen el mismo criterio.
 *
 * Uso: invocar `PlaybackProgressPolicy.resolverNuevoProgreso(...)` al volver del reproductor.
 */
package ar.carpincho.plaympv.core.media

object PlaybackProgressPolicy {
    const val MIN_RESUME_POS_SEG = 5L
    const val COMPLETION_PERCENT = 95L
    const val MIN_DURATION_FOR_RESUME_SEG = 30L

    fun resolverNuevoProgreso(
        posSeg: Long?,
        durSeg: Long?,
        previo: VideoProgress?,
        nombre: String,
        urlBase: String,
        ahoraMs: Long,
        audioTrackKey: String? = null,
        subTrackKey: String? = null,
    ): VideoProgress? {
        val audioFinal = audioTrackKey?.takeIf { it.isNotBlank() } ?: previo?.audioTrackKey
        val subFinal = subTrackKey?.takeIf { it.isNotBlank() } ?: previo?.subTrackKey
        val previoActualizado =
            previo?.copy(
                audioTrackKey = audioFinal,
                subTrackKey = subFinal,
            )
        if (posSeg == null || durSeg == null || durSeg <= 0L || posSeg < 0L) {
            return previoActualizado
        }
        val posAcotada = posSeg.coerceIn(0L, durSeg)
        if (durSeg < MIN_DURATION_FOR_RESUME_SEG) {
            return null
        }
        val porcentaje = (posAcotada * 100L) / durSeg
        return when {
            porcentaje >= COMPLETION_PERCENT -> null
            posAcotada >= MIN_RESUME_POS_SEG ->
                VideoProgress(
                    posSeg = posAcotada,
                    durSeg = durSeg,
                    nombre = nombre,
                    urlBase = urlBase,
                    updatedAtMs = ahoraMs,
                    audioTrackKey = audioFinal,
                    subTrackKey = subFinal,
                )
            else -> previoActualizado
        }
    }

    fun esReanudable(progreso: VideoProgress?): Boolean {
        if (progreso == null || progreso.posSeg < MIN_RESUME_POS_SEG) return false
        if (progreso.durSeg <= 0L) return true
        return (progreso.posSeg * 100L) / progreso.durSeg < COMPLETION_PERCENT
    }
}
