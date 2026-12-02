/**
 * DeletionE2ETest.kt — Pruebas E2E de borrado seguro contra los backends falsos.
 *
 * Verifica método y ruta exactos de DELETE, rechazo sin tráfico ante carpeta/raíz/host ajeno,
 * aislamiento de Authorization, recarga tras timeout y borrado por `id` en Links duplicados.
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
import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.storage.CredentialVault
import ar.carpincho.plaympv.core.storage.DataStoreAppPreferences
import ar.carpincho.plaympv.core.storage.VaultResult
import ar.carpincho.plaympv.core.ui.DeleteConfirmDialog
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.fakes.FakeDufsServer
import ar.carpincho.plaympv.fakes.FakeSuiteServer
import ar.carpincho.plaympv.feature.archivos.BrowserViewModel
import ar.carpincho.plaympv.feature.archivos.OkHttpDufsClient
import ar.carpincho.plaympv.feature.links.LinksViewModel
import ar.carpincho.plaympv.feature.links.OkHttpLinksClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DeletionE2ETest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeDufs: FakeDufsServer
    private lateinit var fakeSuite: FakeSuiteServer
    private lateinit var foreignServer: MockWebServer
    private lateinit var dufsBaseUrl: String
    private lateinit var suiteBaseUrl: String
    private lateinit var prefsScope: CoroutineScope

    @Before
    fun setUp() {
        fakeDufs = FakeDufsServer(expectedUser = "demo_user", expectedPass = "secret")
        dufsBaseUrl = fakeDufs.start()
        fakeSuite = FakeSuiteServer()
        suiteBaseUrl = fakeSuite.start()
        foreignServer = MockWebServer().apply { start() }
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        prefsScope.cancel()
        fakeDufs.shutdown()
        fakeSuite.shutdown()
        foreignServer.shutdown()
    }

    private fun crearPrefs(): DataStoreAppPreferences {
        val ds =
            PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { File(tempFolder.root, "e2e_del_${System.nanoTime()}.preferences_pb") },
            )
        val vault =
            object : CredentialVault {
                override fun encrypt(plainText: String) = VaultResult.Ok(plainText)

                override fun decrypt(cipherText: String) = VaultResult.Ok(cipherText)
            }
        return DataStoreAppPreferences(ds, vault, prefsScope).also {
            runBlocking { it.awaitInicializacion() }
        }
    }

    @Test
    fun dufsDeleteEnviaMetodoYRutaExactosYRechazaCarpetaRaizYHostAjenoSinAuth() {
        val dufsClient = OkHttpDufsClient()
        val creds = Credenciales("demo_user", "secret")

        // Guardas contra el cliente real: no debe salir ningún request ni Authorization hacia otro host
        runBlocking {
            assertTrue(dufsClient.borrarArchivo("$dufsBaseUrl/", creds, dufsBaseUrl) is HttpResult.Malformed)
            assertTrue(dufsClient.borrarArchivo("$dufsBaseUrl/Series/", creds, dufsBaseUrl) is HttpResult.Malformed)
            assertTrue(
                dufsClient.borrarArchivo("$dufsBaseUrl/Series/%2e%2e/sample.mp4", creds, dufsBaseUrl)
                    is HttpResult.Malformed,
            )
            assertTrue(
                dufsClient.borrarArchivo(foreignServer.url("/sample.mp4").toString(), creds, dufsBaseUrl)
                    is HttpResult.Malformed,
            )
        }
        assertEquals(0, fakeDufs.recordedRequests.size)
        assertEquals(0, foreignServer.requestCount)

        // Flujo UI completo con segundo gesto de confirmación
        val vm = BrowserViewModel(dufsApi = dufsClient, prefs = crearPrefs())
        vm.conectarServidor(
            ServidorConfig(
                id = "s1",
                alias = "Quincho",
                host = dufsBaseUrl,
                usuario = "demo_user",
                password = "secret",
            ),
        )

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                state.deleteConfirmUrl?.let { urlBorrar ->
                    val info = state.deleteConfirmInfo
                    val detalles =
                        if (info != null) {
                            listOf(
                                "Servidor" to "${info.servidorAlias} (${info.servidorHost})",
                                "Ruta" to info.rutaCompletaDecodificada,
                                "Tamaño" to info.tamanoFormateado,
                                "Fecha" to info.fechaFormateada,
                            )
                        } else {
                            emptyList()
                        }
                    DeleteConfirmDialog(
                        urlArchivo = urlBorrar,
                        subtituloCustom = "Se borrará del servidor este archivo; no se puede deshacer",
                        detalles = detalles,
                        requiereSegundoGesto = true,
                        onConfirmar = vm::confirmarBorrado,
                        onCancelar = vm::cancelarConfirmacionBorrado,
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            vm.uiState.value.items
                .any { it.nombre == "sample.mp3" }
        }
        val mp3 =
            vm.uiState.value.items
                .first { it.nombre == "sample.mp3" }
        vm.registrarReproduccionIniciada(mp3.url)
        vm.alVolverDeReproductor(posSeg = 10L, durSeg = 30L, playedUrl = mp3.url)
        vm.solicitarConfirmacionBorrado()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Eliminar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule
            .onNodeWithText("Se borrará del servidor este archivo; no se puede deshacer")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Eliminar").performClick()
        composeRule.onNodeWithText("Confirmar borrado").assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeDufs.deletedPaths.contains("/sample.mp3")
        }
        assertTrue(fakeDufs.recordedRequests.any { (m, p) -> m == "DELETE" && p == "/sample.mp3" })
    }

    @Test
    fun dufsTimeoutEnDeleteMuestraMensajeInciertoYRecargaListado() {
        val vm = BrowserViewModel(dufsApi = OkHttpDufsClient(), prefs = crearPrefs())
        vm.conectarServidor(
            ServidorConfig(
                id = "s1",
                alias = "Quincho",
                host = dufsBaseUrl,
                usuario = "demo_user",
                password = "secret",
            ),
        )

        composeRule.waitUntil(timeoutMillis = 5_000) {
            vm.uiState.value.items
                .any { it.nombre == "sample.mp3" }
        }
        val listadosPrevios = fakeDufs.listRequestsCount
        val mp3 =
            vm.uiState.value.items
                .first { it.nombre == "sample.mp3" }
        fakeDufs.timeoutNextDelete = true

        vm.registrarReproduccionIniciada(mp3.url)
        vm.alVolverDeReproductor(posSeg = 10L, durSeg = 30L, playedUrl = mp3.url)
        vm.solicitarConfirmacionBorrado()
        vm.confirmarBorrado()

        composeRule.waitUntil(timeoutMillis = 15_000) {
            vm.uiState.value.errorMensaje
                ?.contains("No pude confirmar si se borró") == true &&
                fakeDufs.listRequestsCount > listadosPrevios
        }
    }

    @Test
    fun linksDuplicadosEnviaIdCorrectoAlBorrar() {
        fakeSuite.setLinksJson(
            listOf(
                """{"id":10,"url":"https://youtu.be/dup123","title":"Dup Primero","is_youtube":1,"youtube_id":"dup123","is_playlist":0,"is_short":0,"has_image":0}""",
                """{"id":20,"url":"https://youtu.be/dup123","title":"Dup Segundo","is_youtube":1,"youtube_id":"dup123","is_playlist":0,"is_short":0,"has_image":0}""",
            ),
        )
        val vm = LinksViewModel(OkHttpLinksClient())
        vm.conectarEnServidor("$suiteBaseUrl/api", "Quincho")

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                state.deleteConfirmLink?.let { delLink ->
                    val ytId = delLink.youtubeId?.takeIf { it.isNotBlank() }
                    val duplicados = if (ytId != null) state.links.count { it.youtubeId == ytId } else 0
                    DeleteConfirmDialog(
                        urlArchivo = delLink.url,
                        nombreVisible = delLink.tituloVisible,
                        detalles =
                            listOf(
                                "Título" to delLink.tituloVisible,
                                "URL" to delLink.url,
                                "ID" to "#${delLink.id}",
                                "Servidor" to state.serverAlias.ifBlank { state.apiBaseUrl },
                            ),
                        advertenciaExtra =
                            if (duplicados > 1) {
                                "⚠️ Hay $duplicados enlaces con el mismo YouTube ID ($ytId). Solo se borrará el #${delLink.id}."
                            } else {
                                null
                            },
                        onConfirmar = vm::confirmarBorrado,
                        onCancelar = vm::cancelarConfirmacionBorrado,
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            vm.uiState.value.links.size == 2
        }
        vm.alVolverDeEmbed(posSeg = 95L, durSeg = 100L, playedLinkId = 20)
        vm.solicitarConfirmacionBorrado()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Eliminar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule
            .onNodeWithText("⚠️ Hay 2 enlaces con el mismo YouTube ID (dup123). Solo se borrará el #20.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("Eliminar").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeSuite.deletedLinkIds.contains("20")
        }
        assertEquals(listOf("20"), fakeSuite.deletedLinkIds)
        assertEquals(
            listOf(10),
            vm.uiState.value.links
                .map { it.id },
        )
    }
}
