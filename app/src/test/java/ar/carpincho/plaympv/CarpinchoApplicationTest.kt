package ar.carpincho.plaympv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarpinchoApplicationTest {
    @Test
    fun `esProcesoPrincipal devuelve true solo cuando processName coincide con packageName`() {
        assertTrue(CarpinchoApplication.esProcesoPrincipal("ar.carpincho.plaympv", "ar.carpincho.plaympv"))
        assertFalse(CarpinchoApplication.esProcesoPrincipal("ar.carpincho.plaympv:player", "ar.carpincho.plaympv"))
        assertFalse(CarpinchoApplication.esProcesoPrincipal(null, "ar.carpincho.plaympv"))
        assertFalse(CarpinchoApplication.esProcesoPrincipal("", "ar.carpincho.plaympv"))
    }
}
