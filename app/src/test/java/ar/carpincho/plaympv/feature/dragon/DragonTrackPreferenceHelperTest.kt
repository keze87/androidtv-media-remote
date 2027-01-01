/**
 * DragonTrackPreferenceHelperTest.kt — Pruebas para persistir preferencias de pistas a nivel de serie.
 *
 * Verifica la conversión entre los IDs que Dr@gón almacena en cada serie y las claves que consume el reproductor.
 * Uso: ejecutar con `./gradlew testDebugUnitTest --tests "ar.carpincho.plaympv.feature.dragon.DragonTrackPreferenceHelperTest"`.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.media.TrackPreferenceHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DragonTrackPreferenceHelperTest {
    @Test
    fun `convierte los ids de la serie en claves iniciales del reproductor`() {
        val serie = DragonTorrentItem(md5 = "serie-1", title = "Serie", audioIdx = 7, subIdx = 3)

        assertEquals("id=7", DragonTrackPreferenceHelper.audioKey(serie))
        assertEquals("id=3", DragonTrackPreferenceHelper.subKey(serie))
    }

    @Test
    fun `representa subtitulos desactivados sin asociar la preferencia a un episodio`() {
        val serie = DragonTorrentItem(md5 = "serie-1", title = "Serie", audioIdx = null, subIdx = -1)

        assertNull(DragonTrackPreferenceHelper.audioKey(serie))
        assertEquals(TrackPreferenceHelper.SUB_DISABLED, DragonTrackPreferenceHelper.subKey(serie))
    }

    @Test
    fun `actualiza solo las pistas recibidas y conserva las preferencias anteriores`() {
        val resultado =
            DragonTrackPreferenceHelper.aplicarResultado(
                audioActual = 7,
                subActual = 3,
                audioKey = null,
                subKey = TrackPreferenceHelper.SUB_DISABLED,
            )

        assertEquals(7, resultado.audioIdx)
        assertEquals(-1, resultado.subIdx)
    }
}
