/**
 * ExoStatsFormatterTest.kt — Tests unitarios para el formateador de floating stats de ExoPlayer.
 *
 * Verifica la traducción de colorTransfer (HDR10 PQ / HLG / SDR), formateo de bitrate
 * y cálculo seguro de buffer adelantado en segundos.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Test

class ExoStatsFormatterTest {
    @Test
    fun `formatea transferencia HDR PQ HLG y SDR correctamente`() {
        assertEquals("HDR10 (PQ)", ExoStatsFormatter.etiquetaColorTransfer(6))
        assertEquals("HLG", ExoStatsFormatter.etiquetaColorTransfer(7))
        assertEquals("SDR", ExoStatsFormatter.etiquetaColorTransfer(3))
        assertEquals("Auto", ExoStatsFormatter.etiquetaColorTransfer(-1))
    }

    @Test
    fun `formatea bitrate y buffer adelantado`() {
        assertEquals("24.5 Mbps", ExoStatsFormatter.formatearBitrate(24_500_000))
        assertEquals("850 kbps", ExoStatsFormatter.formatearBitrate(850_000))
        assertEquals("-", ExoStatsFormatter.formatearBitrate(-1))
        assertEquals("12s", ExoStatsFormatter.formatearBufferAdelante(22_500L, 10_000L))
        assertEquals("0s", ExoStatsFormatter.formatearBufferAdelante(5_000L, 10_000L))
    }
}
