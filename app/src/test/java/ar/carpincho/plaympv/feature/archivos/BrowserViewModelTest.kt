/**
 * BrowserViewModelTest.kt — Tests del ViewModel principal para flujos TV/navegación/borrado.
 *
 * Prueba conexión, diálogo de retomar mate, navegación con breadcrumbs y Back, ordenamiento,
 * filtros rápidos, "Seguir viendo", gestión de servidores sin duplicados, errores HTTP
 * diferenciados, cancelación de requests previos y flujo post-reproducción.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.media.DufsResponse
import ar.carpincho.plaympv.core.media.LastState
import ar.carpincho.plaympv.core.media.MediaFilter
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.storage.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowserViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private val testServer =
        ServidorConfig(
            id = "srv-test",
            alias = "Laguna Test",
            host = "192.168.1.99",
            respaldo = "192.168.1.99",
            usuario = "demo_user",
            password = "secret",
        )

    private class FakePrefs(
        iniciales: List<ServidorConfig>,
    ) : AppPreferences {
        var ultimoEstado: LastState? = null
        var servidores: List<ServidorConfig> = iniciales
        var ultimoServidorId: String? = null
        var ocultos: Boolean = false
        var orden: SortMode = SortMode.SIZE
        var reproduccionPendiente: String? = null
        var playerSettings: PlayerSettings = PlayerSettings()
        val progresos = mutableMapOf<String, VideoProgress>()

        var fallarGuardarServidores: Boolean = false

        override fun cargarEstado(): LastState? = ultimoEstado

        override fun guardarEstado(estado: LastState) {
            ultimoEstado = estado
        }

        override fun cargarServidores(): List<ServidorConfig> = servidores

        override fun guardarServidores(lista: List<ServidorConfig>): Boolean {
            if (fallarGuardarServidores) return false
            servidores = lista
            return true
        }

        override fun cargarUltimoServidorId(): String? = ultimoServidorId

        override fun guardarUltimoServidorId(id: String?) {
            ultimoServidorId = id
        }

        override fun mostrarOcultos(): Boolean = ocultos

        override fun setMostrarOcultos(valor: Boolean) {
            ocultos = valor
        }

        override fun modoOrdenDefault(): SortMode = orden

        override fun setModoOrdenDefault(modo: SortMode) {
            orden = modo
        }

        override fun cargarReproduccionPendiente(): String? = reproduccionPendiente

        override fun guardarReproduccionPendiente(url: String?) {
            reproduccionPendiente = url
        }

        override fun cargarPlayerSettings(): PlayerSettings = playerSettings

        override fun guardarPlayerSettings(settings: PlayerSettings) {
            playerSettings = settings
        }

        override fun cargarTodosProgresos(): Map<String, VideoProgress> = progresos.toMap()

        override fun guardarProgresoVideo(
            urlLimpia: String,
            progreso: VideoProgress?,
        ) {
            if (progreso == null) progresos.remove(urlLimpia) else progresos[urlLimpia] = progreso
        }
    }

    private class FakeDufsApi : DufsApi {
        val respuestasPorUrl = mutableMapOf<String, DufsResponse?>()
        val resultadosDetalladosPorUrl = mutableMapOf<String, DirectoryResult>()
        val delaysPorUrl = mutableMapOf<String, Long>()
        var urlsBorradas = mutableListOf<String>()
        var borradoExitoso = true
        var resultadoConexion: ConnectionOutcome = ConnectionOutcome.Success("http://192.168.1.99:17298/", null)
        var ultimoPuertosConsultados: List<String> = emptyList()

        override suspend fun probarConexion(
            url: String,
            creds: Credenciales?,
        ): ProbeResult = ProbeResult.Success

        override suspend fun buscarUrlActiva(
            host: String,
            respaldo: String?,
            creds: Credenciales?,
            puertos: List<String>,
        ): ConnectionOutcome {
            ultimoPuertosConsultados = puertos
            return resultadoConexion
        }

        override suspend fun obtenerDirectorioDetallado(
            urlActual: String,
            modoOrden: SortMode,
            orden: SortDirection,
            creds: Credenciales?,
            forzarRecarga: Boolean,
        ): DirectoryResult {
            if (forzarRecarga) recargasForzadas += urlActual
            val demora = delaysPorUrl[urlActual] ?: 0L
            if (demora > 0L) delay(demora)
            resultadosDetalladosPorUrl[urlActual]?.let { return it }
            val resp = respuestasPorUrl[urlActual]
            return if (resp != null) {
                DirectoryResult.Success(resp)
            } else {
                DirectoryResult.Error("Fallo simulado")
            }
        }

        override suspend fun obtenerDirectorio(
            urlActual: String,
            modoOrden: SortMode,
            orden: SortDirection,
            creds: Credenciales?,
            forzarRecarga: Boolean,
        ): ar.carpincho.plaympv.core.network.HttpResult<DufsResponse> =
            when (val detallado = obtenerDirectorioDetallado(urlActual, modoOrden, orden, creds, forzarRecarga)) {
                is DirectoryResult.Success ->
                    ar.carpincho.plaympv.core.network.HttpResult
                        .Ok(detallado.response)
                is DirectoryResult.Unauthorized ->
                    ar.carpincho.plaympv.core.network.HttpResult
                        .Unauthorized(detallado.code)
                is DirectoryResult.NotFound ->
                    ar.carpincho.plaympv.core.network.HttpResult
                        .NotFound(detallado.url)
                is DirectoryResult.Error ->
                    ar.carpincho.plaympv.core.network.HttpResult
                        .HttpError(500, detallado.mensaje)
            }

        var borradoResultadoOverride: ar.carpincho.plaympv.core.network.HttpResult<Unit>? = null
        val recargasForzadas = mutableListOf<String>()

        override suspend fun borrarArchivo(
            url: String,
            creds: Credenciales?,
            urlBase: String?,
        ): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            urlsBorradas.add(url)
            borradoResultadoOverride?.let { return it }
            return if (borradoExitoso) {
                ar.carpincho.plaympv.core.network.HttpResult
                    .Ok(Unit)
            } else {
                ar.carpincho.plaympv.core.network.HttpResult
                    .HttpError(403)
            }
        }

        override fun limpiarCache() {}
    }

    private lateinit var prefs: FakePrefs
    private lateinit var api: FakeDufsApi

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        prefs = FakePrefs(listOf(testServer))
        api = FakeDufsApi()
        api.respuestasPorUrl["http://192.168.1.99:17298/"] =
            DufsResponse(
                paths =
                    listOf(
                        DufsPathItem("Anime", "Dir", 2, 1000L),
                        DufsPathItem("peli.mkv", "File", 10_000L, 2000L),
                        DufsPathItem("tema.mp3", "File", 3_000L, 3000L),
                    ),
                allowDelete = true,
            )
        api.respuestasPorUrl["http://192.168.1.99:17298/Anime/"] =
            DufsResponse(
                paths = listOf(DufsPathItem("ep01.mkv", "File", 5_000L, 4000L)),
                allowDelete = true,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `conectar con estado guardado ofrece retomar el mate y navega al aceptar`() =
        runTest {
            prefs.ultimoEstado = LastState("http://192.168.1.99:17298/", "http://192.168.1.99:17298/Anime/")
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })

            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val statePrompt = vm.uiState.value
            assertEquals(ScreenMode.BROWSING, statePrompt.screen)
            assertEquals("/Anime", statePrompt.resumePromptRelativePath)
            assertEquals(testServer.id, statePrompt.ultimoServidorId)
            assertEquals(testServer.id, prefs.ultimoServidorId)

            vm.responderRetomar(retomar = true)
            advanceUntilIdle()

            val stateBrowsing = vm.uiState.value
            assertNull(stateBrowsing.resumePromptRelativePath)
            assertEquals("http://192.168.1.99:17298/Anime/", stateBrowsing.urlActual)
            assertEquals(1, stateBrowsing.items.size)
            assertEquals("ep01.mkv", stateBrowsing.items.first().nombre)
        }

    @Test
    fun `navegar hacia adentro, volver atras y regresar a lagunas desde raiz`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val carpeta =
                vm.uiState.value.items
                    .first { it.tipo == MediaKind.DIRECTORY }
            vm.abrirItem(carpeta)
            advanceUntilIdle()

            assertEquals("http://192.168.1.99:17298/Anime/", vm.uiState.value.urlActual)
            assertEquals(2, vm.uiState.value.breadcrumbs.size)

            vm.navegarAtras()
            advanceUntilIdle()
            assertEquals("http://192.168.1.99:17298/", vm.uiState.value.urlActual)

            vm.navegarAtras()
            advanceUntilIdle()
            assertEquals(ScreenMode.SERVER_SELECT, vm.uiState.value.screen)
        }

    @Test
    fun `post reproduccion permite borrar archivo y limpia su progreso`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val peli =
                vm.uiState.value.items
                    .first { it.nombre == "peli.mkv" }
            vm.registrarReproduccionIniciada(peli.url)
            vm.alVolverDeReproductor(posSeg = 60L, durSeg = 600L)
            assertNotNull(vm.progresoPara(peli.url))

            assertEquals(peli.url, vm.uiState.value.postPlaybackUrl)
            assertTrue(vm.uiState.value.allowDelete)

            vm.solicitarConfirmacionBorrado()
            assertEquals(peli.url, vm.uiState.value.deleteConfirmUrl)
            val info = vm.uiState.value.deleteConfirmInfo
            assertNotNull(info)
            assertEquals("Laguna Test", info?.servidorAlias)
            assertEquals("192.168.1.99", info?.servidorHost)
            assertEquals("/peli.mkv", info?.rutaCompletaDecodificada)
            assertEquals(peli.tamanoFormateado, info?.tamanoFormateado)
            assertEquals(peli.fechaFormateada, info?.fechaFormateada)

            vm.confirmarBorrado()
            advanceUntilIdle()

            assertEquals(listOf(peli.url), api.urlsBorradas)
            assertNull(vm.uiState.value.deleteConfirmUrl)
            assertNull(vm.uiState.value.postPlaybackUrl)
            assertNull(vm.progresoPara(peli.url))
        }

    @Test
    fun `solicitarConfirmacionBorrado rechaza carpeta, traversal o item ausente sin abrir dialogo`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            // Carpeta del listado actual ("Series")
            vm.alVolverDeReproductor(posSeg = 10L, durSeg = 100L, playedUrl = "http://192.168.1.99:17298/Series")
            vm.solicitarConfirmacionBorrado()
            assertNull(vm.uiState.value.deleteConfirmUrl)
            assertNotNull(vm.uiState.value.errorMensaje)

            // Traversal
            vm.alVolverDeReproductor(posSeg = 10L, durSeg = 100L, playedUrl = "http://192.168.1.99:17298/../peli.mkv")
            vm.solicitarConfirmacionBorrado()
            assertNull(vm.uiState.value.deleteConfirmUrl)

            // Item inexistente en listado actual
            vm.alVolverDeReproductor(posSeg = 10L, durSeg = 100L, playedUrl = "http://192.168.1.99:17298/fantasma.mkv")
            vm.solicitarConfirmacionBorrado()
            assertNull(vm.uiState.value.deleteConfirmUrl)
        }

    @Test
    fun `timeout u offline en DELETE dice que no pudo confirmar y recarga el listado`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val peli =
                vm.uiState.value.items
                    .first { it.nombre == "peli.mkv" }
            api.borradoResultadoOverride =
                ar.carpincho.plaympv.core.network.HttpResult
                    .Timeout()
            vm.alVolverDeReproductor(posSeg = 60L, durSeg = 600L, playedUrl = peli.url)
            vm.solicitarConfirmacionBorrado()
            vm.confirmarBorrado()
            advanceUntilIdle()

            val err =
                vm.uiState.value.errorMensaje
                    .orEmpty()
            assertTrue(err.contains("No pude confirmar si se borró"))
            assertTrue(!err.contains("No se pudo borrar"))
            assertTrue(api.recargasForzadas.contains("http://192.168.1.99:17298/"))
        }

    @Test
    fun `404 en DELETE trata como ya no existia, limpia progreso y recarga`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val peli =
                vm.uiState.value.items
                    .first { it.nombre == "peli.mkv" }
            vm.registrarReproduccionIniciada(peli.url)
            vm.alVolverDeReproductor(posSeg = 60L, durSeg = 600L)
            assertNotNull(vm.progresoPara(peli.url))

            api.borradoResultadoOverride =
                ar.carpincho.plaympv.core.network.HttpResult
                    .NotFound()
            vm.solicitarConfirmacionBorrado()
            vm.confirmarBorrado()
            advanceUntilIdle()

            assertNull(vm.progresoPara(peli.url))
            assertNull(vm.uiState.value.errorMensaje)
            assertTrue(api.recargasForzadas.contains("http://192.168.1.99:17298/"))
            assertTrue(
                vm.uiState.value.infoMensaje
                    .orEmpty()
                    .contains("ya no existía"),
            )
        }

    @Test
    fun `sorprendeme y alternar orden funcionan correctamente`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val azar = vm.elegirArchivoAlAzar()
            assertNotNull(azar)
            assertTrue(azar!!.nombre == "peli.mkv" || azar.nombre == "tema.mp3")

            val ordenInicial = vm.uiState.value.sortMode
            val nuevoModo = UrlAuthHelper.alternarModoOrden(ordenInicial)
            vm.seleccionarOrden(nuevoModo, UrlAuthHelper.obtenerDireccionOrden(nuevoModo))
            advanceUntilIdle()
            assertEquals(SortMode.NAME, vm.uiState.value.sortMode)
            assertTrue(ordenInicial != vm.uiState.value.sortMode)
        }

    @Test
    fun `tres fallos consecutivos muestran alerta de servidor caido`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            api.respuestasPorUrl["http://192.168.1.99:17298/"] = null
            repeat(3) {
                vm.recargarDirectorio()
                advanceUntilIdle()
            }

            assertTrue(vm.uiState.value.fallosConsecutivos >= 3)
            assertNotNull(vm.uiState.value.errorMensaje)
        }

    @Test
    fun `registrarReproduccionIniciada persiste url y se limpia al cerrar post reproduccion`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            val url = "http://192.168.1.99:17298/peli.mkv"

            vm.registrarReproduccionIniciada(url)
            assertEquals(url, prefs.reproduccionPendiente)

            vm.alVolverDeReproductor()
            assertEquals(url, vm.uiState.value.postPlaybackUrl)

            vm.cerrarPostReproduccion()
            assertNull(prefs.reproduccionPendiente)
        }

    @Test
    fun `playerSettings por defecto tiene 200MiB gpu-next y profile default y persiste cambios`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            assertEquals(200, vm.uiState.value.playerSettings.demuxerMaxMiB)
            assertEquals("gpu-next", vm.uiState.value.playerSettings.vo)
            assertEquals(false, vm.uiState.value.playerSettings.profileFast)
            assertEquals(false, vm.uiState.value.playerSettings.useExternalPlayer)

            val nuevos = PlayerSettings(demuxerMaxMiB = 150, vo = "gpu", profileFast = true, useExternalPlayer = true)
            vm.actualizarPlayerSettings(nuevos)
            assertEquals(nuevos.sanitized(), vm.uiState.value.playerSettings)
            assertEquals(nuevos.sanitized(), prefs.playerSettings)
        }

    @Test
    fun `progreso de video guarda posicion intermedia y limpia al superar 95 porciento`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." }, clockMs = { 10_000L })
            val url = "http://192.168.1.99:17298/peli.mkv"

            vm.registrarReproduccionIniciada(url)
            vm.alVolverDeReproductor(posSeg = 120L, durSeg = 240L)
            assertEquals(VideoProgress(120L, 240L, "peli.mkv", "", 10_000L), vm.progresoPara(url))

            vm.registrarReproduccionIniciada(url)
            vm.alVolverDeReproductor(posSeg = 235L, durSeg = 240L)
            assertNull(vm.progresoPara(url))
        }

    @Test
    fun `al volver de reproductor tras recrear actividad restaura la carpeta donde estaba y muestra dialogo post-reproduccion`() =
        runTest {
            val urlBase = "http://192.168.1.99:17298/"
            val urlCarpeta = "http://192.168.1.99:17298/Series/"
            val urlVideo = "http://192.168.1.99:17298/Series/cap1.mkv"
            prefs.ultimoEstado = LastState(urlBase = urlBase, urlActual = urlCarpeta)
            prefs.reproduccionPendiente = urlVideo
            api.respuestasPorUrl[urlCarpeta] =
                DufsResponse(
                    paths = listOf(DufsPathItem(name = "cap1.mkv", pathType = "File", size = 5000L)),
                )

            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.alVolverDeReproductor(posSeg = 100L, durSeg = 400L)
            advanceUntilIdle()

            assertEquals(ScreenMode.BROWSING, vm.uiState.value.screen)
            assertEquals(urlCarpeta, vm.uiState.value.urlActual)
            assertEquals(urlVideo, vm.uiState.value.postPlaybackUrl)
        }

    @Test
    fun `error del reproductor no abre dialogo post reproduccion ni borra progreso previo`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            val url = "http://192.168.1.99:17298/peli.mkv"

            vm.registrarReproduccionIniciada(url)
            vm.alVolverDeReproductor(posSeg = 100L, durSeg = 400L)
            vm.cerrarPostReproduccion()

            vm.registrarReproduccionIniciada(url)
            vm.alVolverDeReproductor(posSeg = 0L, durSeg = 0L, errorMensaje = "ExoPlayer falló")

            assertNull(vm.uiState.value.postPlaybackUrl)
            assertEquals("ExoPlayer falló", vm.uiState.value.errorMensaje)
            assertEquals(100L, vm.progresoPara(url)?.posSeg)
        }

    @Test
    fun `filtros rapidos de tipo y texto con Back ordenado y seguir viendo por servidor`() =
        runTest {
            var ahora = 1000L
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." }, clockMs = { ahora })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            // Filtros combinados
            vm.actualizarFiltroTipo(MediaFilter.AUDIO)
            assertEquals(
                listOf("tema.mp3"),
                vm.uiState.value.itemsFiltrados
                    .map { it.nombre },
            )
            vm.actualizarFiltro("TEMA")
            assertEquals(1, vm.uiState.value.itemsFiltrados.size)

            // Back limpia texto primero, luego tipo
            assertTrue(vm.navegarAtras())
            assertEquals("", vm.uiState.value.filtroQuery)
            assertEquals(MediaFilter.AUDIO, vm.uiState.value.filtroTipo)

            assertTrue(vm.navegarAtras())
            assertEquals(MediaFilter.ALL, vm.uiState.value.filtroTipo)

            // Seguir viendo solo muestra items del servidor actual
            val peliUrl = "http://192.168.1.99:17298/peli.mkv"
            vm.registrarReproduccionIniciada(peliUrl)
            vm.alVolverDeReproductor(posSeg = 60L, durSeg = 500L)
            vm.cerrarPostReproduccion()

            prefs.guardarProgresoVideo(
                "http://10.0.0.5:17298/ajena.mkv",
                VideoProgress(50L, 500L, "ajena.mkv", "http://10.0.0.5:17298/", 2000L),
            )
            // Forzamos recarga en estado
            ahora = 3000L
            vm.registrarReproduccionIniciada(peliUrl)
            vm.alVolverDeReproductor(posSeg = 80L, durSeg = 500L)
            vm.cerrarPostReproduccion()

            val seguir = vm.uiState.value.continuarViendo
            assertEquals(1, seguir.size)
            assertEquals(peliUrl, seguir.first().first)

            vm.eliminarProgresoVideo(peliUrl)
            assertTrue(
                vm.uiState.value.continuarViendo
                    .isEmpty(),
            )
        }

    @Test
    fun `cancela carga de directorio vieja ante navegacion rapida y clasifica 404`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val lentaUrl = "http://192.168.1.99:17298/Lenta/"
            api.delaysPorUrl[lentaUrl] = 2_000L
            api.respuestasPorUrl[lentaUrl] = DufsResponse(paths = listOf(DufsPathItem("viejo.mkv", "File", 100L)))

            val carpetaLenta =
                vm.uiState.value.items
                    .first { it.tipo == MediaKind.DIRECTORY }
                    .copy(url = lentaUrl)
            val carpetaRapida =
                vm.uiState.value.items
                    .first { it.tipo == MediaKind.DIRECTORY }

            vm.abrirItem(carpetaLenta)
            vm.abrirItem(carpetaRapida)
            advanceUntilIdle()

            assertEquals("http://192.168.1.99:17298/Anime/", vm.uiState.value.urlActual)
            assertEquals(
                listOf("ep01.mkv"),
                vm.uiState.value.items
                    .map { it.nombre },
            )

            api.resultadosDetalladosPorUrl["http://192.168.1.99:17298/Anime/"] =
                DirectoryResult.NotFound("http://192.168.1.99:17298/Anime/")
            vm.recargarDirectorio(forzar = true)
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.errorMensaje
                    ?.contains("404") == true,
            )
        }

    @Test
    fun `rechaza servidores duplicados y permite eliminar hasta dejar lista vacia`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })

            val errDuplicado =
                vm.guardarServidor(
                    ServidorConfig(id = "", alias = "Otro", host = "http://192.168.1.99/"),
                )
            assertNotNull(errDuplicado)

            val errNuevo =
                vm.guardarServidor(
                    ServidorConfig(id = "", alias = "Nuevo", host = "192.168.1.50"),
                )
            assertNull(errNuevo)
            assertEquals(2, vm.uiState.value.servidores.size)

            vm.eliminarServidor(testServer.id)
            val segundoId =
                vm.uiState.value.servidores
                    .first()
                    .id
            vm.eliminarServidor(segundoId)
            assertTrue(
                vm.uiState.value.servidores
                    .isEmpty(),
            )
        }

    @Test
    fun `notificacion de borrado se limpia manualmente al navegar o al iniciar reproduccion`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val peli =
                vm.uiState.value.items
                    .first { it.nombre == "peli.mkv" }
            vm.registrarReproduccionIniciada(peli.url)
            vm.alVolverDeReproductor()
            vm.solicitarConfirmacionBorrado()
            vm.confirmarBorrado()
            advanceUntilIdle()

            assertNotNull(vm.uiState.value.infoMensaje)
            vm.limpiarInfoMensaje()
            assertNull(vm.uiState.value.infoMensaje)

            // También se limpia al abrir otra carpeta
            vm.registrarReproduccionIniciada(peli.url)
            vm.alVolverDeReproductor()
            vm.solicitarConfirmacionBorrado()
            vm.confirmarBorrado()
            advanceUntilIdle()
            assertNotNull(vm.uiState.value.infoMensaje)

            val carpeta =
                vm.uiState.value.items
                    .first { it.tipo == MediaKind.DIRECTORY }
            vm.abrirItem(carpeta)
            advanceUntilIdle()
            assertNull(vm.uiState.value.infoMensaje)
        }

    @Test
    fun `autoplay shuffle y playedUrl en playlist atribuyen progreso al ultimo archivo reproducido`() =
        runTest {
            val vm = BrowserViewModel(api, prefs, subnetProvider = { "192.168.0." }, clockMs = { 5000L })
            vm.conectarServidor(testServer)
            advanceUntilIdle()

            assertEquals(false, vm.uiState.value.playerSettings.autoplayEnabled)
            assertEquals(false, vm.uiState.value.playerSettings.shuffleEnabled)

            vm.alternarAutoplay()
            vm.alternarShuffle()
            assertEquals(true, vm.uiState.value.playerSettings.autoplayEnabled)
            assertEquals(true, vm.uiState.value.playerSettings.shuffleEnabled)
            assertEquals(true, prefs.playerSettings.shuffleEnabled)

            val urlInicial = "http://192.168.1.99:17298/peli.mkv"
            val urlSiguiente = "http://192.168.1.99:17298/tema.mp3"
            vm.registrarReproduccionIniciada(urlInicial)
            vm.alVolverDeReproductor(posSeg = 45L, durSeg = 200L, playedUrl = urlSiguiente)

            assertNull(vm.progresoPara(urlInicial))
            assertEquals(45L, vm.progresoPara(urlSiguiente)?.posSeg)
            assertEquals(urlSiguiente, vm.uiState.value.postPlaybackUrl)
        }

    @Test
    fun `conectarUltimoServidorSiCorresponde conecta al ultimo usado y no hace nada sin servidores`() =
        runTest {
            val prefsVacias = FakePrefs(emptyList())
            val vmVacio = BrowserViewModel(api, prefsVacias, subnetProvider = { "192.168.0." }, clockMs = { 5000L })
            vmVacio.conectarUltimoServidorSiCorresponde()
            advanceUntilIdle()
            assertEquals(ScreenMode.SERVER_SELECT, vmVacio.uiState.value.screen)

            val otroServidor = testServer.copy(id = "srv-2", alias = "Otro Server", host = "192.168.1.50")
            val prefsConUltimo =
                FakePrefs(listOf(otroServidor, testServer)).apply {
                    ultimoServidorId = testServer.id
                }
            val vmConUltimo = BrowserViewModel(api, prefsConUltimo, subnetProvider = { "192.168.0." }, clockMs = { 5000L })
            vmConUltimo.conectarUltimoServidorSiCorresponde()
            advanceUntilIdle()

            assertEquals(ScreenMode.BROWSING, vmConUltimo.uiState.value.screen)
            assertEquals(testServer.alias, vmConUltimo.uiState.value.serverAliasConectado)
        }

    @Test
    fun `guardarServidor informa error visible y no actualiza lista si falla el cifrado`() =
        runTest {
            val prefsConFallo =
                FakePrefs(listOf(testServer)).apply {
                    fallarGuardarServidores = true
                }
            val vm = BrowserViewModel(api, prefsConFallo, subnetProvider = { "192.168.0." }, clockMs = { 5000L })
            val error =
                vm.guardarServidor(
                    ServidorConfig(
                        id = "srv-nuevo",
                        alias = "Nuevo",
                        host = "192.168.1.99",
                        usuario = "demo_user",
                        password = "123",
                    ),
                )
            assertNotNull(error)
            assertEquals(1, vm.uiState.value.servidores.size)
            assertEquals(
                testServer.id,
                vm.uiState.value.servidores
                    .single()
                    .id,
            )
        }

    @Test
    fun `eliminarServidor comprueba guardarServidores, muestra error si falla y purga progreso y miniaturas al borrar`() =
        runTest {
            val otroServer = ServidorConfig(id = "srv-2", alias = "Otro", host = "192.168.1.50")
            val prefsLocal =
                FakePrefs(listOf(testServer, otroServer)).apply {
                    ultimoServidorId = testServer.id
                    progresos["http://192.168.1.99:17298/peli.mkv"] =
                        VideoProgress(posSeg = 30L, durSeg = 120L, urlBase = "http://192.168.1.99:17298/")
                    progresos["http://192.168.1.50:17298/otro.mkv"] =
                        VideoProgress(posSeg = 20L, durSeg = 120L, urlBase = "http://192.168.1.50:17298/")
                    fallarGuardarServidores = true
                }
            val hostsPurgados = mutableListOf<Set<String>>()
            val vm =
                BrowserViewModel(
                    dufsApi = api,
                    prefs = prefsLocal,
                    subnetProvider = { "192.168.0." },
                    onPurgarMiniaturas = { hostsPurgados += it },
                )

            // Si guardarServidores falla, no actualiza UI ni purga nada y muestra error
            vm.eliminarServidor(testServer.id)
            assertEquals(2, vm.uiState.value.servidores.size)
            assertEquals(testServer.id, vm.uiState.value.ultimoServidorId)
            assertEquals(2, prefsLocal.progresos.size)
            assertTrue(hostsPurgados.isEmpty())
            assertNotNull(vm.uiState.value.errorMensaje)

            // Si guardarServidores tiene éxito, elimina y purga solo el progreso y miniaturas de ese servidor
            prefsLocal.fallarGuardarServidores = false
            vm.eliminarServidor(testServer.id)
            assertEquals(
                listOf(otroServer.id),
                vm.uiState.value.servidores
                    .map { it.id },
            )
            assertNull(vm.uiState.value.ultimoServidorId)
            assertNull(prefsLocal.progresos["http://192.168.1.99:17298/peli.mkv"])
            assertNotNull(prefsLocal.progresos["http://192.168.1.50:17298/otro.mkv"])
            assertEquals(1, hostsPurgados.size)
            assertTrue(
                hostsPurgados
                    .single()
                    .contains("192.168.1.99"),
            )
        }

    @Test
    fun `conectarServidor y probarServidor respetan puertoDufs configurado`() =
        runTest {
            val api = FakeDufsApi()
            val customSrv = testServer.copy(puertoDufs = 5000)
            val vm =
                BrowserViewModel(
                    dufsApi = api,
                    prefs = FakePrefs(listOf(testServer, customSrv)),
                    subnetProvider = { "192.168.1." },
                )

            vm.probarServidor(testServer)
            assertEquals(listOf("17298", "80"), api.ultimoPuertosConsultados)

            vm.probarServidor(customSrv)
            assertEquals(listOf("5000"), api.ultimoPuertosConsultados)

            vm.conectarServidor(customSrv)
            advanceUntilIdle()
            assertEquals(listOf("5000"), api.ultimoPuertosConsultados)
        }

    @Test
    fun `conectarServidor sin Dufs abre seleccion de servicio sin Dufs ni Dragon`() =
        runTest {
            val api =
                FakeDufsApi().apply {
                    resultadoConexion = ConnectionOutcome.Failed("Dufs caído")
                }
            val discovery =
                ar.carpincho.plaympv.core.discovery.SuiteServiceProber { _, alias, _ ->
                    ar.carpincho.plaympv.core.discovery.ServiciosDisponibles(
                        linksApiBase = "http://192.168.1.99:17292/api",
                        dragonApiBase = "http://192.168.1.99:17296/api",
                        rockolaApiBase = "http://192.168.1.99:17290/api/v1",
                        aliasSugerido = alias,
                    )
                }
            val vm =
                BrowserViewModel(
                    dufsApi = api,
                    prefs = FakePrefs(listOf(testServer)),
                    suiteDiscovery = discovery,
                    subnetProvider = { "192.168.1." },
                )

            vm.conectarServidor(testServer)
            advanceUntilIdle()

            val st = vm.uiState.value
            assertEquals(ScreenMode.SERVER_MODE_CHOICE, st.screen)
            assertEquals("", st.urlBase)
            assertEquals("http://192.168.1.99:17292/api", st.linksApiBaseDisponible)
            assertEquals("http://192.168.1.99:17290/api/v1", st.rockolaApiBaseDisponible)
            assertNull(st.dragonApiBaseDisponible)
        }
}
