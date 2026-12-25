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

    @Test
    fun `guarda y actualiza preferencias de audio y subtitulos al volver del reproductor`() {
        val conPistas =
            PlaybackProgressPolicy.resolverNuevoProgreso(
                posSeg = 90L,
                durSeg = 600L,
                previo = null,
                nombre = "peli.mkv",
                urlBase = "http://host/",
                ahoraMs = 10_000L,
                audioTrackKey = "id=2|lang=jpn|title=Japanese",
                subTrackKey = "id=3|lang=spa|title=Latino",
            )
        assertEquals("id=2|lang=jpn|title=Japanese", conPistas?.audioTrackKey)
        assertEquals("id=3|lang=spa|title=Latino", conPistas?.subTrackKey)

        // Si el reproductor no manda nuevas pistas, conserva las previas
        val conservadas =
            PlaybackProgressPolicy.resolverNuevoProgreso(
                posSeg = 150L,
                durSeg = 600L,
                previo = conPistas,
                nombre = "peli.mkv",
                urlBase = "http://host/",
                ahoraMs = 20_000L,
                audioTrackKey = null,
                subTrackKey = null,
            )
        assertEquals("id=2|lang=jpn|title=Japanese", conservadas?.audioTrackKey)
        assertEquals("id=3|lang=spa|title=Latino", conservadas?.subTrackKey)

        // Si el usuario desactiva subtítulos ("off") antes de los 5s, actualiza la preferencia sin perder la posición previa
        val subOff =
            PlaybackProgressPolicy.resolverNuevoProgreso(
                posSeg = 2L,
                durSeg = 600L,
                previo = conservadas,
                nombre = "peli.mkv",
                urlBase = "http://host/",
                ahoraMs = 25_000L,
                audioTrackKey = null,
                subTrackKey = TrackPreferenceHelper.SUB_DISABLED,
            )
        assertEquals(150L, subOff?.posSeg)
        assertEquals("id=2|lang=jpn|title=Japanese", subOff?.audioTrackKey)
        assertEquals(TrackPreferenceHelper.SUB_DISABLED, subOff?.subTrackKey)
    }
}
