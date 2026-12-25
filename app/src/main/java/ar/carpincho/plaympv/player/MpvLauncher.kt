/**
 * MpvLauncher.kt — Lanzador de reproducción embebida (libmpv / ExoPlayer) o externa (MPV / mpvEx).
 *
 * Sanitiza ajustes antes de armar los `Intent`, resuelve hosts `.local` (mDNS) una vez por host
 * para toda la cola de reproducción y valida la disponibilidad de apps externas antes de lanzar.
 *
 * Uso: llamar `MpvLauncher.crearIntentEmbebido(...)`, `crearIntentExoPlayer(...)` o `crearIntentReproduccion(...)`.
 */
package ar.carpincho.plaympv.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import ar.carpincho.plaympv.core.media.BuiltQueue
import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.ExternalSubtitle
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlayerEngine
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.QueueEntry
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URI
import java.util.Locale

object MpvLauncher {
    private val COMPONENTES_MPV =
        listOf(
            ComponentName("is.xyz.mpv", "is.xyz.mpv.MPVActivity"),
            ComponentName(
                "app.marlboroadvance.mpvex",
                "app.marlboroadvance.mpvex.ui.player.PlayerActivity",
            ),
            ComponentName("is.xyz.mpv.ytdl", "is.xyz.mpv.MPVActivity"),
        )

    /**
     * Resuelve hosts mDNS (ej. `.local`) a su IPv4 real usando el resolver de Android.
     * FFmpeg dentro de libmpv no resuelve `.local` por su cuenta.
     */
    suspend fun resolverUrlParaReproductor(url: String): String =
        withContext(Dispatchers.IO) {
            resolverUrlConCache(url, mutableMapOf())
        }

    private fun resolverUrlConCache(
        url: String,
        cacheHosts: MutableMap<String, String>,
    ): String {
        return try {
            val host = URI.create(url).host ?: return url
            if (host.endsWith(".local", ignoreCase = true)) {
                val key = host.lowercase(Locale.ROOT)
                val ip =
                    cacheHosts[key] ?: run {
                        val addrs = InetAddress.getAllByName(host)
                        val ipv4 = addrs.firstOrNull { it is Inet4Address } ?: addrs.firstOrNull()
                        ipv4?.hostAddress?.also { resolved -> cacheHosts[key] = resolved }
                    }
                if (!ip.isNullOrBlank()) {
                    return UrlAuthHelper.reemplazarHostPorIp(url, ip)
                }
            }
            url
        } catch (e: CancellationException) {
            throw e
        } catch (_: java.io.IOException) {
            url
        }
    }

    suspend fun crearIntentEmbebido(
        context: Context,
        urlLimpia: String,
        nombreArchivo: String,
        creds: Credenciales?,
        settings: PlayerSettings,
        subtitulosExternos: List<ExternalSubtitle> = emptyList(),
        startPosSeg: Long = 0L,
        cola: BuiltQueue =
            BuiltQueue(
                entries = listOf(QueueEntry(urlLimpia, nombreArchivo, MediaKind.VIDEO)),
                startIndex = 0,
            ),
        shuffleActivo: Boolean = false,
        subtitulosCarpeta: List<ExternalSubtitle> = subtitulosExternos,
        initialAudioTrackKey: String? = null,
        initialSubTrackKey: String? = null,
    ): Intent =
        construirIntentReproductorInterno(
            context = context,
            activityClass = PlayerActivity::class.java,
            urlLimpia = urlLimpia,
            nombreArchivo = nombreArchivo,
            creds = creds,
            settings = settings,
            startPosSeg = startPosSeg,
            cola = cola,
            shuffleActivo = shuffleActivo,
            subtitulosCarpeta = subtitulosCarpeta,
            initialAudioTrackKey = initialAudioTrackKey,
            initialSubTrackKey = initialSubTrackKey,
        ) { safe, authHeader ->
            putExtra(PlayerActivity.EXTRA_AUTH_HEADER, authHeader)
            putExtra(PlayerActivity.EXTRA_DEMUXER_MIB, safe.demuxerMaxMiB)
            putExtra(PlayerActivity.EXTRA_VO, safe.vo)
            putExtra(PlayerActivity.EXTRA_PROFILE_FAST, safe.profileFast)
            putExtra(PlayerActivity.EXTRA_FORCE_NATIVE_4K, safe.forceNative4kSurface)
        }

