/**
 * BrowserFilterTest.kt — Tests para filtros por tipo multimedia y búsqueda sin tildes.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.MediaFilter
import ar.carpincho.plaympv.core.media.MediaKind
import org.junit.Assert.assertEquals
import org.junit.Test

class BrowserFilterTest {
    private val items =
        listOf(
            BrowserItem("Documentales", MediaKind.DIRECTORY, "http://h/Documentales/"),
            BrowserItem("Canción del Carpincho.mp3", MediaKind.AUDIO, "http://h/c.mp3"),
            BrowserItem("Película Épica.mkv", MediaKind.VIDEO, "http://h/p.mkv"),
            BrowserItem("Foto Río.jpg", MediaKind.IMAGE, "http://h/f.jpg"),
        )

    @Test
    fun `filtra ignorando tildes mayusculas y combinando con tipo multimedia`() {
        val porTexto = BrowserFilter.filtrarItems(items, "cancion", MediaFilter.ALL)
        assertEquals(listOf("Canción del Carpincho.mp3"), porTexto.map { it.nombre })

        val porTipoYTexto = BrowserFilter.filtrarItems(items, "epica", MediaFilter.VIDEO)
        assertEquals(listOf("Película Épica.mkv"), porTipoYTexto.map { it.nombre })

        val sinCoincidencia = BrowserFilter.filtrarItems(items, "epica", MediaFilter.AUDIO)
        assertEquals(emptyList<BrowserItem>(), sinCoincidencia)

        val soloCarpetas = BrowserFilter.filtrarItems(items, "", MediaFilter.DIRECTORY)
        assertEquals(listOf("Documentales"), soloCarpetas.map { it.nombre })
    }
}
