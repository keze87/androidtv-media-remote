/**
 * SystemFontScanner.kt — Explorador dinámico de fuentes instaladas en Android (/system/fonts).
 *
 * Lee la tabla SFNT `name` directamente de los archivos `.ttf` / `.otf` del dispositivo
 * para obtener el nombre real de familia que espera `libass`/`fontconfig` sin hardcodear
 * fuentes que puedan no existir en otros Android.
 *
 * Uso: llamar `SystemFontScanner.explorarFuentesSistema()` desde la UI de ajustes.
 */
package ar.carpincho.plaympv.core.media

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

object SystemFontScanner {
    private val DIRECTORIOS_FUENTES =
        listOf(
            File("/system/fonts"),
            File("/product/fonts"),
            File("/system/product/fonts"),
        )

    private val PREFIJOS_EXCLUIDOS =
        listOf(
            "androidclock",
            "notocoloremoji",
            "notonaskh",
            "notokufi",
            "notosanssymbols",
            "notosanscjk",
            "notoserifcjk",
        )

    private val REGEX_SCRIPT_NOTO = Regex("^noto(?:sans|serif)(?!mono(?:$|[-_]))[a-z]+[-_].*")

    fun explorarFuentesSistema(context: Context? = null): List<SubFontOption> {
        val opciones = mutableListOf(SubFontOption("Predeterminada", "sans-serif"))
        val embebidas = leerFuentesEmbebidas(context)
        opciones += embebidas
        val nombresEmbebidos = embebidas.map { it.mpvName.lowercase() }.toSet()
        escanearDirectorios(DIRECTORIOS_FUENTES)
            .drop(1) // Ya agregamos Predeterminada arriba
            .filterNot { it.mpvName.lowercase() in nombresEmbebidos }
            .forEach { opciones += it }
        return opciones
    }

    private fun leerFuentesEmbebidas(context: Context?): List<SubFontOption> {
        if (context == null) return emptyList()
        return try {
            val archivos = context.assets.list("fonts").orEmpty()
            val cacheDir = File(context.cacheDir, "asset_fonts").apply { mkdirs() }
            archivos
                .filter { it.endsWith(".ttf", true) || it.endsWith(".otf", true) }
                .mapNotNull { nombre ->
                    val tmp = File(cacheDir, nombre)
                    if (!tmp.exists()) {
                        context.assets.open("fonts/$nombre").use { input ->
                            tmp.outputStream().use { output -> input.copyTo(output) }
                        }
                    }
                    leerFamiliaDesdeArchivo(tmp)?.let { familia ->
                        SubFontOption("$familia (Incluida)", familia)
                    }
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun escanearDirectorios(directorios: List<File>): List<SubFontOption> {
        val familias = linkedSetOf<String>()
        directorios
            .filter { it.isDirectory }
            .flatMap { dir -> dir.listFiles()?.toList().orEmpty() }
            .filter { file ->
                val lower = file.name.lowercase()
                file.isFile &&
                    (lower.endsWith(".ttf") || lower.endsWith(".otf")) &&
                    esArchivoAptoParaSubtitulos(lower)
            }.sortedBy { it.name.lowercase() }
            .forEach { file ->
                leerFamiliaDesdeArchivo(file)?.let { familia ->
                    if (familia.isNotBlank() &&
                        !familia.contains("emoji", ignoreCase = true) &&
                        !familia.contains("clock", ignoreCase = true)
                    ) {
                        familias += familia
                    }
                }
            }

        val opciones = mutableListOf(SubFontOption("Predeterminada", "sans-serif"))
        familias.sortedBy { it.lowercase() }.forEach { familia ->
            opciones += SubFontOption(familia, familia)
        }
        return opciones
    }

    private fun esArchivoAptoParaSubtitulos(nombreArchivoLower: String): Boolean {
        if (PREFIJOS_EXCLUIDOS.any { nombreArchivoLower.startsWith(it) }) return false
        if (REGEX_SCRIPT_NOTO.matches(nombreArchivoLower)) return false
        return true
    }

    fun leerFamiliaDesdeArchivo(file: File): String? =
        try {
            RandomAccessFile(file, "r").use { raf ->
                if (raf.length() < 12) return null
                val header = ByteArray(12)
                raf.readFully(header)
                val buf = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
                val sfntVersion = buf.int
                // Aceptamos TrueType (0x00010000), OpenType CFF ('OTTO') o 'true'
                if (sfntVersion != 0x00010000 && sfntVersion != 0x4F54544F && sfntVersion != 0x74727565) {
                    return null
                }
                val numTables = buf.short.toInt() and 0xFFFF
                if (numTables <= 0 || numTables > 128) return null

                var nameOffset = -1L
                var nameLength = 0
                val tableRecord = ByteArray(16)
                var tablasRestantes = numTables
                while (tablasRestantes-- > 0) {
                    raf.readFully(tableRecord)
                    val tBuf = ByteBuffer.wrap(tableRecord).order(ByteOrder.BIG_ENDIAN)
                    val tag = String(tableRecord, 0, 4, Charsets.US_ASCII)
                    tBuf.position(8)
                    val offset = tBuf.int.toLong() and 0xFFFFFFFFL
                    val length = tBuf.int
                    if (tag == "name") {
                        nameOffset = offset
                        nameLength = length
                        break
                    }
                }

                if (nameOffset < 0 || nameLength < 6 || nameOffset + nameLength > raf.length()) {
                    return null
                }

                val nameBytes = ByteArray(nameLength.coerceAtMost(256 * 1024))
                raf.seek(nameOffset)
                raf.readFully(nameBytes)
                val nBuf = ByteBuffer.wrap(nameBytes).order(ByteOrder.BIG_ENDIAN)
                nBuf.short // format
                val count = nBuf.short.toInt() and 0xFFFF
                val stringOffset = nBuf.short.toInt() and 0xFFFF

                var fallbackNameId1: String? = null
                var preferredNameId16: String? = null

                var registrosRestantes = count
                while (registrosRestantes-- > 0) {
                    if (nBuf.remaining() < 12) break
                    val platformId = nBuf.short.toInt() and 0xFFFF
                    val encodingId = nBuf.short.toInt() and 0xFFFF
                    nBuf.short // languageId
                    val nameId = nBuf.short.toInt() and 0xFFFF
                    val strLen = nBuf.short.toInt() and 0xFFFF
                    val strOff = nBuf.short.toInt() and 0xFFFF

                    if (nameId != 1 && nameId != 16) continue
                    val start = stringOffset + strOff
                    if (start < 0 || start + strLen > nameBytes.size || strLen <= 0) continue

                    val charset =
                        when {
                            platformId == 3 || platformId == 0 -> Charsets.UTF_16BE
                            platformId == 1 && encodingId == 0 -> Charsets.ISO_8859_1
                            else -> continue
                        }
                    val texto = String(nameBytes, start, strLen, charset).trim()
                    if (texto.isEmpty()) continue

                    if (nameId == 16 && preferredNameId16 == null) {
                        preferredNameId16 = texto
                    } else if (nameId == 1 && fallbackNameId1 == null) {
                        fallbackNameId1 = texto
                    }
                }

                preferredNameId16 ?: fallbackNameId1
            }
        } catch (_: Exception) {
            null
        }
}
