/**
 * PlayerEdgeCasesTest.kt — Pruebas de borde para colas, fallback de códecs y resultado entre procesos.
 */
package ar.carpincho.plaympv.player

import androidx.media3.common.PlaybackException
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlaybackQueueBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlayerEdgeCasesTest {
    @Test
    fun `ExoFallbackPolicy detecta errores de codec o contenedor y descarta errores de red`() {
        assertTrue(ExoFallbackPolicy.esErrorDeCodec(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(ExoFallbackPolicy.esErrorDeCodec(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED))
        assertTrue(ExoFallbackPolicy.esErrorDeCodec(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertFalse(ExoFallbackPolicy.esErrorDeCodec(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertFalse(ExoFallbackPolicy.esErrorDeCodec(PlaybackException.ERROR_CODE_TIMEOUT))
    }

    @Test
    fun `PlaybackQueueBuilder y PlayerQueueParser manejan cola vacia, elemento unico y shuffle`() {
        val item1 = BrowserItem("a.mkv", MediaKind.VIDEO, "http://nas/a.mkv")
        val item2 = BrowserItem("b.mkv", MediaKind.VIDEO, "http://nas/b.mkv")
        val item3 = BrowserItem("c.mkv", MediaKind.VIDEO, "http://nas/c.mkv")

        // Cola vacía -> fallback seguro al item inicial
        val vacia =
            PlaybackQueueBuilder.construirCola(
                items = emptyList(),
                itemInicial = item1,
                autoplay = true,
                shuffle = false,
            )
        assertEquals(1, vacia.entries.size)
        assertEquals(0, vacia.startIndex)

        // Shuffle mantiene el item inicial en índice 0 y reordena sin perder elementos
        val mezclada =
            PlaybackQueueBuilder.construirCola(
                items = listOf(item1, item2, item3),
                itemInicial = item2,
                autoplay = true,
                shuffle = true,
                random = Random(42),
            )
        assertEquals(3, mezclada.entries.size)
        assertEquals(0, mezclada.startIndex)
        assertEquals("http://nas/b.mkv", mezclada.entries.first().url)

        // Restauración tras muerte de proceso conserva índice guardado
        val parsed =
            PlayerQueueParser.parsearCola(
                fallbackUrl = "http://nas/a.mkv",
                fallbackCleanUrl = "http://nas/a.mkv",
                fallbackTitle = "a.mkv",
                queuePlayUrls = mezclada.entries.map { it.url },
                queueCleanUrls = mezclada.entries.map { it.url },
                queueNames = mezclada.entries.map { it.nombre },
                savedIndex = 2,
                intentIndex = 0,
            )
        assertEquals(2, parsed.startIndex)
    }
}