    suspend fun crearIntentExoPlayer(
        context: Context,
        urlLimpia: String,
        nombreArchivo: String,
        creds: Credenciales?,
        settings: PlayerSettings,
        subtitulosExternos: List<ExternalSubtitle> = emptyList(),
        startPosSeg: Long = 0L,
        cola: BuiltQueue =
            BuiltQueue(
                entries = listOf(QueueEntry(urlLimpia, nombreArchivo, MediaKind.VIDEO)),
                startIndex = 0,
            ),
        shuffleActivo: Boolean = false,
        subtitulosCarpeta: List<ExternalSubtitle> = subtitulosExternos,
        initialAudioTrackKey: String? = null,
        initialSubTrackKey: String? = null,
    ): Intent =
        construirIntentReproductorInterno(
            context = context,
            activityClass = ExoPlayerActivity::class.java,
            urlLimpia = urlLimpia,
            nombreArchivo = nombreArchivo,
            creds = creds,
            settings = settings,
            startPosSeg = startPosSeg,
            cola = cola,
            shuffleActivo = shuffleActivo,
            subtitulosCarpeta = subtitulosCarpeta,
            initialAudioTrackKey = initialAudioTrackKey,
            initialSubTrackKey = initialSubTrackKey,
        ) { _, authHeader ->
            putExtra(ExoPlayerActivity.EXTRA_AUTH_HEADER, authHeader)
        }

    private suspend fun construirIntentReproductorInterno(
        context: Context,
        activityClass: Class<*>,
        urlLimpia: String,
        nombreArchivo: String,
        creds: Credenciales?,
        settings: PlayerSettings,
        startPosSeg: Long,
        cola: BuiltQueue,
        shuffleActivo: Boolean,
        subtitulosCarpeta: List<ExternalSubtitle>,
        initialAudioTrackKey: String? = null,
        initialSubTrackKey: String? = null,
        extrasMotor: Intent.(safe: PlayerSettings, authHeader: String?) -> Unit,
    ): Intent =
        withContext(Dispatchers.IO) {
            val safe = settings.sanitized()
            val hostCache = mutableMapOf<String, String>()
            val urlResueltaPrincipal = resolverUrlConCache(urlLimpia, hostCache)

            val queuePlayUrls = ArrayList<String>(cola.entries.size)
            val queueCleanUrls = ArrayList<String>(cola.entries.size)
            val queueNames = ArrayList<String>(cola.entries.size)
            cola.entries.forEach { entry ->
                val clean = UrlAuthHelper.despojarAuthUrl(entry.url).urlLimpia
                queueCleanUrls += clean
                queuePlayUrls += resolverUrlConCache(clean, hostCache)
                queueNames += entry.nombre
            }

            val subUrls = ArrayList<String>(subtitulosCarpeta.size)
            val subNames = ArrayList<String>(subtitulosCarpeta.size)
            val subAutos = BooleanArray(subtitulosCarpeta.size)
            subtitulosCarpeta.forEachIndexed { idx, sub ->
                subUrls += resolverUrlConCache(sub.url, hostCache)
                subNames += sub.nombre
                subAutos[idx] = sub.coincideNombre
            }
            val authHeader = creds?.let { okhttp3.Credentials.basic(it.usuario, it.password) }

            Intent(context, activityClass).apply {
                putExtra(PlayerActivity.EXTRA_URL, urlResueltaPrincipal)
                putExtra(PlayerActivity.EXTRA_CLEAN_URL, UrlAuthHelper.despojarAuthUrl(urlLimpia).urlLimpia)
                putExtra(PlayerActivity.EXTRA_TITLE, nombreArchivo)
                putExtra(PlayerActivity.EXTRA_SUB_FONT_SIZE, safe.subFontSize)
                putExtra(PlayerActivity.EXTRA_SUB_COLOR, safe.subColor)
                putExtra(PlayerActivity.EXTRA_SUB_FONT, safe.subFont)
                putExtra(PlayerActivity.EXTRA_START_POS_SEG, startPosSeg.coerceAtLeast(0L))
                putStringArrayListExtra(PlayerActivity.EXTRA_SUB_URLS, subUrls)
                putStringArrayListExtra(PlayerActivity.EXTRA_SUB_NAMES, subNames)
                putExtra(PlayerActivity.EXTRA_SUB_AUTOS, subAutos)
                putStringArrayListExtra(PlayerActivity.EXTRA_QUEUE_URLS, queuePlayUrls)
                putStringArrayListExtra(PlayerActivity.EXTRA_QUEUE_CLEAN_URLS, queueCleanUrls)
                putStringArrayListExtra(PlayerActivity.EXTRA_QUEUE_NAMES, queueNames)
                putExtra(PlayerActivity.EXTRA_QUEUE_START_INDEX, cola.startIndex)
                putExtra(PlayerActivity.EXTRA_SHUFFLE_ENABLED, shuffleActivo)
                if (!initialAudioTrackKey.isNullOrBlank()) {
                    putExtra(PlaybackResultContract.EXTRA_INITIAL_AUDIO_KEY, initialAudioTrackKey)
                }
                if (!initialSubTrackKey.isNullOrBlank()) {
                    putExtra(PlaybackResultContract.EXTRA_INITIAL_SUB_KEY, initialSubTrackKey)
                }
                extrasMotor(safe, authHeader)
            }
        }

