/**
 * CarpinchoNavHelperTest.kt — Tests unitarios para metadatos de navegación y proporciones de ventana.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest --tests "ar.carpincho.plaympv.core.ui.CarpinchoNavHelperTest"`.
 */
package ar.carpincho.plaympv.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarpinchoNavHelperTest {
    @Test
    fun `descripcionServidor usa alias cuando existe o fallback generico`() {
        assertEquals("Cambiar servidor (Quincho TV)", CarpinchoNavHelper.descripcionServidor("Quincho TV"))
        assertEquals("Cambiar servidor", CarpinchoNavHelper.descripcionServidor("   "))
    }

    @Test
    fun `etiquetaSeccion devuelve nombres legibles para accesibilidad`() {
        assertEquals("Archivos", CarpinchoNavHelper.etiquetaSeccion(AppSection.FILES))
        assertEquals("Dr@gón", CarpinchoNavHelper.etiquetaSeccion(AppSection.DRAGON))
        assertEquals("Links", CarpinchoNavHelper.etiquetaSeccion(AppSection.LINKS))
        assertEquals("Rockola", CarpinchoNavHelper.etiquetaSeccion(AppSection.ROCKOLA))
    }

    @Test
    fun `mostrarControlesPlaybackEnBarra oculta toggles secundarios solo en ventanas muy angostas`() {
        assertTrue(CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(maxWidthDp = 1280f, reproduciblesCount = 5))
        assertFalse(CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(maxWidthDp = 420f, reproduciblesCount = 5))
        assertFalse(CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(maxWidthDp = 1280f, reproduciblesCount = 1))
    }

    @Test
    fun `proporciones split-view son consistentes entre secciones`() {
        assertEquals(0.57f, CarpinchoNavHelper.SPLIT_LIST_WEIGHT, 0.001f)
        assertEquals(0.43f, CarpinchoNavHelper.SPLIT_HERO_WEIGHT, 0.001f)
    }
}
