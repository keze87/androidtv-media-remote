/**
 * TrackPreferenceHelperTest.kt — Tests unitarios para serialización y coincidencia de pistas.
 *
 * Verifica codificación estable de pistas de audio/subtítulos, detección del estado desactivado
 * y prioridad de coincidencia (id, título, idioma) entre libmpv y ExoPlayer.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest --tests "ar.carpincho.plaympv.core.media.TrackPreferenceHelperTest"`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackPreferenceHelperTest {
    @Test
    fun `codificar arma clave estable omitiendo campos vacios`() {
        assertEquals(
            "id=2|lang=spa|title=Latino",
            TrackPreferenceHelper.codificar(lang = "SPA", title = " Latino ", id = "2"),
        )
        assertEquals(
            "lang=eng",
            TrackPreferenceHelper.codificar(lang = "eng", title = "  ", id = null),
        )
        assertEquals(
            "",
            TrackPreferenceHelper.codificar(lang = "", title = null, id = ""),
        )
    }

    @Test
    fun `esDesactivado detecta solo el centinela off`() {
        assertTrue(TrackPreferenceHelper.esDesactivado(TrackPreferenceHelper.SUB_DISABLED))
        assertFalse(TrackPreferenceHelper.esDesactivado("lang=spa"))
        assertFalse(TrackPreferenceHelper.esDesactivado(null))
        assertFalse(TrackPreferenceHelper.esDesactivado(""))
    }

    @Test
    fun `extraerId recupera solo ids numericos o textuales de la clave guardada`() {
        assertEquals("17", TrackPreferenceHelper.extraerId("id=17|lang=spa|title=Latino"))
        assertEquals("0", TrackPreferenceHelper.extraerId("id=0"))
        assertNull(TrackPreferenceHelper.extraerId("lang=spa|title=Latino"))
        assertNull(TrackPreferenceHelper.extraerId(TrackPreferenceHelper.SUB_DISABLED))
        assertNull(TrackPreferenceHelper.extraerId("id=   "))
        assertNull(TrackPreferenceHelper.extraerId(null))
    }

    @Test
    fun `encontrarMejorIndice prioriza id luego titulo y luego idioma`() {
        val pistas =
            listOf(
                TrackPreferenceCandidate(id = "1", lang = "eng", title = "English"),
                TrackPreferenceCandidate(id = "2", lang = "spa", title = "Spanish Forced"),
                TrackPreferenceCandidate(id = "3", lang = "spa", title = "Spanish Full"),
            )

        assertEquals(
            2,
            TrackPreferenceHelper.encontrarMejorIndice("id=3|lang=spa|title=Spanish Full", pistas),
        )
        // Si cambia el id (ej. otro motor), cae a título
        assertEquals(
            2,
            TrackPreferenceHelper.encontrarMejorIndice("id=9|lang=spa|title=Spanish Full", pistas),
        )
        // Si no coincide título ni id, cae a idioma
        assertEquals(
            1,
            TrackPreferenceHelper.encontrarMejorIndice("lang=spa", pistas),
        )
        // Si el usuario apagó subtítulos o no hay match, devuelve null
        assertNull(TrackPreferenceHelper.encontrarMejorIndice(TrackPreferenceHelper.SUB_DISABLED, pistas))
        assertNull(TrackPreferenceHelper.encontrarMejorIndice("lang=jpn", pistas))
        assertNull(TrackPreferenceHelper.encontrarMejorIndice(null, pistas))
    }
}
