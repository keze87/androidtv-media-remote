/**
 * SystemFontScannerTest.kt — Tests unitarios para el explorador dinámico de fuentes TTF/OTF.
 *
 * Verifica la lectura real de la tabla SFNT `name` (sin hardcodear fuentes) y el filtrado
 * de fuentes del sistema no aptas para subtítulos (emojis, relojes, scripts específicos).
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File

class SystemFontScannerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `lee el nombre de familia real desde la tabla name de un ttf`() {
        val ttfFile = tempFolder.newFile("CarpinchoTest-Regular.ttf")
        ttfFile.writeBytes(crearTtfMinimoConNombre("Carpincho Sans"))

        val nombre = SystemFontScanner.leerFamiliaDesdeArchivo(ttfFile)
        assertEquals("Carpincho Sans", nombre)
    }

    @Test
    fun `explora directorio y filtra emojis relojes y duplicados`() {
        val dir = tempFolder.newFolder("fonts")
        File(dir, "Roboto-Regular.ttf").writeBytes(crearTtfMinimoConNombre("Roboto"))
        File(dir, "Roboto-Bold.ttf").writeBytes(crearTtfMinimoConNombre("Roboto"))
        File(dir, "DroidSansMono.ttf").writeBytes(crearTtfMinimoConNombre("Droid Sans Mono"))
        File(dir, "NotoColorEmoji.ttf").writeBytes(crearTtfMinimoConNombre("Noto Color Emoji"))
        File(dir, "AndroidClock.ttf").writeBytes(crearTtfMinimoConNombre("AndroidClock"))
        File(dir, "NotoSansArabic-Regular.ttf").writeBytes(crearTtfMinimoConNombre("Noto Sans Arabic"))

        val fuentes = SystemFontScanner.escanearDirectorios(listOf(dir))

        assertEquals("sans-serif", fuentes.first().mpvName)
        assertTrue(fuentes.any { it.mpvName == "Roboto" })
        assertTrue(fuentes.any { it.mpvName == "Droid Sans Mono" })
        assertEquals(1, fuentes.count { it.mpvName == "Roboto" })
        assertFalse(fuentes.any { it.mpvName.contains("Emoji", ignoreCase = true) })
        assertFalse(fuentes.any { it.mpvName.contains("Clock", ignoreCase = true) })
        assertFalse(fuentes.any { it.mpvName.contains("Arabic", ignoreCase = true) })
    }

    @Test
    fun `Fredoka esta embebida para subtitulos sin forzarla por defecto`() {
        val fredokaAsset =
            listOf(
                File("src/main/assets/fonts/Fredoka.ttf"),
                File("app/src/main/assets/fonts/Fredoka.ttf"),
            ).first { it.isFile }
        val fredokaRes =
            listOf(
                File("src/main/res/font/fredoka.ttf"),
                File("app/src/main/res/font/fredoka.ttf"),
            ).first { it.isFile }

        assertTrue(fredokaRes.length() > 0L)
        assertEquals("Fredoka", SystemFontScanner.leerFamiliaDesdeArchivo(fredokaAsset))
        assertEquals("sans-serif", PlayerSettings().subFont)
    }

    private fun crearTtfMinimoConNombre(familia: String): ByteArray {
        val utf16Bytes = familia.toByteArray(Charsets.UTF_16BE)
        val nameTable =
            ByteArrayOutputStream()
                .apply {
                    val out = DataOutputStream(this)
                    out.writeShort(0) // format
                    out.writeShort(1) // count
                    out.writeShort(6 + 12) // stringOffset
                    // NameRecord (12 bytes): platformID=3 (Windows), encodingID=1 (Unicode BMP), lang=0x0409, nameID=1
                    out.writeShort(3)
                    out.writeShort(1)
                    out.writeShort(0x0409)
                    out.writeShort(1)
                    out.writeShort(utf16Bytes.size)
                    out.writeShort(0)
                    out.write(utf16Bytes)
                }.toByteArray()

        val sfnt =
            ByteArrayOutputStream().apply {
                val out = DataOutputStream(this)
                out.writeInt(0x00010000) // sfntVersion
                out.writeShort(1) // numTables
                out.writeShort(16) // searchRange
                out.writeShort(0) // entrySelector
                out.writeShort(0) // rangeShift
                // TableRecord: 'name'
                out.writeBytes("name")
                out.writeInt(0) // checksum
                out.writeInt(12 + 16) // offset
                out.writeInt(nameTable.size) // length
                out.write(nameTable)
            }
        return sfnt.toByteArray()
    }
}
