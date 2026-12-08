/**
 * LinksClientTest.kt — Tests de integración HTTP con MockWebServer para `OkHttpLinksClient`.
 *
 * Verifica descubrimiento `/api/health` y `/url/api/health`, parseo de booleanos `0`/`1` de SQLite,
 * lectura/escritura de `/api/progress` y borrado lógico `DELETE /api/links?id=...`.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.links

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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LinksClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpLinksClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpLinksClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `buscarServidorActivo valida service links en health y descarta otros servicios`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"other"}"""))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"status":"ok","service":"links","count":12,"port":${server.port}}"""),
            )

            val srv = ServidorConfig("id1", "MiPC", server.hostName)
            val outcome = client.buscarServidorActivo(listOf(srv), ultimoServidorId = "id1", puerto = server.port)

            assertTrue(outcome is ServiceConnectionOutcome.Success)
            val ok = outcome as ServiceConnectionOutcome.Success
            assertTrue(ok.apiBaseUrl.endsWith("/url/api"))
            assertEquals("MiPC", ok.serverAlias)
        }

    @Test
    fun `obtenerLinks parsea booleanos int 0 y 1 de SQLite y progresos y borrado`() =
        runTest {
            val apiBase = server.url("/api").toString()
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """[{"id":5,"url":"https://youtu.be/xyz","title":"Video 1","is_youtube":1,"youtube_id":"xyz","is_playlist":0,"is_short":0,"has_image":1}]""",
                ),
            )
            val linksRes = client.obtenerLinks(apiBase)
            assertTrue(linksRes is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            val item = (linksRes as ar.carpincho.plaympv.core.network.HttpResult.Ok).value.single()
            assertEquals(true, item.isYouTube)
            assertEquals(false, item.isPlaylist)
            assertEquals(true, item.hasImage)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"xyz":{"current_sec":42.0,"max_watched_sec":42.0,"duration_sec":100.0,"percent":42,"completed":0}}""",
                ),
            )
            val progsRes = client.obtenerProgresos(apiBase)
            val progs = (progsRes as ar.carpincho.plaympv.core.network.HttpResult.Ok).value
            assertEquals(42, progs["xyz"]?.percent)
            assertEquals(false, progs["xyz"]?.completed)

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))
            assertTrue(
                client.guardarProgreso(apiBase, "xyz", 60.0, 100.0, forceCompleted = false)
                    is ar.carpincho.plaympv.core.network.HttpResult.Ok,
            )
            server.takeRequest()
            server.takeRequest()
            val postReq = server.takeRequest()
            assertEquals("POST", postReq.method)
            assertEquals("/api/progress", postReq.path)
            assertTrue(postReq.body.readUtf8().contains(""""item_key":"xyz""""))

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"success":true}"""))
            assertTrue(client.borrarLink(apiBase, 5) is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            val delReq = server.takeRequest()
            assertEquals("DELETE", delReq.method)
            assertEquals("/api/links?id=5", delReq.path)

            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"success":true,"link":{"id":5,"url":"https://youtu.be/xyz","title":"Video 1","is_youtube":1,"youtube_id":"xyz","is_hidden":1}}""",
                ),
            )
            val hideRes = client.actualizarOculto(apiBase, 5, oculto = true)
            assertTrue(hideRes is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            assertEquals(true, (hideRes as ar.carpincho.plaympv.core.network.HttpResult.Ok).value?.isHidden)
            val patchReq = server.takeRequest()
            assertEquals("PATCH", patchReq.method)
            assertEquals("/api/links/5", patchReq.path)
            assertTrue(patchReq.body.readUtf8().contains(""""is_hidden":true"""))
        }

    @Test(expected = CancellationException::class)
    fun `obtenerLinks propaga CancellationException`() =
        runTest {
            val apiBase = server.url("/api").toString()
            coroutineScope {
                val child =
                    async {
                        currentCoroutineContext()[Job]?.cancel()
                        client.obtenerLinks(apiBase)
                    }
                child.await()
            }
        }
}
