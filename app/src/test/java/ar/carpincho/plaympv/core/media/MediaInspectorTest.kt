/**
 * MediaInspectorTest.kt — Tests unitarios para el inspector técnico de medios y caché Base64.
 *
 * Verifica mapeo de códecs MIME a nombres legibles, formateo de duración/resolución y
 * codificación/decodificación Base64 para archivos en caché.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import ar.carpincho.plaympv.core.storage.CacheCodec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaInspectorTest {
    @Test
    fun `formatearDuracion convierte milisegundos a mm_ss o h_mm_ss`() {
        assertNull(MediaInspector.formatearDuracion(null))
        assertNull(MediaInspector.formatearDuracion(0L))
        assertEquals("01:35", MediaInspector.formatearDuracion(95_000L))
        assertEquals("1:02:05", MediaInspector.formatearDuracion(3_725_000L))
    }

    @Test
    fun `etiquetaCodec traduce MIME types comunes a nombres claros`() {
        assertEquals("H.264", MediaInspector.etiquetaCodec("video/avc"))
        assertEquals("HEVC", MediaInspector.etiquetaCodec("video/hevc"))
        assertEquals("VP9", MediaInspector.etiquetaCodec("video/x-vnd.on2.vp9"))
        assertEquals("AV1", MediaInspector.etiquetaCodec("video/av01"))
        assertEquals("AAC", MediaInspector.etiquetaCodec("audio/mp4a-latm"))
        assertEquals("MP3", MediaInspector.etiquetaCodec("audio/mpeg"))
        assertEquals("OPUS", MediaInspector.etiquetaCodec("audio/opus"))
        assertEquals("FLAC", MediaInspector.etiquetaCodec("audio/flac"))
        assertEquals("AC3", MediaInspector.etiquetaCodec("audio/ac3"))
        assertEquals("E-AC3", MediaInspector.etiquetaCodec("audio/eac3"))
    }

    @Test
    fun `construirChipsResumen arma etiquetas limpias para el Hero Preview`() {
        val info =
            MediaTechInfo(
                width = 1920,
                height = 1080,
                videoCodec = "HEVC",
                audioCodec = "AAC",
                durationMs = 2_535_000L, // 42:15
                audioTracks = 2,
                subtitleTracks = 1,
            )
        val chips = info.chipsResumen()
        assertEquals(listOf("1920×1080", "HEVC", "AAC", "42:15", "2 audio · 1 sub"), chips)
    }

    @Test
    fun `codificar y decodificar Base64 en cache conserva bytes exactos`() {
        val original = """{"width":1920,"height":1080}""".encodeToByteArray()
        val encoded = CacheCodec.encodeBytes(original)
        val decoded = CacheCodec.decodeBytes(encoded)
        assertArrayEquals(original, decoded)
        assertNull(CacheCodec.decodeBytes("!!!no-es-base64-valido!!!"))
    }
}
