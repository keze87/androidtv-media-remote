/**
 * BrowserDirectoryHelper.kt — Helpers de breadcrumbs, subtítulos y errores de directorio Dufs.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Breadcrumb
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.media.ExternalSubtitle
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.network.UrlAuthHelper

internal object BrowserDirectoryHelper {
    fun construirBreadcrumbs(
        urlBase: String,
        urlActual: String,
    ): List<Breadcrumb> {
        val baseNorm = UrlAuthHelper.normalizarUrlDirectorio(urlBase)
        val actualNorm = UrlAuthHelper.normalizarUrlDirectorio(urlActual)
        val lista = mutableListOf(Breadcrumb("Costa Principal", baseNorm))
        if (UrlAuthHelper.esDescendienteOIgual(baseNorm, actualNorm) && actualNorm != baseNorm) {
            val rel = UrlAuthHelper.obtenerRutaRelativa(baseNorm, actualNorm).trim('/')
            if (rel.isNotEmpty()) {
                var acumuladaUrl = baseNorm
                for (segmento in rel.split('/').filter { it.isNotEmpty() }) {
                    val siguiente = UrlAuthHelper.unirSegmentoServidor(acumuladaUrl, segmento, esDirectorio = true) ?: break
                    acumuladaUrl = siguiente
                    lista += Breadcrumb(segmento, acumuladaUrl)
                }
            }
        }
        return lista
    }

    fun subtitulosPara(
        item: BrowserItem,
        urlActual: String,
        rutasCrudas: List<DufsPathItem>,
    ): List<ExternalSubtitle> {
        if (item.tipo != MediaKind.VIDEO && item.tipo != MediaKind.AUDIO) return emptyList()
        if (urlActual.isBlank()) return emptyList()
        return MediaClassifier.buscarSubtitulosParaVideo(item.nombre, urlActual, rutasCrudas)
    }

    fun subtitulosCarpetaActual(
        urlActual: String,
        rutasCrudas: List<DufsPathItem>,
    ): List<ExternalSubtitle> {
        if (urlActual.isBlank()) return emptyList()
        return rutasCrudas
            .filter { it.pathType != "Dir" && it.pathType != "SymlinkDir" && MediaClassifier.esSubtituloExterno(it.name) }
            .mapNotNull { sub ->
                val urlSub = UrlAuthHelper.unirSegmentoServidor(urlActual, sub.name) ?: return@mapNotNull null
                ExternalSubtitle(
                    nombre = sub.name,
                    url = urlSub,
                    coincideNombre = false,
                )
            }
    }

    fun formatearErrorDirectorio(
        resultado: DirectoryResult.Error,
        fallosPrevios: Int,
        maxFallos: Int,
    ): Pair<Int, String> {
        val nuevosFallos = fallosPrevios + 1
        val msg =
            if (nuevosFallos >= maxFallos) {
                "🚨 El servidor capotó de lo lindo ($nuevosFallos intentos fallidos)."
            } else {
                "${resultado.mensaje} (Intento $nuevosFallos/$maxFallos)"
            }
        return nuevosFallos to msg
    }
}
