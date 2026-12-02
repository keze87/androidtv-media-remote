/**
 * CacheCodec.kt — Codificador/decodificador Base64 y escritura atómica para caché en disco.
 *
 * Evita dejar archivos corruptos o a medio escribir en `cacheDir` escribiendo primero a un
 * archivo temporal y renombrando de forma atómica, además de podar entradas antiguas.
 *
 * Uso: llamar a `CacheCodec.encodeBytes(...)`, `CacheCodec.decodeBytes(...)` y `CacheCodec.writeAtomically(...)`.
 */
package ar.carpincho.plaympv.core.storage

import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import java.io.File
import java.io.IOException

object CacheCodec {
    fun encodeBytes(bytes: ByteArray): String = bytes.toByteString().base64()

    fun decodeBytes(encoded: String): ByteArray? {
        val limpio = encoded.trim()
        if (limpio.isEmpty()) return null
        return limpio.decodeBase64()?.toByteArray()
    }

    fun writeAtomically(
        dir: File,
        fileName: String,
        content: String,
        maxFiles: Int,
    ) {
        if (!dir.exists()) dir.mkdirs()
        val target = File(dir, fileName)
        val tmp = File(dir, "$fileName.tmp")
        try {
            tmp.writeText(content)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
            val archivos = dir.listFiles { f -> f.isFile && !f.name.endsWith(".tmp") }
            if (archivos != null && archivos.size > maxFiles) {
                archivos
                    .sortedBy { it.lastModified() }
                    .take(archivos.size - maxFiles)
                    .forEach { it.delete() }
            }
        } catch (_: IOException) {
            tmp.delete()
        }
    }
}
