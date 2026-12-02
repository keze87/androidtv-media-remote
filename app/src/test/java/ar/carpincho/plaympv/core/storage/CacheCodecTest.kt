/**
 * CacheCodecTest.kt — Tests para escritura atómica y poda LRU simple en disco.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CacheCodecTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `writeAtomically escribe destino sin dejar temporales y poda excedentes`() {
        val dir = tempFolder.newFolder("cache")
        CacheCodec.writeAtomically(dir, "uno.dat", "A", maxFiles = 2)
        Thread.sleep(15)
        CacheCodec.writeAtomically(dir, "dos.dat", "B", maxFiles = 2)
        Thread.sleep(15)
        CacheCodec.writeAtomically(dir, "tres.dat", "C", maxFiles = 2)

        assertFalse(File(dir, "tres.dat.tmp").exists())
        val archivos =
            dir
                .listFiles()
                ?.map { it.name }
                ?.sorted()
                .orEmpty()
        assertEquals(listOf("dos.dat", "tres.dat"), archivos)
        assertTrue(File(dir, "tres.dat").readText() == "C")
    }
}
