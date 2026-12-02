/**
 * ServerManagementE2ETest.kt — Flujo E2E de alta, prueba, edición, detección de duplicados y borrado de servidores.
 */
package ar.carpincho.plaympv.e2e

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import ar.carpincho.plaympv.core.storage.CredentialVault
import ar.carpincho.plaympv.core.storage.DataStoreAppPreferences
import ar.carpincho.plaympv.core.storage.VaultResult
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.fakes.FakeDufsServer
import ar.carpincho.plaympv.feature.archivos.BrowserViewModel
import ar.carpincho.plaympv.feature.archivos.OkHttpDufsClient
import ar.carpincho.plaympv.feature.archivos.ServerSelectScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ServerManagementE2ETest {
    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var fakeDufs: FakeDufsServer
    private lateinit var baseUrl: String
    private lateinit var prefsScope: CoroutineScope

    @Before
    fun setUp() {
        fakeDufs = FakeDufsServer(expectedUser = "demo_user", expectedPass = "1234")
        baseUrl = fakeDufs.start()
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        prefsScope.cancel()
        fakeDufs.shutdown()
    }

    @Test
    fun altaPruebaEdicionDuplicadoYBorradoDeServidor() {
        val ds =
            PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { File(tempFolder.root, "e2e_servers.preferences_pb") },
            )
        val vault =
            object : CredentialVault {
                override fun encrypt(plainText: String) = VaultResult.Ok(plainText)

                override fun decrypt(cipherText: String) = VaultResult.Ok(cipherText)
            }
        val prefs = DataStoreAppPreferences(ds, vault, prefsScope)
        kotlinx.coroutines.runBlocking { prefs.awaitInicializacion() }
        val vm = BrowserViewModel(dufsApi = OkHttpDufsClient(), prefs = prefs)

        composeRule.setContent {
            val state by vm.uiState.collectAsState()
            CarpinchoTheme {
                ServerSelectScreen(
                    uiState = state,
                    onConectarServidor = vm::conectarServidor,
                    onConectarManual = vm::conectarEntradaManual,
                    onRefrescarSubred = {},
                    onProbarServidor = vm::probarServidor,
                    onGuardarServidor = vm::guardarServidor,
                    onEliminarServidor = vm::eliminarServidor,
                    onAbrirLinks = {},
                    onSalirApp = {},
                )
            }
        }

        // 1. Alta de servidor -> Probar -> Guardar
        composeRule.onNodeWithText("Agregar").performClick()
        composeRule.onNodeWithText("Alias (ej. Casa, PC, NAS)").performTextInput("Quincho E2E")
        composeRule.onNodeWithText("Host o URL (ej. 192.168.1.50:17298 o nas.local)").performTextInput(baseUrl)
        composeRule.onNodeWithText("Usuario (opcional)").performTextInput("demo_user")
        composeRule.onNodeWithText("Contraseña (opcional)").performTextInput("1234")

        composeRule.onNodeWithText("Probar").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Conexión OK", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Guardar").performClick()
        composeRule.onNodeWithText("Quincho E2E").assertIsDisplayed()

        // 2. Detectar duplicado al intentar agregar misma URL
        composeRule.onNodeWithText("Agregar").performClick()
        composeRule.onNodeWithText("Alias (ej. Casa, PC, NAS)").performTextInput("Otro Alias")
        composeRule.onNodeWithText("Host o URL (ej. 192.168.1.50:17298 o nas.local)").performTextInput(baseUrl)
        composeRule.onNodeWithText("Guardar").performClick()
        composeRule.onNodeWithText("Ya existe un servidor con esa dirección.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Cancelar").performClick()

        // 3. Editar alias
        composeRule.onNodeWithContentDescription("Editar").performClick()
        composeRule.onNodeWithText("Quincho E2E").performTextClearance()
        composeRule.onNodeWithText("Alias (ej. Casa, PC, NAS)").performTextInput("Quincho Editado")
        composeRule.onNodeWithText("Guardar").performClick()
        composeRule.onNodeWithText("Quincho Editado").assertIsDisplayed()

        // 4. Eliminar
        composeRule.onNodeWithContentDescription("Eliminar").performClick()
        assertTrue(
            vm.uiState.value.servidores
                .isEmpty(),
        )
    }
}
