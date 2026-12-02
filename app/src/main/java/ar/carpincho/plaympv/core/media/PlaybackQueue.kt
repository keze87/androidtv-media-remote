/**
 * PlaybackQueue.kt — Constructor y utilidades de lista de reproducción (Autoplay y Shuffle).
 *
 * Arma colas ordenadas o mezcladas a partir de los ítems visibles de la carpeta actual
 * (incluyendo solo video y audio) y soporta activar/desactivar shuffle en caliente durante
 * la reproducción sin interrumpir el archivo en curso.
 *
 * Uso: invocar `PlaybackQueueBuilder.construirCola(...)` desde `BrowserViewModel`.
 */
package ar.carpincho.plaympv.core.media

import kotlin.random.Random

data class QueueEntry(
    val url: String,
    val nombre: String,
    val tipo: MediaKind,
)

data class BuiltQueue(
    val entries: List<QueueEntry>,
    val startIndex: Int,
)

object PlaybackQueueBuilder {
    fun construirCola(
        items: List<BrowserItem>,
        itemInicial: BrowserItem,
        autoplay: Boolean,
        shuffle: Boolean,
        random: Random = Random.Default,
    ): BuiltQueue {
        val entradaInicial =
            QueueEntry(
                url = itemInicial.url,
                nombre = itemInicial.nombre,
                tipo = itemInicial.tipo,
            )
        if (!autoplay || itemInicial.tipo == MediaKind.DIRECTORY) {
            return BuiltQueue(entries = listOf(entradaInicial), startIndex = 0)
        }

        val tiposPermitidos =
            if (itemInicial.tipo == MediaKind.IMAGE) {
                setOf(MediaKind.IMAGE)
            } else {
                setOf(MediaKind.VIDEO, MediaKind.AUDIO)
            }

        val reproducibles =
            items
                .filter { it.tipo in tiposPermitidos }
                .map { QueueEntry(url = it.url, nombre = it.nombre, tipo = it.tipo) }
                .toMutableList()

        if (reproducibles.none { it.url == entradaInicial.url }) {
            reproducibles.add(0, entradaInicial)
        }

        if (!shuffle) {
            val idx = reproducibles.indexOfFirst { it.url == entradaInicial.url }.coerceAtLeast(0)
            return BuiltQueue(entries = reproducibles, startIndex = idx)
        }

        val restantes = reproducibles.filterNot { it.url == entradaInicial.url }.toMutableList()
        restantes.shuffle(random)
        return BuiltQueue(
            entries = listOf(entradaInicial) + restantes,
            startIndex = 0,
        )
    }

    fun siguienteIndice(
        currentIndex: Int,
        size: Int,
    ): Int? = if (currentIndex >= 0 && currentIndex + 1 < size) currentIndex + 1 else null

    fun anteriorIndice(
        currentIndex: Int,
        size: Int,
    ): Int? = if (currentIndex > 0 && size > 0) currentIndex - 1 else null

    fun reordenarConShuffle(
        entries: List<QueueEntry>,
        currentIndex: Int,
        activarShuffle: Boolean,
        ordenOriginal: List<QueueEntry>,
        random: Random = Random.Default,
    ): BuiltQueue {
        if (entries.isEmpty()) return BuiltQueue(emptyList(), 0)
        val actual = entries.getOrNull(currentIndex) ?: entries.first()
        if (activarShuffle) {
            val restantes = entries.filterNot { it.url == actual.url }.toMutableList()
            restantes.shuffle(random)
            return BuiltQueue(entries = listOf(actual) + restantes, startIndex = 0)
        }
        val base = ordenOriginal.ifEmpty { entries }
        val idx = base.indexOfFirst { it.url == actual.url }.coerceAtLeast(0)
        return BuiltQueue(entries = base, startIndex = idx)
    }
}
