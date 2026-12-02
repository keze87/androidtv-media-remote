/**
 * ThumbnailManagerTest.kt — Tests para cálculo de timestamp de miniaturas y detección de frame negro.
 *
 * Verifica que nunca se elija el frame 0 en videos largos y que la heurística de frame oscuro
 * detecte pantallas negras sin falsos positivos.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThumbnailManagerTest {
    @Test
    fun `calcularTimestampMicros evita el arranque negro usando 10 porciento acotado`() {
        // Video de 20 minutos (1_200_000 ms) -> topeado a 90s (90_000_000 us)
        assertEquals(90_000_000L, ThumbnailManager.calcularTimestampMicros(1_200_000L))

        // Video de 5 minutos (300_000 ms) -> 10% = 30s (30_000_000 us)
        assertEquals(30_000_000L, ThumbnailManager.calcularTimestampMicros(300_000L))

        // Video corto de 40s (40_000 ms) -> mínimo 15s (15_000_000 us)
        assertEquals(15_000_000L, ThumbnailManager.calcularTimestampMicros(40_000L))

        // Clip muy corto de 4s (4_000 ms) -> mitad del clip (2_000_000 us)
        assertEquals(2_000_000L, ThumbnailManager.calcularTimestampMicros(4_000L))

        // Duración desconocida (null o 0) -> fallback 15s
        assertEquals(15_000_000L, ThumbnailManager.calcularTimestampMicros(null))
        assertEquals(15_000_000L, ThumbnailManager.calcularTimestampMicros(0L))
    }

    @Test
    fun `esColorOscuro identifica correctamente frames negros frente a frames visibles`() {
        val negro = intArrayOf(0xFF000000.toInt(), 0xFF050505.toInt(), 0xFF020304.toInt())
        assertTrue(ThumbnailManager.sonPixelesOscuros(negro))

        val visible = intArrayOf(0xFF808080.toInt(), 0xFF306090.toInt(), 0xFFFAFAFA.toInt())
        assertFalse(ThumbnailManager.sonPixelesOscuros(visible))
    }

    @Test
    fun `delay de thumbnail es cero si esta en cache y 750ms si no`() {
        assertEquals(0L, ThumbnailManager.calcularDelayParaCache(enCache = true))
        assertEquals(750L, ThumbnailManager.calcularDelayParaCache(enCache = false))
    }
}
