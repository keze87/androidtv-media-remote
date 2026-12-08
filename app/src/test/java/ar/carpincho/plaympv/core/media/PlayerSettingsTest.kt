/**
 * PlayerSettingsTest.kt — Tests unitarios para configuración de reproducción y subtítulos.
 *
 * Verifica valores por defecto, retrocompatibilidad al deserializar JSON previo sin campos
 * de subtítulos y normalización de tamaño, color y fuente para libmpv.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSettingsTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `valores por defecto de subtitulos y 4k coinciden con libmpv`() {
        val settings = PlayerSettings()
        assertEquals(55, settings.subFontSize)
        assertEquals("#FFFFFFFF", settings.subColor)
        assertEquals("sans-serif", settings.subFont)
        assertEquals(false, settings.forceNative4kSurface)
        assertEquals(PlayerEngine.LIBMPV, settings.effectiveEngine())
    }

    @Test
    fun `json legacy con useExternalPlayer true resuelve motor EXTERNAL`() {
        val legacyJson = """{"demuxerMaxMiB":150,"vo":"gpu","profileFast":true,"useExternalPlayer":true}"""
        val decoded = json.decodeFromString<PlayerSettings>(legacyJson)
        assertEquals(PlayerEngine.EXTERNAL, decoded.effectiveEngine())
    }

    @Test
    fun `json con playerEngine EXOPLAYER mantiene motor elegido`() {
        val raw = json.encodeToString(PlayerSettings.serializer(), PlayerSettings(playerEngine = PlayerEngine.EXOPLAYER))
        val decoded = json.decodeFromString<PlayerSettings>(raw)
        assertEquals(PlayerEngine.EXOPLAYER, decoded.effectiveEngine())
    }

    @Test
    fun `seekbar calcula paso proporcional a la duracion y acelera al mantener apretado`() {
        assertEquals(10L, SeekBarHelper.calcularPasoSeekSeg(0L, 0))
        assertEquals(10L, SeekBarHelper.calcularPasoSeekSeg(120L, 0))
        assertEquals(90L, SeekBarHelper.calcularPasoSeekSeg(3600L, 0))
        assertEquals(180L, SeekBarHelper.calcularPasoSeekSeg(3600L, 3))
        assertEquals(200L, SeekBarHelper.calcularPosicionDestinoSeg(100L, 200L, 150L))
        assertEquals(0L, SeekBarHelper.calcularPosicionDestinoSeg(20L, 200L, -50L))
    }

    @Test
    fun `autoselector de subtitulos prioriza coincidencia espanol ingles o primero`() {
        val soloIngles =
            listOf(
                SubtitleCandidate(id = 1, lang = "jpn", title = "Japanese"),
                SubtitleCandidate(id = 2, lang = "eng", title = "English"),
            )
        assertEquals(1, SubtitleAutoSelector.elegirMejorIndice(soloIngles))

        val conEspanol =
            listOf(
                SubtitleCandidate(id = 1, lang = "eng", title = "English"),
                SubtitleCandidate(id = 2, lang = "spa", title = "Español Latino"),
            )
        assertEquals(1, SubtitleAutoSelector.elegirMejorIndice(conEspanol))

        val conCoincidencia =
            listOf(
                SubtitleCandidate(id = 1, lang = "spa", title = "Español"),
                SubtitleCandidate(id = 2, lang = "eng", title = "Movie.srt", coincideNombre = true),
            )
        assertEquals(1, SubtitleAutoSelector.elegirMejorIndice(conCoincidencia))

        assertEquals(null, SubtitleAutoSelector.elegirMejorIndice(emptyList()))
    }

    @Test
    fun `delay de thumbnail es cero en red local y 750ms en remotas`() {
        assertEquals(0L, ThumbnailDelayHelper.calcularDelayMs("http://192.168.1.50:17298/video.mkv"))
        assertEquals(0L, ThumbnailDelayHelper.calcularDelayMs("http://10.0.0.12:8080/video.mkv"))
        assertEquals(0L, ThumbnailDelayHelper.calcularDelayMs("http://172.16.5.2:17298/video.mkv"))
        assertEquals(0L, ThumbnailDelayHelper.calcularDelayMs("http://carpincho.local:17298/video.mkv"))
        assertEquals(750L, ThumbnailDelayHelper.calcularDelayMs("https://laguna.ejemplo.com/video.mkv"))
        assertEquals(750L, ThumbnailDelayHelper.calcularDelayMs("http://200.10.20.30:17298/video.mkv"))
    }

    @Test
    fun `json legacy sin campos de subtitulos deserializa con defaults`() {
        val legacyJson = """{"demuxerMaxMiB":150,"vo":"gpu","profileFast":true,"useExternalPlayer":false}"""
        val decoded = json.decodeFromString<PlayerSettings>(legacyJson)
        assertEquals(150, decoded.demuxerMaxMiB)
        assertEquals("gpu", decoded.vo)
        assertEquals(true, decoded.profileFast)
        assertEquals(55, decoded.subFontSize)
        assertEquals("#FFFFFFFF", decoded.subColor)
        assertEquals("sans-serif", decoded.subFont)
        assertEquals(false, decoded.forceNative4kSurface)
    }

    @Test
    fun `resolucion nativa 4k solo se aplica cuando esta habilitada y el display supera 1080p`() {
        assertEquals(null, SubtitleStylePresets.resolverTamanoSurfaceNativo(false, 3840, 2160))
        assertEquals(null, SubtitleStylePresets.resolverTamanoSurfaceNativo(true, 1920, 1080))
        assertEquals(3840 to 2160, SubtitleStylePresets.resolverTamanoSurfaceNativo(true, 3840, 2160))
    }

    @Test
    fun `presets de subtitulos cubren tamanos colores y fuentes validas`() {
        assertTrue(SubtitleStylePresets.sizes.size >= 4)
        assertTrue(SubtitleStylePresets.colors.any { it.hex == "#FFFFFFFF" })
        assertTrue(SubtitleStylePresets.colors.any { it.hex == "#FFFFD54F" })
        assertEquals(20, SubtitleStylePresets.clampFontSize(5))
        assertEquals(120, SubtitleStylePresets.clampFontSize(200))
        assertEquals("#FFFFFFFF", SubtitleStylePresets.normalizarColor("invalido"))
        assertEquals("#FFFFD54F", SubtitleStylePresets.normalizarColor("#FFFFD54F"))
    }

    @Test
    fun `sanitized acota demuxer vo color tamano y fuente invalidos`() {
        val sucio =
            PlayerSettings(
                demuxerMaxMiB = -50,
                vo = "opengl-hq",
                useExternalPlayer = true,
                playerEngine = PlayerEngine.LIBMPV,
                subFontSize = 999,
                subColor = "rojo",
                subFont = "   ",
            )
        val limpio = sucio.sanitized()
        assertEquals(200, limpio.demuxerMaxMiB)
        assertEquals("gpu-next", limpio.vo)
        assertEquals(PlayerEngine.EXTERNAL, limpio.playerEngine)
        assertEquals(true, limpio.useExternalPlayer)
        assertEquals(120, limpio.subFontSize)
        assertEquals("#FFFFFFFF", limpio.subColor)
        assertEquals("sans-serif", limpio.subFont)
    }

    @Test
    fun `openYouTubeInMobileWeb viene activado por defecto y soporta json legacy`() {
        val defaults = PlayerSettings()
        assertTrue(defaults.openYouTubeInMobileWeb)

        val legacyJson = """{"demuxerMaxMiB":150,"vo":"gpu","profileFast":true,"useExternalPlayer":false}"""
        val decodedLegacy = json.decodeFromString<PlayerSettings>(legacyJson)
        assertTrue(decodedLegacy.openYouTubeInMobileWeb)

        val rawDisabled = json.encodeToString(PlayerSettings.serializer(), PlayerSettings(openYouTubeInMobileWeb = false))
        val decodedDisabled = json.decodeFromString<PlayerSettings>(rawDisabled)
        assertEquals(false, decodedDisabled.openYouTubeInMobileWeb)
    }
}
