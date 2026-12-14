/**
 * CarpinchoPingPongTextTest.kt — Tests unitarios para el cálculo de marquesina ida y vuelta.
 *
 * Verifica detección de desborde, centrado estático cuando el texto entra, duración proporcional
 * de desplazamiento y cálculo de offset X en ciclos de ida y vuelta tipo radio clásica.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest --tests "ar.carpincho.plaympv.core.ui.CarpinchoPingPongTextTest"`.
 */
package ar.carpincho.plaympv.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarpinchoPingPongTextTest {
    @Test
    fun `calcularDesbordePx ignora diferencias minimas y calcula sobrante real`() {
        assertEquals(0, PingPongMarqueeMath.calcularDesbordePx(anchoContenidoPx = 300, anchoContenedorPx = 400))
        assertEquals(0, PingPongMarqueeMath.calcularDesbordePx(anchoContenidoPx = 402, anchoContenedorPx = 400))
        assertEquals(0, PingPongMarqueeMath.calcularDesbordePx(anchoContenidoPx = 400, anchoContenedorPx = 0))
        assertEquals(120, PingPongMarqueeMath.calcularDesbordePx(anchoContenidoPx = 520, anchoContenedorPx = 400))
    }

    @Test
    fun `debeAnimar solo activa marquesina cuando el titulo excede el ancho`() {
        assertFalse(PingPongMarqueeMath.debeAnimar(anchoContenidoPx = 320, anchoContenedorPx = 400))
        assertFalse(PingPongMarqueeMath.debeAnimar(anchoContenidoPx = 401, anchoContenedorPx = 400))
        assertTrue(PingPongMarqueeMath.debeAnimar(anchoContenidoPx = 480, anchoContenedorPx = 400))
    }

    @Test
    fun `calcularDuracionScrollMs escala linealmente con piso minimo`() {
        assertEquals(0, PingPongMarqueeMath.calcularDuracionScrollMs(desbordePx = 0, velocidadPxPorSeg = 72f))
        assertEquals(0, PingPongMarqueeMath.calcularDuracionScrollMs(desbordePx = 100, velocidadPxPorSeg = 0f))
        assertEquals(
            PingPongMarqueeMath.MIN_SCROLL_DURATION_MS,
            PingPongMarqueeMath.calcularDuracionScrollMs(desbordePx = 10, velocidadPxPorSeg = 100f),
        )
        assertEquals(
            2000,
            PingPongMarqueeMath.calcularDuracionScrollMs(desbordePx = 144, velocidadPxPorSeg = 72f),
        )
    }

    @Test
    fun `calcularOffsetX centra o alinea al inicio si entra y acota el vaiven al desborde`() {
        // Entra en el contenedor: centrado o alineado a izquierda según parámetro
        assertEquals(
            50,
            PingPongMarqueeMath.calcularOffsetX(
                anchoContenidoPx = 300,
                anchoContenedorPx = 400,
                desplazamientoPx = 40f,
                centrarSiEntra = true,
            ),
        )
        assertEquals(
            0,
            PingPongMarqueeMath.calcularOffsetX(
                anchoContenidoPx = 300,
                anchoContenedorPx = 400,
                desplazamientoPx = 40f,
                centrarSiEntra = false,
            ),
        )

        // Desborda 120px: arranca en 0, llega a -120 y vuelve sin pasarse
        assertEquals(
            0,
            PingPongMarqueeMath.calcularOffsetX(
                anchoContenidoPx = 520,
                anchoContenedorPx = 400,
                desplazamientoPx = -15f,
            ),
        )
        assertEquals(
            -60,
            PingPongMarqueeMath.calcularOffsetX(
                anchoContenidoPx = 520,
                anchoContenedorPx = 400,
                desplazamientoPx = 60f,
            ),
        )
        assertEquals(
            -120,
            PingPongMarqueeMath.calcularOffsetX(
                anchoContenidoPx = 520,
                anchoContenedorPx = 400,
                desplazamientoPx = 999f,
            ),
        )
    }
}
