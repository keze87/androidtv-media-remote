/**
 * ServicesEdgeCasesTest.kt — Pruebas de borde para Dragon, Rockola, Links y presión de memoria.
 */
package ar.carpincho.plaympv.feature

import android.content.ComponentCallbacks2
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.feature.dragon.DragonTorrentItem
import ar.carpincho.plaympv.feature.dragon.OkHttpDragonClient
import ar.carpincho.plaympv.feature.links.LinkItem
import ar.carpincho.plaympv.feature.links.OkHttpLinksClient
import ar.carpincho.plaympv.feature.rockola.OkHttpRockolaClient
import ar.carpincho.plaympv.feature.rockola.RockolaRemoteState
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ServicesEdgeCasesTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `health checks descartan servidores equivocados respondiendo 200 en el mismo puerto`() =
        runTest {
            val host = "http://127.0.0.1:${server.port}"
            val srv =
                ServidorConfig(
                    id = "s1",
                    alias = "Quincho",
                    host = host,
                    puertoLinks = server.port,
                    puertoDragon = server.port,
                    puertoRockola = server.port,
                )

            // Dragon espera {"status":"ok","service":"dragon"} o similar; rechazamos HTML/JSON ajeno
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"otro"}"""))
            val dragonOut = OkHttpDragonClient().buscarServidorActivo(listOf(srv), null, puertoDefault = server.port)
            assertTrue(dragonOut is ServiceConnectionOutcome.Failed)

            // Links espera service == "links" (en /api y /url/api)
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"rockola"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"rockola"}"""))
            val linksOut = OkHttpLinksClient().buscarServidorActivo(listOf(srv), null, puerto = server.port)
            assertTrue(linksOut is ServiceConnectionOutcome.Failed)

            // Rockola valida /health + /system/capabilities con has_mpv y has_edge_tts
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"version":1}"""))
            val rockolaOut = OkHttpRockolaClient().buscarServidorActivo(listOf(srv), null, puertoDefault = server.port)
            assertTrue(rockolaOut is ServiceConnectionOutcome.Failed)
        }

    @Test
    fun `payloads con campos nuevos desconocidos y faltantes se decodifican con defaults seguros`() {
        val json = CarpinchoNetwork.json

        val dragon =
            json.decodeFromString<DragonTorrentItem>(
                """{"md5":"abc","title":"Serie","campo_futuro":123}""",
            )
        assertEquals("abc", dragon.md5)
        assertTrue(dragon.files.isEmpty())

        val link =
            json.decodeFromString<LinkItem>(
                """{"id":9,"url":"https://youtu.be/x","nuevo_flag":true}""",
            )
        assertEquals(9, link.id)
        assertFalse(link.isYouTube)

        val rockolaState =
            json.decodeFromString<RockolaRemoteState>(
                """{"paused":true,"extra_field":"ok"}""",
            )
        assertTrue(rockolaState.paused)
        assertNull(rockolaState.currentTrack)
    }

    @Test
    fun `borrarLink y refrescarLink ante 404 devuelven false y null sin explotar`() =
        runTest {
            val apiBase = server.url("/api").toString()
            val client = OkHttpLinksClient()
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(404))

            assertTrue(client.borrarLink(apiBase, 999) is ar.carpincho.plaympv.core.network.HttpResult.NotFound)
            assertTrue(client.refrescarLink(apiBase, 999) is ar.carpincho.plaympv.core.network.HttpResult.NotFound)
        }

    @Test
    fun `politica de trimMemory libera cache ante presion real de memoria`() {
        assertFalse(ThumbnailManager.debeLiberarMemoriaEnTrim(5))
        assertTrue(ThumbnailManager.debeLiberarMemoriaEnTrim(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN))
        assertTrue(ThumbnailManager.debeLiberarMemoriaEnTrim(ComponentCallbacks2.TRIM_MEMORY_BACKGROUND))
    }
}
