/**
 * ArchivosAndPlaybackE2ETest.kt — Flujo E2E de navegación en Dufs fake y reproducción real en ExoPlayerActivity.
 */
package ar.carpincho.plaympv.e2e

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.storage.CredentialVault
import ar.carpincho.plaympv.core.storage.DataStoreAppPreferences
import ar.carpincho.plaympv.core.storage.VaultResult
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.fakes.FakeDufsServer
import ar.carpincho.plaympv.feature.archivos.BrowserScreen
import ar.carpincho.plaympv.feature.archivos.BrowserViewModel
import ar.carpincho.plaympv.feature.archivos.OkHttpDufsClient
import ar.carpincho.plaympv.player.ExoPlayerActivity
import ar.carpincho.plaympv.player.MpvLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ArchivosAndPlaybackE2ETest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeDufs: FakeDufsServer
    private lateinit var baseUrl: String
    private lateinit var prefsScope: CoroutineScope

    @Before
    fun setUp() {
        fakeDufs = FakeDufsServer()
        baseUrl = fakeDufs.start()
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        prefsScope.cancel()
        fakeDufs.shutdown()
    }

    @Test
    fun navegarCarpetasYReproducirFixtureEnExoPlayer() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val ds =
            PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { File(tempFolder.root, "e2e_browser.preferences_pb") },
            )
        val vault =
            object : CredentialVault {
                override fun encrypt(plainText: String) = VaultResult.Ok(plainText)

                override fun decrypt(cipherText: String) = VaultResult.Ok(cipherText)
            }
        val prefs = DataStoreAppPreferences(ds, vault, prefsScope)
        runBlocking { prefs.awaitInicializacion() }
        val vm = BrowserViewModel(dufsApi = OkHttpDufsClient(), prefs = prefs)
        val srv = ServidorConfig(id = "s1", alias = "Quincho", host = baseUrl)
        vm.conectarServidor(srv)

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                BrowserScreen(
                    uiState = state,
                    thumbnailManager = ThumbnailManager(ctx),
                    mediaInspector = MediaInspector(ctx),
                    onAbrirCarpeta = vm::abrirItem,
                    onReproducirItem = {},
                    onLongClickItem = {},
                    onSorprendeme = {},
                    onSeleccionarOrden = vm::seleccionarOrden,
                    onAlternarAutoplay = vm::alternarAutoplay,
                    onAlternarShuffle = vm::alternarShuffle,
                    onAlternarOcultos = vm::alternarOcultos,
                    onLimpiarInfoMensaje = vm::limpiarInfoMensaje,
                    onRecargar = {},
                    onBreadcrumb = vm::navegarABreadcrumb,
                    onActualizarFiltro = vm::actualizarFiltro,
                    onActualizarFiltroTipo = vm::actualizarFiltroTipo,
                    onLimpiarFiltros = vm::limpiarFiltros,
                    onReanudarDesdeHistorial = { _, _ -> },
                    onEliminarProgreso = vm::eliminarProgresoVideo,
                    onFocoItem = vm::registrarFocoItem,
                    onActualizarPlayerSettings = vm::actualizarPlayerSettings,
                    onAbrirDragon = {},
                    onAbrirLinks = {},
                    onAbrirRockola = {},
                    onVolverLagunas = vm::volverAServidores,
                    onNavegarAtras = vm::navegarAtras,
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Series").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Series").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("sample.mp4").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("sample.mp4").assertIsDisplayed()

        // Lanzamos ExoPlayerActivity real con el fixture MP4 servido por Range desde FakeDufsServer
        val intent =
            runBlocking {
                MpvLauncher.crearIntentExoPlayer(
                    context = ctx,
                    urlLimpia = "$baseUrl/Series/sample.mp4",
                    nombreArchivo = "sample.mp4",
                    creds = null,
                    settings = PlayerSettings(),
                )
            }
        ActivityScenario.launch<ExoPlayerActivity>(intent).use { scenario ->
            scenario.onActivity { activity ->
                assertFalse(activity.isFinishing)
            }
        }
    }
}
