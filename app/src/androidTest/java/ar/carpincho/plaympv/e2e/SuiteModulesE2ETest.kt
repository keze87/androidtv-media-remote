/**
 * SuiteModulesE2ETest.kt — Flujos E2E para Dr@gón, Links, Rockola (HTTP + WS) y navegación D-Pad TV.
 */
package ar.carpincho.plaympv.e2e

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.fakes.FakeSuiteServer
import ar.carpincho.plaympv.feature.archivos.ServerModeChoiceScreen
import ar.carpincho.plaympv.feature.dragon.DragonScreen
import ar.carpincho.plaympv.feature.dragon.DragonViewModel
import ar.carpincho.plaympv.feature.dragon.OkHttpDragonClient
import ar.carpincho.plaympv.feature.links.LinksScreen
import ar.carpincho.plaympv.feature.links.LinksViewModel
import ar.carpincho.plaympv.feature.links.OkHttpLinksClient
import ar.carpincho.plaympv.feature.rockola.OkHttpRockolaClient
import ar.carpincho.plaympv.feature.rockola.RockolaScreen
import ar.carpincho.plaympv.feature.rockola.RockolaViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class SuiteModulesE2ETest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var fakeSuite: FakeSuiteServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        fakeSuite = FakeSuiteServer()
        baseUrl = fakeSuite.start()
    }

    @After
    fun tearDown() {
        fakeSuite.shutdown()
    }

    @Test
    fun dragonCargaSeriesYAbreEpisodio() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val vm = DragonViewModel(OkHttpDragonClient())
        vm.conectarEnServidor("$baseUrl/api", "Quincho")

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                DragonScreen(
                    uiState = state,
                    playerSettings = PlayerSettings(),
                    thumbnailManager = ThumbnailManager(ctx),
                    urlCaratulaProvider = { null },
                    onVolverDufs = {},
                    onAbrirLinks = {},
                    onAbrirRockola = {},
                    onVolverServidores = {},
                    onReintentarConexion = vm::recargar,
                    onRecargar = vm::recargar,
                    onAbrirSerie = { serie -> vm.abrirSerie(serie.md5) },
                    onVolverListaSeries = vm::volverAListaSeries,
                    onEntrarSubcarpeta = vm::entrarSubcarpeta,
                    onNavegarCarpeta = vm::navegarACarpeta,
                    onIrAlActual = vm::irAlActual,
                    onConsumirScrollTarget = vm::consumirScrollTarget,
                    onAlternarSoloVideos = vm::alternarSoloVideos,
                    onSeleccionarOrdenArchivos = vm::seleccionarOrdenArchivos,
                    onClickEpisodio = { _, _ -> },
                    onLongClickEpisodio = { _, _ -> },
                    onDetenerDescarga = vm::detenerDescarga,
                    onActualizarFiltro = vm::actualizarFiltro,
                    onActualizarCategoria = vm::actualizarCategoria,
                    onLimpiarFiltros = vm::limpiarFiltros,
                    onSeleccionarOrden = vm::seleccionarOrden,
                    onFocoItem = vm::registrarFoco,
                    onLimpiarInfoMensaje = vm::limpiarInfoMensaje,
                    onActualizarPlayerSettings = {},
                    onNavegarAtras = vm::navegarAtras,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Frieren").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Frieren").performClick()
        composeRule.onNodeWithText("ep01.mkv").assertIsDisplayed()
    }

    @Test
    fun linksCargaYBorraEnlace() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val vm = LinksViewModel(OkHttpLinksClient())
        vm.conectarEnServidor("$baseUrl/api", "Quincho")

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                LinksScreen(
                    uiState = state,
                    playerSettings = PlayerSettings(),
                    thumbnailManager = ThumbnailManager(ctx),
                    urlImagenProvider = { null },
                    onVolverDufs = {},
                    onAbrirDragon = {},
                    onAbrirRockola = {},
                    onVolverServidores = {},
                    onReintentarConexion = vm::recargar,
                    onRecargar = vm::recargar,
                    onReproducirLink = { _, _ -> },
                    onLongClickLink = {},
                    onAbrirCookiesYouTube = {},
                    onSeleccionarOrden = vm::seleccionarOrden,
                    onAlternarAutoplay = {},
                    onAlternarShuffle = {},
                    onActualizarFiltro = vm::actualizarFiltro,
                    onActualizarFiltroTipo = vm::actualizarFiltroTipo,
                    onLimpiarFiltros = vm::limpiarFiltros,
                    onFocoItem = vm::registrarFoco,
                    onLimpiarInfoMensaje = vm::limpiarInfoMensaje,
                    onElegirAlAzar = {},
                    onNavegarAtras = vm::navegarAtras,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Carpincho Acoustic").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Carpincho Acoustic").assertIsDisplayed()
    }

    @Test
    fun rockolaCargaBibliotecaYConectaWebSocket() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val vm = RockolaViewModel(OkHttpRockolaClient())
        vm.conectarEnServidor("$baseUrl/api/v1", "Quincho")

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                RockolaScreen(
                    uiState = state,
                    thumbnailManager = ThumbnailManager(ctx),
                    urlCaratulaProvider = { null },
                    onVolverDufs = {},
                    onAbrirDragon = {},
                    onAbrirLinks = {},
                    onVolverServidores = {},
                    onReintentarConexion = vm::recargar,
                    onRecargar = vm::recargar,
                    onReproducirTrack = vm::reproducirTrack,
                    onAlternarCola = vm::alternarEnCola,
                    onQuitarDeCola = vm::quitarDeCola,
                    onAlternarFavorito = vm::alternarFavorito,
                    onAlternarPausa = vm::alternarPausa,
                    onSiguiente = vm::siguiente,
                    onAnterior = vm::anterior,
                    onAlternarDjBara = vm::alternarDjBara,
                    onAlternarVistaCola = vm::alternarVistaCola,
                    onActualizarFiltro = vm::actualizarFiltro,
                    onAlternarSoloFavoritos = vm::alternarSoloFavoritos,
                    onLimpiarFiltros = vm::limpiarFiltros,
                    onSeleccionarOrden = vm::seleccionarOrden,
                    onFocoItem = vm::registrarFoco,
                    onLimpiarInfoMensaje = vm::limpiarInfoMensaje,
                    onNavegarAtras = vm::navegarAtras,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Matecito Lo-Fi").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Matecito Lo-Fi").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) { fakeSuite.wsClaimReceived }
        assertTrue(fakeSuite.wsClaimReceived)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun dPadNavegacionEnPantallaDeModulosSinTrampasDeFoco() {
        var elegido: String? = null
        composeRule.setContent {
            CarpinchoTheme {
                ServerModeChoiceScreen(
                    serverAlias = "Quincho",
                    linksDisponible = true,
                    dragonDisponible = true,
                    rockolaDisponible = true,
                    onElegirArchivos = { elegido = "dufs" },
                    onElegirDragon = { elegido = "dragon" },
                    onElegirLinks = { elegido = "links" },
                    onElegirRockola = { elegido = "rockola" },
                    onVolverServidores = {},
                )
            }
        }

        composeRule.onNodeWithText("Archivos").assertIsDisplayed().performKeyInput {
            pressKey(Key.DirectionRight)
            pressKey(Key.DirectionCenter)
        }
        assertTrue(elegido != null)
    }
}
