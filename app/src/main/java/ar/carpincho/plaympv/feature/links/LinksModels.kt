/**
 * LinksModels.kt — Modelos de dominio, DTOs JSON y utilidades de Los Links del Carpincho.
 *
 * Mapea los endpoints de `Links/main.py` (`/api/health`, `/api/links`, `/api/progress`),
 * tolera booleanos `0`/`1` de SQLite, arma candidatos en puerto 17292 desde los servidores
 * Dufs guardados y genera el HTML de la YouTube IFrame API para reproducción con cookies.
 *
 * Uso: importado por `LinksClient`, `LinksViewModel`, `LinksScreen` y `YouTubeEmbedActivity`.
 */
package ar.carpincho.plaympv.feature.links

import ar.carpincho.plaympv.core.discovery.ServiceDiscoveryHelper
import ar.carpincho.plaympv.core.media.SeekBarHelper
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.feature.archivos.BrowserFilter
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonNames
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import java.util.Locale

object IntOrBooleanSerializer : KSerializer<Boolean> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("IntOrBoolean", PrimitiveKind.BOOLEAN)

    override fun serialize(
        encoder: Encoder,
        value: Boolean,
    ) {
        encoder.encodeBoolean(value)
    }

    override fun deserialize(decoder: Decoder): Boolean {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeBoolean()
        val elem = jsonDecoder.decodeJsonElement() as? JsonPrimitive ?: return false
        elem.booleanOrNull?.let { return it }
        elem.intOrNull?.let { return it != 0 }
        return elem.content.equals("true", ignoreCase = true) || elem.content == "1"
    }
}

@Serializable
data class LinksHealthResponse(
    val status: String = "",
    val service: String = "",
    val count: Int = 0,
    @SerialName("last_modified")
    val lastModified: String = "",
    val port: Int = 17292,
    val timestamp: Long = 0L,
)

