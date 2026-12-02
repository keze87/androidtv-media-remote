/**
 * DataStoreAppPreferencesTest.kt — Pruebas unitarias para `DataStoreAppPreferences` y `CredentialVault`.
 *
 * Verifica persistencia asíncrona en DataStore sin bloquear el hilo principal, cifrado con
 * resultado tipado (`VaultResult`), preservación del blob ante fallos de descifrado/cifrado
 * y política LRU de 200 entradas.
 */
package ar.carpincho.plaympv.core.storage

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import ar.carpincho.plaympv.core.media.LastState
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.media.VideoProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreAppPreferencesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private var scope: CoroutineScope? = null

    private val okVault =
        object : CredentialVault {
            override fun encrypt(plainText: String): VaultResult =
                VaultResult.Ok(if (plainText.isEmpty()) "" else "ENC:${plainText.reversed()}")

            override fun decrypt(cipherText: String): VaultResult =
                when {
                    cipherText.isEmpty() -> VaultResult.Ok("")
                    cipherText.startsWith("ENC:") -> VaultResult.Ok(cipherText.removePrefix("ENC:").reversed())
                    else -> VaultResult.ClaveInvalida()
                }
        }

    @After
    fun tearDown() {
        scope?.cancel()
    }

    private suspend fun crearRepo(
        archivo: File,
        vault: CredentialVault = okVault,
    ): DataStoreAppPreferences {
        scope?.coroutineContext?.get(Job)?.cancelAndJoin()
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = testScope
        val dataStore =
            PreferenceDataStoreFactory.create(
                scope = testScope,
                produceFile = { archivo },
            )
        return DataStoreAppPreferences(dataStore = dataStore, vault = vault, ioScope = testScope).also {
            it.awaitInicializacion()
        }
    }

    @Test
    fun `guarda y recupera servidores cifrando credenciales en disco`() =
        runTest {
            val archivo = File(tempFolder.root, "prefs_creds.preferences_pb")
            val repo1 = crearRepo(archivo)

            val servidor =
                ServidorConfig(
                    id = "s1",
                    alias = "Quincho",
                    host = "http://192.168.1.10:17298",
                    usuario = "demo_user",
                    password = "claveUltraSecreta99",
                )
            repo1.guardarServidores(listOf(servidor))
            repo1.flushForTesting()

            val rawBytes = archivo.readText(Charsets.ISO_8859_1)
            assertFalse("La clave no debe quedar en texto plano en DataStore", rawBytes.contains("claveUltraSecreta99"))
            assertTrue(rawBytes.contains("ENC:"))

            scope?.cancel()
            val repo2 = crearRepo(archivo)
            val cargados = repo2.cargarServidores()
            assertEquals(1, cargados.size)
            assertFalse(cargados.single().requiereReingresarCredenciales)
            assertEquals("demo_user", cargados.single().usuario)
            assertEquals("claveUltraSecreta99", cargados.single().password)
        }

    @Test
    fun `fallo de descifrado marca requiereReingresarCredenciales y conserva blob cifrado sin sobrescribirlo`() =
        runTest {
            val archivo = File(tempFolder.root, "prefs_corrupt.preferences_pb")
            val repo1 = crearRepo(archivo, okVault)
            repo1.guardarServidores(
                listOf(
                    ServidorConfig(
                        id = "s1",
                        alias = "Quincho",
                        host = "http://192.168.1.10:17298",
                        usuario = "demo_user",
                        password = "miPassword",
                    ),
                ),
            )
            repo1.flushForTesting()
            scope?.cancel()

            val brokenVault =
                object : CredentialVault {
                    override fun encrypt(plainText: String): VaultResult = VaultResult.Error()

                    override fun decrypt(cipherText: String): VaultResult = VaultResult.ClaveInvalida()
                }
            val repoBroken = crearRepo(archivo, brokenVault)
            val cargados = repoBroken.cargarServidores()
            assertEquals(1, cargados.size)
            assertTrue(cargados.single().requiereReingresarCredenciales)
            assertNull(cargados.single().usuario)
            assertNull(cargados.single().password)

            // Al re-guardar la lista (ej. editando otro servidor), no debe borrar el blob cifrado previo
            repoBroken.guardarServidores(cargados)
            repoBroken.flushForTesting()
            scope?.cancel()

            // Si se restaura el vault original, los datos cifrados siguen intactos
            val repoRestored = crearRepo(archivo, okVault)
            val restaurados = repoRestored.cargarServidores()
            assertFalse(restaurados.single().requiereReingresarCredenciales)
            assertEquals("demo_user", restaurados.single().usuario)
            assertEquals("miPassword", restaurados.single().password)
        }

    @Test
    fun `blobs con descifrado fallido persisten entre procesos y fallo de encrypt no pisa ni vuelve al blob viejo`() =
        runTest {
            val archivo = File(tempFolder.root, "prefs_encrypt_fail.preferences_pb")
            val repo1 = crearRepo(archivo, okVault)
            repo1.guardarServidores(
                listOf(
                    ServidorConfig(
                        id = "s1",
                        alias = "Quincho",
                        host = "http://192.168.1.10:17298",
                        usuario = "demo_user",
                        password = "claveOriginal",
                    ),
                ),
            )
            repo1.flushForTesting()
            scope?.cancel()

            val brokenVault =
                object : CredentialVault {
                    override fun encrypt(plainText: String): VaultResult = VaultResult.Error()

                    override fun decrypt(cipherText: String): VaultResult = VaultResult.ClaveInvalida()
                }
            val repoBroken1 = crearRepo(archivo, brokenVault)
            val cargados = repoBroken1.cargarServidores()
            repoBroken1.flushForTesting()
            scope?.cancel()

            // Simula un nuevo proceso donde se llama guardarServidores sin pasar antes por cargarServidores
            val repoBroken2 = crearRepo(archivo, brokenVault)
            assertTrue(repoBroken2.guardarServidores(cargados))
            repoBroken2.flushForTesting()

            // Si falla encrypt al guardar credenciales nuevas, devuelve false y NO sobrescribe ni vuelve al blob viejo
            val intentoNuevo =
                listOf(
                    cargados.single().copy(
                        usuario = "nuevoUser",
                        password = "nuevaPassword",
                        requiereReingresarCredenciales = false,
                    ),
                )
            assertFalse(repoBroken2.guardarServidores(intentoNuevo))
            repoBroken2.flushForTesting()
            scope?.cancel()

            // Al restaurar okVault, siguen intactas las credenciales originales
            val repoRestored = crearRepo(archivo, okVault)
            val restaurados = repoRestored.cargarServidores()
            assertEquals("demo_user", restaurados.single().usuario)
            assertEquals("claveOriginal", restaurados.single().password)
            assertFalse(restaurados.single().requiereReingresarCredenciales)
        }

    @Test
    fun `persiste estado, ajustes y aplica LRU de 200 progresos`() =
        runTest {
            val archivo = File(tempFolder.root, "prefs_state.preferences_pb")
            val repo = crearRepo(archivo)

            repo.guardarEstado(LastState(urlBase = "http://nas:17298/", urlActual = "http://nas:17298/Series/"))
            repo.setMostrarOcultos(true)
            repo.setModoOrdenDefault(SortMode.NAME)
            repo.guardarPlayerSettings(PlayerSettings(demuxerMaxMiB = 200))

            for (i in 1..205) {
                repo.guardarProgresoVideo(
                    "http://nas:17298/v$i.mkv",
                    VideoProgress(10L, 100L, "v$i.mkv", "http://nas:17298/", i.toLong()),
                )
            }
            repo.flushForTesting()

            scope?.cancel()
            val repo2 = crearRepo(archivo)
            assertEquals("http://nas:17298/Series/", repo2.cargarEstado()?.urlActual)
            assertTrue(repo2.mostrarOcultos())
            assertEquals(SortMode.NAME, repo2.modoOrdenDefault())
            assertEquals(200, repo2.cargarPlayerSettings().demuxerMaxMiB)

            val progresos = repo2.cargarTodosProgresos()
            assertEquals(200, progresos.size)
            assertFalse(progresos.containsKey("http://nas:17298/v1.mkv"))
            assertTrue(progresos.containsKey("http://nas:17298/v205.mkv"))
        }
}
