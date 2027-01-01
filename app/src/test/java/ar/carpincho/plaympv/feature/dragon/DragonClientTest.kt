/**
 * DragonClientTest.kt — Tests de caracterización HTTP con MockWebServer para `OkHttpDragonClient`.
 *
 * Cubre descubrimiento `/api/health`, consulta de `/api/torrents` y `/api/status`,
 * acciones `/api/download`, `/api/action`, `/api/history/set`, resolución de URLs Dufs
 * con caché de prefijo y `urlCaratula`.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DragonClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpDragonClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpDragonClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `buscarServidorActivo valida service dragon en health y descarta otros servicios`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"links"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"dragon","torrents_count":4}"""))

            val s1 = ServidorConfig("s1", "Falso", server.hostName, puertoDragon = server.port)
            val s2 = ServidorConfig("s2", "Posta", "127.0.0.1", puertoDragon = server.port)
            val outcome = client.buscarServidorActivo(listOf(s1, s2), ultimoServidorId = "s1")

            assertTrue(outcome is ServiceConnectionOutcome.Success)
            val ok = outcome as ServiceConnectionOutcome.Success
            assertEquals("Posta", ok.serverAlias)
            assertTrue(ok.apiBaseUrl.endsWith("/api"))
        }

    @Test
    fun `obtenerTorrents obtenerEstado y acciones post funcionan correctamente`() =
        runTest {
            val apiBase = server.url("/api").toString()
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """[{"md5":"m1","title":"Frieren","original_title":"Frieren","files":[{"index":1,"filename":"ep01.mkv","downloaded":true}]}]""",
                ),
            )
            val torrents = client.obtenerTorrents(apiBase)
            assertTrue(torrents is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            assertEquals("Frieren", (torrents as ar.carpincho.plaympv.core.network.HttpResult.Ok).value.single().title)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"state":"downloading","title":"Frieren","filename":"ep02.mkv","progress_pct":45.0,"file_ready":false}""",
                ),
            )
            val statusRes = client.obtenerEstado(apiBase)
            assertTrue(statusRes is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            val status = (statusRes as ar.carpincho.plaympv.core.network.HttpResult.Ok).value
            assertEquals("downloading", status.state)
            assertEquals(45.0, status.progressPct, 0.01)

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
            assertTrue(client.iniciarDescarga(apiBase, "/t/frieren.torrent", 2) is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            server.takeRequest()
            server.takeRequest()
            val reqDl = server.takeRequest()
            assertEquals("/api/download", reqDl.path)
            assertTrue(reqDl.body.readUtf8().contains(""""file_index":2"""))

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
            assertTrue(client.detenerDescarga(apiBase) is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            val reqStop = server.takeRequest()
            assertEquals("/api/action", reqStop.path)
            assertEquals("""{"action":"stop"}""", reqStop.body.readUtf8())

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
            assertTrue(
                client.guardarHistorial(
                    apiBase,
                    DragonHistoryPayload(md5 = "m1", fileIndex = 1, audioIdx = 7, subIdx = -1, playbackTime = 120.0),
                ) is ar.carpincho.plaympv.core.network.HttpResult.Ok,
            )
            val reqHist = server.takeRequest()
            assertEquals("/api/history/set", reqHist.path)
            val cuerpoHistorial = reqHist.body.readUtf8()
            assertTrue(cuerpoHistorial.contains("\"audio_idx\":7"))
            assertTrue(cuerpoHistorial.contains("\"sub_idx\":-1"))

            server.enqueue(MockResponse().setResponseCode(500))
            assertTrue(client.detenerDescarga(apiBase) is ar.carpincho.plaympv.core.network.HttpResult.HttpError)
            assertTrue(client.obtenerEstado("no-es-url") is ar.carpincho.plaympv.core.network.HttpResult.Malformed)
        }

    @Test
    fun `resolverUrlDufs prueba prefijos con HEAD cachea prefijo exitoso y resuelve caratulas`() =
        runTest {
            val dufsBase = server.url("/").toString()
            // Primer candidato (/home/user/Videos/ep.mkv) -> 404, segundo (/user/Videos/ep.mkv) -> 404, tercero (/Videos/ep.mkv) -> 200
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(200))

            val resuelta =
                client.resolverUrlDufs(
                    dufsBaseUrl = dufsBase,
                    creds = Credenciales("demo_user", "1234"),
                    absPath = "/home/user/Videos/ep.mkv",
                    torrentRelPath = "Videos/ep.mkv",
                )
            assertEquals(
                "${dufsBase}Videos/ep.mkv",
                (resuelta as ar.carpincho.plaympv.core.network.HttpResult.Ok).value,
            )

            // Segunda llamada debe probar directo con el prefijo cacheado (/home/user) en 1 solo HEAD
            server.enqueue(MockResponse().setResponseCode(200))
            val segunda =
                client.resolverUrlDufs(
                    dufsBaseUrl = dufsBase,
                    creds = Credenciales("demo_user", "1234"),
                    absPath = "/home/user/Videos/ep2.mkv",
                )
            assertEquals(
                "${dufsBase}Videos/ep2.mkv",
                (segunda as ar.carpincho.plaympv.core.network.HttpResult.Ok).value,
            )
            assertEquals(4, server.requestCount)

            assertEquals(
                "http://host:17296/api/covers/abc.jpg",
                client.urlCaratula("http://host:17296/api", "/api/covers/abc.jpg"),
            )
            assertEquals(
                "https://cdn.example/c.jpg",
                client.urlCaratula("http://host:17296/api", "https://cdn.example/c.jpg"),
            )
            assertNull(client.urlCaratula("http://host:17296/api", "  "))
        }

    @Test(expected = CancellationException::class)
    fun `obtenerTorrents propaga CancellationException`() =
        runTest {
            val apiBase = server.url("/api").toString()
            coroutineScope {
                val child =
                    async {
                        currentCoroutineContext()[Job]?.cancel()
                        client.obtenerTorrents(apiBase)
                    }
                child.await()
            }
        }
}
