/**
 * ServiceDiscoveryHelper.kt — Generador unificado de candidatos HTTP para servicios de la Suite Carpincha.
 *
 * Prioriza el último servidor seleccionado, aplica el puerto configurable de cada servicio (o un
 * puerto explícito en tests/overrides) y deduplica pares host/respaldo sin repetir código entre
 * Links, Dr@gón y La Rockola.
 *
 * Uso: invocado por `YouTubeEmbedHelper`, `DragonUrlHelper` y `RockolaUrlHelper`.
 */
package ar.carpincho.plaympv.core.discovery

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import java.util.Locale

object ServiceDiscoveryHelper {
    fun construirCandidatos(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int,
        puertoSolicitado: Int,
        puertoDeServidor: (ServidorConfig) -> Int,
    ): List<Pair<String, String>> {
        if (servidores.isEmpty()) return emptyList()
        val ordenados =
            if (ultimoServidorId != null) {
                servidores.sortedByDescending { it.id == ultimoServidorId }
            } else {
                servidores
            }
        val vistos = mutableSetOf<String>()
        val resultado = mutableListOf<Pair<String, String>>()
        for (srv in ordenados) {
            val puertoSrv =
                if (puertoSolicitado != puertoDefault) {
                    puertoSolicitado
                } else {
                    puertoDeServidor(srv).takeIf { it in 1..65535 } ?: puertoSolicitado
                }
            listOf(srv.host, srv.respaldo).forEach { raw ->
                val host = UrlAuthHelper.extraerHostSinPuerto(raw) ?: return@forEach
                val base = "http://$host:$puertoSrv/"
                if (vistos.add(base.lowercase(Locale.ROOT))) {
                    resultado += srv.alias to base
                }
            }
        }
        return resultado
    }
}
