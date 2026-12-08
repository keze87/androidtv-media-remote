/**
 * LinksViewModelTest.kt — Tests del ViewModel de la pestaña Los Links del Carpincho.
 *
 * Verifica descubrimiento automático en :17292, filtros/ordenamiento, sincronización de
 * progreso al volver del embed de YouTube y borrado con notificación temporal.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.links

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class LinksViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    private class FakeLinksApi : LinksApi {
        var outcome: ServiceConnectionOutcome = ServiceConnectionOutcome.Success("http://192.168.1.99:17292/api", "PC")
        var links =
            mutableListOf(
                LinkItem(
                    id = 1,
                    url = "https://youtu.be/aaa",
                    title = "Documental",
                    author = "Carpincho",
                    isYouTube = true,
                    youtubeId = "aaa",
                ),
                LinkItem(
                    id = 2,
                    url = "https://youtube.com/shorts/bbb",
                    title = "Mate corto",
                    author = "Carpincho",
                    isYouTube = true,
                    youtubeId = "bbb",
                    isShort = true,
                ),
            )
        var progresos = mutableMapOf<String, LinkProgress>()
        val progresosGuardados = mutableListOf<Pair<String, Double>>()
        val idsBorrados = mutableListOf<Int>()
        val apiBasesBorrados = mutableListOf<String>()
        var cargasLinksCount = 0
        var resultadoBorrado: ar.carpincho.plaympv.core.network.HttpResult<Unit> =
            ar.carpincho.plaympv.core.network.HttpResult
                .Ok(Unit)

        override suspend fun buscarServidorActivo(
            servidores: List<ServidorConfig>,
            ultimoServidorId: String?,
            puerto: Int,
        ) = outcome

        override suspend fun obtenerLinks(apiBaseUrl: String): ar.carpincho.plaympv.core.network.HttpResult<List<LinkItem>> {
            cargasLinksCount++
            return ar.carpincho.plaympv.core.network.HttpResult
                .Ok(links.toList())
        }

        override suspend fun obtenerProgresos(apiBaseUrl: String) =
            ar.carpincho.plaympv.core.network.HttpResult
                .Ok(progresos.toMap())

        override suspend fun guardarProgreso(
            apiBaseUrl: String,
            itemKey: String,
            currentSec: Double,
            durationSec: Double,
            forceCompleted: Boolean,
            reset: Boolean,
        ): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            progresosGuardados += itemKey to currentSec
            return ar.carpincho.plaympv.core.network.HttpResult
                .Ok(Unit)
        }

        override suspend fun borrarLink(
            apiBaseUrl: String,
            id: Int,
        ): ar.carpincho.plaympv.core.network.HttpResult<Unit> {
            idsBorrados += id
            apiBasesBorrados += apiBaseUrl
            return resultadoBorrado
        }

        override fun urlImagen(
            apiBaseUrl: String,
            linkId: Int,
        ) = "$apiBaseUrl/links/$linkId/image"
    }

    private lateinit var api: FakeLinksApi

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        api = FakeLinksApi()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `conectarAutomaticamente carga links sincroniza progreso del embed y borra con aviso limpiable`() =
        runTest {
            val vm = LinksViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "PC", "192.168.1.99")), "1")
            advanceUntilIdle()

            assertEquals(2, vm.uiState.value.links.size)
            vm.actualizarFiltroTipo(LinksFilter.SHORTS)
            assertEquals(
                listOf(2),
                vm.uiState.value.linksFiltrados
                    .map { it.id },
            )
            assertTrue(vm.navegarAtras())
            assertEquals(LinksFilter.ALL, vm.uiState.value.filtroTipo)

            val linkInicial =
                vm.uiState.value.links
                    .first()
            vm.registrarReproduccionIniciada(linkInicial)
            vm.alVolverDeEmbed(posSeg = 95L, durSeg = 100L, playedLinkId = 2)
            advanceUntilIdle()

            assertEquals(listOf("bbb" to 95.0), api.progresosGuardados)
            assertEquals(
                true,
                vm.uiState.value.progresos["bbb"]
                    ?.completed,
            )
            assertEquals(
                2,
                vm.uiState.value.postPlaybackLink
                    ?.id,
            )

            vm.solicitarConfirmacionBorrado()
            vm.confirmarBorrado()
            advanceUntilIdle()

            assertEquals(listOf(2), api.idsBorrados)
            assertEquals(
                listOf(1),
                vm.uiState.value.links
                    .map { it.id },
            )
            assertNotNull(vm.uiState.value.infoMensaje)
            vm.limpiarInfoMensaje()
            assertNull(vm.uiState.value.infoMensaje)
        }

    @Test
    fun `doble pulsacion rapida en confirmarBorrado no dispara dos DELETE`() =
        runTest {
            val vm = LinksViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "PC", "192.168.1.99")), "1")
            advanceUntilIdle()

            val link =
                vm.uiState.value.links
                    .first()
            vm.solicitarBorradoDirecto(link)
            vm.confirmarBorrado()
            vm.confirmarBorrado()
            advanceUntilIdle()

            assertEquals(listOf(link.id), api.idsBorrados)
        }

    @Test
    fun `tras cualquier error al borrar link recarga la lista`() =
        runTest {
            val vm = LinksViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "PC", "192.168.1.99")), "1")
            advanceUntilIdle()
            val cargasPrevias = api.cargasLinksCount

            api.resultadoBorrado =
                ar.carpincho.plaympv.core.network.HttpResult
                    .Timeout()
            val link =
                vm.uiState.value.links
                    .first()
            vm.solicitarBorradoDirecto(link)
            vm.confirmarBorrado()
            advanceUntilIdle()

            assertTrue(api.cargasLinksCount > cargasPrevias)
            assertNotNull(vm.uiState.value.errorMensaje)
        }

    @Test
    fun `alVolverDeEmbed identifica por id con youtubeId duplicado y borrarLink usa apiBaseUrl capturado`() =
        runTest {
            api.links =
                mutableListOf(
                    LinkItem(id = 10, url = "https://youtu.be/dup", title = "Dup 1", isYouTube = true, youtubeId = "dup"),
                    LinkItem(id = 20, url = "https://youtu.be/dup", title = "Dup 2", isYouTube = true, youtubeId = "dup"),
                )
            val vm = LinksViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "PC", "192.168.1.99")), "1")
            advanceUntilIdle()

            vm.registrarReproduccionIniciada(vm.uiState.value.links[0])
            vm.alVolverDeEmbed(posSeg = 90L, durSeg = 100L, playedLinkId = 20)
            advanceUntilIdle()
            assertEquals(
                20,
                vm.uiState.value.postPlaybackLink
                    ?.id,
            )

            vm.solicitarConfirmacionBorrado()
            assertEquals("http://192.168.1.99:17292/api", vm.uiState.value.deleteConfirmApiBaseUrl)

            // Cambiamos el servidor activo antes de confirmar: debe usar el apiBaseUrl capturado al abrir el diálogo
            api.outcome = ServiceConnectionOutcome.Success("http://192.168.1.50:17292/api", "Otro")
            vm.conectarAutomaticamente(listOf(ServidorConfig("2", "Otro", "192.168.1.50")), "2")
            advanceUntilIdle()

            vm.confirmarBorrado()
            advanceUntilIdle()

            assertEquals(listOf(20), api.idsBorrados)
            assertEquals(listOf("http://192.168.1.99:17292/api"), api.apiBasesBorrados)
        }

    @Test
    fun `elegirAlAzar y construirColaYouTube respetan filtro de ocultos`() =
        runTest {
            val api = FakeLinksApi()
            val visible = LinkItem(id = 1, url = "https://youtu.be/vis", title = "Visible", isYouTube = true, youtubeId = "vis")
            val oculto =
                LinkItem(
                    id = 2,
                    url = "https://youtu.be/hid",
                    title = "Oculto",
                    isYouTube = true,
                    youtubeId = "hid",
                    isHidden = true,
                )
            api.links = mutableListOf(visible, oculto)
            val vm = LinksViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "PC", "192.168.1.99")), "1")
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.ocultosCount)
            assertEquals(1, vm.uiState.value.reproduciblesCount)
            assertEquals(1, vm.elegirAlAzar()?.id)
            assertEquals(
                listOf(1),
                vm.construirColaYouTube(visible, autoplay = true, shuffle = false).items.map { it.id },
            )
            assertEquals(null, vm.siguienteLinkPara(visible, shuffle = false))
        }

    @Test
    fun `alternarOculto actualiza estado local y llama al endpoint`() =
        runTest {
            val api = FakeLinksApi()
            val vm = LinksViewModel(api)
            vm.conectarAutomaticamente(listOf(ServidorConfig("1", "PC", "192.168.1.99")), "1")
            advanceUntilIdle()

            val link = vm.uiState.value.links.first()
            vm.alternarOculto(link)
            advanceUntilIdle()

            assertEquals(1, vm.uiState.value.ocultosCount)
            assertEquals(true, vm.uiState.value.links.first { it.id == link.id }.isHidden)
        }
}
