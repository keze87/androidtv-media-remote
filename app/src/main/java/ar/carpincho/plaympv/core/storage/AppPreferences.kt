/**
 * PreferencesRepository.kt — Contrato de persistencia local de El Quincho del Carpincho.
 *
 * Define la interfaz `AppPreferences` implementada por `DataStoreAppPreferences` (sobre
 * Jetpack DataStore + Android Keystore) y por fakes en tests unitarios.
 */
package ar.carpincho.plaympv.core.storage

import ar.carpincho.plaympv.core.media.LastState
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.media.VideoProgress

interface AppPreferences {
    fun estaInicializado(): Boolean = true

    suspend fun awaitInicializacion() {}

    fun cargarEstado(): LastState?

    fun guardarEstado(estado: LastState)

    fun cargarServidores(): List<ServidorConfig>

    fun guardarServidores(lista: List<ServidorConfig>): Boolean

    fun cargarUltimoServidorId(): String? = null

    fun guardarUltimoServidorId(id: String?) {}

    fun mostrarOcultos(): Boolean

    fun setMostrarOcultos(valor: Boolean)

    fun modoOrdenDefault(): SortMode

    fun setModoOrdenDefault(modo: SortMode)

    fun cargarReproduccionPendiente(): String?

    fun guardarReproduccionPendiente(url: String?)

    fun cargarPlayerSettings(): PlayerSettings

    fun guardarPlayerSettings(settings: PlayerSettings)

    fun cargarTodosProgresos(): Map<String, VideoProgress>

    fun guardarProgresoVideo(
        urlLimpia: String,
        progreso: VideoProgress?,
    )
}
