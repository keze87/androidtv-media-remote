/**
 * ThumbnailManager.kt — Generador on-demand de miniaturas livianas para Android TV 32-bit.
 *
 * Extrae frames de video y carátulas de audio usando `MediaMetadataRetriever` nativo de Android
 * y descarga imágenes acotadas por OkHttp con Basic Auth. Mantiene caché en disco (atómica)
 * y LRU en memoria para no castigar la RAM ni la red del televisor.
 *
 * Uso: llamar `thumbnailManager.obtenerThumbnail(item, creds)` desde un `LaunchedEffect` con debounce.
 */
package ar.carpincho.plaympv.core.media

import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.ByteString.Companion.encodeUtf8
import java.io.ByteArrayOutputStream
import java.io.File

class ThumbnailManager(
    context: Context,
    private val httpClient: OkHttpClient = CarpinchoNetwork.clientWithTimeouts(connectSec = 3, readSec = 6),
) {
    private val diskCacheDir: File by lazy {
        File(context.cacheDir, "thumbs").apply { mkdirs() }
    }
    private val retrieverSemaphore = Semaphore(1)

    companion object {
        private const val MAX_DISK_FILES = 150
        private const val MAX_IMAGE_BYTES = 15 * 1024 * 1024

        fun calcularTimestampMicros(duracionMs: Long?): Long {
            if (duracionMs == null || duracionMs <= 0L) return 15_000_000L
            if (duracionMs < 15_000L) return (duracionMs / 2L) * 1000L
            val diezPorcientoMs = (duracionMs * 0.10).toLong().coerceIn(15_000L, 90_000L)
            return diezPorcientoMs * 1000L
        }

        fun calcularDelayParaCache(enCache: Boolean): Long = if (enCache) 0L else 750L

        fun debeLiberarMemoriaEnTrim(level: Int): Boolean = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN

        fun sonPixelesOscuros(pixeles: IntArray): Boolean {
            if (pixeles.isEmpty()) return false
            var sumaBrillo = 0L
            for (c in pixeles) {
                val r = (c shr 16) and 0xFF
                val g = (c shr 8) and 0xFF
                val b = c and 0xFF
                sumaBrillo += (r + g + b) / 3
            }
            return (sumaBrillo / pixeles.size) < 14L
        }
    }

    // Caché en memoria de 16 MB para navegación fluida (libmpv/ExoPlayer corren aislados en :player)
    private val memoryCache =
        object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
            override fun sizeOf(
                key: String,
                value: Bitmap,
            ): Int = value.byteCount
        }
    private val hostPorClave = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun liberarMemoria() {
        memoryCache.evictAll()
    }

    fun purgarPorHosts(hosts: Set<String>) {
        val norm = hosts.map { it.trim().lowercase(java.util.Locale.ROOT) }.filter { it.isNotEmpty() }.toSet()
        if (norm.isEmpty()) return
        val claves =
            hostPorClave.entries
                .filter { (_, h) -> h in norm }
                .map { it.key }
        claves.forEach { clave ->
            hostPorClave.remove(clave)
            memoryCache.remove(clave)
            runCatching { File(diskCacheDir, "$clave.dat").delete() }
        }
    }

    fun trimMemory(level: Int) {
        if (debeLiberarMemoriaEnTrim(level)) {
            liberarMemoria()
        }
    }

    fun estaEnCache(item: BrowserItem): Boolean {
        if (item.tipo == MediaKind.DIRECTORY) return false
        val clave = claveCache(item)
        if (memoryCache.get(clave) != null) return true
        return File(diskCacheDir, "$clave.dat").exists()
    }

    suspend fun obtenerThumbnail(
        item: BrowserItem,
        creds: Credenciales?,
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.tipo == MediaKind.DIRECTORY) return@withContext null

            val clave = claveCache(item)
            UrlAuthHelper.extraerHostSinPuerto(item.url)?.let { host ->
                hostPorClave[clave] = host.lowercase(java.util.Locale.ROOT)
            }
            memoryCache.get(clave)?.let { return@withContext it }

            val diskFile = File(diskCacheDir, "$clave.dat")
            leerBitmapDeDiscoSeguro(diskFile)?.let { bmp ->
                memoryCache.put(clave, bmp)
                return@withContext bmp
            }

            val urlParaRetriever = MpvLauncher.resolverUrlParaReproductor(item.url)
            val generado =
                when (item.tipo) {
                    MediaKind.IMAGE -> descargarImagen(item.url, creds)
                    MediaKind.VIDEO ->
                        retrieverSemaphore.withPermit {
                            memoryCache.get(clave)?.let { return@withContext it }
                            leerBitmapDeDiscoSeguro(diskFile)?.let { bmp ->
                                memoryCache.put(clave, bmp)
                                return@withContext bmp
                            }
                            extraerFrameVideo(urlParaRetriever, creds)
                        }
                    MediaKind.AUDIO ->
                        retrieverSemaphore.withPermit {
                            memoryCache.get(clave)?.let { return@withContext it }
                            leerBitmapDeDiscoSeguro(diskFile)?.let { bmp ->
                                memoryCache.put(clave, bmp)
                                return@withContext bmp
                            }
                            extraerCaratulaAudio(urlParaRetriever, creds)
                        }
                    MediaKind.DIRECTORY -> null
                } ?: return@withContext null

            val escalado = escalarBitmap(generado, maxWidth = 320)
            if (escalado !== generado) {
                generado.recycle()
            }

            memoryCache.put(clave, escalado)
            guardarEnDisco(diskFile.name, escalado)
            escalado
        }

    suspend fun obtenerImagenUrl(
        url: String,
        versionKey: String = "",
        creds: Credenciales? = null,
    ): Bitmap? =
        withContext(Dispatchers.IO) {
            if (!UrlAuthHelper.esUrlValida(url)) return@withContext null
            val clave =
                "${UrlAuthHelper.despojarAuthUrl(url).urlLimpia}|$versionKey"
                    .encodeUtf8()
                    .sha256()
                    .hex()
            UrlAuthHelper.extraerHostSinPuerto(url)?.let { host ->
                hostPorClave[clave] = host.lowercase(java.util.Locale.ROOT)
            }
            memoryCache.get(clave)?.let { return@withContext it }

            val diskFile = File(diskCacheDir, "$clave.dat")
            leerBitmapDeDiscoSeguro(diskFile)?.let { bmp ->
                memoryCache.put(clave, bmp)
                return@withContext bmp
            }

            val descargado = descargarImagen(url, creds) ?: return@withContext null
            val escalado = escalarBitmap(descargado, maxWidth = 320)
            if (escalado !== descargado) {
                descargado.recycle()
            }
            memoryCache.put(clave, escalado)
            guardarEnDisco(diskFile.name, escalado)
            escalado
        }

    private fun claveCache(item: BrowserItem): String {
        val urlLimpia = UrlAuthHelper.despojarAuthUrl(item.url).urlLimpia
        return "$urlLimpia|${item.mtimeMs ?: 0L}|${item.tamanoBytes ?: -1L}"
            .encodeUtf8()
            .sha256()
            .hex()
    }

    private fun descargarImagen(
        url: String,
        creds: Credenciales?,
    ): Bitmap? {
        val reqBuilder =
            try {
                Request.Builder().url(url).get()
            } catch (_: IllegalArgumentException) {
                return null
            }
        creds?.let {
            reqBuilder.header("Authorization", UrlAuthHelper.construirAuthHeader(it.usuario, it.password))
        }
        return try {
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                val contentLength = body.contentLength()
                if (contentLength > MAX_IMAGE_BYTES) return null
                val bytes = leerBytesAcotados(body.byteStream(), MAX_IMAGE_BYTES) ?: return null
                decodificarConDownsample(bytes, maxWidth = 480)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun leerBytesAcotados(
        stream: java.io.InputStream,
        maxBytes: Int,
    ): ByteArray? {
        val baos = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) return null
                baos.write(buffer, 0, read)
            }
        }
        return baos.toByteArray()
    }

    private fun extraerFrameVideo(
        url: String,
        creds: Credenciales?,
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val headers = buildHeaders(creds)
            retriever.setDataSource(url, headers)
            val duracionMs =
                retriever
                    .extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()

            // Probamos un frame al 10% (15s–90s) y, si sale negro, probamos más adelante
            val tsPrincipal = calcularTimestampMicros(duracionMs)
            val candidatos =
                listOfNotNull(
                    tsPrincipal,
                    if (duracionMs != null && duracionMs > 40_000L) (duracionMs * 0.25).toLong() * 1000L else tsPrincipal + 20_000_000L,
                    0L,
                ).distinct()

            var ultimoValido: Bitmap? = null
            for (ts in candidatos) {
                val frame =
                    retriever.getFrameAtTime(ts, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: continue
                if (!esBitmapOscuro(frame)) {
                    ultimoValido?.recycle()
                    return frame
                }
                if (ultimoValido == null) {
                    ultimoValido = frame
                } else {
                    frame.recycle()
                }
            }
            ultimoValido
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun esBitmapOscuro(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false
        val muestra = IntArray(16)
        var idx = 0
        for (iy in 1..4) {
            for (ix in 1..4) {
                val x = (w * ix / 5).coerceIn(0, w - 1)
                val y = (h * iy / 5).coerceIn(0, h - 1)
                muestra[idx++] = bitmap.getPixel(x, y)
            }
        }
        return sonPixelesOscuros(muestra)
    }

    private fun extraerCaratulaAudio(
        url: String,
        creds: Credenciales?,
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val headers = buildHeaders(creds)
            retriever.setDataSource(url, headers)
            val art = retriever.embeddedPicture ?: return null
            decodificarConDownsample(art, maxWidth = 480)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildHeaders(creds: Credenciales?): Map<String, String> {
        if (creds == null) return emptyMap()
        return mapOf("Authorization" to UrlAuthHelper.construirAuthHeader(creds.usuario, creds.password))
    }

    private fun decodificarConDownsample(
        bytes: ByteArray,
        maxWidth: Int,
    ): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sampleSize = 1
        while (opts.outWidth / sampleSize > maxWidth * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun escalarBitmap(
        bitmap: Bitmap,
        maxWidth: Int,
    ): Bitmap {
        if (bitmap.width <= maxWidth) return bitmap
        val ratio = maxWidth.toFloat() / bitmap.width.toFloat()
        val nuevoAlto = (bitmap.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, maxWidth, nuevoAlto, true)
    }

    private fun leerBitmapDeDiscoSeguro(file: File): Bitmap? {
        if (!file.exists()) return null
        val bmp = leerBitmapCodificado(file)
        if (bmp == null) {
            file.delete()
        }
        return bmp
    }

    private fun leerBitmapCodificado(file: File): Bitmap? {
        return try {
            val decoded = CacheCodec.decodeBytes(file.readText()) ?: return null
            BitmapFactory.decodeByteArray(decoded, 0, decoded.size)
        } catch (_: Exception) {
            null
        }
    }

    private fun guardarEnDisco(
        fileName: String,
        bitmap: Bitmap,
    ) {
        try {
            val baos = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, baos)
            CacheCodec.writeAtomically(
                dir = diskCacheDir,
                fileName = fileName,
                content = CacheCodec.encodeBytes(baos.toByteArray()),
                maxFiles = MAX_DISK_FILES,
            )
        } catch (_: Exception) {
        }
    }
}