    fun crearIntentReproduccion(
        context: Context,
        urlLimpia: String,
        nombreArchivo: String,
        tipo: MediaKind,
        creds: Credenciales?,
    ): Intent? {
        if (!UrlAuthHelper.esUrlValida(urlLimpia)) return null
        val urlPlay =
            if (creds != null) {
                UrlAuthHelper.construirUrlConAuth(urlLimpia, creds.usuario, creds.password)
            } else {
                urlLimpia
            }
        val uri = runCatching { Uri.parse(urlPlay) }.getOrNull() ?: return null
        val mime = MediaClassifier.mimeTypePara(tipo)
        val pm = context.packageManager

        for (componente in COMPONENTES_MPV) {
            val intent =
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    component = componente
                }
            if (intent.resolveActivity(pm) != null) {
                return intent
            }
        }

        val generico =
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
            }
        return if (generico.resolveActivity(pm) != null) {
            Intent.createChooser(generico, "Abrir con reproductor")
        } else {
            null
        }
    }

    suspend fun construirIntentPorMotor(
        context: Context,
        motor: PlayerEngine,
        urlLimpia: String,
        nombreArchivo: String,
        tipo: MediaKind,
        creds: Credenciales?,
        settings: PlayerSettings,
        subtitulosExternos: List<ExternalSubtitle> = emptyList(),
        startPosSeg: Long = 0L,
        cola: BuiltQueue =
            BuiltQueue(
                entries = listOf(QueueEntry(urlLimpia, nombreArchivo, tipo)),
                startIndex = 0,
            ),
        shuffleActivo: Boolean = false,
        subtitulosCarpeta: List<ExternalSubtitle> = subtitulosExternos,
        initialAudioTrackKey: String? = null,
        initialSubTrackKey: String? = null,
    ): Intent? =
        when (motor) {
            PlayerEngine.EXTERNAL ->
                crearIntentReproduccion(
                    context = context,
                    urlLimpia = urlLimpia,
                    nombreArchivo = nombreArchivo,
                    tipo = tipo,
                    creds = creds,
                )
            PlayerEngine.EXOPLAYER ->
                crearIntentExoPlayer(
                    context = context,
                    urlLimpia = urlLimpia,
                    nombreArchivo = nombreArchivo,
                    creds = creds,
                    settings = settings,
                    subtitulosExternos = subtitulosExternos,
                    startPosSeg = startPosSeg,
                    cola = cola,
                    shuffleActivo = shuffleActivo,
                    subtitulosCarpeta = subtitulosCarpeta,
                    initialAudioTrackKey = initialAudioTrackKey,
                    initialSubTrackKey = initialSubTrackKey,
                )
            PlayerEngine.LIBMPV ->
                crearIntentEmbebido(
                    context = context,
                    urlLimpia = urlLimpia,
                    nombreArchivo = nombreArchivo,
                    creds = creds,
                    settings = settings,
                    subtitulosExternos = subtitulosExternos,
                    startPosSeg = startPosSeg,
                    cola = cola,
                    shuffleActivo = shuffleActivo,
                    subtitulosCarpeta = subtitulosCarpeta,
                    initialAudioTrackKey = initialAudioTrackKey,
                    initialSubTrackKey = initialSubTrackKey,
                )
        }
}
