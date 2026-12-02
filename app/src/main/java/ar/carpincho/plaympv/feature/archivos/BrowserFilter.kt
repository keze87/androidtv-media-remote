/**
 * BrowserFilter.kt — Filtrado por tipo multimedia y búsqueda insensible a tildes/mayúsculas.
 *
 * Uso: invocar `BrowserFilter.filtrarItems(items, query, filtroTipo)` desde `AppUiState`.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.MediaFilter
import ar.carpincho.plaympv.core.media.MediaKind
import java.text.Normalizer
import java.util.Locale

object BrowserFilter {
    private val REGEX_DIACRITICOS = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun normalizarTextoBusqueda(texto: String): String {
        val nfd = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
        return REGEX_DIACRITICOS.replace(nfd, "").lowercase(Locale.ROOT)
    }

    fun filtrarItems(
        items: List<BrowserItem>,
        query: String,
        filtroTipo: MediaFilter,
    ): List<BrowserItem> {
        val filtradosPorTipo =
            when (filtroTipo) {
                MediaFilter.ALL -> items
                MediaFilter.VIDEO -> items.filter { it.tipo == MediaKind.VIDEO }
                MediaFilter.AUDIO -> items.filter { it.tipo == MediaKind.AUDIO }
                MediaFilter.IMAGE -> items.filter { it.tipo == MediaKind.IMAGE }
                MediaFilter.DIRECTORY -> items.filter { it.tipo == MediaKind.DIRECTORY }
            }
        val queryNorm = normalizarTextoBusqueda(query)
        if (queryNorm.isEmpty()) return filtradosPorTipo
        return filtradosPorTipo.filter { normalizarTextoBusqueda(it.nombre).contains(queryNorm) }
    }
}
