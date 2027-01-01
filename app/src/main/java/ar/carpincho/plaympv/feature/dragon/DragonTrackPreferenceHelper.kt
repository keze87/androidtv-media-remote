/**
 * DragonTrackPreferenceHelper.kt — Conversión entre las pistas guardadas por serie y la preferencia del reproductor.
 *
 * Dr@gón expone `audio_idx` y `sub_idx` en el registro de la serie. Se usan como semilla al abrir
 * cualquier episodio y se actualizan al volver del reproductor, sin asociarlos al archivo individual.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.media.TrackPreferenceHelper

/** IDs de pista persistidos en el registro de una serie. `-1` representa subtítulos desactivados. */
data class DragonTrackPreferenceIds(
    val audioIdx: Int?,
    val subIdx: Int?,
)

/** Construye claves estables para pasar las preferencias de una serie a libmpv o ExoPlayer. */
object DragonTrackPreferenceHelper {
    fun audioKey(serie: DragonTorrentItem): String? =
        serie.audioIdx?.takeIf { it >= 0 }?.let { TrackPreferenceHelper.codificar(null, null, it.toString()) }

    fun subKey(serie: DragonTorrentItem): String? =
        when {
            serie.subIdx == null -> null
            serie.subIdx < 0 -> TrackPreferenceHelper.SUB_DISABLED
            else -> TrackPreferenceHelper.codificar(null, null, serie.subIdx.toString())
        }

    /** Actualiza únicamente los IDs recibidos y conserva preferencias previas si no hubo selección. */
    fun aplicarResultado(
        audioActual: Int?,
        subActual: Int?,
        audioKey: String?,
        subKey: String?,
    ): DragonTrackPreferenceIds {
        val audioNuevo =
            TrackPreferenceHelper.extraerId(audioKey)
                ?.toIntOrNull()
                ?.takeIf { it >= 0 }
                ?: audioActual
        val subNuevo =
            when {
                TrackPreferenceHelper.esDesactivado(subKey) -> -1
                else ->
                    TrackPreferenceHelper.extraerId(subKey)
                        ?.toIntOrNull()
                        ?.takeIf { it >= 0 }
                        ?: subActual
            }
        return DragonTrackPreferenceIds(audioIdx = audioNuevo, subIdx = subNuevo)
    }
}
