/**
 * RockolaViewModelTest.kt — Tests unitarios para RockolaViewModel y sincronización WebSocket `local_player`.
 *
 * Verifica conexión, reclamo del rol `local_player`, carga de biblioteca y letras, reacción en vivo
 * a eventos remotos (`state_update` de pausa, cambio de canción, cola, DJ Bara y `local_player_seek`),
 * envío de `song_ended` al finalizar la pista y liberación limpia al desconectar.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.rockola

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RockolaViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private class FakePlaybackEngine : RockolaPlaybackEngine {
        override var onTrackEnded: (() -> Unit)? = null
        override var onError: ((String) -> Unit)? = null

        val urlsCargadas = mutableListOf<Pair<String, Boolean>>()
        var pausedEstado: Boolean? = null
        var volumenEstado: Pair<Int, Boolean>? = null
        var ultimoSeekAbs: Double? = null
        var detenidoCount = 0
        var liberadoCount = 0

        override fun cargarYReproducir(
            streamUrl: String,
            startPaused: Boolean,
            startPosSeg: Double,
        ) {
            urlsCargadas += streamUrl to startPaused
            pausedEstado = startPaused
        }

        override fun setPaused(paused: Boolean) {
            pausedEstado = paused
        }

        override fun seekToSec(posSec: Double) {
            ultimoSeekAbs = posSec
        }

        override fun seekBySec(deltaSec: Double) {
            ultimoSeekAbs = (ultimoSeekAbs ?: 0.0) + deltaSec
        }

        override fun setVolume(
            volume0To100: Int,
            muted: Boolean,
        ) {
            volumenEstado = volume0To100 to muted
        }

        override fun posicionSeg() = 12.0

        override fun duracionSeg() = 200.0

        override fun detener() {
            detenidoCount++
        }

        override fun liberar() {
            liberadoCount++
        }
    }

    private class FakeRockolaApi : RockolaApi {
        var library =
            RockolaLibraryResponse(
                status = "ok",
                data =
                    listOf(
                        RockolaTrackItem(path = "/music/t1.mp3", displayTitle = "Tema 1", displayArtist = "Banda 1"),
                        RockolaTrackItem(path = "/music/t2.mp3", displayTitle = "Tema 2", displayArtist = "Banda 2"),
                    ),
            )
        var letraFake: String? = "[00:05.00]Verso uno\n[00:15.00]Verso dos"
        val comandosEnviados = mutableListOf<RockolaCommandPayload>()
        var wsListener: RockolaWsListener? = null
        val wsListeners = mutableListOf<RockolaWsListener>()
        var wsConnectCount = 0
        var liberadaWs = false
        var songEndedEnviados = 0
        var ultimoReclamarAlAbrir: Boolean? = null
        var claimsManuales = 0

        override suspend fun buscarServidorActivo(
            servidores: List<ServidorConfig>,
            ultimoServidorId: String?,
            puertoDefault: Int,
        ) = ServiceConnectionOutcome.Success("http://192.168.1.10:17290/api/v1", "MediaPC")

        override suspend fun obtenerBiblioteca(apiBaseUrl: String) =
            ar.carpincho.plaympv.core.network.HttpResult
                .Ok(library)

        override suspend fun obtenerLetra(
            apiBaseUrl: String,
            trackPath: String,
        ) = ar.carpincho.plaympv.core.network.HttpResult
            .Ok(letraFake)

        override suspend fun enviarComando(
            apiBaseUrl: String,
            payload: RockolaCommandPayload,
        ): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            comandosEnviados += payload
            return ar.carpincho.plaympv.core.network.HttpResult
                .Ok(Unit)
        }

        override fun conectarLocalPlayerWs(
            apiBaseUrl: String,
            listener: RockolaWsListener,
            reclamarAlAbrir: Boolean,
        ): RockolaWsSession {
            wsConnectCount++
            ultimoReclamarAlAbrir = reclamarAlAbrir
            wsListener = listener
            wsListeners += listener
            return object : RockolaWsSession {
                override fun enviarUpdate(
                    timePos: Double?,
                    duration: Double?,
                    paused: Boolean?,
                    songEnded: Boolean?,
                ) {
                    if (songEnded == true) songEndedEnviados++
                }

                override fun enviarClaim() {
                    claimsManuales++
                }

                override fun liberar() {
                    liberadaWs = true
                }
            }
        }
    }

    private lateinit var api: FakeRockolaApi
    private lateinit var engine: FakePlaybackEngine

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        api = FakeRockolaApi()
        engine = FakePlaybackEngine()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `conectar reclama local_player obedece comandos remotos y notifica song_ended`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
            advanceUntilIdle()

            assertEquals(2, vm.uiState.value.tracks.size)
            val listener = api.wsListener!!
            listener.onConectado()
            listener.onClaimResultado(true)
            runCurrent()
            assertTrue(vm.uiState.value.esLocalPlayer)

            // Otro cliente inicia Tema 1 y activa DJ Bara + cola con Tema 2
            listener.onStateUpdate(
                RockolaRemoteState(
                    currentTrack = "/music/t1.mp3",
                    paused = false,
                    queue = listOf("/music/t2.mp3"),
                    djCarpinchoEnabled = true,
                    volume = 75,
                ),
            )
            runCurrent()

            assertEquals(1, engine.urlsCargadas.size)
            assertTrue(
                engine.urlsCargadas
                    .first()
                    .first
                    .contains("stream?path=%2Fmusic%2Ft1.mp3"),
            )
            assertEquals(false, engine.pausedEstado)
            assertEquals(75 to false, engine.volumenEstado)
            assertEquals(2, vm.uiState.value.letrasActuales.size)
            assertTrue(vm.uiState.value.remoteState.djCarpinchoEnabled)

            // Otro cliente pausa y hace seek
            listener.onStateUpdate(
                RockolaRemoteState(
                    currentTrack = "/music/t1.mp3",
                    paused = true,
                    queue = listOf("/music/t2.mp3"),
                    djCarpinchoEnabled = true,
                    volume = 75,
                ),
            )
            listener.onRemoteSeek("absolute", 42.0)
            runCurrent()

            assertEquals(true, engine.pausedEstado)
            assertEquals(42.0, engine.ultimoSeekAbs ?: 0.0, 0.01)

            // Al terminar el tema en la TV, avisa al servidor por WS para avanzar cola / DJ Bara
            engine.onTrackEnded?.invoke()
            runCurrent()
            assertEquals(1, api.songEndedEnviados)

            // Comandos locales desde TV envían POST /command al servidor
            vm.alternarDjBara()
            vm.alternarEnCola(vm.uiState.value.tracks[1])
            runCurrent()
            assertEquals(listOf("toggle_dj_carpincho", "toggle_queue"), api.comandosEnviados.map { it.cmd })

            // Verificamos que el ticker actualice la posición sin bloquear
            advanceTimeBy(1100L)
            runCurrent()
            assertEquals(12.0, vm.uiState.value.posicionActualSeg, 0.01)

            // Al salir de la pestaña libera el rol local_player
            vm.desconectarLocalPlayer()
            advanceUntilIdle()
            assertTrue(api.liberadaWs)
            assertFalse(vm.uiState.value.esLocalPlayer)
        }

    @Test
    fun `onDesconectado inesperado reintenta conexion WS con backoff acotado`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)

            vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
            runCurrent()
            assertEquals(1, api.wsConnectCount)

            api.wsListener?.onConectado()
            runCurrent()
            assertTrue(vm.uiState.value.wsConectado)

            // Caída inesperada dispara reconexión automática tras 1s y muestra estado reconectando
            api.wsListener?.onDesconectado("network lost")
            runCurrent()
            assertFalse(vm.uiState.value.wsConectado)
            assertTrue(vm.uiState.value.wsReconectando)

            advanceTimeBy(1_050L)
            runCurrent()
            assertEquals(2, api.wsConnectCount)

            // Reintento manual dispara nueva conexión inmediata
            vm.reintentarConexionWs()
            runCurrent()
            assertEquals(3, api.wsConnectCount)

            // Si sigue cayendo más de 5 veces, no se rinde
            repeat(6) {
                api.wsListener?.onDesconectado("still down")
                runCurrent()
                advanceTimeBy(31_000L)
                runCurrent()
            }
            assertEquals(9, api.wsConnectCount)

            // Desconexión manual no vuelve a reconectar
            vm.desconectarLocalPlayer()
            advanceTimeBy(40_000L)
            runCurrent()
            assertEquals(9, api.wsConnectCount)
        }

    @Test
    fun `arranca en Modo Fogon por defecto y permite alternar hacia Biblioteca`() =
        runTest {
            val vm = RockolaViewModel(FakeRockolaApi())
            assertTrue(vm.uiState.value.modoFogon)
            vm.alternarModoFogon()
            assertFalse(vm.uiState.value.modoFogon)
            vm.setModoFogon(true)
            assertTrue(vm.uiState.value.modoFogon)
        }

    @Test
    fun `callbacks tardios de una sesion WS reemplazada son ignorados`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
            runCurrent()
            val primerListener = api.wsListeners[0]
            primerListener.onConectado()
            runCurrent()
            assertTrue(vm.uiState.value.wsConectado)

            // Reintento manual abre sesión 2
            vm.reintentarConexionWs()
            runCurrent()
            val segundoListener = api.wsListeners[1]
            segundoListener.onConectado()
            segundoListener.onClaimResultado(true)
            runCurrent()
            assertTrue(vm.uiState.value.wsConectado)
            assertTrue(vm.uiState.value.esLocalPlayer)

            // Llega tarde un onDesconectado de la sesión 1: NO debe tumbar la sesión 2
            primerListener.onDesconectado("old socket closed")
            runCurrent()
            assertTrue(vm.uiState.value.wsConectado)
            assertTrue(vm.uiState.value.esLocalPlayer)
            assertEquals(2, api.wsConnectCount)

            vm.desconectarLocalPlayer()
            runCurrent()
        }

    @Test
    fun `quitarDeCola envia index y path en remove_queue_item`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
            runCurrent()
            api.wsListener?.onStateUpdate(
                RockolaRemoteState(
                    queue = listOf("/music/t1.mp3", "/music/t2.mp3"),
                ),
            )
            runCurrent()

            vm.quitarDeCola(1)
            runCurrent()

            val cmd = api.comandosEnviados.last()
            assertEquals("remove_queue_item", cmd.cmd)
            assertEquals(1, cmd.index)
            assertEquals("/music/t2.mp3", cmd.path)
        }

    @Test
    fun `alternarPausa aplica pausa optimista al engine y al estado remoto`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
            runCurrent()
            api.wsListener?.onConectado()
            api.wsListener?.onClaimResultado(true)
            api.wsListener?.onStateUpdate(RockolaRemoteState(currentTrack = "/music/t1.mp3", paused = false))
            runCurrent()

            vm.alternarPausa()
            runCurrent()

            val cmd = api.comandosEnviados.last()
            assertEquals("pause", cmd.cmd)
            assertEquals(true, cmd.state)
            assertTrue(vm.uiState.value.remoteState.paused)
            assertEquals(true, engine.pausedEstado)

            vm.desconectarLocalPlayer()
            runCurrent()
        }

    @Test
    fun `buscarPosicion envia seek_absolute y actualiza posicion local y engine`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
            runCurrent()
            api.wsListener?.onConectado()
            api.wsListener?.onClaimResultado(true)
            api.wsListener?.onStateUpdate(RockolaRemoteState(currentTrack = "/music/t1.mp3", duration = 200.0))
            runCurrent()

            vm.buscarPosicion(95.0)
            runCurrent()

            val cmd = api.comandosEnviados.last()
            assertEquals("seek_absolute", cmd.cmd)
            assertEquals(95.0, cmd.amount ?: -1.0, 0.01)
            assertEquals(95.0, vm.uiState.value.posicionActualSeg, 0.01)
            assertEquals(95.0, engine.ultimoSeekAbs ?: -1.0, 0.01)

            vm.desconectarLocalPlayer()
            runCurrent()
        }

    @Test
    fun `adelantarORetroceder actualiza engine local y envia seek`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            try {
                vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
                runCurrent()
                api.wsListener?.onConectado()
                api.wsListener?.onClaimResultado(true)
                api.wsListener?.onStateUpdate(RockolaRemoteState(currentTrack = "/music/t1.mp3", duration = 200.0))
                runCurrent()

                vm.buscarPosicion(50.0)
                vm.adelantarORetroceder(10.0)
                runCurrent()

                val cmd = api.comandosEnviados.last()
                assertEquals("seek", cmd.cmd)
                assertEquals(10.0, cmd.amount ?: -1.0, 0.01)
                assertEquals(60.0, engine.ultimoSeekAbs ?: -1.0, 0.01)
            } finally {
                vm.desconectarLocalPlayer()
                runCurrent()
            }
        }

    @Test
    fun `si es desalojado actualiza las letras cuando cambia la cancion`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            try {
                vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
                runCurrent()
                api.wsListener?.onConectado()
                api.wsListener?.onClaimResultado(true)
                api.wsListener?.onStateUpdate(RockolaRemoteState(currentTrack = "/music/t1.mp3", duration = 200.0))
                runCurrent()

                api.wsListener?.onEvicted("replaced")
                runCurrent()
                assertFalse(vm.uiState.value.esLocalPlayer)

                api.letraFake = "[00:01.00]Nueva letra tema 2"
                api.wsListener?.onStateUpdate(RockolaRemoteState(currentTrack = "/music/t2.mp3", duration = 180.0))
                runCurrent()

                assertEquals(listOf("Nueva letra tema 2"), vm.uiState.value.letrasActuales.map { it.text })
            } finally {
                vm.desconectarLocalPlayer()
                runCurrent()
            }
        }

    @Test
    fun `si es desalojado no vuelve a reclamar al reconectar y solo reclama con reclamarControlAudio`() =
        runTest(testDispatcher) {
            val vm = RockolaViewModel(api, engine)
            try {
                vm.conectarEnServidor("http://192.168.1.10:17290/api/v1", "MediaPC")
                runCurrent()
                assertEquals(true, api.ultimoReclamarAlAbrir)
                api.wsListener?.onConectado()
                api.wsListener?.onClaimResultado(true)
                runCurrent()

                api.wsListener?.onEvicted("replaced")
                runCurrent()
                assertTrue(vm.uiState.value.desalojadoDeAudio)
                assertFalse(vm.uiState.value.esLocalPlayer)

                // Reconexión manual o automática no debe reclamar audio automáticamente
                vm.reintentarConexionWs()
                runCurrent()
                assertEquals(false, api.ultimoReclamarAlAbrir)
                api.wsListener?.onConectado()
                runCurrent()
                assertTrue(vm.uiState.value.desalojadoDeAudio)

                // Al presionar el botón, envía claim manual y limpia el estado de desalojo
                vm.reclamarControlAudio()
                runCurrent()
                assertEquals(1, api.claimsManuales)
                api.wsListener?.onClaimResultado(true)
                runCurrent()
                assertTrue(vm.uiState.value.esLocalPlayer)
                assertFalse(vm.uiState.value.desalojadoDeAudio)
            } finally {
                vm.desconectarLocalPlayer()
                runCurrent()
            }
        }
}
