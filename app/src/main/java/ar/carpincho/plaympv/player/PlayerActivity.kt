/**
 * PlayerActivity.kt — Reproductor embebido libmpv en proceso separado (`:player`).
 *
 * Reproduce streams HTTP de Dufs directamente con soporte de cola de reproducción (autoplay),
 * shuffle en caliente, controles D-Pad/táctil, OSD, selector de pistas de audio/subtítulos,
 * ajustes de encuadre/volteo y liberación completa de memoria al finalizar.
 *
 * Uso: lanzada desde `MainActivity` vía `MpvLauncher.crearIntentEmbebido(...)`.
 */
package ar.carpincho.plaympv.player

import android.app.Activity
import android.media.session.MediaSession
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.viewinterop.AndroidView
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlaybackQueueBuilder
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.QueueEntry
import ar.carpincho.plaympv.core.media.SubtitleAutoSelector
import ar.carpincho.plaympv.core.media.SubtitleCandidate
import ar.carpincho.plaympv.core.media.SubtitleStylePresets
import ar.carpincho.plaympv.core.media.TrackPreferenceCandidate
import ar.carpincho.plaympv.core.media.TrackPreferenceHelper
import ar.carpincho.plaympv.core.ui.CarpinchoWindowHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.delay
import java.io.File

data class MpvTrack(
    val id: Int,
    val type: String,
    val title: String,
    val lang: String?,
    val selected: Boolean,
)

data class ExternalSubExtra(
    val nombre: String,
    val url: String,
    val auto: Boolean,
)

class PlayerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_CLEAN_URL = "extra_clean_url"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_AUTH_HEADER = ExoPlayerActivity.EXTRA_AUTH_HEADER
        const val EXTRA_DEMUXER_MIB = "extra_demuxer_mib"
        const val EXTRA_VO = "extra_vo"
        const val EXTRA_PROFILE_FAST = "extra_profile_fast"
        const val EXTRA_SUB_FONT_SIZE = "extra_sub_font_size"
        const val EXTRA_SUB_COLOR = "extra_sub_color"
        const val EXTRA_SUB_FONT = "extra_sub_font"
        const val EXTRA_FORCE_NATIVE_4K = "extra_force_native_4k"
        const val EXTRA_START_POS_SEG = "extra_start_pos_seg"
        const val EXTRA_SUB_URLS = "extra_sub_urls"
        const val EXTRA_SUB_NAMES = "extra_sub_names"
        const val EXTRA_SUB_AUTOS = "extra_sub_autos"
        const val EXTRA_QUEUE_URLS = "extra_queue_urls"
        const val EXTRA_QUEUE_CLEAN_URLS = "extra_queue_clean_urls"
        const val EXTRA_QUEUE_NAMES = "extra_queue_names"
        const val EXTRA_QUEUE_START_INDEX = "extra_queue_start_index"
        const val EXTRA_SHUFFLE_ENABLED = "extra_shuffle_enabled"
        const val EXTRA_RESULT_POS_SEG = PlaybackResultContract.EXTRA_RESULT_POS_SEG
        const val EXTRA_RESULT_DUR_SEG = PlaybackResultContract.EXTRA_RESULT_DUR_SEG
        private const val STATE_POS_SEG = "state_pos_seg"
        private const val STATE_QUEUE_IDX = "state_queue_idx"
    }

    private var mpvView: CarpinchoMpvView? = null
    private var mpvDestroyed = false
    private var mediaSession: MediaSession? = null
    private var osdInteractionTick = mutableLongStateOf(0L)
    private var osdVisibleState = mutableStateOf(true)
    private var trackModalState = mutableStateOf<String?>(null)
    private var geometryModalState = mutableStateOf(false)
    private var chaptersModalState = mutableStateOf(false)
    private var salirFocusedState = mutableStateOf(false)
    private var seekFocusRequestedState = mutableStateOf(false)
    private var ultimaPosSeg: Long = 0L
    private var ultimaDurSeg: Long = 0L
    private var urlLimpiaActual: String = ""
    private var audioTrackKeyActual: String? = null
    private var subTrackKeyActual: String? = null
    private var archivoCargado = false
    private var esperandoEndFilePorCambio = false
    private var cerrando = false

    private var onSkipNextAction: (() -> Unit)? = null
    private var onSkipPrevAction: (() -> Unit)? = null

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            CarpinchoWindowHelper.ocultarBarrasSistema(window)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlaybackResultContract.configurarVentanaReproductor(this)

        val url = intent.getStringExtra(EXTRA_URL).orEmpty()
        val titulo = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val cleanUrlFallback = intent.getStringExtra(EXTRA_CLEAN_URL) ?: url
        if (url.isBlank()) {
            setResult(Activity.RESULT_CANCELED)
            finish()
            return
        }

        val parsedQueue =
            PlayerQueueParser.desdeIntent(
                intent = intent,
                savedInstanceState = savedInstanceState,
                stateQueueIdxKey = STATE_QUEUE_IDX,
                fallbackUrl = url,
                fallbackCleanUrl = cleanUrlFallback,
                fallbackTitle = titulo,
            )
        val colaInicial = parsedQueue.items
        val initialIndex = parsedQueue.startIndex

        val shuffleInicial = intent.getBooleanExtra(EXTRA_SHUFFLE_ENABLED, false)
        audioTrackKeyActual = intent.getStringExtra(PlaybackResultContract.EXTRA_INITIAL_AUDIO_KEY)
        subTrackKeyActual = intent.getStringExtra(PlaybackResultContract.EXTRA_INITIAL_SUB_KEY)

        val settings =
            PlayerSettings(
                demuxerMaxMiB = intent.getIntExtra(EXTRA_DEMUXER_MIB, 200),
                vo = intent.getStringExtra(EXTRA_VO) ?: "gpu-next",
                profileFast = intent.getBooleanExtra(EXTRA_PROFILE_FAST, false),
                subFontSize = intent.getIntExtra(EXTRA_SUB_FONT_SIZE, 55),
                subColor = intent.getStringExtra(EXTRA_SUB_COLOR) ?: "#FFFFFFFF",
                subFont = intent.getStringExtra(EXTRA_SUB_FONT) ?: "sans-serif",
                forceNative4kSurface = intent.getBooleanExtra(EXTRA_FORCE_NATIVE_4K, false),
            ).sanitized()

        val startPosSeg =
            savedInstanceState?.getLong(STATE_POS_SEG, -1L)?.takeIf { it >= 0L }
                ?: intent.getLongExtra(EXTRA_START_POS_SEG, 0L).coerceAtLeast(0L)
        ultimaPosSeg = startPosSeg
        urlLimpiaActual = colaInicial[initialIndex].cleanUrl

        mediaSession =
            PlayerMediaSessionHelper.crear(
                context = this,
                tag = "CineCarpinchoPlayer",
                onPlay = {
                    mpvView?.mpv?.setPropertyBoolean("pause", false)
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onPause = {
                    mpvView?.mpv?.setPropertyBoolean("pause", true)
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onFastForward = {
                    mpvView?.mpv?.command("seek", "10", "relative")
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onRewind = {
                    mpvView?.mpv?.command("seek", "-10", "relative")
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onStop = { cerrarReproductor() },
                onSkipToNext = { onSkipNextAction?.invoke() },
                onSkipToPrevious = { onSkipPrevAction?.invoke() },
            )

        val subUrls = intent.getStringArrayListExtra(EXTRA_SUB_URLS).orEmpty()
        val subNames = intent.getStringArrayListExtra(EXTRA_SUB_NAMES).orEmpty()
        val subsCarpeta =
            subUrls.mapIndexed { idx, subUrl ->
                ExternalSubExtra(
                    nombre = subNames.getOrElse(idx) { "Subtítulo ${idx + 1}" },
                    url = subUrl,
                    auto = false,
                )
            }
        val playSubUrlPorNombre = subsCarpeta.associate { it.nombre to it.url }
        val rutasSubParaMatcher = subsCarpeta.map { DufsPathItem(name = it.nombre, pathType = "File") }

        fun subtitulosParaArchivo(nombreVideo: String): List<ExternalSubExtra> {
            return MediaClassifier
                .buscarSubtitulosParaVideo(nombreVideo, "http://local/", rutasSubParaMatcher)
                .mapNotNull { ext ->
                    val playSubUrl = playSubUrlPorNombre[ext.nombre] ?: return@mapNotNull null
                    ExternalSubExtra(nombre = ext.nombre, url = playSubUrl, auto = ext.coincideNombre)
                }
        }

        setContent {
            CarpinchoTheme {
                var colaActiva by remember { mutableStateOf(colaInicial) }
                var indiceActual by remember { mutableIntStateOf(initialIndex) }
                var shuffleActivo by remember { mutableStateOf(shuffleInicial) }
                val itemActual = colaActiva[indiceActual]

                var posSeg by remember { mutableLongStateOf(startPosSeg) }
                var durSeg by remember { mutableLongStateOf(0L) }
                var pausado by remember { mutableStateOf(false) }
                var cargando by remember { mutableStateOf(true) }
                var buffereando by remember { mutableStateOf(false) }
                var pistas by remember { mutableStateOf<List<MpvTrack>>(emptyList()) }
                var capitulos by remember { mutableStateOf<List<MpvChapter>>(emptyList()) }
                var indiceCapituloActual by remember { mutableIntStateOf(-1) }
                var panscan by remember { mutableDoubleStateOf(0.0) }
                var zoom by remember { mutableDoubleStateOf(0.0) }
                var panX by remember { mutableDoubleStateOf(0.0) }
                var panY by remember { mutableDoubleStateOf(0.0) }
                var flipX by remember { mutableStateOf(false) }
                var flipY by remember { mutableStateOf(false) }
                var mostrarStats by remember { mutableStateOf(false) }
                var osdVisible by osdVisibleState
                var tipoModalPistas by trackModalState
                var mostrarEncuadre by geometryModalState
                var mostrarCapitulos by chaptersModalState
                var enfocarSeekbarAlMostrar by seekFocusRequestedState
                val osdTick by osdInteractionTick

                val ordenOriginalEntries =
                    remember(colaInicial) {
                        colaInicial.map { QueueEntry(it.playUrl, it.nombre, MediaKind.VIDEO) }
                    }
                val itemPorPlayUrl =
                    remember(colaInicial) {
                        colaInicial.associateBy { it.playUrl }
                    }

                // Auto-oculta el OSD después de 4 segundos mientras reproduce
                LaunchedEffect(osdVisible, pausado, osdTick, tipoModalPistas, mostrarEncuadre, mostrarCapitulos) {
                    if (osdVisible && !pausado && tipoModalPistas == null && !mostrarEncuadre && !mostrarCapitulos) {
                        delay(4000)
                        osdVisible = false
                    }
                }

                BackHandler {
                    when {
                        mostrarEncuadre -> mostrarEncuadre = false
                        mostrarCapitulos -> mostrarCapitulos = false
                        tipoModalPistas != null -> tipoModalPistas = null
                        osdVisible -> osdVisible = false
                        else -> cerrarReproductor()
                    }
                }

                val authHeader = intent.getStringExtra(EXTRA_AUTH_HEADER)
                val view =
                    remember {
                        CarpinchoMpvView(this@PlayerActivity).apply {
                            this.settings = settings
                            this.startPosSeg = startPosSeg
                            this.authHeader = authHeader
                            layoutParams =
                                FrameLayout.LayoutParams(
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                    FrameLayout.LayoutParams.MATCH_PARENT,
                                )
                            initialize(filesDir.path, cacheDir.path)
                            setVo(settings.vo)
                            val modeActual =
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    this@PlayerActivity.display?.mode
                                } else {
                                    @Suppress("DEPRECATION")
                                    windowManager.defaultDisplay?.mode
                                }
                            if (modeActual != null) {
                                SubtitleStylePresets
                                    .resolverTamanoSurfaceNativo(
                                        settings.forceNative4kSurface,
                                        modeActual.physicalWidth,
                                        modeActual.physicalHeight,
                                    )?.let { (w, h) ->
                                        holder.setFixedSize(w, h)
                                    }
                            }
                            mpvView = this
                        }
                    }

                fun cambiarAIndice(nuevoIndice: Int) {
                    if (nuevoIndice !in colaActiva.indices) return
                    val siguiente = colaActiva[nuevoIndice]
                    esperandoEndFilePorCambio = archivoCargado
                    archivoCargado = false
                    cargando = true
                    buffereando = false
                    pistas = emptyList()
                    capitulos = emptyList()
                    indiceCapituloActual = -1
                    mostrarCapitulos = false
                    posSeg = 0L
                    durSeg = 0L
                    ultimaPosSeg = 0L
                    ultimaDurSeg = 0L
                    indiceActual = nuevoIndice
                    urlLimpiaActual = siguiente.cleanUrl
                    audioTrackKeyActual = null
                    subTrackKeyActual = null
                    // Evita que la opción `start` del primer ítem aplique al siguiente archivo
                    runCatching { view.mpv.setOptionString("start", "0") }
                    view.playFile(siguiente.playUrl)
                    osdVisible = true
                    osdInteractionTick.longValue++
                }

                onSkipNextAction = {
                    PlaybackQueueBuilder
                        .siguienteIndice(indiceActual, colaActiva.size)
                        ?.let { cambiarAIndice(it) }
                }
                onSkipPrevAction = {
                    PlaybackQueueBuilder
                        .anteriorIndice(indiceActual, colaActiva.size)
                        ?.let { cambiarAIndice(it) }
                }

                DisposableEffect(view) {
                    val observer =
                        object : MPV.EventObserver {
                            override fun eventProperty(property: String) {}

                            override fun eventProperty(
                                property: String,
                                value: Long,
                            ) {
                                runOnUiThread {
                                    when (property) {
                                        "time-pos" -> {
                                            posSeg = value.coerceAtLeast(0L)
                                            ultimaPosSeg = posSeg
                                        }
                                        "duration" -> {
                                            durSeg = value.coerceAtLeast(0L)
                                            ultimaDurSeg = durSeg
                                        }
                                        "chapter" -> indiceCapituloActual = value.toInt()
                                        "aid", "sid" -> pistas = leerPistas(view.mpv)
                                    }
                                }
                            }

                            override fun eventProperty(
                                property: String,
                                value: Boolean,
                            ) {
                                runOnUiThread {
                                    when (property) {
                                        "pause" -> {
                                            pausado = value
                                            PlayerMediaSessionHelper.actualizarEstado(mediaSession, value, ultimaPosSeg)
                                        }
                                        "paused-for-cache" -> {
                                            buffereando = value
                                        }
                                    }
                                }
                            }

                            override fun eventProperty(
                                property: String,
                                value: String,
                            ) {}

                            override fun eventProperty(
                                property: String,
                                value: Double,
                            ) {}

                            override fun eventProperty(
                                property: String,
                                value: MPVNode,
                            ) {}

                            override fun event(
                                eventId: Int,
                                data: MPVNode,
                            ) {
                                runOnUiThread {
                                    when (eventId) {
                                        MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                                            esperandoEndFilePorCambio = false
                                            archivoCargado = true
                                            cargando = false
                                            buffereando = false
                                            view.mpv.setPropertyBoolean("pause", false)
                                            capitulos = leerCapitulosMpv(view.mpv)
                                            indiceCapituloActual = leerIndiceCapituloActualMpv(view.mpv)
                                            val subsDeEsteVideo = subtitulosParaArchivo(colaActiva[indiceActual].nombre)
                                            subsDeEsteVideo.filter { it.auto }.forEach { sub ->
                                                view.mpv.command("sub-add", sub.url, "auto", sub.nombre)
                                            }
                                            val actuales = leerPistas(view.mpv)
                                            val audios = actuales.filter { it.type == "audio" }
                                            val audioGuardado = audioTrackKeyActual
                                            if (audios.isNotEmpty() && !audioGuardado.isNullOrBlank()) {
                                                val audioCands =
                                                    audios.map {
                                                        TrackPreferenceCandidate(
                                                            id = it.id.toString(),
                                                            lang = it.lang.orEmpty(),
                                                            title = it.title,
                                                        )
                                                    }
                                                TrackPreferenceHelper.encontrarMejorIndice(audioGuardado, audioCands)?.let { idx ->
                                                    view.mpv.setPropertyInt("aid", audios[idx].id)
                                                }
                                            }
                                            val subs = actuales.filter { it.type == "sub" }
                                            val subGuardado = subTrackKeyActual
                                            if (TrackPreferenceHelper.esDesactivado(subGuardado)) {
                                                view.mpv.setPropertyString("sid", "no")
                                            } else if (subs.isNotEmpty()) {
                                                val subPrefCands =
                                                    subs.map {
                                                        TrackPreferenceCandidate(
                                                            id = it.id.toString(),
                                                            lang = it.lang.orEmpty(),
                                                            title = it.title,
                                                        )
                                                    }
                                                val idxGuardado = TrackPreferenceHelper.encontrarMejorIndice(subGuardado, subPrefCands)
                                                if (idxGuardado != null) {
                                                    view.mpv.setPropertyInt("sid", subs[idxGuardado].id)
                                                } else if (subs.none { it.selected }) {
                                                    val candidatos =
                                                        subs.map { pista ->
                                                            val coincide = subsDeEsteVideo.any { it.auto && pista.title.contains(it.nombre) }
                                                            SubtitleCandidate(
                                                                id = pista.id,
                                                                lang = pista.lang.orEmpty(),
                                                                title = pista.title,
                                                                coincideNombre = coincide,
                                                            )
                                                        }
                                                    SubtitleAutoSelector.elegirMejorIndice(candidatos)?.let { idx ->
                                                        view.mpv.setPropertyInt("sid", subs[idx].id)
                                                    }
                                                }
                                            }
                                            pistas = leerPistas(view.mpv)
                                        }
                                        MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                                            if (esperandoEndFilePorCambio) {
                                                esperandoEndFilePorCambio = false
                                                return@runOnUiThread
                                            }
                                            if (!archivoCargado && !cerrando) {
                                                val msg = "libmpv no pudo abrir este archivo o se cortó la red."
                                                Toast.makeText(this@PlayerActivity, msg, Toast.LENGTH_LONG).show()
                                                cerrarConError(msg)
                                            } else {
                                                val siguiente = PlaybackQueueBuilder.siguienteIndice(indiceActual, colaActiva.size)
                                                if (siguiente != null && !cerrando) {
                                                    cambiarAIndice(siguiente)
                                                } else {
                                                    cerrarReproductor()
                                                }
                                            }
                                        }
                                        MPV.mpvEvent.MPV_EVENT_SHUTDOWN -> {
                                            cerrarReproductor()
                                        }
                                    }
                                }
                            }
                        }
                    view.mpv.addObserver(observer)
                    view.playFile(colaActiva[indiceActual].playUrl)

                    onDispose {
                        runCatching { view.mpv.removeObserver(observer) }
                        destruirMpvSeguro(view)
                    }
                }

                val tituloMostrar =
                    if (colaActiva.size > 1) {
                        "${itemActual.nombre} · ${indiceActual + 1}/${colaActiva.size}"
                    } else {
                        itemActual.nombre
                    }

                // Sin .background(Color.Black) en el Box raíz para no tapar el SurfaceView detrás
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .onPreviewKeyEvent {
                                if (it.type == KeyEventType.KeyDown) {
                                    osdInteractionTick.longValue++
                                }
                                false
                            },
                ) {
                    AndroidView(
                        factory = { view },
                        modifier = Modifier.fillMaxSize(),
                    )

                    val modalAbierto = tipoModalPistas != null || mostrarEncuadre || mostrarCapitulos
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .pointerInput(modalAbierto) {
                                    detectTapGestures {
                                        val siguiente = PlayerOsdTouchPolicy.alTocarVideo(osdVisible, modalAbierto)
                                        if (siguiente != osdVisible) {
                                            osdVisible = siguiente
                                        }
                                        if (siguiente) {
                                            osdInteractionTick.longValue++
                                        }
                                    }
                                },
                    )

                    if (cargando || buffereando) {
                        PlayerLoadingOverlay(
                            mensaje = if (cargando) "Cargando ${itemActual.nombre}..." else "Almacenando en búfer...",
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    AnimatedVisibility(
                        visible = osdVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        PlayerOsdOverlay(
                            titulo = tituloMostrar,
                            esImagen = MediaClassifier.clasificarArchivo(itemActual.nombre) == MediaKind.IMAGE,
                            hayCapitulos = capitulos.isNotEmpty(),
                            posSeg = posSeg,
                            durSeg = durSeg,
                            pausado = pausado,
                            hasPrevious = PlaybackQueueBuilder.anteriorIndice(indiceActual, colaActiva.size) != null,
                            hasNext = PlaybackQueueBuilder.siguienteIndice(indiceActual, colaActiva.size) != null,
                            mostrarShuffle = colaActiva.size > 1,
                            shuffleActivo = shuffleActivo,
                            onPrevious = {
                                PlaybackQueueBuilder.anteriorIndice(indiceActual, colaActiva.size)?.let { cambiarAIndice(it) }
                            },
                            onNext = {
                                PlaybackQueueBuilder.siguienteIndice(indiceActual, colaActiva.size)?.let { cambiarAIndice(it) }
                            },
                            onToggleShuffle = {
                                val nuevoShuffle = !shuffleActivo
                                val reordenada =
                                    PlaybackQueueBuilder.reordenarConShuffle(
                                        entries = colaActiva.map { QueueEntry(it.playUrl, it.nombre, MediaKind.VIDEO) },
                                        currentIndex = indiceActual,
                                        activarShuffle = nuevoShuffle,
                                        ordenOriginal = ordenOriginalEntries,
                                    )
                                colaActiva = reordenada.entries.mapNotNull { itemPorPlayUrl[it.url] }
                                indiceActual = reordenada.startIndex.coerceIn(0, colaActiva.lastIndex)
                                shuffleActivo = nuevoShuffle
                                osdInteractionTick.longValue++
                            },
                            onTogglePause = {
                                view.mpv.command("cycle", "pause")
                                osdInteractionTick.longValue++
                            },
                            onSeek = { delta ->
                                view.mpv.command("seek", delta.toString(), "relative")
                                osdInteractionTick.longValue++
                            },
                            onSeekAbsolute = { targetSeg ->
                                view.mpv.command("seek", targetSeg.toString(), "absolute")
                                posSeg = targetSeg
                                ultimaPosSeg = targetSeg
                                osdInteractionTick.longValue++
                            },
                            panscan = panscan,
                            zoom = zoom,
                            mostrarStats = mostrarStats,
                            onCiclarPanscan = {
                                val siguiente =
                                    when {
                                        panscan < 0.25 -> 0.5
                                        panscan < 0.8 -> 1.0
                                        else -> 0.0
                                    }
                                panscan = siguiente
                                view.mpv.setPropertyDouble("panscan", siguiente)
                                osdInteractionTick.longValue++
                            },
                            onCiclarZoom = {
                                val siguiente =
                                    when {
                                        zoom < -0.05 -> 0.0
                                        zoom < 0.15 -> 0.25
                                        zoom < 0.45 -> 0.5
                                        zoom < 0.7 -> 0.75
                                        else -> -0.25
                                    }
                                zoom = siguiente
                                view.mpv.setPropertyDouble("video-zoom", siguiente)
                                osdInteractionTick.longValue++
                            },
                            onToggleStats = {
                                mostrarStats = !mostrarStats
                                view.mpv.command("script-binding", "stats/display-stats-toggle")
                                osdInteractionTick.longValue++
                            },
                            onAbrirEncuadre = {
                                mostrarEncuadre = true
                                osdInteractionTick.longValue++
                            },
                            onAbrirAudio = {
                                tipoModalPistas = "audio"
                                osdInteractionTick.longValue++
                            },
                            onAbrirSubtitulos = {
                                tipoModalPistas = "sub"
                                osdInteractionTick.longValue++
                            },
                            onAbrirCapitulos = {
                                mostrarCapitulos = true
                                osdInteractionTick.longValue++
                            },
                            onSalir = { cerrarReproductor() },
                            onSalirFocusChanged = {
                                salirFocusedState.value = it
                                osdInteractionTick.longValue++
                            },
                            focusSeekOnShow = enfocarSeekbarAlMostrar,
                            onSeekFocusHandled = { enfocarSeekbarAlMostrar = false },
                        )
                    }

                    if (mostrarEncuadre) {
                        VideoGeometryDialog(
                            panX = panX,
                            panY = panY,
                            zoom = zoom,
                            flipX = flipX,
                            flipY = flipY,
                            onMover = { dx, dy ->
                                val nx = (panX + dx).coerceIn(-1.0, 1.0)
                                val ny = (panY + dy).coerceIn(-1.0, 1.0)
                                panX = nx
                                panY = ny
                                view.mpv.setPropertyDouble("video-pan-x", nx)
                                view.mpv.setPropertyDouble("video-pan-y", ny)
                            },
                            onAjustarZoom = { dz ->
                                val nz = (zoom + dz).coerceIn(-1.0, 2.0)
                                zoom = nz
                                view.mpv.setPropertyDouble("video-zoom", nz)
                            },
                            onToggleFlipX = {
                                flipX = !flipX
                                aplicarFlipsGpu(view.mpv, flipX, flipY)
                            },
                            onToggleFlipY = {
                                flipY = !flipY
                                aplicarFlipsGpu(view.mpv, flipX, flipY)
                            },
                            onReset = {
                                panX = 0.0
                                panY = 0.0
                                zoom = 0.0
                                panscan = 0.0
                                flipX = false
                                flipY = false
                                view.mpv.setPropertyDouble("panscan", 0.0)
                                view.mpv.setPropertyDouble("video-zoom", 0.0)
                                view.mpv.setPropertyDouble("video-pan-x", 0.0)
                                view.mpv.setPropertyDouble("video-pan-y", 0.0)
                                aplicarFlipsGpu(view.mpv, false, false)
                            },
                            onDismiss = { mostrarEncuadre = false },
                        )
                    }

                    tipoModalPistas?.let { tipo ->
                        val filtradas = pistas.filter { it.type == tipo }
                        val extrasManuales =
                            if (tipo == "sub") {
                                subtitulosParaArchivo(itemActual.nombre).filter { ext ->
                                    filtradas.none { it.title.contains(ext.nombre) }
                                }
                            } else {
                                emptyList()
                            }
                        MpvTrackSelectorOverlay(
                            mpv = view.mpv,
                            tipo = tipo,
                            pistas = pistas,
                            extrasManuales = extrasManuales,
                            onPistasActualizadas = { nuevas ->
                                pistas = nuevas
                                if (tipo == "audio") {
                                    nuevas.firstOrNull { it.type == "audio" && it.selected }?.let { sel ->
                                        audioTrackKeyActual =
                                            TrackPreferenceHelper.codificar(sel.lang, sel.title, sel.id.toString())
                                    }
                                } else {
                                    val subSel = nuevas.firstOrNull { it.type == "sub" && it.selected }
                                    subTrackKeyActual =
                                        if (subSel == null) {
                                            TrackPreferenceHelper.SUB_DISABLED
                                        } else {
                                            TrackPreferenceHelper.codificar(subSel.lang, subSel.title, subSel.id.toString())
                                        }
                                }
                                tipoModalPistas = null
                                osdInteractionTick.longValue++
                            },
                            onDismiss = { tipoModalPistas = null },
                        )
                    }

                    if (mostrarCapitulos && capitulos.isNotEmpty()) {
                        MpvChapterSelectorOverlay(
                            capitulos = capitulos,
                            indiceActual = indiceCapituloActual,
                            onSeleccionar = { capitulo ->
                                runCatching { view.mpv.setPropertyInt("chapter", capitulo.index) }
                                indiceCapituloActual = capitulo.index
                                mostrarCapitulos = false
                                osdInteractionTick.longValue++
                            },
                            onDismiss = { mostrarCapitulos = false },
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_POS_SEG, ultimaPosSeg)
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent?,
    ): Boolean {
        osdInteractionTick.longValue++
        val modalAbierto = trackModalState.value != null || geometryModalState.value || chaptersModalState.value
        val accion =
            PlayerKeyHandler.resolverAccion(
                keyCode = keyCode,
                osdVisible = osdVisibleState.value,
                modalAbierto = modalAbierto,
                salirFocused = salirFocusedState.value,
            )
        if (accion != null) {
            when (accion) {
                PlayerKeyAction.TOGGLE_PAUSE -> {
                    mpvView?.mpv?.command("cycle", "pause")
                    osdVisibleState.value = true
                }
                PlayerKeyAction.PLAY -> {
                    mpvView?.mpv?.setPropertyBoolean("pause", false)
                    osdVisibleState.value = true
                }
                PlayerKeyAction.PAUSE -> {
                    mpvView?.mpv?.setPropertyBoolean("pause", true)
                    osdVisibleState.value = true
                }
                PlayerKeyAction.SEEK_FORWARD -> {
                    mpvView?.mpv?.command("seek", "10", "relative")
                    osdVisibleState.value = true
                }
                PlayerKeyAction.SEEK_REWIND -> {
                    mpvView?.mpv?.command("seek", "-10", "relative")
                    osdVisibleState.value = true
                }
                PlayerKeyAction.NEXT -> onSkipNextAction?.invoke()
                PlayerKeyAction.PREVIOUS -> onSkipPrevAction?.invoke()
                PlayerKeyAction.SHOW_OSD -> {
                    seekFocusRequestedState.value = false
                    osdVisibleState.value = true
                }
                PlayerKeyAction.SHOW_OSD_WITH_SEEK_FOCUS -> {
                    seekFocusRequestedState.value = true
                    osdVisibleState.value = true
                }
                PlayerKeyAction.HIDE_OSD -> {
                    seekFocusRequestedState.value = false
                    osdVisibleState.value = false
                }
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun aplicarFlipsGpu(
        mpv: MPV,
        flipX: Boolean,
        flipY: Boolean,
    ) {
        val hFile =
            File(filesDir, "hflip.glsl").apply {
                if (!exists()) {
                    writeText(
                        """
                        //!HOOK MAIN
                        //!BIND HOOKED
                        vec4 hook() {
                            vec2 pos = HOOKED_pos;
                            pos.x = 1.0 - pos.x;
                            return HOOKED_tex(pos);
                        }
                        """.trimIndent(),
                    )
                }
            }
        val vFile =
            File(filesDir, "vflip.glsl").apply {
                if (!exists()) {
                    writeText(
                        """
                        //!HOOK MAIN
                        //!BIND HOOKED
                        vec4 hook() {
                            vec2 pos = HOOKED_pos;
                            pos.y = 1.0 - pos.y;
                            return HOOKED_tex(pos);
                        }
                        """.trimIndent(),
                    )
                }
            }
        val shaders =
            buildList {
                if (flipX) add(hFile.absolutePath)
                if (flipY) add(vFile.absolutePath)
            }.joinToString(":")
        mpv.setPropertyString("glsl-shaders", shaders)
    }

    override fun onPause() {
        super.onPause()
        runCatching { mpvView?.mpv?.setPropertyBoolean("pause", true) }
    }

    override fun onDestroy() {
        PlayerMediaSessionHelper.liberar(mediaSession)
        mediaSession = null
        mpvView?.let { destruirMpvSeguro(it) }
        super.onDestroy()
    }

    private fun destruirMpvSeguro(view: CarpinchoMpvView) {
        if (mpvDestroyed) return
        mpvDestroyed = true
        runCatching { view.destroy() }
        mpvView = null
    }

    private fun cerrarReproductor() {
        if (cerrando) return
        cerrando = true
        PlaybackResultContract.finalizarConResultado(
            activity = this,
            ok = true,
            posSeg = ultimaPosSeg,
            durSeg = ultimaDurSeg,
            playedUrl = urlLimpiaActual,
            audioTrackKey = audioTrackKeyActual,
            subTrackKey = subTrackKeyActual,
        )
    }

    private fun cerrarConError(mensaje: String) {
        if (cerrando) return
        cerrando = true
        PlaybackResultContract.finalizarConResultado(
            activity = this,
            ok = false,
            posSeg = ultimaPosSeg,
            durSeg = ultimaDurSeg,
            playedUrl = urlLimpiaActual,
            errorMsg = mensaje,
            audioTrackKey = audioTrackKeyActual,
            subTrackKey = subTrackKeyActual,
        )
    }

    private fun leerPistas(mpv: MPV): List<MpvTrack> = leerPistasMpv(mpv)
}
