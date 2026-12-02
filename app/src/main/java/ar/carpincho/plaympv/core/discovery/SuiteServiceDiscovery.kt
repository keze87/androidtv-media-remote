/**
 * SuiteServiceDiscovery.kt — Contrato desacoplado de descubrimiento de servicios Carpincho.
 *
 * Permite que `BrowserViewModel` (`feature/archivos`) consulte si Dr@gón, Links o La Rockola
 * están activos en el host conectado sin acoplarse a los clientes de otros features.
 *
 * Uso: implementado en `AppContainer` e inyectado como `SuiteServiceProber`.
 */
package ar.carpincho.plaympv.core.discovery

import ar.carpincho.plaympv.core.media.ServidorConfig

data class ServiciosDisponibles(
    val linksApiBase: String? = null,
    val dragonApiBase: String? = null,
    val rockolaApiBase: String? = null,
    val aliasSugerido: String? = null,
) {
    val hayAlguno: Boolean
        get() = linksApiBase != null || dragonApiBase != null || rockolaApiBase != null
}

fun interface SuiteServiceProber {
    suspend fun descubrirEnHost(
        host: String?,
        alias: String,
        servidor: ServidorConfig?,
    ): ServiciosDisponibles
}
