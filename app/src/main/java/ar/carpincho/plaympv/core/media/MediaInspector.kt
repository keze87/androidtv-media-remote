/**
 * MediaInspector.kt — Inspector técnico liviano usando MediaExtractor + MediaMetadataRetriever.
 *
 * Extrae resolución, códecs de video/audio, duración y cantidad de pistas sobre HTTP Range
 * sin sumar librerías nativas, y persiste los resultados codificados en Base64 de forma atómica
 * en `cacheDir/meta/`.
 *
 * Uso: llamar a `mediaInspector.inspeccionar(item, creds)` desde un `LaunchedEffect` con debounce.
 */
package ar.carpincho.plaympv.core.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.util.LruCache
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.storage.CacheCodec
import ar.carpincho.plaympv.player.MpvLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okio.ByteString.Companion.encodeUtf8
import java.io.File
import java.util.Locale

@Serializable
data class MediaTechInfo(
    val title: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val durationMs: Long? = null,
    val audioTracks: Int = 0,
    val subtitleTracks: Int = 0,
) {
    fun chipsResumen(): List<String> {
        val chips = mutableListOf<String>()
        if (width != null && height != null && width > 0 && height > 0) {
            chips += "$width×$height"
        }
        videoCodec?.let { chips += it }
        audioCodec?.let { chips += it }
        MediaInspector.formatearDuracion(durationMs)?.let { chips += it }
        if (audioTracks > 1 || subtitleTracks > 0) {
            val partes = mutableListOf<String>()
            if (audioTracks > 0) partes += "$audioTracks audio"
            if (subtitleTracks > 0) partes += "$subtitleTracks sub"
            if (partes.isNotEmpty()) chips += partes.joinToString(" · ")
        }
        return chips
    }
}