@Serializable
data class LinkItem(
    val id: Int,
    val url: String,
    val title: String? = null,
    val author: String? = null,
    @SerialName("author_url")
    val authorUrl: String? = null,
    @SerialName("thumbnail_url")
    val thumbnailUrl: String? = null,
    val description: String? = null,
    @SerialName("published_at")
    val publishedAt: String? = null,
    @Serializable(with = IntOrBooleanSerializer::class)
    @SerialName("is_youtube")
    val isYouTube: Boolean = false,
    @SerialName("youtube_id")
    val youtubeId: String? = null,
    @SerialName("playlist_id")
    val playlistId: String? = null,
    @Serializable(with = IntOrBooleanSerializer::class)
    @SerialName("is_playlist")
    val isPlaylist: Boolean = false,
    @Serializable(with = IntOrBooleanSerializer::class)
    @SerialName("is_short")
    val isShort: Boolean = false,
    @Serializable(with = IntOrBooleanSerializer::class)
    @SerialName("is_hidden")
    val isHidden: Boolean = false,
    @SerialName("timestamp_sec")
    val timestampSec: Long = 0L,
    val position: Int = 0,
    @Serializable(with = IntOrBooleanSerializer::class)
    @SerialName("has_image")
    val hasImage: Boolean = false,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
) {
    val tituloVisible: String
        get() = title?.takeIf { it.isNotBlank() } ?: url
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class LinkProgress(
    @JsonNames("currentTime", "current_sec")
    val currentSec: Double = 0.0,
    @JsonNames("maxWatchedTime", "max_watched_sec")
    val maxWatchedSec: Double = 0.0,
    @JsonNames("duration", "duration_sec")
    val durationSec: Double = 0.0,
    val percent: Int = 0,
    @Serializable(with = IntOrBooleanSerializer::class)
    val completed: Boolean = false,
    @JsonNames("updatedAt", "updated_at")
    val updatedAt: String? = null,
)

@Serializable
data class SaveLinkProgressPayload(
    @SerialName("item_key")
    val itemKey: String,
    @SerialName("current_time")
    val currentTime: Double,
    val duration: Double,
    @SerialName("force_completed")
    val forceCompleted: Boolean = false,
    val reset: Boolean = false,
)

enum class LinksFilter(
    val etiqueta: String,
) {
    ALL("Todo"),
    YOUTUBE("YouTube"),
    SHORTS("Shorts"),
    PLAYLIST("Playlists"),
    OTHER("Otros"),
    HIDDEN("Ocultos"),
}

enum class LinksSortMode(
    val etiqueta: String,
) {
    RECENT("Recientes"),
    OLDEST("Antiguos"),
    PUBLISHED("Publicación"),
    TITLE("Título"),
    CHANNEL("Canal"),
}

object YouTubeEmbedHelper {
    const val EMBED_ORIGIN = "https://ar.carpincho.plaympv"
    private val REGEX_YT_SAFE_ID = Regex("[^A-Za-z0-9_-]")

    fun itemKeyPara(item: LinkItem): String =
        item.youtubeId?.takeIf { it.isNotBlank() }
            ?: item.playlistId?.takeIf { it.isNotBlank() }
            ?: "link_${item.id}"

    fun extraerHostSinPuerto(hostRaw: String): String? = UrlAuthHelper.extraerHostSinPuerto(hostRaw)

    fun construirCandidatosLinks(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puerto: Int = 17292,
    ): List<Pair<String, String>> =
        ServiceDiscoveryHelper.construirCandidatos(
            servidores = servidores,
            ultimoServidorId = ultimoServidorId,
            puertoDefault = 17292,
            puertoSolicitado = puerto,
            puertoDeServidor = { it.puertoLinks },
        )

    fun filtrarYOrdenar(
        links: List<LinkItem>,
        query: String,
        filtro: LinksFilter,
        orden: LinksSortMode,
    ): List<LinkItem> {
        val porTipo = filtrarPorTipo(links, filtro)
        val qNorm = BrowserFilter.normalizarTextoBusqueda(query)
        val filtrados =
            if (qNorm.isEmpty()) {
                porTipo
            } else {
                porTipo.filter { item ->
                    BrowserFilter.normalizarTextoBusqueda(item.tituloVisible).contains(qNorm) ||
                        BrowserFilter.normalizarTextoBusqueda(item.author.orEmpty()).contains(qNorm) ||
                        BrowserFilter.normalizarTextoBusqueda(item.url).contains(qNorm)
                }
            }

        return when (orden) {
            LinksSortMode.RECENT -> filtrados
            LinksSortMode.OLDEST -> filtrados.reversed()
            LinksSortMode.PUBLISHED -> filtrados.sortedByDescending { it.publishedAt.orEmpty() }
            LinksSortMode.TITLE -> filtrados.sortedBy { it.tituloVisible.lowercase(Locale.ROOT) }
            LinksSortMode.CHANNEL -> filtrados.sortedBy { it.author.orEmpty().lowercase(Locale.ROOT) }
        }
    }

    private fun filtrarPorTipo(
        links: List<LinkItem>,
        filtro: LinksFilter,
    ): List<LinkItem> {
        val visibles = if (filtro == LinksFilter.HIDDEN) links.filter { it.isHidden } else links.filter { !it.isHidden }
        return when (filtro) {
            LinksFilter.ALL, LinksFilter.HIDDEN -> visibles
            LinksFilter.YOUTUBE -> visibles.filter { it.isYouTube && !it.isPlaylist }
            LinksFilter.SHORTS -> visibles.filter { it.isShort }
            LinksFilter.PLAYLIST -> visibles.filter { it.isPlaylist }
            LinksFilter.OTHER -> visibles.filter { !it.isYouTube }
        }
    }

    fun sanitizarYtId(raw: String?): String = raw?.let { REGEX_YT_SAFE_ID.replace(it, "") }.orEmpty()

    /** URL de miniatura `hqdefault.jpg` como respaldo cuando `maxresdefault.jpg` devuelve 404. */
    fun urlThumbnailFallback(item: LinkItem): String? {
        if (!item.isYouTube) return null
        val ytId = sanitizarYtId(item.youtubeId)
        if (ytId.isEmpty()) return null
        return "https://i.ytimg.com/vi/$ytId/hqdefault.jpg"
    }

    fun calcularPasoSeekEmbedSeg(
        durSeg: Long,
        repeatCount: Int,
    ): Long {
        if (repeatCount <= 0) return 10L
        val pasoBase = SeekBarHelper.calcularPasoSeekSeg(durSeg, repeatCount)
        val minimo = if (repeatCount >= 2) 30L else 20L
        return pasoBase.coerceAtLeast(minimo)
    }

    fun debeEjecutarSeekEmbed(
        repeatCount: Int,
        ahoraMs: Long,
        ultimoSeekRepeatMs: Long,
        intervaloMs: Long = 200L,
    ): Boolean = repeatCount == 0 || (ahoraMs - ultimoSeekRepeatMs) >= intervaloMs

    fun construirHtmlEmbed(
        videoId: String?,
        playlistId: String?,
        startSec: Long,
    ): String {
        val vId = sanitizarYtId(videoId)
        val pId = sanitizarYtId(playlistId)
        val start = startSec.coerceAtLeast(0L)
        return """
            <!DOCTYPE html>
            <html lang="es">
            <head>
              <meta charset="utf-8"/>
              <meta name="referrer" content="strict-origin-when-cross-origin"/>
              <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no"/>
              <style>
                html, body { margin:0; padding:0; width:100%; height:100%; background:#000; overflow:hidden; }
                #player { width:100%; height:100%; will-change:transform; transform-origin:center center; }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script src="https://www.youtube.com/iframe_api"></script>
              <script>
                var player = null;
                var progressTimer = null;
                var currentVideoId = '$vId';
                var currentPlaylistId = '$pId';
                var initialStart = $start;

                function startProgressLoop() {
                  stopProgressLoop();
                  progressTimer = setInterval(function() {
                    if (!player || typeof player.getCurrentTime !== 'function') return;
                    try {
                      var cur = Math.floor(player.getCurrentTime() || 0);
                      var dur = Math.floor(player.getDuration() || 0);
                      if (window.CarpinchoYt) window.CarpinchoYt.onProgress(cur, dur);
                    } catch (e) {}
                  }, 1500);
                }

                function stopProgressLoop() {
                  if (progressTimer) { clearInterval(progressTimer); progressTimer = null; }
                }

                function buildPlayerVars() {
                  var vars = {
                    autoplay: 1,
                    controls: 1,
                    rel: 0,
                    playsinline: 1,
                    enablejsapi: 1,
                    origin: '$EMBED_ORIGIN',
                    widget_referrer: '$EMBED_ORIGIN'
                  };
                  if (initialStart > 0 && currentVideoId) vars.start = initialStart;
                  if (currentPlaylistId) {
                    vars.listType = 'playlist';
                    vars.list = currentPlaylistId;
                  }
                  return vars;
                }

                function onYouTubeIframeAPIReady() {
                  var cfg = {
                    width: '100%',
                    height: '100%',
                    playerVars: buildPlayerVars(),
                    events: {
                      onReady: function(ev) {
                        if (window.CarpinchoYt) window.CarpinchoYt.onReady();
                        try {
                          if (initialStart > 0) ev.target.seekTo(initialStart, true);
                          ev.target.playVideo();
                        } catch (e) {}
                        startProgressLoop();
                      },
                      onStateChange: function(ev) {
                        if (window.CarpinchoYt) window.CarpinchoYt.onStateChange(ev.data);
                      },
                      onError: function(ev) {
                        if (window.CarpinchoYt) window.CarpinchoYt.onError(ev.data);
                      }
                    }
                  };
                  if (currentVideoId) cfg.videoId = currentVideoId;
                  player = new YT.Player('player', cfg);
                }

                window.carpinchoTogglePause = function() {
                  if (!player || typeof player.getPlayerState !== 'function') return;
                  if (player.getPlayerState() === 1) player.pauseVideo(); else player.playVideo();
                };
                window.carpinchoPlay = function() { if (player) player.playVideo(); };
                window.carpinchoPause = function() { if (player) player.pauseVideo(); };
                var pendingSeekTarget = null;
                var pendingSeekAt = 0;
                window.carpinchoSeekBy = function(delta) {
                  if (!player || typeof player.getCurrentTime !== 'function') return;
                  var now = Date.now();
                  var base = (pendingSeekTarget !== null && (now - pendingSeekAt) < 600)
                    ? pendingSeekTarget
                    : (player.getCurrentTime() || 0);
                  var dur = (typeof player.getDuration === 'function') ? (player.getDuration() || 0) : 0;
                  var next = Math.max(0, base + delta);
                  if (dur > 0) next = Math.min(dur, next);
                  pendingSeekTarget = next;
                  pendingSeekAt = now;
                  player.seekTo(next, true);
                };
                window.carpinchoSetTransform = function(scale, panXPct, panYPct) {
                  var el = document.getElementById('player');
                  if (!el) return;
                  el.style.transformOrigin = 'center center';
                  if (!scale || (scale === 1 && !panXPct && !panYPct)) {
                    el.style.transform = '';
                  } else {
                    el.style.transform = 'translate3d(' + panXPct + '%, ' + panYPct + '%, 0) scale(' + scale + ')';
                  }
                };
                window.carpinchoLoadVideo = function(videoId, playlistId, startSec) {
                  currentVideoId = videoId || '';
                  currentPlaylistId = playlistId || '';
                  initialStart = startSec || 0;
                  pendingSeekTarget = null;
                  pendingSeekAt = 0;
                  if (!player) return;
                  if (currentVideoId) {
                    player.loadVideoById({ videoId: currentVideoId, startSeconds: initialStart });
                  } else if (currentPlaylistId) {
                    player.loadPlaylist({ list: currentPlaylistId, listType: 'playlist' });
                  }
                };
              </script>
            </body>
            </html>
            """.trimIndent()
    }

    /** Arma la URL de YouTube móvil (`m.youtube.com`) sanitizando IDs y preservando playlist/timestamp. */
    fun construirUrlMobileWeb(
        videoId: String?,
        playlistId: String?,
        startSec: Long,
        fallbackUrl: String = "",
    ): String {
        val vId = sanitizarYtId(videoId)
        val pId = sanitizarYtId(playlistId)
        val start = startSec.coerceAtLeast(0L)
        if (vId.isNotEmpty()) {
            val sb = StringBuilder("https://m.youtube.com/watch?v=").append(vId)
            if (pId.isNotEmpty()) sb.append("&list=").append(pId)
            if (start > 0L) sb.append("&t=").append(start).append('s')
            return sb.toString()
        }
        if (pId.isNotEmpty()) {
            return "https://m.youtube.com/playlist?list=$pId"
        }
        val limpio = fallbackUrl.trim()
        return if (limpio.startsWith("https://", ignoreCase = true) || limpio.startsWith("http://", ignoreCase = true)) {
            limpio
        } else {
            "https://m.youtube.com"
        }
    }

    /** Evita que `m.youtube.com` dispare intents externos (`intent://`, `vnd.youtube:`, `market:`) fuera del WebView. */
    fun debeBloquearNavegacionExternaWeb(url: String?): Boolean {
        val lower = url?.trim()?.lowercase(Locale.ROOT) ?: return false
        return lower.startsWith("intent:") || lower.startsWith("vnd.youtube:") || lower.startsWith("market:")
    }

    /**
     * Desactiva AV1 (`av01`) en el navegador para que YouTube entregue VP9 o H.264,
     * reduciendo frames perdidos en WebViews de Android TV.
     */
    fun construirScriptFiltroAv1(): String =
        """
        (function() {
          try {
            if (window.__carpinchoAv1Filtered) return;
            window.__carpinchoAv1Filtered = true;
            var esAv1 = function(t) { return typeof t === 'string' && /av01|av1/i.test(t); };
            if (window.MediaSource && typeof window.MediaSource.isTypeSupported === 'function') {
              var origIsSupported = window.MediaSource.isTypeSupported.bind(window.MediaSource);
              window.MediaSource.isTypeSupported = function(t) {
                if (esAv1(t)) return false;
                return origIsSupported(t);
              };
            }
            if (navigator.mediaCapabilities && typeof navigator.mediaCapabilities.decodingInfo === 'function') {
              var origDecodingInfo = navigator.mediaCapabilities.decodingInfo.bind(navigator.mediaCapabilities);
              navigator.mediaCapabilities.decodingInfo = function(cfg) {
                if (cfg && cfg.video && esAv1(cfg.video.contentType)) {
                  return Promise.resolve({ supported: false, smooth: false, powerEfficient: false });
                }
                return origDecodingInfo(cfg);
              };
            }
            if (window.HTMLMediaElement && HTMLMediaElement.prototype && typeof HTMLMediaElement.prototype.canPlayType === 'function') {
              var origCanPlay = HTMLMediaElement.prototype.canPlayType;
              HTMLMediaElement.prototype.canPlayType = function(t) {
                if (esAv1(t)) return '';
                return origCanPlay.call(this, t);
              };
            }
          } catch (e) {}
        })();
        """.trimIndent()

    /**
     * Genera el script JS idempotente para `m.youtube.com`: fuerza pantalla completa por CSS,
     * oculta banners de app externa y expone el puente `CarpinchoYt` + controles D-Pad sobre `<video>`.
     */
    fun construirScriptMobileWeb(startSec: Long): String {
        val start = startSec.coerceAtLeast(0L)
        return """
            (function() {
              try {
                var styleId = 'carpincho-yt-fullscreen-style';
                var css =
                  'html, body { margin: 0 !important; padding: 0 !important; width: 100vw !important; height: 100vh !important; overflow: hidden !important; background: #000 !important; } ' +
                  '#player-container-id, .player-container-sticky { position: fixed !important; inset: 0 !important; top: 0 !important; left: 0 !important; width: 100vw !important; height: 100vh !important; max-width: 100vw !important; max-height: 100vh !important; z-index: 50 !important; background: #000 !important; } ' +
                  'ytm-mobile-topbar-renderer, .mobile-topbar-header, ytm-app-banner, .open-app-button, ytm-promoted-sparkles-web-renderer { display: none !important; } ' +
                  'bottom-sheet-container, .bottom-sheet-container, ytm-bottom-sheet-renderer, .ytm-bottom-sheet-overlay, ytm-popup-container, tp-yt-iron-overlay-backdrop, ytm-dialog, dialog, [role="dialog"], [role="menu"], .ytp-settings-menu, .ytp-popup { z-index: 2147483647 !important; } ' +
                  '#player, #movie_player, .html5-video-player, .html5-video-container { position: relative !important; width: 100% !important; height: 100% !important; max-width: 100% !important; max-height: 100% !important; top: 0 !important; left: 0 !important; } ' +
                  'video.html5-main-video, #movie_player video { position: absolute !important; top: 0 !important; left: 0 !important; width: 100% !important; height: 100% !important; object-fit: contain !important; display: block !important; opacity: 1 !important; visibility: visible !important; transform-origin: center center; } ' +
                  'ytm-app-banner, .open-app-button, ytm-promoted-sparkles-web-renderer { display: none !important; }';
                var styleEl = document.getElementById(styleId);
                if (!styleEl) {
                  styleEl = document.createElement('style');
                  styleEl.id = styleId;
                  (document.head || document.documentElement).appendChild(styleEl);
                }
                if (styleEl.textContent !== css) styleEl.textContent = css;

                if (window.__carpinchoWebTimer) {
                  clearInterval(window.__carpinchoWebTimer);
                  window.__carpinchoWebTimer = null;
                }

                var initialStart = $start;
                var pendingSeekTarget = null;
                var pendingSeekAt = 0;
                var readyNotified = false;

                function getVideo() {
                  return document.querySelector('#movie_player video') || document.querySelector('video');
                }

                function isAdPlaying() {
                  return !!document.querySelector('.ad-showing, .ad-interrupting');
                }

                window.carpinchoPlay = function() {
                  var v = getVideo();
                  if (v && typeof v.play === 'function') v.play().catch(function(){});
                };

                window.carpinchoPause = function() {
                  var v = getVideo();
                  if (v && typeof v.pause === 'function') v.pause();
                };

                window.carpinchoTogglePause = function() {
                  var v = getVideo();
                  if (!v) return;
                  if (v.paused) v.play().catch(function(){}); else v.pause();
                };

                window.carpinchoSeekBy = function(delta) {
                  var v = getVideo();
                  if (!v) return;
                  var now = Date.now();
                  var base = (pendingSeekTarget !== null && (now - pendingSeekAt) < 600)
                    ? pendingSeekTarget
                    : (v.currentTime || 0);
                  var dur = (isFinite(v.duration) && v.duration > 0) ? v.duration : 0;
                  var next = Math.max(0, base + delta);
                  if (dur > 0) next = Math.min(dur, next);
                  pendingSeekTarget = next;
                  pendingSeekAt = now;
                  v.currentTime = next;
                };

                window.carpinchoSetTransform = function(scale, panXPct, panYPct) {
                  var v = getVideo();
                  if (!v) return;
                  v.style.transformOrigin = 'center center';
                  if (!scale || (scale === 1 && !panXPct && !panYPct)) {
                    v.style.transform = '';
                  } else {
                    v.style.transform = 'translate3d(' + panXPct + '%, ' + panYPct + '%, 0) scale(' + scale + ')';
                  }
                };

                window.carpinchoTrySeekAt = function(xPx, yPx, viewW, viewH) {
                  try {
                    var v = getVideo();
                    if (!v || !isFinite(v.duration) || v.duration <= 0) return false;
                    var dpr = window.devicePixelRatio || 1;
                    var cx = (viewW > 0 && window.innerWidth > 0) ? (xPx / viewW) * window.innerWidth : (xPx / dpr);
                    var cy = (viewH > 0 && window.innerHeight > 0) ? (yPx / viewH) * window.innerHeight : (yPx / dpr);
                    var el = document.elementFromPoint(cx, cy);
                    var selector = '[role="slider"], ytm-progress-bar, .ytm-progress-bar-container, .progress-bar-line, .ytp-progress-bar-container, .ytp-progress-bar';
                    var bar = (el && el.closest) ? el.closest(selector) : null;
                    if (!bar) {
                      var candidatos = document.querySelectorAll(selector);
                      for (var i = 0; i < candidatos.length; i++) {
                        var r = candidatos[i].getBoundingClientRect();
                        if (r.width > 50 && cx >= r.left - 8 && cx <= r.right + 8 && cy >= r.top - 24 && cy <= r.bottom + 24) {
                          bar = candidatos[i];
                          break;
                        }
                      }
                    }
                    if (!bar) return false;
                    var rect = bar.getBoundingClientRect();
                    if (!rect || rect.width <= 0) return false;
                    var ratio = Math.max(0, Math.min(1, (cx - rect.left) / rect.width));
                    v.currentTime = ratio * v.duration;
                    return true;
                  } catch (e) {
                    return false;
                  }
                };

                function ensureUnmuted(v) {
                  if (!v) return;
                  try {
                    if (v.muted) v.muted = false;
                    if (v.volume === 0) v.volume = 1;
                  } catch (e) {}
                  var unmuteBtn = document.querySelector('.ytp-unmute, .ytm-unmute, button[aria-label*="sonido" i], button[aria-label*="unmute" i]');
                  if (unmuteBtn && unmuteBtn.offsetParent !== null) {
                    try { unmuteBtn.click(); } catch (e) {}
                  }
                }

                function ensureBestQuality() {
                  if (isAdPlaying()) return;
                  var mp = document.getElementById('movie_player');
                  if (!mp || mp.__carpinchoQualitySet) return;
                  try {
                    if (typeof mp.getAvailableQualityLevels === 'function') {
                      var levels = mp.getAvailableQualityLevels() || [];
                      var best = null;
                      for (var i = 0; i < levels.length; i++) {
                        if (levels[i] && levels[i] !== 'auto') {
                          best = levels[i];
                          break;
                        }
                      }
                      if (best) {
                        mp.__carpinchoQualitySet = true;
                        if (typeof mp.setPlaybackQualityRange === 'function') mp.setPlaybackQualityRange(best, best);
                        if (typeof mp.setPlaybackQuality === 'function') mp.setPlaybackQuality(best);
                      }
                    }
                  } catch (e) {}
                }

                function bindVideo(v) {
                  if (!v || v.__carpinchoBound) return;
                  v.__carpinchoBound = true;
                  if (initialStart > 0 && !v.__carpinchoStartApplied && !isAdPlaying() && (v.currentTime || 0) < 2) {
                    v.__carpinchoStartApplied = true;
                    try { v.currentTime = initialStart; } catch (e) {}
                  }
                  ensureUnmuted(v);
                  if (typeof v.play === 'function') v.play().catch(function(){});
                  v.addEventListener('play', function() {
                    if (!isAdPlaying() && window.CarpinchoYt) window.CarpinchoYt.onStateChange(1);
                  });
                  v.addEventListener('playing', function() {
                    if (!isAdPlaying() && window.CarpinchoYt) window.CarpinchoYt.onStateChange(1);
                  });
                  v.addEventListener('pause', function() {
                    if (!isAdPlaying() && window.CarpinchoYt) window.CarpinchoYt.onStateChange(2);
                  });
                  v.addEventListener('waiting', function() {
                    if (!isAdPlaying() && window.CarpinchoYt) window.CarpinchoYt.onStateChange(3);
                  });
                  v.addEventListener('ended', function() {
                    if (!isAdPlaying() && window.CarpinchoYt) window.CarpinchoYt.onStateChange(0);
                  });
                  if (!readyNotified && window.CarpinchoYt) {
                    readyNotified = true;
                    window.CarpinchoYt.onReady();
                  }
                }

                function tick() {
                  var v = getVideo();
                  if (!v) return;
                  bindVideo(v);
                  ensureUnmuted(v);
                  ensureBestQuality();
                  if (!isAdPlaying() && isFinite(v.duration) && v.duration > 0 && window.CarpinchoYt) {
                    var cur = Math.floor(v.currentTime || 0);
                    var dur = Math.floor(v.duration || 0);
                    window.CarpinchoYt.onProgress(cur, dur);
                  }
                }

                tick();
                window.__carpinchoWebTimer = setInterval(tick, 1200);
              } catch (e) {}
            })();
            """.trimIndent()
    }
}
