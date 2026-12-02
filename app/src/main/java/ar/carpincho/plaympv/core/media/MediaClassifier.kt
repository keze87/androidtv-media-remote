/**
 * MediaClassifier.kt — Clasificador multimedia, formateador y armador de listados.
 *
 * Replica `EXT_MULTIMEDIA`, `formatear_tamano`, `formatear_fecha` y el armado de carpetas
 * y archivos de `mpv.py`.
 *
 * Uso: llamar a `MediaClassifier.construirItems(...)` con el `paths` devuelto por Dufs.
 */
package ar.carpincho.plaympv.core.media

import ar.carpincho.plaympv.core.network.UrlAuthHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object MediaClassifier {
    private val EXT_VIDEO =
        setOf(
            "mp4",
            "mkv",
            "avi",
            "mov",
            "flv",
            "wmv",
            "webm",
            "ts",
            "m4v",
            "mpg",
            "mpeg",
            "vob",
            "ogv",
            "m2ts",
            "3gp",
            "rmvb",
        )

    private val EXT_AUDIO =
        setOf(
            "mp3",
            "aac",
            "m4a",
            "ogg",
            "opus",
            "flac",
            "wav",
            "alac",
            "wma",
            "ape",
            "wv",
            "tta",
            "mka",
            "aiff",
            "dsf",
        )

    private val EXT_IMAGE = setOf("jpg", "jpeg", "png", "bmp", "gif", "webp", "heic", "heif")

    private val EXT_SUBTITLE = setOf("srt", "lrc", "ass", "ssa", "vtt", "sub", "smi")

    private val UNIDADES = listOf("B", "KB", "MB", "GB", "TB")

    fun esSubtituloExterno(nombre: String): Boolean {
        if ('.' !in nombre || nombre.substringBeforeLast('.').isEmpty()) return false
        return nombre.substringAfterLast('.').lowercase(Locale.ROOT) in EXT_SUBTITLE
    }

    fun buscarSubtitulosParaVideo(
        nombreVideo: String,
        urlActual: String,
        paths: List<DufsPathItem>,
    ): List<ExternalSubtitle> {
        val baseVideo = nombreVideo.substringBeforeLast('.').lowercase(Locale.ROOT)
        return paths
            .filter { it.pathType != "Dir" && it.pathType != "SymlinkDir" && esSubtituloExterno(it.name) }
            .mapNotNull { item ->
                val urlSub = UrlAuthHelper.unirSegmentoServidor(urlActual, item.name) ?: return@mapNotNull null
                val baseSub = item.name.substringBeforeLast('.').lowercase(Locale.ROOT)
                val coincide =
                    baseVideo.isNotEmpty() &&
                        (
                            baseSub == baseVideo ||
                                baseSub.startsWith("$baseVideo.") ||
                                baseSub.startsWith("${baseVideo}_") ||
                                baseSub.startsWith("$baseVideo-")
                        )
                ExternalSubtitle(
                    nombre = item.name,
                    url = urlSub,
                    coincideNombre = coincide,
                )
            }.sortedByDescending { it.coincideNombre }
    }

    fun clasificarArchivo(nombre: String): MediaKind? {
        if ('.' !in nombre || nombre.substringBeforeLast('.').isEmpty()) return null
        val ext = nombre.substringAfterLast('.').lowercase(Locale.ROOT)
        return when (ext) {
            in EXT_VIDEO -> MediaKind.VIDEO
            in EXT_AUDIO -> MediaKind.AUDIO
            in EXT_IMAGE -> MediaKind.IMAGE
            else -> null
        }
    }

    fun mimeTypePara(tipo: MediaKind): String =
        when (tipo) {
            MediaKind.VIDEO -> "video/*"
            MediaKind.AUDIO -> "audio/*"
            MediaKind.IMAGE -> "image/*"
            MediaKind.DIRECTORY -> "*/*"
        }

    fun formatearTamano(tamanoBytes: Long?): String {
        if (tamanoBytes == null || tamanoBytes < 0L) return "-"
        var valor = tamanoBytes.toDouble()
        for (unidad in UNIDADES) {
            if (valor < 1024.0) {
                return String.format(Locale.US, "%.2f %s", valor, unidad)
            }
            valor /= 1024.0
        }
        return String.format(Locale.US, "%.2f PB", valor)
    }

    fun formatearFecha(timestampMs: Long?): String {
        if (timestampMs == null || timestampMs <= 0L) return "-"
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        return sdf.format(Date(timestampMs))
    }

    fun construirItems(
        urlActual: String,
        paths: List<DufsPathItem>,
        mostrarOcultos: Boolean,
    ): List<BrowserItem> {
        val visibles = paths.filter { mostrarOcultos || !it.name.startsWith(".") }

        val directorios =
            visibles
                .filter { it.pathType == "Dir" || it.pathType == "SymlinkDir" }
                .sortedBy { it.name.lowercase(Locale.ROOT) }
                .mapNotNull { dir ->
                    val urlDir =
                        UrlAuthHelper.unirSegmentoServidor(urlActual, dir.name, esDirectorio = true)
                            ?: return@mapNotNull null
                    BrowserItem(
                        nombre = dir.name,
                        tipo = MediaKind.DIRECTORY,
                        url = urlDir,
                        tamanoBytes = dir.size,
                        tamanoFormateado = dir.size?.takeIf { it >= 0L }?.let { "$it ítems" } ?: "-",
                        fechaFormateada = formatearFecha(dir.mtime),
                        mtimeMs = dir.mtime,
                    )
                }

        val archivos =
            visibles
                .filter { it.pathType != "Dir" && it.pathType != "SymlinkDir" }
                .mapNotNull { archivo ->
                    val tipo = clasificarArchivo(archivo.name) ?: return@mapNotNull null
                    val urlArchivo =
                        UrlAuthHelper.unirSegmentoServidor(urlActual, archivo.name)
                            ?: return@mapNotNull null
                    BrowserItem(
                        nombre = archivo.name,
                        tipo = tipo,
                        url = urlArchivo,
                        tamanoBytes = archivo.size,
                        tamanoFormateado = formatearTamano(archivo.size),
                        fechaFormateada = formatearFecha(archivo.mtime),
                        mtimeMs = archivo.mtime,
                    )
                }

        return directorios + archivos
    }
}