class MediaInspector(
    context: Context,
) {
    private val diskCacheDir: File by lazy {
        File(context.cacheDir, "meta").apply { mkdirs() }
    }
    private val memoryCache = LruCache<String, MediaTechInfo>(500)
    private val semaphore = Semaphore(1)
    private val json = CarpinchoNetwork.json

    companion object {
        private const val MAX_DISK_FILES = 200

        fun formatearDuracion(duracionMs: Long?): String? {
            if (duracionMs == null || duracionMs <= 0L) return null
            val totalSeg = duracionMs / 1000L
            val horas = totalSeg / 3600L
            val minutos = (totalSeg % 3600L) / 60L
            val segundos = totalSeg % 60L
            return if (horas > 0) {
                String.format(Locale.US, "%d:%02d:%02d", horas, minutos, segundos)
            } else {
                String.format(Locale.US, "%02d:%02d", minutos, segundos)
            }
        }

        fun etiquetaCodec(mime: String?): String? {
            if (mime.isNullOrBlank()) return null
            return when (mime.lowercase(Locale.ROOT)) {
                "video/avc" -> "H.264"
                "video/hevc" -> "HEVC"
                "video/x-vnd.on2.vp9" -> "VP9"
                "video/x-vnd.on2.vp8" -> "VP8"
                "video/av01" -> "AV1"
                "video/mp4v-es" -> "MPEG-4"
                "video/mpeg2" -> "MPEG-2"
                "audio/mp4a-latm" -> "AAC"
                "audio/mpeg" -> "MP3"
                "audio/opus" -> "OPUS"
                "audio/vorbis" -> "VORBIS"
                "audio/flac" -> "FLAC"
                "audio/ac3" -> "AC3"
                "audio/eac3", "audio/eac3-joc" -> "E-AC3"
                "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
                "audio/raw" -> "PCM"
                else -> mime.substringAfter('/').uppercase(Locale.ROOT)
            }
        }
    }

    suspend fun inspeccionar(
        item: BrowserItem,
        creds: Credenciales?,
    ): MediaTechInfo? =
        withContext(Dispatchers.IO) {
            if (item.tipo != MediaKind.VIDEO && item.tipo != MediaKind.AUDIO) return@withContext null

            val clave = claveCache(item)
            memoryCache.get(clave)?.let { return@withContext it }

            val diskFile = File(diskCacheDir, "$clave.dat")
            leerDeDiscoSeguro(diskFile)?.let { info ->
                memoryCache.put(clave, info)
                return@withContext info
            }

            val urlResuelta = MpvLauncher.resolverUrlParaReproductor(item.url)
            val info =
                semaphore.withPermit {
                    memoryCache.get(clave)?.let { return@withContext it }
                    leerDeDiscoSeguro(diskFile)?.let { infoDisco ->
                        memoryCache.put(clave, infoDisco)
                        return@withContext infoDisco
                    }
                    extraerMetadata(urlResuelta, creds)
                } ?: return@withContext null

            if (info.chipsResumen().isEmpty() && info.title.isNullOrBlank()) return@withContext null

            memoryCache.put(clave, info)
            guardarEnDisco(diskFile.name, info)
            info
        }

    private fun claveCache(item: BrowserItem): String {
        val urlLimpia = UrlAuthHelper.despojarAuthUrl(item.url).urlLimpia
        return "v2|$urlLimpia|${item.mtimeMs ?: 0L}|${item.tamanoBytes ?: -1L}"
            .encodeUtf8()
            .sha256()
            .hex()
    }

    private fun extraerMetadata(
        url: String,
        creds: Credenciales?,
    ): MediaTechInfo? {
        val headers =
            if (creds != null) {
                mapOf("Authorization" to UrlAuthHelper.construirAuthHeader(creds.usuario, creds.password))
            } else {
                emptyMap()
            }

        var title: String? = null
        var width: Int? = null
        var height: Int? = null
        var videoCodec: String? = null
        var audioCodec: String? = null
        var durationMs: Long? = null
        var audioTracks = 0
        var subtitleTracks = 0

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(url, headers)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (durationMs == null && format.containsKey(MediaFormat.KEY_DURATION)) {
                    val us = format.getLong(MediaFormat.KEY_DURATION)
                    if (us > 0L) durationMs = us / 1000L
                }
                when {
                    mime.startsWith("video/") -> {
                        if (videoCodec == null) videoCodec = etiquetaCodec(mime)
                        if (width == null && format.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = format.getInteger(MediaFormat.KEY_WIDTH).takeIf { it > 0 }
                        }
                        if (height == null && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = format.getInteger(MediaFormat.KEY_HEIGHT).takeIf { it > 0 }
                        }
                    }
                    mime.startsWith("audio/") -> {
                        audioTracks++
                        if (audioCodec == null) audioCodec = etiquetaCodec(mime)
                    }
                    mime.startsWith("text/") || mime.startsWith("application/") -> {
                        subtitleTracks++
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Si MediaExtractor no soporta el contenedor (ej. ciertos MKV/FLAC), probamos Retriever abajo
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(url, headers)
            title =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
            if (durationMs == null) {
                durationMs =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        ?.toLongOrNull()
                        ?.takeIf { it > 0L }
            }
            if (width == null) {
                width =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
            }
            if (height == null) {
                height =
                    retriever
                        .extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        return MediaTechInfo(
            title = title,
            width = width,
            height = height,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            durationMs = durationMs,
            audioTracks = audioTracks,
            subtitleTracks = subtitleTracks,
        )
    }

    private fun leerDeDiscoSeguro(file: File): MediaTechInfo? {
        if (!file.exists()) return null
        val info = leerDeDisco(file)
        if (info == null) {
            file.delete()
        }
        return info
    }

    private fun leerDeDisco(file: File): MediaTechInfo? {
        return try {
            val bytes = CacheCodec.decodeBytes(file.readText()) ?: return null
            json.decodeFromString<MediaTechInfo>(bytes.decodeToString())
        } catch (_: Exception) {
            null
        }
    }

    private fun guardarEnDisco(
        fileName: String,
        info: MediaTechInfo,
    ) {
        try {
            val rawBytes = json.encodeToString(info).encodeToByteArray()
            CacheCodec.writeAtomically(
                dir = diskCacheDir,
                fileName = fileName,
                content = CacheCodec.encodeBytes(rawBytes),
                maxFiles = MAX_DISK_FILES,
            )
        } catch (_: Exception) {
        }
    }
}
