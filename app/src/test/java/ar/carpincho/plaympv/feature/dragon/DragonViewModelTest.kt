/**
 * DragonViewModelTest.kt — Tests unitarios para DragonViewModel.
 *
 * Valida conexión a `/api`, inicio y polling de descargas hasta su finalización,
 * detención manual con `/api/action`, navegación 2 niveles, resolución Dufs y envío
 * de historial a `/api/history/set` al volver del reproductor.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DragonViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private class FakeDragonApi : DragonApi {
        var outcome: ServiceConnectionOutcome = ServiceConnectionOutcome.Success("http://192.168.1.10:17296/api", "mediapc")
        var torrents =
            mutableListOf(
                DragonTorrentItem(
                    md5 = "m1",
                    title = "Serie Alfa",
                    torrentPath = "/torrents/alfa.torrent",
                    category = "Anime",
                    files =
                        listOf(
                            DragonFileItem(
                                index = 1,
                                path = "Alfa/01.mkv",
                                absPath = "/home/user/Videos/Alfa/01.mkv",
                                filename = "01.mkv",
                                size = 500_000_000L,
                                downloaded = true,
                            ),
                            DragonFileItem(
                                index = 2,
                                path = "Alfa/02.mkv",
                                absPath = "/home/user/Videos/Alfa/02.mkv",
                                filename = "02.mkv",
                                size = 600_000_000L,
                                downloaded = false,
                            ),
                        ),
                ),
            )
        val estadosQueue = ArrayDeque<DragonDownloadStatus>()
        var estadoActual: DragonDownloadStatus? = DragonDownloadStatus(state = "idle")
        var descargaIniciada: Pair<String, Int>? = null
        var iniciarDescargaCount = 0
        var descargaDetenidaCount = 0
        var urlResueltaFake: String? = "http://192.168.1.10:17298/Videos/Alfa/01.mkv"
        val historialesGuardados = mutableListOf<DragonHistoryPayload>()

        override suspend fun buscarServidorActivo(
            servidores: List<ServidorConfig>,
            ultimoServidorId: String?,
            puertoDefault: Int,
        ) = outcome

        override suspend fun obtenerTorrents(apiBaseUrl: String) =
            ar.carpincho.plaympv.core.network.HttpResult
                .Ok(torrents.toList())

        override suspend fun obtenerEstado(apiBaseUrl: String): ar.carpincho.plaympv.core.network.HttpResult<DragonDownloadStatus> {
            val st =
                if (estadosQueue.isNotEmpty()) {
                    estadosQueue.removeFirst().also { estadoActual = it }
                } else {
                    estadoActual
                }
            return if (st != null) {
                ar.carpincho.plaympv.core.network.HttpResult
                    .Ok(st)
            } else {
                ar.carpincho.plaympv.core.network.HttpResult
                    .NotFound()
            }
        }

        override suspend fun iniciarDescarga(
            apiBaseUrl: String,
            torrentPath: String,
            fileIndex: Int,
        ): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            iniciarDescargaCount += 1
            descargaIniciada = torrentPath to fileIndex
            return ar.carpincho.plaympv.core.network.HttpResult
                .Ok(Unit)
        }

        override suspend fun detenerDescarga(apiBaseUrl: String): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            descargaDetenidaCount += 1
            estadoActual = DragonDownloadStatus(state = "idle")
            return ar.carpincho.plaympv.core.network.HttpResult
                .Ok(Unit)
        }

        override suspend fun guardarHistorial(
            apiBaseUrl: String,
            payload: DragonHistoryPayload,
        ): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            historialesGuardados += payload
            return ar.carpincho.plaympv.core.network.HttpResult
                .Ok(Unit)
        }

        override suspend fun resolverUrlDufs(
            dufsBaseUrl: String,
            creds: Credenciales?,
            absPath: String,
            torrentRelPath: String?,
        ) = urlResueltaFake?.let {
            ar.carpincho.plaympv.core.network.HttpResult
                .Ok(it)
        } ?: ar.carpincho.plaympv.core.network.HttpResult
            .NotFound("No encontrado")

        override fun urlCaratula(
            apiBaseUrl: String,
            coverUrl: String?,
        ): String? = coverUrl?.let { "http://192.168.1.10:17296$it" }
    }

    private lateinit var api: FakeDragonApi

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        api = FakeDragonApi()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `conectarEnServidor carga series y abrirSerie + navegarAtras respetan 2 niveles`() =
        runTest(testDispatcher) {
            val vm = DragonViewModel(api)
            vm.conectarEnServidor("http://192.168.1.10:17296/api", "mediapc")
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.series.size)
            assertNull(vm.uiState.value.serieSeleccionadaMd5)

            vm.abrirSerie("m1")
            assertEquals("m1", vm.uiState.value.serieSeleccionadaMd5)
            assertEquals(
                listOf("Alfa"),
                vm.uiState.value.folderContents.subfolders
                    .map { it.name },
            )
            vm.entrarSubcarpeta("Alfa")
            assertEquals(2, vm.uiState.value.episodiosOrdenados.size)
            assertTrue(vm.navegarAtras()) // vuelve a raíz de serie

            assertTrue(vm.navegarAtras())
            assertNull(vm.uiState.value.serieSeleccionadaMd5)
            assertFalse(vm.navegarAtras())
        }

    @Test
    fun `iniciarDescarga hace polling hasta terminar y actualizar episodio descargado`() =
        runTest(testDispatcher) {
            val vm = DragonViewModel(api)
            vm.conectarEnServidor("http://192.168.1.10:17296/api", "mediapc")
            advanceUntilIdle()

            api.estadosQueue.addLast(
                DragonDownloadStatus(
                    state = "downloading",
                    filename = "02.mkv",
                    progressPct = 20.0,
                    fileReady = false,
                ),
            )
            api.estadosQueue.addLast(
                DragonDownloadStatus(
                    state = "downloading",
                    filename = "02.mkv",
                    progressPct = 60.0,
                    fileReady = true,
                ),
            )
            api.estadosQueue.addLast(
                DragonDownloadStatus(
                    state = "idle",
                    filename = "",
                    progressPct = 100.0,
                ),
            )

            val serie =
                vm.uiState.value.series
                    .first()
            val ep2 = serie.files[1]
            vm.iniciarDescarga(serie, ep2)
            advanceTimeBy(1100L)
            assertEquals("/torrents/alfa.torrent" to 2, api.descargaIniciada)

            // Simulamos que en backend el archivo quedó marcado como descargado al completar
            api.torrents[0] =
                serie.copy(
                    files = serie.files.map { if (it.index == 2) it.copy(downloaded = true) else it },
                )
            advanceTimeBy(2200L)
            advanceUntilIdle()

            val ep2Actualizado =
                vm.uiState.value.series
                    .first()
                    .files[1]
            assertTrue(ep2Actualizado.downloaded)
            assertEquals(
                "idle",
                vm.uiState.value.downloadStatus
                    ?.state,
            )
            assertNotNull(vm.uiState.value.descargaListaParaAbrir)
            assertEquals(
                2,
                vm.uiState.value.descargaListaParaAbrir
                    ?.second
                    ?.index,
            )
            vm.cerrarDialogoDescargaLista()
            assertNull(vm.uiState.value.descargaListaParaAbrir)
        }

    @Test
    fun `resolverUrlParaReproducir y alVolverDeReproductor sincronizan historial en backend`() =
        runTest(testDispatcher) {
            val vm = DragonViewModel(api)
            vm.conectarEnServidor("http://192.168.1.10:17296/api", "mediapc")
            advanceUntilIdle()

            val serie =
                vm.uiState.value.series
                    .first()
            val ep1 = serie.files.first()
            val url = vm.resolverUrlParaReproducir("http://192.168.1.10:17298/", Credenciales("u", "p"), ep1)
            assertEquals("http://192.168.1.10:17298/Videos/Alfa/01.mkv", url)

            vm.registrarReproduccionIniciada(serie, ep1)
            vm.alVolverDeReproductor(
                posSeg = 300L,
                durSeg = 1200L,
                errorMensaje = null,
                audioTrackKey = "id=7|lang=jpn|title=Japanese",
                subTrackKey = "id=3|lang=spa|title=Spanish",
            )
            advanceUntilIdle()

            assertEquals(1, api.historialesGuardados.size)
            val payload = api.historialesGuardados.first()
            assertEquals("m1", payload.md5)
            assertEquals(1, payload.fileIndex)
            assertEquals(300.0, payload.playbackTime ?: 0.0, 0.1)
            assertEquals(25.0, payload.playbackPct ?: 0.0, 0.1)
            assertEquals(7, payload.audioIdx)
            assertEquals(3, payload.subIdx)
            assertEquals(7, vm.uiState.value.series.first().audioIdx)
            assertEquals(3, vm.uiState.value.series.first().subIdx)
            assertNotNull(vm.uiState.value.infoMensaje)

            vm.detenerDescarga()
            advanceUntilIdle()
            assertEquals(1, api.descargaDetenidaCount)
        }

    @Test
    fun `guardar pistas de Dragon es por serie y permite persistirlas sin progreso de episodio`() =
        runTest(testDispatcher) {
            val vm = DragonViewModel(api)
            vm.conectarEnServidor("http://192.168.1.10:17296/api", "mediapc")
            advanceUntilIdle()

            val serie = vm.uiState.value.series.first()
            vm.registrarReproduccionIniciada(serie, serie.files[1])
            vm.alVolverDeReproductor(
                posSeg = null,
                durSeg = null,
                audioTrackKey = "id=5|lang=eng|title=English",
                subTrackKey = ar.carpincho.plaympv.core.media.TrackPreferenceHelper.SUB_DISABLED,
            )
            advanceUntilIdle()

            val actualizada = vm.uiState.value.series.first()
            val payload = api.historialesGuardados.single()
            assertEquals("m1", payload.md5)
            assertNull(payload.fileIndex)
            assertEquals(5, actualizada.audioIdx)
            assertEquals(-1, actualizada.subIdx)
            assertEquals(5, payload.audioIdx)
            assertEquals(-1, payload.subIdx)
        }

    @Test
    fun `navegacion por subcarpetas irAlActual y marcarComoActual funcionan como el frontend`() =
        runTest(testDispatcher) {
            api.torrents =
                mutableListOf(
                    DragonTorrentItem(
                        md5 = "col1",
                        title = "Saga",
                        originalTitle = "Saga",
                        historyIndex = 1,
                        files =
                            listOf(
                                DragonFileItem(index = 1, path = "Saga/Parte 1/01.mkv", filename = "01.mkv", downloaded = true),
                                DragonFileItem(index = 2, path = "Saga/Parte 2/02.mkv", filename = "02.mkv", downloaded = true),
                            ),
                    ),
                )
            val vm = DragonViewModel(api)
            vm.conectarEnServidor("http://192.168.1.10:17296/api", "mediapc")
            advanceUntilIdle()

            vm.abrirSerie("col1")
            assertEquals(
                listOf("Parte 1", "Parte 2"),
                vm.uiState.value.folderContents.subfolders
                    .map { it.name },
            )

            vm.entrarSubcarpeta("Parte 1")
            assertEquals(listOf("Parte 1"), vm.uiState.value.currentFolderPath)
            assertEquals(
                listOf("01.mkv"),
                vm.uiState.value.episodiosOrdenados
                    .map { it.filename },
            )

            // Back sube a raíz de la serie antes de salir de la serie
            assertTrue(vm.navegarAtras())
            assertTrue(
                vm.uiState.value.currentFolderPath
                    .isEmpty(),
            )
            assertEquals("col1", vm.uiState.value.serieSeleccionadaMd5)

            // Ir al siguiente salta a Parte 2 donde está #2
            vm.irAlActual()
            assertEquals(listOf("Parte 2"), vm.uiState.value.currentFolderPath)
            assertEquals(2, vm.uiState.value.scrollTargetFileIndex)

            // Marcar como actual guarda en backend
            val ep2 =
                vm.uiState.value.episodiosOrdenados
                    .first()
            vm.marcarComoActual(vm.uiState.value.serieActual!!, ep2)
            advanceUntilIdle()
            assertEquals(
                2,
                vm.uiState.value.serieActual
                    ?.historyIndex,
            )
            assertEquals(1, api.historialesGuardados.size)
        }

    @Test
    fun `doble pulsacion rapida en iniciarDescarga no dispara dos descargas concurrentes`() =
        runTest(testDispatcher) {
            val vm = DragonViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "mediapc", "192.168.1.10")), "1")
            advanceUntilIdle()

            val serie =
                vm.uiState.value.series
                    .first()
            val archivo = serie.files[1]
            vm.iniciarDescarga(serie, archivo)
            vm.iniciarDescarga(serie, archivo)
            advanceUntilIdle()

            assertEquals(1, api.iniciarDescargaCount)
        }
}
