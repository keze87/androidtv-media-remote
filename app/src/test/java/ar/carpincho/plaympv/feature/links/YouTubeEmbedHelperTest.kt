/**
 * YouTubeEmbedHelperTest.kt — Tests unitarios para modelos Links, descubrimiento :17292, filtros y HTML embed.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.links

import ar.carpincho.plaympv.core.media.ServidorConfig
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeEmbedHelperTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `itemKeyPara prioriza youtubeId luego playlistId y luego id`() {
        assertEquals("abc123", YouTubeEmbedHelper.itemKeyPara(LinkItem(id = 7, url = "u", youtubeId = "abc123", playlistId = "PL1")))
        assertEquals("PL1", YouTubeEmbedHelper.itemKeyPara(LinkItem(id = 7, url = "u", playlistId = "PL1")))
        assertEquals("link_7", YouTubeEmbedHelper.itemKeyPara(LinkItem(id = 7, url = "u")))
    }

    @Test
    fun `extraerHostSinPuerto y construirCandidatosLinks reutilizan servidores Dufs en puerto 17292`() {
        assertEquals("media.local", YouTubeEmbedHelper.extraerHostSinPuerto("http://demo_user:123@media.local:17298/media"))
        assertEquals("[::1]", YouTubeEmbedHelper.extraerHostSinPuerto("http://[::1]:17298"))
        assertNull(YouTubeEmbedHelper.extraerHostSinPuerto("   "))

        val servidores =
            listOf(
                ServidorConfig("s1", "Uno", "media.local:17298", "192.168.1.99"),
                ServidorConfig("s2", "Dos", "192.168.1.72", "192.168.1.72"),
            )
        val candidatos = YouTubeEmbedHelper.construirCandidatosLinks(servidores, ultimoServidorId = "s2", puerto = 17292)
        assertEquals(
            listOf(
                "Dos" to "http://192.168.1.72:17292/",
                "Uno" to "http://media.local:17292/",
                "Uno" to "http://192.168.1.99:17292/",
            ),
            candidatos,
        )
    }

    @Test
    fun `filtrarYOrdenar soporta filtros por tipo busqueda sin tildes y ordenamientos`() {
        val links =
            listOf(
                LinkItem(
                    id = 1,
                    url = "https://youtube.com/watch?v=1",
                    title = "Música Épica",
                    author = "Carpincho",
                    isYouTube = true,
                    youtubeId = "1",
                    publishedAt = "2026-01-01",
                ),
                LinkItem(
                    id = 2,
                    url = "https://youtube.com/shorts/2",
                    title = "Short Rápido",
                    author = "Mate",
                    isYouTube = true,
                    youtubeId = "2",
                    isShort = true,
                    publishedAt = "2026-05-01",
                ),
                LinkItem(
                    id = 3,
                    url = "https://youtube.com/playlist?list=PL9",
                    title = "Lista",
                    author = "Ana",
                    isYouTube = true,
                    playlistId = "PL9",
                    isPlaylist = true,
                ),
                LinkItem(id = 4, url = "https://ejemplo.com/stream.m3u8", title = "Radio", isYouTube = false),
            )

        assertEquals(
            listOf(1),
            YouTubeEmbedHelper.filtrarYOrdenar(links, "musica", LinksFilter.YOUTUBE, LinksSortMode.RECENT).map { it.id },
        )
        assertEquals(listOf(2), YouTubeEmbedHelper.filtrarYOrdenar(links, "rapido", LinksFilter.SHORTS, LinksSortMode.RECENT).map { it.id })
        assertEquals(listOf(3), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.PLAYLIST, LinksSortMode.RECENT).map { it.id })
        assertEquals(listOf(4), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.OTHER, LinksSortMode.RECENT).map { it.id })
        assertEquals(listOf(4, 3, 2, 1), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.ALL, LinksSortMode.OLDEST).map { it.id })
        assertEquals(
            listOf(2, 1, 3, 4),
            YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.ALL, LinksSortMode.PUBLISHED).map { it.id },
        )
    }

    @Test
    fun `construirHtmlEmbed sanitiza IDs e incluye iframe_api y bridge`() {
        val html = YouTubeEmbedHelper.construirHtmlEmbed("dQw4w9WgXcQ';alert(1)", "PL_123", 45L)
        assertTrue(html.contains("https://www.youtube.com/iframe_api"))
        assertTrue(html.contains("var currentVideoId = 'dQw4w9WgXcQalert1';"))
        assertTrue(html.contains("var currentPlaylistId = 'PL_123';"))
        assertTrue(html.contains("var initialStart = 45;"))
        assertTrue(html.contains("window.CarpinchoYt"))
        assertTrue(html.contains("pendingSeekTarget"))
    }

    @Test
    fun `calcularPasoSeekEmbedSeg acelera en long press dpad y mantiene 10s en toque corto`() {
        assertEquals(10L, YouTubeEmbedHelper.calcularPasoSeekEmbedSeg(durSeg = 600L, repeatCount = 0))
        assertEquals(10L, YouTubeEmbedHelper.calcularPasoSeekEmbedSeg(durSeg = 0L, repeatCount = 0))
        assertEquals(20L, YouTubeEmbedHelper.calcularPasoSeekEmbedSeg(durSeg = 600L, repeatCount = 1))
        assertEquals(30L, YouTubeEmbedHelper.calcularPasoSeekEmbedSeg(durSeg = 600L, repeatCount = 2))
        assertEquals(60L, YouTubeEmbedHelper.calcularPasoSeekEmbedSeg(durSeg = 1200L, repeatCount = 2))
    }

    @Test
    fun `debeEjecutarSeekEmbed permite toque inmediato y throttlea repeticiones`() {
        assertTrue(YouTubeEmbedHelper.debeEjecutarSeekEmbed(repeatCount = 0, ahoraMs = 100L, ultimoSeekRepeatMs = 90L))
        assertEquals(false, YouTubeEmbedHelper.debeEjecutarSeekEmbed(repeatCount = 1, ahoraMs = 250L, ultimoSeekRepeatMs = 100L))
        assertTrue(YouTubeEmbedHelper.debeEjecutarSeekEmbed(repeatCount = 1, ahoraMs = 300L, ultimoSeekRepeatMs = 100L))
    }

    @Test
    fun `LinkProgress decodifica formato camelCase de api progress`() {
        val raw =
            """
            {"dQw4w9WgXcQ":{"currentTime":125.0,"maxWatchedTime":130.0,"duration":600.0,"percent":21,"completed":false,"updatedAt":"2026-11-27T12:00:00Z"}}
            """.trimIndent()
        val parsed = json.decodeFromString<Map<String, LinkProgress>>(raw)
        val prog = parsed["dQw4w9WgXcQ"]!!
        assertEquals(125.0, prog.currentSec, 0.01)
        assertEquals(130.0, prog.maxWatchedSec, 0.01)
        assertEquals(600.0, prog.durationSec, 0.01)
        assertEquals(21, prog.percent)
    }

    @Test
    fun `filtrarYOrdenar excluye enlaces ocultos en filtros normales y los muestra solo en HIDDEN`() {
        val visibleYt = LinkItem(id = 1, url = "https://youtu.be/v1", title = "Visible", isYouTube = true, youtubeId = "v1")
        val ocultoYt =
            LinkItem(
                id = 2,
                url = "https://youtu.be/h1",
                title = "Oculto YT",
                isYouTube = true,
                youtubeId = "h1",
                isHidden = true,
            )
        val ocultoOtro = LinkItem(id = 3, url = "https://ejemplo.com/h2", title = "Oculto Otro", isHidden = true)
        val links = listOf(visibleYt, ocultoYt, ocultoOtro)

        assertEquals(listOf(1), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.ALL, LinksSortMode.RECENT).map { it.id })
        assertEquals(listOf(1), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.YOUTUBE, LinksSortMode.RECENT).map { it.id })
        assertEquals(emptyList<Int>(), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.OTHER, LinksSortMode.RECENT).map { it.id })
        assertEquals(listOf(2, 3), YouTubeEmbedHelper.filtrarYOrdenar(links, "", LinksFilter.HIDDEN, LinksSortMode.RECENT).map { it.id })
    }

    @Test
    fun `LinkItem decodifica is_hidden booleano o entero y default false`() {
        val raw =
            """
            [
              {"id":1,"url":"https://a.com","is_hidden":1},
              {"id":2,"url":"https://b.com","is_hidden":true},
              {"id":3,"url":"https://c.com"}
            ]
            """.trimIndent()
        val parsed = json.decodeFromString<List<LinkItem>>(raw)
        assertEquals(listOf(true, true, false), parsed.map { it.isHidden })
    }

    @Test
    fun `construirUrlMobileWeb arma urls de m youtube com sanitizadas y con timestamp`() {
        assertEquals(
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ",
            YouTubeEmbedHelper.construirUrlMobileWeb("dQw4w9WgXcQ", null, 0L),
        )
        assertEquals(
            "https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=45s",
            YouTubeEmbedHelper.construirUrlMobileWeb("dQw4w9WgXcQ", null, 45L),
        )
        assertEquals(
            "https://m.youtube.com/watch?v=dQw4w9WgXcQalert1&list=PL_123&t=45s",
            YouTubeEmbedHelper.construirUrlMobileWeb("dQw4w9WgXcQ';alert(1)", "PL_123", 45L),
        )
        assertEquals(
            "https://m.youtube.com/playlist?list=PL_123",
            YouTubeEmbedHelper.construirUrlMobileWeb(null, "PL_123", 30L),
        )
        assertEquals(
            "https://m.youtube.com/watch?v=xyz",
            YouTubeEmbedHelper.construirUrlMobileWeb(null, null, 0L, "https://m.youtube.com/watch?v=xyz"),
        )
        assertEquals(
            "https://m.youtube.com",
            YouTubeEmbedHelper.construirUrlMobileWeb(null, null, 0L, "intent://bad"),
        )
    }

    @Test
    fun `debeBloquearNavegacionExternaWeb bloquea esquemas externos y permite https`() {
        assertTrue(YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb("intent://watch?v=abc#Intent;end"))
        assertTrue(YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb("vnd.youtube:abc"))
        assertTrue(YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb("market://details?id=com.google.android.youtube"))
        assertEquals(false, YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb("https://m.youtube.com/watch?v=abc"))
        assertEquals(false, YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb("https://accounts.google.com/ServiceLogin"))
        assertEquals(false, YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb(null))
        assertEquals(false, YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb("   "))
    }

    @Test
    fun `construirScriptMobileWeb incluye css fullscreen puente js y deteccion de anuncios`() {
        val script = YouTubeEmbedHelper.construirScriptMobileWeb(startSec = 45L)
        assertTrue(script.contains("carpincho-yt-fullscreen-style"))
        assertTrue(script.contains("100vw"))
        assertTrue(script.contains("100vh"))
        assertTrue(script.contains("window.carpinchoPlay"))
        assertTrue(script.contains("window.carpinchoPause"))
        assertTrue(script.contains("window.carpinchoTogglePause"))
        assertTrue(script.contains("window.carpinchoSeekBy"))
        assertTrue(script.contains("window.carpinchoSetTransform"))
        assertTrue(script.contains("CarpinchoYt.onProgress"))
        assertTrue(script.contains("CarpinchoYt.onStateChange"))
        assertTrue(script.contains("ad-showing"))
        assertTrue(script.contains("setPlaybackQualityRange"))
        assertTrue(script.contains("ytm-bottom-sheet-renderer"))
        assertTrue(script.contains("carpinchoTrySeekAt"))
        assertTrue(script.contains("elementFromPoint"))
    }

    @Test
    fun `urlThumbnailFallback devuelve hqdefault para YouTube y null si no tiene youtubeId`() {
        val yt = LinkItem(id = 1, url = "https://youtu.be/UqtxRQzKpJ0", isYouTube = true, youtubeId = "UqtxRQzKpJ0")
        val otro = LinkItem(id = 2, url = "https://example.com/a.mp4", isYouTube = false)
        assertEquals("https://i.ytimg.com/vi/UqtxRQzKpJ0/hqdefault.jpg", YouTubeEmbedHelper.urlThumbnailFallback(yt))
        assertEquals(null, YouTubeEmbedHelper.urlThumbnailFallback(otro))
    }

    @Test
    fun `construirScriptFiltroAv1 bloquea av01 en MediaSource mediaCapabilities y canPlayType`() {
        val script = YouTubeEmbedHelper.construirScriptFiltroAv1()
        assertTrue(script.contains("av01"))
        assertTrue(script.contains("MediaSource.isTypeSupported"))
        assertTrue(script.contains("mediaCapabilities"))
        assertTrue(script.contains("canPlayType"))
    }
}
