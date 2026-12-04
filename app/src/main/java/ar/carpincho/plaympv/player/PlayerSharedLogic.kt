/**
 * PlayerSharedLogic.kt — Lógica pura compartida de cola de reproducción y teclado TV entre reproductores.
 *
 * Centraliza `PlayerQueueParser` y `PlayerKeyHandler` para evitar duplicación entre `PlayerActivity`
 * (libmpv) y `ExoPlayerActivity` (Media3) y permitir pruebas unitarias directas en JVM.
 *
 * Uso: invocar `PlayerQueueParser.desdeIntent(...)` y `PlayerKeyHandler.resolverAccion(...)`.
 */
package ar.carpincho.plaympv.player

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.media3.common.PlaybackException

data class PlayerQueueItem(
    val playUrl: String,
    val cleanUrl: String,
    val nombre: String,
)

data class ParsedPlayerQueue(
    val items: List<PlayerQueueItem>,
    val startIndex: Int,
)

object PlayerQueueParser {
    fun parsearCola(
        fallbackUrl: String,
        fallbackCleanUrl: String,
        fallbackTitle: String,
        queuePlayUrls: List<String>,
        queueCleanUrls: List<String>,
        queueNames: List<String>,
        savedIndex: Int?,
        intentIndex: Int,
    ): ParsedPlayerQueue {
        val items =
            if (queuePlayUrls.isNotEmpty() && queuePlayUrls.size == queueNames.size) {
                queuePlayUrls.mapIndexed { idx, qUrl ->
                    PlayerQueueItem(
                        playUrl = qUrl,
                        cleanUrl = queueCleanUrls.getOrElse(idx) { qUrl },
                        nombre = queueNames[idx],
                    )
                }
            } else {
                listOf(PlayerQueueItem(playUrl = fallbackUrl, cleanUrl = fallbackCleanUrl, nombre = fallbackTitle))
            }
        val startIndex =
            (savedIndex?.takeIf { it in items.indices } ?: intentIndex)
                .coerceIn(0, items.lastIndex)
        return ParsedPlayerQueue(items = items, startIndex = startIndex)
    }

    fun desdeIntent(
        intent: Intent,
        savedInstanceState: Bundle?,
        stateQueueIdxKey: String,
        fallbackUrl: String,
        fallbackCleanUrl: String,
        fallbackTitle: String,
    ): ParsedPlayerQueue =
        parsearCola(
            fallbackUrl = fallbackUrl,
            fallbackCleanUrl = fallbackCleanUrl,
            fallbackTitle = fallbackTitle,
            queuePlayUrls = intent.getStringArrayListExtra(PlayerActivity.EXTRA_QUEUE_URLS).orEmpty(),
            queueCleanUrls = intent.getStringArrayListExtra(PlayerActivity.EXTRA_QUEUE_CLEAN_URLS).orEmpty(),
            queueNames = intent.getStringArrayListExtra(PlayerActivity.EXTRA_QUEUE_NAMES).orEmpty(),
            savedIndex = savedInstanceState?.getInt(stateQueueIdxKey, -1)?.takeIf { it >= 0 },
            intentIndex = intent.getIntExtra(PlayerActivity.EXTRA_QUEUE_START_INDEX, 0),
        )
}

enum class PlayerKeyAction {
    TOGGLE_PAUSE,
    PLAY,
    PAUSE,
    SEEK_FORWARD,
    SEEK_REWIND,
    NEXT,
    PREVIOUS,
    SHOW_OSD,
    HIDE_OSD,
}

object PlayerKeyHandler {
    fun resolverAccion(
        keyCode: Int,
        osdVisible: Boolean,
        modalAbierto: Boolean,
        salirFocused: Boolean,
    ): PlayerKeyAction? {
        if (modalAbierto) return null
        return when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> PlayerKeyAction.TOGGLE_PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY -> PlayerKeyAction.PLAY
            KeyEvent.KEYCODE_MEDIA_PAUSE -> PlayerKeyAction.PAUSE
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> PlayerKeyAction.SEEK_FORWARD
            KeyEvent.KEYCODE_MEDIA_REWIND -> PlayerKeyAction.SEEK_REWIND
            KeyEvent.KEYCODE_MEDIA_NEXT -> PlayerKeyAction.NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> PlayerKeyAction.PREVIOUS
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER ->
                if (!osdVisible) PlayerKeyAction.TOGGLE_PAUSE else null
            KeyEvent.KEYCODE_DPAD_LEFT ->
                if (!osdVisible) PlayerKeyAction.SEEK_REWIND else null
            KeyEvent.KEYCODE_DPAD_RIGHT ->
                if (!osdVisible) PlayerKeyAction.SEEK_FORWARD else null
            KeyEvent.KEYCODE_DPAD_UP ->
                when {
                    !osdVisible -> PlayerKeyAction.SHOW_OSD
                    salirFocused -> PlayerKeyAction.HIDE_OSD
                    else -> null
                }
            KeyEvent.KEYCODE_DPAD_DOWN ->
                if (!osdVisible) PlayerKeyAction.SHOW_OSD else null
            else -> null
        }
    }
}

/** Política táctil del OSD: alterna visibilidad al tocar el video salvo si hay modal abierto. */
object PlayerOsdTouchPolicy {
    fun alTocarVideo(
        osdVisible: Boolean,
        modalAbierto: Boolean,
    ): Boolean = if (modalAbierto) osdVisible else !osdVisible
}

object ExoFallbackPolicy {
    fun esErrorDeCodec(errorCode: Int): Boolean =
        errorCode in
            setOf(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            )
}
