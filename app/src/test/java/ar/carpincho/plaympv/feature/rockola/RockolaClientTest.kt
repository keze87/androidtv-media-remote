/**
 * RockolaClientTest.kt — Tests de caracterización HTTP y WebSocket para `OkHttpRockolaClient`.
 *
 * Cubre descubrimiento `/api/v1/health` + `/api/v1/system/capabilities`, carga de biblioteca,
 * descarga de letras LRC, envío de comandos y ciclo completo de mensajes WebSocket `local_player`.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.rockola

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RockolaClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpRockolaClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpRockolaClient()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun `buscarServidorActivo valida health y capabilities de Rockola`() =
        runTest {
            // Primer candidato pasa health pero no tiene capabilities de Rockola
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"other":true}"""))
            // Segundo candidato pasa ambos
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"status":"ok"}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"has_mpv":true,"has_edge_tts":true}"""))

            val s1 = ServidorConfig("s1", "Otro", server.hostName, puertoRockola = server.port)
            val s2 = ServidorConfig("s2", "Quincho", "127.0.0.1", puertoRockola = server.port)
            val outcome = client.buscarServidorActivo(listOf(s1, s2), ultimoServidorId = "s1")

            assertTrue(outcome is ServiceConnectionOutcome.Success)
            val ok = outcome as ServiceConnectionOutcome.Success
            assertEquals("Quincho", ok.serverAlias)
            assertTrue(ok.apiBaseUrl.endsWith("/api/v1"))
        }

    @Test
    fun `obtenerBiblioteca obtenerLetra y enviarComando funcionan sobre HTTP`() =
        runTest {
            val apiBase = server.url("/api/v1").toString()
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"status":"ok","data":[{"path":"/m/tema.flac","display_title":"Tema 1","display_artist":"Banda"}]}""",
                ),
            )
            val lib = client.obtenerBiblioteca(apiBase)
            assertTrue(lib is ar.carpincho.plaympv.core.network.HttpResult.Ok)
            assertEquals(
                "Tema 1",
                (lib as ar.carpincho.plaympv.core.network.HttpResult.Ok)
                    .value.data
                    .single()
                    .displayTitle,
            )

            server.enqueue(MockResponse().setResponseCode(200).setBody("[00:05.00]Letra"))
            val lrc = client.obtenerLetra(apiBase, "/m/tema.flac")
            assertEquals(
                "[00:05.00]Letra",
                (lrc as ar.carpincho.plaympv.core.network.HttpResult.Ok).value,
            )

            server.enqueue(MockResponse().setResponseCode(404))
            assertTrue(
                client.obtenerLetra(apiBase, "/m/noexiste.flac") is ar.carpincho.plaympv.core.network.HttpResult.NotFound,
            )

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true}"""))
            assertTrue(
                client.enviarComando(apiBase, RockolaCommandPayload(cmd = "play", path = "/m/tema.flac"))
                    is ar.carpincho.plaympv.core.network.HttpResult.Ok,
            )
            server.takeRequest()
            server.takeRequest()
            server.takeRequest()
            val cmdReq = server.takeRequest()
            assertEquals("/api/v1/command", cmdReq.path)
            assertTrue(cmdReq.body.readUtf8().contains(""""cmd":"play""""))

            server.enqueue(MockResponse().setResponseCode(500))
            assertTrue(
                client.enviarComando(apiBase, RockolaCommandPayload(cmd = "skip"))
                    is ar.carpincho.plaympv.core.network.HttpResult.HttpError,
            )
        }

    @Test
    fun `conectarLocalPlayerWs envia claim recibe eventos y libera limpiamente`() {
        val claimedLatch = CountDownLatch(1)
        val stateLatch = CountDownLatch(1)
        val seekLatch = CountDownLatch(1)
        val evictedLatch = CountDownLatch(1)
        val closedLatch = CountDownLatch(1)
        val receivedClaim = StringBuilder()

        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onMessage(
                        webSocket: WebSocket,
                        text: String,
                    ) {
                        if (text.contains("local_player_claim")) {
                            receivedClaim.append(text)
                            webSocket.send("""{"type":"local_player_claim_result","ok":true}""")
                            webSocket.send("""{"type":"state_update","current_track":"/m/a.mp3","paused":false}""")
                            webSocket.send("""{"type":"local_player_seek","mode":"relative","amount":12.5}""")
                            webSocket.send("""{"type":"local_player_evicted","reason":"other_client"}""")
                        }
                    }

                    override fun onClosing(
                        webSocket: WebSocket,
                        code: Int,
                        reason: String,
                    ) {
                        webSocket.close(code, reason)
                        closedLatch.countDown()
                    }
                },
            ),
        )

        var claimOk = false
        var remoteTrack: String? = null
        var seekAmount = 0.0
        var evictedReason: String? = null

        val apiBase = server.url("/api/v1").toString()
        val session =
            client.conectarLocalPlayerWs(
                apiBaseUrl = apiBase,
                listener =
                    object : RockolaWsListener {
                        override fun onConectado() {}

                        override fun onClaimResultado(ok: Boolean) {
                            claimOk = ok
                            claimedLatch.countDown()
                        }

                        override fun onStateUpdate(state: RockolaRemoteState) {
                            remoteTrack = state.currentTrack
                            stateLatch.countDown()
                        }

                        override fun onRemoteSeek(
                            mode: String,
                            amount: Double,
                        ) {
                            seekAmount = amount
                            seekLatch.countDown()
                        }

                        override fun onEvicted(reason: String) {
                            evictedReason = reason
                            evictedLatch.countDown()
                        }

                        override fun onDesconectado(motivo: String?) {}
                    },
            )

        assertTrue(claimedLatch.await(3, TimeUnit.SECONDS))
        assertTrue(stateLatch.await(3, TimeUnit.SECONDS))
        assertTrue(seekLatch.await(3, TimeUnit.SECONDS))
        assertTrue(evictedLatch.await(3, TimeUnit.SECONDS))

        assertTrue(claimOk)
        assertEquals("/m/a.mp3", remoteTrack)
        assertEquals(12.5, seekAmount, 0.01)
        assertEquals("other_client", evictedReason)
        assertTrue(receivedClaim.toString().contains("local_player_claim"))

        session.enviarUpdate(timePos = 10.0, duration = 200.0, paused = false)
        session.liberar()
        assertTrue(closedLatch.await(3, TimeUnit.SECONDS))
    }

    @Test(expected = CancellationException::class)
    fun `obtenerBiblioteca propaga CancellationException`() =
        runTest {
            val apiBase = server.url("/api/v1").toString()
            coroutineScope {
                val child =
                    async {
                        currentCoroutineContext()[Job]?.cancel()
                        client.obtenerBiblioteca(apiBase)
                    }
                child.await()
            }
        }
}
