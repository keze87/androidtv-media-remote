/**
 * MainPlaybackHelper.kt — Armado de intents y política de reanudación para `MainActivity`.
 *
 * Extrae el parseo de resultados de `ActivityResult`, la construcción de intents para YouTube
 * embebido y reproductor externo, y la decisión de si corresponde mostrar diálogo de reanudación.
 */
package ar.carpincho.plaympv

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlaybackProgressPolicy
import ar.carpincho.plaympv.core.media.PlayerEngine
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.feature.links.LinkItem
import ar.carpincho.plaympv.feature.links.LinkProgress
import ar.carpincho.plaympv.feature.links.YouTubeEmbedHelper
import ar.carpincho.plaympv.feature.links.YouTubeQueue
import ar.carpincho.plaympv.feature.youtube.YouTubeEmbedActivity
import ar.carpincho.plaympv.player.MpvLauncher
import ar.carpincho.plaympv.player.PlaybackResultContract

internal data class ResultadoReproduccion(
    val posSeg: Long?,
    val durSeg: Long?,
    val error: String?,
    val playedUrl: String?,
    val desdeDragon: Boolean,
    val audioTrackKey: String? = null,
    val subTrackKey: String? = null,
)

internal data class ResultadoYouTubeEmbed(
    val posSeg: Long?,
    val durSeg: Long?,
    val error: String?,
    val playedKey: String?,
    val playedLinkId: Int?,
    val completado: Boolean,
)

internal object MainPlaybackHelper {
    fun extraerResultadoReproduccion(
        data: Intent?,
        fallbackDesdeDragon: Boolean,
    ): ResultadoReproduccion {
        val pos = data?.getLongExtra(PlaybackResultContract.EXTRA_RESULT_POS_SEG, -1L)?.takeIf { it >= 0L }
        val dur = data?.getLongExtra(PlaybackResultContract.EXTRA_RESULT_DUR_SEG, -1L)?.takeIf { it > 0L }
        val error = data?.getStringExtra(PlaybackResultContract.EXTRA_RESULT_ERROR)
        val playedUrl = data?.getStringExtra(PlaybackResultContract.EXTRA_RESULT_URL)
        val audioTrackKey = data?.getStringExtra(PlaybackResultContract.EXTRA_RESULT_AUDIO_KEY)
        val subTrackKey = data?.getStringExtra(PlaybackResultContract.EXTRA_RESULT_SUB_KEY)
        val origin = data?.getStringExtra(PlaybackResultContract.EXTRA_ORIGIN)
        val desdeDragon = if (origin != null) origin == "dragon" else fallbackDesdeDragon
        return ResultadoReproduccion(
            posSeg = pos,
            durSeg = dur,
            error = error,
            playedUrl = playedUrl,
            desdeDragon = desdeDragon,
            audioTrackKey = audioTrackKey,
            subTrackKey = subTrackKey,
        )
    }

    fun extraerResultadoYouTube(data: Intent?): ResultadoYouTubeEmbed {
        val pos = data?.getLongExtra(PlaybackResultContract.EXTRA_RESULT_POS_SEG, -1L)?.takeIf { it >= 0L }
        val dur = data?.getLongExtra(PlaybackResultContract.EXTRA_RESULT_DUR_SEG, -1L)?.takeIf { it > 0L }
        val error = data?.getStringExtra(PlaybackResultContract.EXTRA_RESULT_ERROR)
        val playedKey = data?.getStringExtra(PlaybackResultContract.EXTRA_RESULT_URL)
        val playedLinkId =
            data?.getIntExtra(YouTubeEmbedActivity.EXTRA_RESULT_LINK_ID, -1)?.takeIf { it > 0 }
        val completado = data?.getBooleanExtra(YouTubeEmbedActivity.EXTRA_RESULT_COMPLETED, false) ?: false
        return ResultadoYouTubeEmbed(
            posSeg = pos,
            durSeg = dur,
            error = error,
            playedKey = playedKey,
            playedLinkId = playedLinkId,
            completado = completado,
        )
    }

