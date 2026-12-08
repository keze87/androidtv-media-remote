/**
 * YouTubeEmbedActivity.kt — Visor embebido de YouTube (IFrame API) con soporte de cookies.
 *
 * Corre en el proceso principal para compartir el almacén persistente de `CookieManager`
 * con `YouTubeAuthActivity`. Ofrece controles D-Pad/táctiles, cola de reproducción (autoplay),
 * shuffle en vivo, reporte de progreso y acceso rápido a login de cookies o app externa si
 * YouTube restringe el embed (ej. error 150/153).
 *
 * Uso: lanzada desde `MainActivity` al seleccionar un enlace de YouTube en `LinksScreen`.
 */
package ar.carpincho.plaympv.feature.youtube

import android.app.Activity
import android.content.Intent
import android.media.session.MediaSession
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import ar.carpincho.plaympv.core.ui.CarpinchoWindowHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.feature.links.OkHttpLinksClient
import ar.carpincho.plaympv.feature.links.YouTubeEmbedHelper
import ar.carpincho.plaympv.player.PlaybackResultContract
import ar.carpincho.plaympv.player.PlayerLoadingOverlay
import ar.carpincho.plaympv.player.PlayerMediaSessionHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class YouTubeEmbedActivity : ComponentActivity() {
    companion object {
        const val EXTRA_YT_IDS = "extra_yt_ids"
        const val EXTRA_YT_PLAYLIST_IDS = "extra_yt_playlist_ids"
        const val EXTRA_YT_TITLES = "extra_yt_titles"
        const val EXTRA_YT_URLS = "extra_yt_urls"
        const val EXTRA_YT_ITEM_KEYS = "extra_yt_item_keys"
        const val EXTRA_YT_LINK_IDS = "extra_yt_link_ids"
        const val EXTRA_YT_START_INDEX = "extra_yt_start_index"
        const val EXTRA_START_POS_SEG = "extra_yt_start_pos_seg"
        const val EXTRA_SHUFFLE_ENABLED = "extra_yt_shuffle_enabled"
        const val EXTRA_LINKS_API_BASE = "extra_yt_links_api_base"
        const val EXTRA_YT_MOBILE_WEB = "extra_yt_mobile_web"
        const val EXTRA_RESULT_COMPLETED = "extra_yt_result_completed"
        const val EXTRA_RESULT_LINK_ID = "extra_yt_result_link_id"
        private const val STATE_POS_SEG = "state_yt_pos_seg"
        private const val STATE_QUEUE_IDX = "state_yt_queue_idx"
    }

    private data class YtQueueEntry(
        val videoId: String,
        val playlistId: String,
        val title: String,
        val url: String,
        val itemKey: String,
        val linkId: Int = -1,
    )

    private var webView: WebView? = null
    private var customChromeClient: WebChromeClient? = null
    private var mediaSession: MediaSession? = null
    private var fullscreenContainer: FrameLayout? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var cargandoState = mutableStateOf(true)
    private var pausadoActual = false
    private var embedErrorState = mutableStateOf<String?>(null)
    private var indiceActualState = mutableIntStateOf(0)
    private var cursorVisibleState = mutableStateOf(false)
    private var cursorXState = mutableFloatStateOf(-1f)
    private var cursorYState = mutableFloatStateOf(-1f)
    private var cursorTickState = mutableLongStateOf(0L)
    private var heldDirXState = mutableIntStateOf(0)
    private var heldDirYState = mutableIntStateOf(0)
    private var cursorPressed = false
    private var cursorDownTimeMs = 0L
    private var ultimoSeekRepeatMs = 0L
    private var videoScaleState = mutableFloatStateOf(1f)
    private var zoomBadgeVisibleState = mutableStateOf(false)
    private var zoomBadgeTickState = mutableLongStateOf(0L)
    private var viewportWidthPx = 1920f
    private var viewportHeightPx = 1080f

    private var colaActiva: List<YtQueueEntry> = emptyList()
    private var apiBaseUrl: String = ""
    private val linksClient by lazy { OkHttpLinksClient() }
    private var lastSavedPosSeg: Long = -1L
    private var lastSavedAtMs: Long = 0L
    private var ultimaPosSeg: Long = 0L
    private var ultimaDurSeg: Long = 0L
    private var itemKeyActual: String = ""
    private var cerrando = false
    private var modoWebMovil: Boolean = true
    private var pendingWebStartSec: Long = 0L

    private val authLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) {
            // Recargamos el visor con las cookies actualizadas tras volver del login
            embedErrorState.value = null
            cargandoState.value = true
            val actual = colaActiva.getOrNull(indiceActualState.intValue) ?: return@registerForActivityResult
            cargarContenidoEnWebView(actual, ultimaPosSeg)
        }

    private inner class YtJsBridge {
        @JavascriptInterface
        fun onReady() {
            runOnUiThread {
                cargandoState.value = false
                embedErrorState.value = null
                aplicarTransformacionVideo()
            }
        }

        @JavascriptInterface
        fun onStateChange(state: Int) {
            runOnUiThread {
                when (state) {
                    1 -> {
                        cargandoState.value = false
                        pausadoActual = false
                        embedErrorState.value = null
                        PlayerMediaSessionHelper.actualizarEstado(mediaSession, enPausa = false, posSeg = ultimaPosSeg)
                    }
                    2 -> {
                        pausadoActual = true
                        PlayerMediaSessionHelper.actualizarEstado(mediaSession, enPausa = true, posSeg = ultimaPosSeg)
                        sincronizarProgreso(force = true)
                    }
                    3 -> {
                        cargandoState.value = true
                    }
                    0 -> {
                        sincronizarProgreso(force = true, forceCompleted = true)
                        if (!cerrando) {
                            cerrarReproductor(completado = true)
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun onProgress(
            currentSec: Long,
            durationSec: Long,
        ) {
            runOnUiThread {
                val pos = currentSec.coerceAtLeast(0L)
                val dur = durationSec.coerceAtLeast(0L)
                ultimaPosSeg = pos
                if (dur > 0L) {
                    cargandoState.value = false
                    ultimaDurSeg = dur
                    sincronizarProgreso(force = false)
                }
            }
        }

        @JavascriptInterface
        fun onError(code: Int) {
            runOnUiThread {
                cargandoState.value = false
                embedErrorState.value =
                    when (code) {
                        101, 150, 152, 153 ->
                            "YouTube restringió la reproducción embebida (código $code). " +
                                "Iniciá sesión para usar tus cookies o abrilo externamente."
                        2 -> "El identificador del video no es válido (código 2)."
                        5 -> "El reproductor HTML5 no pudo reproducir este video (código 5)."
                        100 -> "El video no existe o fue marcado como privado (código 100)."
                        else -> "No se pudo reproducir en el visor embebido (código $code)."
                    }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            CarpinchoWindowHelper.ocultarBarrasSistema(window)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        CarpinchoWindowHelper.configurarPantallaCompletaInmersiva(window)

        val ids = intent.getStringArrayListExtra(EXTRA_YT_IDS).orEmpty()
        val playlistIds = intent.getStringArrayListExtra(EXTRA_YT_PLAYLIST_IDS).orEmpty()
        val titles = intent.getStringArrayListExtra(EXTRA_YT_TITLES).orEmpty()
        val urls = intent.getStringArrayListExtra(EXTRA_YT_URLS).orEmpty()
        val itemKeys = intent.getStringArrayListExtra(EXTRA_YT_ITEM_KEYS).orEmpty()
        val linkIds = intent.getIntegerArrayListExtra(EXTRA_YT_LINK_IDS).orEmpty()

        val size = maxOf(ids.size, playlistIds.size, urls.size)
        if (size == 0) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        colaActiva =
            (0 until size).map { idx ->
                YtQueueEntry(
                    videoId = ids.getOrElse(idx) { "" },
                    playlistId = playlistIds.getOrElse(idx) { "" },
                    title = titles.getOrElse(idx) { "Video ${idx + 1}" },
                    url = urls.getOrElse(idx) { "" },
                    itemKey = itemKeys.getOrElse(idx) { "yt_$idx" },
                    linkId = linkIds.getOrElse(idx) { -1 },
                )
            }

        val startIndex =
            (
                savedInstanceState?.getInt(STATE_QUEUE_IDX, -1)?.takeIf { it in colaActiva.indices }
                    ?: intent.getIntExtra(EXTRA_YT_START_INDEX, 0)
            ).coerceIn(0, colaActiva.lastIndex)
        val startPosSeg =
            savedInstanceState?.getLong(STATE_POS_SEG, -1L)?.takeIf { it >= 0L }
                ?: intent.getLongExtra(EXTRA_START_POS_SEG, 0L).coerceAtLeast(0L)

        indiceActualState.intValue = startIndex
        apiBaseUrl = intent.getStringExtra(EXTRA_LINKS_API_BASE).orEmpty()
        modoWebMovil = intent.getBooleanExtra(EXTRA_YT_MOBILE_WEB, true)
        ultimaPosSeg = startPosSeg
        itemKeyActual = colaActiva[startIndex].itemKey

        val fsContainer =
            FrameLayout(this)
                .apply {
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    visibility = View.GONE
                }.also { fullscreenContainer = it }

        val wv =
            WebView(this)
                .apply {
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    YouTubeWebViewConfig.configurar(this)
                    settings.mediaPlaybackRequiresUserGesture = false
                    setOnKeyListener { _, _, event -> manejarTeclaEmbed(event) }
                    addJavascriptInterface(YtJsBridge(), "CarpinchoYt")
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean = YouTubeEmbedHelper.debeBloquearNavegacionExternaWeb(request?.url?.toString())

                            override fun onPageStarted(
                                view: WebView?,
                                url: String?,
                                favicon: android.graphics.Bitmap?,
                            ) {
                                super.onPageStarted(view, url, favicon)
                                if (modoWebMovil) {
                                    view?.evaluateJavascript(YouTubeEmbedHelper.construirScriptFiltroAv1(), null)
                                }
                            }

                            override fun onPageCommitVisible(
                                view: WebView?,
                                url: String?,
                            ) {
                                super.onPageCommitVisible(view, url)
                                if (modoWebMovil) {
                                    view?.evaluateJavascript(YouTubeEmbedHelper.construirScriptFiltroAv1(), null)
                                }
                            }

                            override fun onPageFinished(
                                view: WebView?,
                                url: String?,
                            ) {
                                CookieManager.getInstance().flush()
                                if (modoWebMovil) {
                                    view?.evaluateJavascript(YouTubeEmbedHelper.construirScriptFiltroAv1(), null)
                                    val script = YouTubeEmbedHelper.construirScriptMobileWeb(pendingWebStartSec)
                                    view?.evaluateJavascript(script, null)
                                    cargandoState.value = false
                                }
                            }
                        }
                    webChromeClient =
                        object : WebChromeClient() {
                            override fun onShowCustomView(
                                view: View?,
                                callback: CustomViewCallback?,
                            ) {
                                if (view == null) return
                                customViewCallback = callback
                                fsContainer.removeAllViews()
                                fsContainer.addView(view)
                                fsContainer.visibility = View.VISIBLE
                            }

                            override fun onHideCustomView() {
                                fsContainer.removeAllViews()
                                fsContainer.visibility = View.GONE
                                customViewCallback?.onCustomViewHidden()
                                customViewCallback = null
                            }
                        }.also { customChromeClient = it }
                }.also { webView = it }

        mediaSession =
            PlayerMediaSessionHelper.crear(
                context = this,
                tag = "CarpinchoYouTube",
                onPlay = { runOnUiThread { webView?.evaluateJavascript("window.carpinchoPlay()", null) } },
                onPause = { runOnUiThread { webView?.evaluateJavascript("window.carpinchoPause()", null) } },
                onFastForward = { runOnUiThread { webView?.evaluateJavascript("window.carpinchoSeekBy(10)", null) } },
                onRewind = { runOnUiThread { webView?.evaluateJavascript("window.carpinchoSeekBy(-10)", null) } },
                onStop = { runOnUiThread { cerrarReproductor() } },
                onSkipToNext = {
                    runOnUiThread {
                        val sig = indiceActualState.intValue + 1
                        if (sig in colaActiva.indices) cambiarAIndice(sig)
                    }
                },
                onSkipToPrevious = {
                    runOnUiThread {
                        val ant = indiceActualState.intValue - 1
                        if (ant in colaActiva.indices) cambiarAIndice(ant)
                    }
                },
            )

        cargarContenidoEnWebView(colaActiva[startIndex], startPosSeg)

        setContent {
            CarpinchoTheme {
                val indiceActual by indiceActualState
                val itemActual = colaActiva[indiceActual]
                val cargando by cargandoState
                val embedError by embedErrorState
                val cursorVisible by cursorVisibleState
                val cursorX by cursorXState
                val cursorY by cursorYState
                val cursorTick by cursorTickState
                val heldX by heldDirXState
                val heldY by heldDirYState
                val videoScale by videoScaleState
                val zoomBadgeVisible by zoomBadgeVisibleState
                val zoomBadgeTick by zoomBadgeTickState

                LaunchedEffect(zoomBadgeVisible, zoomBadgeTick, embedError) {
                    if (zoomBadgeVisible && embedError == null) {
                        delay(1200)
                        zoomBadgeVisibleState.value = false
                    }
                }

                LaunchedEffect(heldX, heldY, embedError) {
                    if ((heldX != 0 || heldY != 0) && embedError == null) {
                        var lastNanos = withFrameNanos { it }
                        val startNanos = lastNanos
                        while (true) {
                            val nowNanos = withFrameNanos { it }
                            val dtSec = ((nowNanos - lastNanos).coerceIn(0L, 50_000_000L)) / 1_000_000_000f
                            lastNanos = nowNanos
                            val elapsedSec = (nowNanos - startNanos) / 1_000_000_000f
                            val ramp = (elapsedSec / 0.4f).coerceIn(0f, 1f)
                            val speedPxPerSec = 550f + (1150f * ramp)
                            moverCursor(heldX * speedPxPerSec * dtSec, heldY * speedPxPerSec * dtSec)
                        }
                    }
                }

                LaunchedEffect(cursorVisible, cursorTick, embedError) {
                    if (cursorVisible && embedError == null) {
                        delay(6000)
                        if (!cursorPressed) {
                            cursorVisibleState.value = false
                        }
                    }
                }

                BackHandler {
                    when {
                        fullscreenContainer?.visibility == View.VISIBLE -> customChromeClient?.onHideCustomView()
                        cursorVisibleState.value -> {
                            finalizarPresionCursor(cancelar = true)
                            heldDirXState.intValue = 0
                            heldDirYState.intValue = 0
                            cursorVisibleState.value = false
                        }
                        else -> cerrarReproductor()
                    }
                }

                val rootFocus = remember { FocusRequester() }
                LaunchedEffect(embedError) {
                    if (embedError == null) {
                        runCatching { rootFocus.requestFocus() }
                    }
                }

                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .focusRequester(rootFocus)
                            .focusable()
                            .onPreviewKeyEvent { manejarTeclaEmbed(it.nativeKeyEvent) }
                            .onSizeChanged { size ->
                                if (size.width > 0 && size.height > 0) {
                                    viewportWidthPx = size.width.toFloat()
                                    viewportHeightPx = size.height.toFloat()
                                    if (cursorXState.floatValue < 0f || cursorYState.floatValue < 0f) {
                                        cursorXState.floatValue = viewportWidthPx / 2f
                                        cursorYState.floatValue = viewportHeightPx / 2f
                                    }
                                }
                            },
                ) {
                    AndroidView(
                        factory = { wv },
                        update = { view ->
                            val sinError = embedError == null
                            view.isFocusable = sinError
                            view.isFocusableInTouchMode = sinError
                            if (!sinError) view.clearFocus()
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                    AndroidView(factory = { fsContainer }, modifier = Modifier.fillMaxSize())

                    if (cargando && embedError == null) {
                        PlayerLoadingOverlay(
                            mensaje = "Cargando ${itemActual.title}...",
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    embedError?.let { msg ->
                        YouTubeErrorOverlay(
                            mensaje = msg,
                            externalUrl = itemActual.url,
                            onAntesDeMostrar = { wv.clearFocus() },
                            onIniciarSesion = { abrirAuthCookies() },
                            onAbrirExterno = { url -> abrirEnExterno(url) },
                            onCerrar = { cerrarReproductor() },
                        )
                    }

                    if (zoomBadgeVisible && embedError == null) {
                        YouTubeZoomBadge(
                            videoScale = videoScale,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    }

                    if (cursorVisible && embedError == null && cursorX >= 0f && cursorY >= 0f) {
                        YouTubeCursorOverlay(cursorX = cursorX, cursorY = cursorY)
                    }
                }
            }
        }
    }

    private fun cargarContenidoEnWebView(
        entry: YtQueueEntry,
        startSec: Long,
    ) {
        if (modoWebMovil) {
            pendingWebStartSec = startSec.coerceAtLeast(0L)
            val url =
                YouTubeEmbedHelper.construirUrlMobileWeb(
                    videoId = entry.videoId,
                    playlistId = entry.playlistId,
                    startSec = startSec,
                    fallbackUrl = entry.url,
                )
            webView?.loadUrl(url)
        } else {
            cargarHtmlEnWebView(entry, startSec)
        }
    }

    private fun cargarHtmlEnWebView(
        entry: YtQueueEntry,
        startSec: Long,
    ) {
        val html =
            YouTubeEmbedHelper.construirHtmlEmbed(
                videoId = entry.videoId,
                playlistId = entry.playlistId,
                startSec = startSec,
            )
        webView?.loadDataWithBaseURL(YouTubeEmbedHelper.EMBED_ORIGIN, html, "text/html", "utf-8", null)
    }

    private fun cambiarAIndice(nuevoIndice: Int) {
        if (nuevoIndice !in colaActiva.indices) return
        sincronizarProgreso(force = true)
        val siguiente = colaActiva[nuevoIndice]
        indiceActualState.intValue = nuevoIndice
        itemKeyActual = siguiente.itemKey
        lastSavedPosSeg = -1L
        cargandoState.value = true
        embedErrorState.value = null
        ultimaPosSeg = 0L
        ultimaDurSeg = 0L
        videoScaleState.floatValue = 1f
        zoomBadgeVisibleState.value = false
        aplicarTransformacionVideo()
        if (modoWebMovil) {
            cargarContenidoEnWebView(siguiente, 0L)
        } else {
            val vSafe = YouTubeEmbedHelper.sanitizarYtId(siguiente.videoId)
            val pSafe = YouTubeEmbedHelper.sanitizarYtId(siguiente.playlistId)
            webView?.evaluateJavascript("window.carpinchoLoadVideo('$vSafe','$pSafe',0)", null)
        }
    }

    private fun abrirAuthCookies() {
        webView?.evaluateJavascript("window.carpinchoPause()", null)
        authLauncher.launch(Intent(this, YouTubeAuthActivity::class.java))
    }

    private fun abrirEnExterno(url: String) {
        if (url.isBlank()) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (intent.resolveActivity(packageManager) != null) {
            startActivity(Intent.createChooser(intent, "Abrir video con"))
        } else {
            Toast.makeText(this, "No hay otra app para abrir este enlace.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_POS_SEG, ultimaPosSeg)
        outState.putInt(STATE_QUEUE_IDX, indiceActualState.intValue)
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = if (manejarTeclaEmbed(event)) true else super.onKeyDown(keyCode, event)

    override fun onKeyUp(
        keyCode: Int,
        event: KeyEvent,
    ): Boolean = if (manejarTeclaEmbed(event)) true else super.onKeyUp(keyCode, event)

    private fun manejarTeclaEmbed(event: KeyEvent): Boolean {
        if (embedErrorState.value == null && fullscreenContainer?.visibility != View.VISIBLE) {
            val isDown = event.action == KeyEvent.ACTION_DOWN
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_SPACE -> {
                    if (isDown) webView?.evaluateJavascript("window.carpinchoTogglePause()", null)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (isDown) webView?.evaluateJavascript("window.carpinchoPlay()", null)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (isDown) webView?.evaluateJavascript("window.carpinchoPause()", null)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (isDown) webView?.evaluateJavascript("window.carpinchoSeekBy(10)", null)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (isDown) webView?.evaluateJavascript("window.carpinchoSeekBy(-10)", null)
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    if (isDown) {
                        val sig = indiceActualState.intValue + 1
                        if (sig in colaActiva.indices) cambiarAIndice(sig)
                    }
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (isDown) {
                        val ant = indiceActualState.intValue - 1
                        if (ant in colaActiva.indices) cambiarAIndice(ant)
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (!cursorVisibleState.value) {
                        if (isDown && event.repeatCount == 0) {
                            ajustarZoomVideo(0.10f)
                        }
                    } else if (isDown && event.repeatCount == 0) {
                        heldDirYState.intValue = -1
                        moverCursor(0f, -10f)
                    } else if (event.action == KeyEvent.ACTION_UP && heldDirYState.intValue == -1) {
                        heldDirYState.intValue = 0
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!cursorVisibleState.value) {
                        if (isDown && event.repeatCount == 0) {
                            ajustarZoomVideo(-0.10f)
                        }
                    } else if (isDown && event.repeatCount == 0) {
                        heldDirYState.intValue = 1
                        moverCursor(0f, 10f)
                    } else if (event.action == KeyEvent.ACTION_UP && heldDirYState.intValue == 1) {
                        heldDirYState.intValue = 0
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!cursorVisibleState.value) {
                        ejecutarSeekDpad(direccion = -1, event = event)
                    } else if (isDown && event.repeatCount == 0) {
                        heldDirXState.intValue = -1
                        moverCursor(-10f, 0f)
                    } else if (event.action == KeyEvent.ACTION_UP && heldDirXState.intValue == -1) {
                        heldDirXState.intValue = 0
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!cursorVisibleState.value) {
                        ejecutarSeekDpad(direccion = 1, event = event)
                    } else if (isDown && event.repeatCount == 0) {
                        heldDirXState.intValue = 1
                        moverCursor(10f, 0f)
                    } else if (event.action == KeyEvent.ACTION_UP && heldDirXState.intValue == 1) {
                        heldDirXState.intValue = 0
                    }
                    return true
                }
                KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> {
                    if (isDown && event.repeatCount == 0) {
                        asegurarCursorInicializado()
                        if (cursorVisibleState.value) {
                            finalizarPresionCursor(cancelar = true)
                        }
                        cursorVisibleState.value = !cursorVisibleState.value
                        cursorTickState.longValue++
                    }
                    return true
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    if (isDown && event.repeatCount == 0) {
                        iniciarPresionCursor()
                    } else if (event.action == KeyEvent.ACTION_UP) {
                        finalizarPresionCursor()
                    }
                    return true
                }
            }
        }
        return false
    }

    private fun ejecutarSeekDpad(
        direccion: Int,
        event: KeyEvent,
    ) {
        if (event.action == KeyEvent.ACTION_DOWN) {
            val ahoraMs = SystemClock.uptimeMillis()
            if (YouTubeEmbedHelper.debeEjecutarSeekEmbed(event.repeatCount, ahoraMs, ultimoSeekRepeatMs)) {
                if (event.repeatCount > 0) ultimoSeekRepeatMs = ahoraMs
                val paso = YouTubeEmbedHelper.calcularPasoSeekEmbedSeg(ultimaDurSeg, event.repeatCount)
                webView?.evaluateJavascript("window.carpinchoSeekBy(${direccion * paso})", null)
            }
        } else if (event.action == KeyEvent.ACTION_UP) {
            ultimoSeekRepeatMs = 0L
        }
    }

    private fun asegurarCursorInicializado() {
        if (cursorXState.floatValue < 0f || cursorYState.floatValue < 0f) {
            cursorXState.floatValue = viewportWidthPx / 2f
            cursorYState.floatValue = viewportHeightPx / 2f
        }
    }

    private fun moverCursor(
        dx: Float,
        dy: Float,
    ) {
        asegurarCursorInicializado()
        val nx = (cursorXState.floatValue + dx).coerceIn(0f, (viewportWidthPx - 1f).coerceAtLeast(0f))
        val ny = (cursorYState.floatValue + dy).coerceIn(0f, (viewportHeightPx - 1f).coerceAtLeast(0f))
        cursorXState.floatValue = nx
        cursorYState.floatValue = ny
        cursorVisibleState.value = true
        cursorTickState.longValue++

        val wv = webView ?: return
        if (cursorPressed) {
            YouTubeCursorMouse.despacharTouch(wv, cursorDownTimeMs, MotionEvent.ACTION_MOVE, nx, ny)
        } else {
            YouTubeCursorMouse.despacharHover(wv, nx, ny)
        }
    }

    private fun iniciarPresionCursor() {
        if (cursorPressed) return
        asegurarCursorInicializado()
        val x = cursorXState.floatValue
        val y = cursorYState.floatValue
        cursorVisibleState.value = true
        cursorTickState.longValue++

        val wv = webView ?: return
        val now = SystemClock.uptimeMillis()
        cursorPressed = true
        cursorDownTimeMs = now
        YouTubeCursorMouse.despacharHoverExit(wv, x, y)
        YouTubeCursorMouse.despacharTouch(wv, now, MotionEvent.ACTION_DOWN, x, y)
    }

    private fun finalizarPresionCursor(cancelar: Boolean = false) {
        if (!cursorPressed) return
        cursorPressed = false
        val x = cursorXState.floatValue
        val y = cursorYState.floatValue
        cursorTickState.longValue++

        val wv = webView ?: return
        val action = if (cancelar) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP
        YouTubeCursorMouse.despacharTouch(wv, cursorDownTimeMs, action, x, y)
        if (!cancelar && modoWebMovil) {
            val xStr = String.format(Locale.US, "%.1f", x)
            val yStr = String.format(Locale.US, "%.1f", y)
            val wStr = String.format(Locale.US, "%.1f", viewportWidthPx)
            val hStr = String.format(Locale.US, "%.1f", viewportHeightPx)
            wv.evaluateJavascript("window.carpinchoTrySeekAt && window.carpinchoTrySeekAt($xStr,$yStr,$wStr,$hStr)", null)
        }
    }

    private fun ajustarZoomVideo(delta: Float) {
        val next = ((videoScaleState.floatValue + delta) * 100f).roundToInt() / 100f
        videoScaleState.floatValue = next.coerceIn(1f, 2.5f)
        zoomBadgeVisibleState.value = true
        zoomBadgeTickState.longValue++
        aplicarTransformacionVideo()
    }

    private fun aplicarTransformacionVideo() {
        val s = String.format(Locale.US, "%.2f", videoScaleState.floatValue)
        webView?.evaluateJavascript("window.carpinchoSetTransform($s,0,0)", null)
    }

    override fun onPause() {
        super.onPause()
        finalizarPresionCursor(cancelar = true)
        heldDirXState.intValue = 0
        heldDirYState.intValue = 0
        ultimoSeekRepeatMs = 0L
        sincronizarProgreso(force = true)
        webView?.evaluateJavascript("window.carpinchoPause()", null)
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        PlayerMediaSessionHelper.liberar(mediaSession)
        mediaSession = null
        CookieManager.getInstance().flush()
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.removeJavascriptInterface("CarpinchoYt")
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
        webView = null
        super.onDestroy()
    }

    private fun sincronizarProgreso(
        force: Boolean,
        forceCompleted: Boolean = false,
    ) {
        val base = apiBaseUrl
        val key = itemKeyActual
        val pos = ultimaPosSeg
        val dur = ultimaDurSeg
        if (base.isBlank() || key.isBlank() || dur <= 0L || pos < 0L) return
        val ahora = System.currentTimeMillis()
        if (!force && (pos == lastSavedPosSeg || ahora - lastSavedAtMs < 5000L)) return
        lastSavedPosSeg = pos
        lastSavedAtMs = ahora
        val completado = forceCompleted || (dur - pos <= 15L)
        lifecycleScope.launch(Dispatchers.IO + NonCancellable) {
            linksClient.guardarProgreso(
                apiBaseUrl = base,
                itemKey = key,
                currentSec = pos.toDouble(),
                durationSec = dur.toDouble(),
                forceCompleted = completado,
            )
        }
    }

    private fun cerrarReproductor(completado: Boolean = false) {
        if (cerrando) return
        cerrando = true
        sincronizarProgreso(force = true, forceCompleted = completado)
        val linkIdActual = colaActiva.getOrNull(indiceActualState.intValue)?.linkId ?: -1
        val resultIntent =
            PlaybackResultContract
                .buildResultIntent(
                    ultimaPosSeg,
                    ultimaDurSeg,
                    playedUrl = itemKeyActual,
                ).apply {
                    putExtra(EXTRA_RESULT_COMPLETED, completado)
                    putExtra(EXTRA_RESULT_LINK_ID, linkIdActual)
                }
        setResult(Activity.RESULT_OK, resultIntent)
        finish()
    }
}
