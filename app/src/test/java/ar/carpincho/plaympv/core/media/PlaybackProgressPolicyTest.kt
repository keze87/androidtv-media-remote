/**
 * PlaybackProgressPolicyTest.kt — Tests unitarios para reglas de progreso y reanudación.
 *
 * Verifica umbrales de 5 segundos mínimos, 30 segundos de duración mínima, 95% de cierre
 * y preservación de progreso previo cuando el reproductor devuelve datos incompletos.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackProgressPolicyTest {
    @Test
    fun `preserva progreso previo cuando duracion o posicion son invalidas`() {
        val previo = VideoProgress(posSeg = 120L, durSeg = 600L, nombre = "peli.mkv")

        assertEquals(
            previo,
            PlaybackProgressPolicy.resolverNuevoProgreso(null, 600L, previo, "peli.mkv", "http://host/", 1000L),
        )
        assertEquals(
            previo,
            PlaybackProgressPolicy.resolverNuevoProgreso(50L, 0L, previo, "peli.mkv", "http://host/", 1000L),
        )
        assertEquals(
            previo,
            PlaybackProgressPolicy.resolverNuevoProgreso(-5L, 600L, previo, "peli.mkv", "http://host/", 1000L),
        )
        assertEquals(
            previo,
            PlaybackProgressPolicy.resolverNuevoProgreso(2L, 600L, previo, "peli.mkv", "http://host/", 1000L),
        )
    }

    @Test
    fun `limpia progreso en videos cortos o completados y guarda el intermedio`() {
        // Video muy corto (<30s) no guarda progreso
        assertNull(
            PlaybackProgressPolicy.resolverNuevoProgreso(10L, 20L, null, "clip.mp4", "http://host/", 1000L),
        )

        // Progreso intermedio normal
        val guardado = PlaybackProgressPolicy.resolverNuevoProgreso(120L, 240L, null, "peli.mkv", "http://host/", 5000L)
        assertEquals(VideoProgress(120L, 240L, "peli.mkv", "http://host/", 5000L), guardado)
        assertTrue(PlaybackProgressPolicy.esReanudable(guardado))

        // Posición mayor a la duración se acota y supera 95% -> limpia
        assertNull(
            PlaybackProgressPolicy.resolverNuevoProgreso(300L, 240L, guardado, "peli.mkv", "http://host/", 6000L),
        )
        assertFalse(PlaybackProgressPolicy.esReanudable(VideoProgress(230L, 240L)))
    }
}