    fun crearIntentYouTubeEmbed(
        context: Context,
        colaYt: YouTubeQueue,
        startSeg: Long,
        shuffleActivo: Boolean,
        linksApiBaseUrl: String,
        usarWebMovil: Boolean = true,
    ): Intent =
        Intent(context, YouTubeEmbedActivity::class.java).apply {
            putStringArrayListExtra(
                YouTubeEmbedActivity.EXTRA_YT_IDS,
                ArrayList(colaYt.items.map { it.youtubeId.orEmpty() }),
            )
            putStringArrayListExtra(
                YouTubeEmbedActivity.EXTRA_YT_PLAYLIST_IDS,
                ArrayList(colaYt.items.map { it.playlistId.orEmpty() }),
            )
            putStringArrayListExtra(
                YouTubeEmbedActivity.EXTRA_YT_TITLES,
                ArrayList(colaYt.items.map { it.tituloVisible }),
            )
            putStringArrayListExtra(
                YouTubeEmbedActivity.EXTRA_YT_URLS,
                ArrayList(colaYt.items.map { it.url }),
            )
            putStringArrayListExtra(
                YouTubeEmbedActivity.EXTRA_YT_ITEM_KEYS,
                ArrayList(colaYt.items.map { YouTubeEmbedHelper.itemKeyPara(it) }),
            )
            putIntegerArrayListExtra(
                YouTubeEmbedActivity.EXTRA_YT_LINK_IDS,
                ArrayList(colaYt.items.map { it.id }),
            )
            putExtra(YouTubeEmbedActivity.EXTRA_YT_START_INDEX, colaYt.startIndex)
            putExtra(YouTubeEmbedActivity.EXTRA_START_POS_SEG, startSeg.coerceAtLeast(0L))
            putExtra(YouTubeEmbedActivity.EXTRA_SHUFFLE_ENABLED, shuffleActivo)
            putExtra(YouTubeEmbedActivity.EXTRA_LINKS_API_BASE, linksApiBaseUrl)
            putExtra(YouTubeEmbedActivity.EXTRA_YT_MOBILE_WEB, usarWebMovil)
        }

    fun crearIntentLinkExterno(
        context: Context,
        link: LinkItem,
        tipoDirecto: MediaKind,
    ): Intent =
        MpvLauncher.crearIntentReproduccion(
            context = context,
            urlLimpia = link.url,
            nombreArchivo = link.tituloVisible,
            tipo = tipoDirecto,
            creds = null,
        ) ?: Intent(Intent.ACTION_VIEW, Uri.parse(link.url))

    fun debePedirReanudacionArchivo(
        progreso: VideoProgress?,
        settings: PlayerSettings,
    ): Boolean =
        progreso != null &&
            PlaybackProgressPolicy.esReanudable(progreso) &&
            settings.effectiveEngine() != PlayerEngine.EXTERNAL

    fun esAndroidTv(context: Context): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        return uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    }

    fun debeAbrirYouTubeEnAppExterna(
        link: LinkItem,
        settings: PlayerSettings,
        esAndroidTv: Boolean,
    ): Boolean = !esAndroidTv && settings.openYouTubeInApp && link.isYouTube

    fun urlParaAppYouTube(link: LinkItem): String {
        val url = link.url.trim()
        if (url.isNotEmpty()) return url
        val ytId = link.youtubeId?.trim().orEmpty()
        if (ytId.isNotEmpty()) return "https://www.youtube.com/watch?v=$ytId"
        val playlistId = link.playlistId?.trim().orEmpty()
        if (playlistId.isNotEmpty()) return "https://www.youtube.com/playlist?list=$playlistId"
        return "https://www.youtube.com"
    }

    fun crearIntentYouTubeApp(
        link: LinkItem,
        soloPackageYouTube: Boolean = true,
    ): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(urlParaAppYouTube(link))).apply {
            if (soloPackageYouTube) {
                setPackage("com.google.android.youtube")
            }
        }

    fun debeMantenerPantallaEncendidaRockola(
        enTabRockola: Boolean,
        esLocalPlayer: Boolean,
        paused: Boolean,
        tieneAudioActivo: Boolean,
    ): Boolean = enTabRockola && esLocalPlayer && !paused && tieneAudioActivo

    fun debePedirReanudacionLink(
        link: LinkItem,
        progreso: LinkProgress?,
        forzarShuffle: Boolean,
        abrirYouTubeEnApp: Boolean = false,
    ): Boolean =
        !abrirYouTubeEnApp &&
            !forzarShuffle &&
            link.isYouTube &&
            progreso != null &&
            !progreso.completed &&
            progreso.currentSec >= 5.0 &&
            progreso.durationSec > 30.0

    fun resolverMotorParaBrowserItem(
        tipo: MediaKind,
        settings: PlayerSettings,
        motorOverride: PlayerEngine?,
    ): PlayerEngine =
        when {
            motorOverride != null -> motorOverride
            tipo == MediaKind.IMAGE -> {
                if (settings.effectiveEngine() == PlayerEngine.EXTERNAL) {
                    PlayerEngine.EXTERNAL
                } else {
                    PlayerEngine.LIBMPV
                }
            }
            else -> settings.effectiveEngine()
        }

    fun clasificarTipoLink(url: String): MediaKind = MediaClassifier.clasificarArchivo(url) ?: MediaKind.VIDEO
}
