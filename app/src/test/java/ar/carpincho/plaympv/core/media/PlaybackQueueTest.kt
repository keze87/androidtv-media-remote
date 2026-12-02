/**
 * PlaybackQueueTest.kt — Tests unitarios para construcción de colas de reproducción (Autoplay y Shuffle).
 *
 * Verifica orden secuencial de carpeta, mezcla manteniendo el ítem seleccionado al inicio,
 * exclusión de carpetas e imágenes, modo archivo único y reordenamiento de shuffle en caliente.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlaybackQueueTest {
    private val items =
        listOf(
            BrowserItem("Carpeta", MediaKind.DIRECTORY, "http://h/Carpeta/"),
            BrowserItem("ep01.mkv", MediaKind.VIDEO, "http://h/ep01.mkv"),
            BrowserItem("ep02.mkv", MediaKind.VIDEO, "http://h/ep02.mkv"),
            BrowserItem("portada.jpg", MediaKind.IMAGE, "http://h/portada.jpg"),
            BrowserItem("ost.flac", MediaKind.AUDIO, "http://h/ost.flac"),
        )

    @Test
    fun `construirCola arma lista ordenada omitiendo carpetas e imagenes`() {
        val cola =
            PlaybackQueueBuilder.construirCola(
                items = items,
                itemInicial = items[2],
                autoplay = true,
                shuffle = false,
            )
        assertEquals(listOf("ep01.mkv", "ep02.mkv", "ost.flac"), cola.entries.map { it.nombre })
        assertEquals(1, cola.startIndex)
        assertEquals(2, PlaybackQueueBuilder.siguienteIndice(cola.startIndex, cola.entries.size))
        assertEquals(0, PlaybackQueueBuilder.anteriorIndice(cola.startIndex, cola.entries.size))
        assertNull(PlaybackQueueBuilder.siguienteIndice(2, cola.entries.size))
        assertNull(PlaybackQueueBuilder.anteriorIndice(0, cola.entries.size))
    }

    @Test
    fun `construirCola con shuffle deja el item inicial primero y mezcla el resto`() {
        val cola =
            PlaybackQueueBuilder.construirCola(
                items = items,
                itemInicial = items[2],
                autoplay = true,
                shuffle = true,
                random = Random(42),
            )
        assertEquals(3, cola.entries.size)
        assertEquals(0, cola.startIndex)
        assertEquals("ep02.mkv", cola.entries.first().nombre)
        assertTrue(cola.entries.map { it.nombre }.toSet() == setOf("ep01.mkv", "ep02.mkv", "ost.flac"))
    }

    @Test
    fun `autoplay desactivado devuelve cola de un solo elemento y las imagenes arman cola solo de imagenes`() {
        val sinAutoplay = PlaybackQueueBuilder.construirCola(items, items[1], autoplay = false, shuffle = true)
        assertEquals(listOf("ep01.mkv"), sinAutoplay.entries.map { it.nombre })
        assertEquals(0, sinAutoplay.startIndex)

        val conMasImagenes = items + BrowserItem("otra.png", MediaKind.IMAGE, "http://h/otra.png")
        val colaImagenes = PlaybackQueueBuilder.construirCola(conMasImagenes, items[3], autoplay = true, shuffle = false)
        assertEquals(listOf("portada.jpg", "otra.png"), colaImagenes.entries.map { it.nombre })
        assertEquals(0, colaImagenes.startIndex)
    }

    @Test
    fun `reordenarConShuffle conserva pista actual al activar y restaura orden al desactivar`() {
        val original =
            listOf(
                QueueEntry("http://h/1.mkv", "1.mkv", MediaKind.VIDEO),
                QueueEntry("http://h/2.mkv", "2.mkv", MediaKind.VIDEO),
                QueueEntry("http://h/3.mkv", "3.mkv", MediaKind.VIDEO),
            )
        val mezclada =
            PlaybackQueueBuilder.reordenarConShuffle(
                entries = original,
                currentIndex = 1,
                activarShuffle = true,
                ordenOriginal = original,
                random = Random(7),
            )
        assertEquals(0, mezclada.startIndex)
        assertEquals("2.mkv", mezclada.entries[0].nombre)

        val restaurada =
            PlaybackQueueBuilder.reordenarConShuffle(
                entries = mezclada.entries,
                currentIndex = 0,
                activarShuffle = false,
                ordenOriginal = original,
            )
        assertEquals(listOf("1.mkv", "2.mkv", "3.mkv"), restaurada.entries.map { it.nombre })
        assertEquals(1, restaurada.startIndex)
    }
}
