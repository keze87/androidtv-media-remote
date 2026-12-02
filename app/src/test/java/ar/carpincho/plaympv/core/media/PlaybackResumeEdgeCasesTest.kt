/**
 * PlaybackResumeEdgeCasesTest.kt — Pruebas de borde para política de reanudación, duración 0 y concurrencia.
 */
package ar.carpincho.plaympv.core.media

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import ar.carpincho.plaympv.core.storage.CredentialVault
import ar.carpincho.plaympv.core.storage.DataStoreAppPreferences
import ar.carpincho.plaympv.core.storage.VaultResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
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

class PlaybackResumeEdgeCasesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private var scope: CoroutineScope? = null

    private val passThroughVault =
        object : CredentialVault {
            override fun encrypt(plainText: String): VaultResult = VaultResult.Ok(plainText)

            override fun decrypt(cipherText: String): VaultResult = VaultResult.Ok(cipherText)
        }

    @After
    fun tearDown() {
        scope?.cancel()
    }

    @Test
    fun `politica de reanudacion respeta umbral exacto de 5s a 95 porciento y duracion 0`() {
        // Menos de 5s no ofrece reanudar (conserva previo nulo)
        assertNull(PlaybackProgressPolicy.resolverNuevoProgreso(4L, 100L, null, "v.mkv", "http://nas/", 1L))
        // Exactamente 5s sí ofrece reanudar
        assertEquals(5L, PlaybackProgressPolicy.resolverNuevoProgreso(5L, 100L, null, "v.mkv", "http://nas/", 1L)?.posSeg)
        // 94% ofrece reanudar
        assertEquals(94L, PlaybackProgressPolicy.resolverNuevoProgreso(94L, 100L, null, "v.mkv", "http://nas/", 1L)?.posSeg)
        // 95% o más se considera terminado (borra progreso)
        assertNull(PlaybackProgressPolicy.resolverNuevoProgreso(95L, 100L, null, "v.mkv", "http://nas/", 1L))
        // Duración 0 / desconocida conserva el progreso previo en vez de borrarlo
        val previo = VideoProgress(120L, 0L, "v.mkv", "http://nas/", 1L)
        assertEquals(120L, PlaybackProgressPolicy.resolverNuevoProgreso(130L, 0L, previo, "v.mkv", "http://nas/", 2L)?.posSeg)
        assertTrue(PlaybackProgressPolicy.esReanudable(previo))
    }

    @Test
    fun `LRU de 200 distingue claves que difieren solo por alias de host o puerto`() {
        val archivo = File(tempFolder.root, "lru_aliases.preferences_pb")
        val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        scope = testScope
        val ds = PreferenceDataStoreFactory.create(scope = testScope, produceFile = { archivo })
        val repo = DataStoreAppPreferences(ds, passThroughVault, testScope)
        repo.flushForTesting()

        val claveA = "http://nas.local:17298/peli.mkv"
        val claveB = "http://192.168.1.50:17298/peli.mkv"
        repo.guardarProgresoVideo(claveA, VideoProgress(30L, 1000L, "peli.mkv", "http://nas.local:17298/", 1L))
        repo.guardarProgresoVideo(claveB, VideoProgress(90L, 1000L, "peli.mkv", "http://192.168.1.50:17298/", 2L))
        repo.flushForTesting()

        val todos = repo.cargarTodosProgresos()
        assertEquals(30L, todos[claveA]?.posSeg)
        assertEquals(90L, todos[claveB]?.posSeg)
    }

    @Test
    fun `escrituras concurrentes de progreso desde multiples corrutinas no corrompen el mapa`() =
        runTest {
            val archivo = File(tempFolder.root, "concurrent_progress.preferences_pb")
            val testScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = testScope
            val ds = PreferenceDataStoreFactory.create(scope = testScope, produceFile = { archivo })
            val repo = DataStoreAppPreferences(ds, passThroughVault, testScope)
            repo.flushForTesting()

            (1..50)
                .map { i ->
                    async(Dispatchers.Default) {
                        repo.guardarProgresoVideo(
                            "http://nas:17298/ep$i.mkv",
                            VideoProgress(i.toLong(), 500L, "ep$i.mkv", "http://nas:17298/", i.toLong()),
                        )
                    }
                }.awaitAll()

            repo.flushForTesting()
            val guardados = repo.cargarTodosProgresos()
            assertEquals(50, guardados.size)
            assertTrue(guardados.containsKey("http://nas:17298/ep1.mkv"))
            assertFalse(guardados.containsKey("http://nas:17298/ep51.mkv"))
        }
}
