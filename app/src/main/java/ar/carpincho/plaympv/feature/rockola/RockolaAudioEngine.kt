/**
 * RockolaAudioEngine.kt — Motor de reproducción de audio en la TV para La Rockola del Carpincho.
 *
 * Envuelve Media3 `ExoPlayer` para reproducir `/api/v1/stream?path=...` dentro de la sesión activa
 * de `RockolaViewModel` sin abandonar el WebSocket `local_player`, permitiendo que otros clientes
 * pausen, activen DJ Bara, modifiquen la cola o hagan seek en vivo.
 *
 * Uso: implementar `RockolaPlaybackEngine` (producción: `ExoRockolaAudioEngine(context)`).
 */
package ar.carpincho.plaympv.feature.rockola

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import ar.carpincho.plaympv.core.network.CarpinchoLog
import ar.carpincho.plaympv.core.network.CarpinchoNetwork

interface RockolaPlaybackEngine {
    var onTrackEnded: (() -> Unit)?
    var onError: ((String) -> Unit)?

    fun cargarYReproducir(
        streamUrl: String,
        startPaused: Boolean,
        startPosSeg: Double = 0.0,
    )

    fun setPaused(paused: Boolean)

    fun seekToSec(posSec: Double)

    fun seekBySec(deltaSec: Double)

    fun setVolume(
        volume0To100: Int,
        muted: Boolean,
    )

    fun posicionSeg(): Double

    fun duracionSeg(): Double

    fun detener()

    fun liberar()
}

@OptIn(UnstableApi::class)
class ExoRockolaAudioEngine(
    context: Context,
) : RockolaPlaybackEngine {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var urlActual: String? = null

    @Volatile
    private var cachedPosicionSeg: Double = 0.0

    @Volatile
    private var cachedDuracionSeg: Double = 0.0

    @Volatile
    private var lastSeekAtMs: Long = 0L

    @Volatile
    private var lastSeekTargetMs: Long = 0L

    @Volatile
    private var pendingSeekRecovery: Boolean = false

    override var onTrackEnded: (() -> Unit)? = null
    override var onError: ((String) -> Unit)? = null

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val http =
            CarpinchoNetwork.clientWithTimeouts(
                connectSec = 10,
                readSec = 30,
                followRedirects = true,
            )
        val extractorsFactory =
            DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
        val mediaSourceFactory =
            DefaultMediaSourceFactory(OkHttpDataSource.Factory(http), extractorsFactory)
        val attrs =
            AudioAttributes
                .Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

        return ExoPlayer
            .Builder(appContext)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { exo ->
                exo.addListener(
                    object : Player.Listener {
                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) {
                                pendingSeekRecovery = false
                                return
                            }
                            if (playbackState == Player.STATE_ENDED && urlActual != null) {
                                val pos = exo.currentPosition
                                val dur = exo.duration
                                val desdeSeekMs = SystemClock.elapsedRealtime() - lastSeekAtMs
                                val esFinReal =
                                    desdeSeekMs > 2_500L &&
                                        if (dur > 0L) {
                                            pos >= (dur - 3_000L).coerceAtLeast(0L)
                                        } else {
                                            pos > 5_000L
                                        }
                                if (esFinReal) {
                                    CarpinchoLog.d(
                                        "RockolaAudio",
                                        "STATE_ENDED real pos=$pos dur=$dur desdeSeekMs=$desdeSeekMs",
                                    )
                                    onTrackEnded?.invoke()
                                } else {
                                    CarpinchoLog.w(
                                        "RockolaAudio",
                                        "STATE_ENDED ignorado pos=$pos dur=$dur desdeSeekMs=$desdeSeekMs",
                                    )
                                    val url = urlActual
                                    if (desdeSeekMs <= 2_500L && pendingSeekRecovery && url != null) {
                                        // Si seekTo se pasó del EOF (p. ej. FLAC sin seektable), reabrimos en la posición pedida.
                                        pendingSeekRecovery = false
                                        val wasPlaying = exo.playWhenReady
                                        val safeResumeMs =
                                            if (dur > 1_000L) {
                                                lastSeekTargetMs.coerceIn(0L, dur - 1_000L)
                                            } else {
                                                lastSeekTargetMs.coerceAtLeast(0L)
                                            }
                                        lastSeekAtMs = SystemClock.elapsedRealtime()
                                        exo.setMediaItem(MediaItem.fromUri(url), safeResumeMs)
                                        exo.prepare()
                                        exo.playWhenReady = wasPlaying
                                    }
                                }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            CarpinchoLog.w("RockolaAudio", "Error ExoPlayer en Rockola: ${error.errorCodeName}", error)
                            onError?.invoke(error.localizedMessage ?: "Error reproduciendo audio")
                        }
                    },
                )
                player = exo
            }
    }

    override fun cargarYReproducir(
        streamUrl: String,
        startPaused: Boolean,
        startPosSeg: Double,
    ) {
        val startMs = (startPosSeg.coerceAtLeast(0.0) * 1000.0).toLong()
        cachedPosicionSeg = startPosSeg.coerceAtLeast(0.0)
        cachedDuracionSeg = 0.0
        runOnMain {
            val exo = ensurePlayer()
            urlActual = streamUrl
            exo.setMediaItem(MediaItem.fromUri(streamUrl), startMs)
            exo.prepare()
            exo.playWhenReady = !startPaused
        }
    }

    override fun setPaused(paused: Boolean) {
        runOnMain {
            player?.let { exo ->
                if (urlActual != null && exo.playWhenReady == paused) {
                    exo.playWhenReady = !paused
                }
            }
        }
    }

    override fun seekToSec(posSec: Double) {
        val rawMs = (posSec.coerceAtLeast(0.0) * 1000.0).toLong()
        lastSeekAtMs = SystemClock.elapsedRealtime()
        pendingSeekRecovery = true
        runOnMain {
            player?.let { exo ->
                val durMs = exo.duration
                val finalMs = if (durMs > 1_000L) rawMs.coerceAtMost(durMs - 1_000L) else rawMs
                lastSeekTargetMs = finalMs
                cachedPosicionSeg = finalMs / 1000.0
                exo.seekTo(finalMs)
            }
        }
    }

    override fun seekBySec(deltaSec: Double) {
        lastSeekAtMs = SystemClock.elapsedRealtime()
        pendingSeekRecovery = true
        runOnMain {
            player?.let { exo ->
                val actualMs = exo.currentPosition.coerceAtLeast(0L)
                val nuevaMs = (actualMs + (deltaSec * 1000.0).toLong()).coerceAtLeast(0L)
                val durMs = exo.duration
                val finalMs = if (durMs > 1_000L) nuevaMs.coerceAtMost(durMs - 1_000L) else nuevaMs
                lastSeekTargetMs = finalMs
                exo.seekTo(finalMs)
                cachedPosicionSeg = finalMs / 1000.0
            }
        }
    }

    override fun setVolume(
        volume0To100: Int,
        muted: Boolean,
    ) {
        runOnMain {
            player?.let { exo ->
                exo.volume = if (muted) 0f else (volume0To100.coerceIn(0, 100) / 100f)
            }
        }
    }

    override fun posicionSeg(): Double {
        val exo = player ?: return 0.0
        if (Looper.myLooper() != Looper.getMainLooper()) return cachedPosicionSeg
        return ((exo.currentPosition.coerceAtLeast(0L)) / 1000.0).also { cachedPosicionSeg = it }
    }

    override fun duracionSeg(): Double {
        val exo = player ?: return 0.0
        if (Looper.myLooper() != Looper.getMainLooper()) return cachedDuracionSeg
        val d = exo.duration
        return (if (d > 0L) d / 1000.0 else 0.0).also { cachedDuracionSeg = it }
    }

    override fun detener() {
        cachedPosicionSeg = 0.0
        cachedDuracionSeg = 0.0
        runOnMain {
            urlActual = null
            player?.stop()
            player?.clearMediaItems()
        }
    }

    override fun liberar() {
        cachedPosicionSeg = 0.0
        cachedDuracionSeg = 0.0
        runOnMain {
            urlActual = null
            player?.release()
            player = null
        }
    }
}
