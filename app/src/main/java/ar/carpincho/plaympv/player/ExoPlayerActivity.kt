/**
 * ExoPlayerActivity.kt — Reproductor nativo Media3 ExoPlayer en proceso `:player`.
 *
 * Renderiza video directamente sobre el plano de hardware (`SurfaceView`) con soporte para
 * cola de reproducción (autoplay), shuffle nativo, pistas de audio/subtítulos y estadísticas HDR.
 *
 * Uso: lanzada desde `MainActivity` vía `MpvLauncher.crearIntentExoPlayer(...)`.
 */
package ar.carpincho.plaympv.player

import android.app.Activity
import android.content.Context
import android.media.session.MediaSession
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.util.TypedValue
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.text.SubtitleDecoderFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.extractor.text.SubtitleDecoder
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.SubtitleAutoSelector
import ar.carpincho.plaympv.core.media.SubtitleCandidate
import ar.carpincho.plaympv.core.media.SubtitleStylePresets
import ar.carpincho.plaympv.core.media.TrackPreferenceCandidate
import ar.carpincho.plaympv.core.media.TrackPreferenceHelper
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.ui.CarpinchoWindowHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import kotlinx.coroutines.delay
import android.graphics.Color as AndroidColor

@OptIn(UnstableApi::class)
class ExoPlayerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_AUTH_HEADER = "extra_auth_header"
        private const val STATE_POS_SEG = "state_exo_pos_seg"
        private const val STATE_QUEUE_IDX = "state_exo_queue_idx"
    }

    private var exoPlayer: ExoPlayer? = null
    private var playerReleased = false
    private var mediaSession: MediaSession? = null
    private var osdInteractionTick = mutableLongStateOf(0L)
    private var osdVisibleState = mutableStateOf(true)
    private var seekFocusRequestedState = mutableStateOf(false)
    private var trackModalState = mutableStateOf<Int?>(null)
    private var salirFocusedState = mutableStateOf(false)
    private var ultimaPosSeg: Long = 0L
    private var ultimaDurSeg: Long = 0L
    private var urlLimpiaActual: String = ""
    private var audioTrackKeyActual: String? = null
    private var subTrackKeyActual: String? = null
    private var indiceActualState = mutableIntStateOf(0)
    private var cerrando = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            CarpinchoWindowHelper.ocultarBarrasSistema(window)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PlaybackResultContract.configurarVentanaReproductor(this)

        val url = intent.getStringExtra(PlayerActivity.EXTRA_URL).orEmpty()
        val titulo = intent.getStringExtra(PlayerActivity.EXTRA_TITLE).orEmpty()
        val cleanUrlFallback = intent.getStringExtra(PlayerActivity.EXTRA_CLEAN_URL) ?: url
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
        val cola = parsedQueue.items
        val startIndex = parsedQueue.startIndex
        indiceActualState.intValue = startIndex
        urlLimpiaActual = cola[startIndex].cleanUrl

        val shuffleInicial = intent.getBooleanExtra(PlayerActivity.EXTRA_SHUFFLE_ENABLED, false)
        audioTrackKeyActual = intent.getStringExtra(PlaybackResultContract.EXTRA_INITIAL_AUDIO_KEY)
        subTrackKeyActual = intent.getStringExtra(PlaybackResultContract.EXTRA_INITIAL_SUB_KEY)
        val authHeader = intent.getStringExtra(EXTRA_AUTH_HEADER)
        val startPosSeg =
            savedInstanceState?.getLong(STATE_POS_SEG, -1L)?.takeIf { it >= 0L }
                ?: intent.getLongExtra(PlayerActivity.EXTRA_START_POS_SEG, 0L).coerceAtLeast(0L)
        val subFontSize =
            SubtitleStylePresets.clampFontSize(
                intent.getIntExtra(PlayerActivity.EXTRA_SUB_FONT_SIZE, 55),
            )
        val subColorHex =
            SubtitleStylePresets.normalizarColor(
                intent.getStringExtra(PlayerActivity.EXTRA_SUB_COLOR) ?: "#FFFFFFFF",
            )
        val subFontName = intent.getStringExtra(PlayerActivity.EXTRA_SUB_FONT) ?: "sans-serif"
        val subTypeface = PlayerFontHelper.resolverTypefaceExo(this, subFontName)

        val subUrls = intent.getStringArrayListExtra(PlayerActivity.EXTRA_SUB_URLS).orEmpty()
        val subNames = intent.getStringArrayListExtra(PlayerActivity.EXTRA_SUB_NAMES).orEmpty()
        val playSubUrlPorNombre =
            subNames
                .mapIndexedNotNull { idx, name ->
                    subUrls.getOrNull(idx)?.let { name to it }
                }.toMap()
        val rutasSubParaMatcher = subNames.map { DufsPathItem(name = it, pathType = "File") }
        ultimaPosSeg = startPosSeg

        mediaSession =
            PlayerMediaSessionHelper.crear(
                context = this,
                tag = "CineCarpinchoExoPlayer",
                onPlay = {
                    exoPlayer?.play()
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onPause = {
                    exoPlayer?.pause()
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onFastForward = {
                    exoPlayer?.let { p -> p.seekTo((p.currentPosition + 10_000L).coerceAtLeast(0L)) }
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onRewind = {
                    exoPlayer?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) }
                    osdVisibleState.value = true
                    osdInteractionTick.longValue++
                },
                onStop = { cerrarReproductor() },
                onSkipToNext = {
                    exoPlayer?.let { p ->
                        if (p.hasNextMediaItem()) {
                            p.seekToNextMediaItem()
                            osdVisibleState.value = true
                            osdInteractionTick.longValue++
                        }
                    }
                },
                onSkipToPrevious = {
                    exoPlayer?.let { p ->
                        if (p.hasPreviousMediaItem()) {
                            p.seekToPreviousMediaItem()
                            osdVisibleState.value = true
                            osdInteractionTick.longValue++
                        }
                    }
                },
            )

        val okHttpClient = CarpinchoNetwork.clientWithTimeouts(connectSec = 15, readSec = 30)
        val dataSourceFactory =
            OkHttpDataSource.Factory(okHttpClient).apply {
                if (!authHeader.isNullOrBlank()) {
                    setDefaultRequestProperties(mapOf("Authorization" to authHeader))
                }
            }

        // Evitamos que TextRenderer intente decodificar pistas bitmap (VobSub/PGS/DVB) no soportadas por Media3
        val safeSubtitleDecoderFactory =
            object : SubtitleDecoderFactory {
                override fun supportsFormat(format: Format): Boolean {
                    val mime = format.sampleMimeType
                    val esBitmapNoSoportado =
                        mime == MimeTypes.APPLICATION_VOBSUB ||
                            mime == MimeTypes.APPLICATION_PGS ||
                            mime == MimeTypes.APPLICATION_DVBSUBS
                    return mime != null && !esBitmapNoSoportado && SubtitleDecoderFactory.DEFAULT.supportsFormat(format)
                }

                override fun createDecoder(format: Format): SubtitleDecoder = SubtitleDecoderFactory.DEFAULT.createDecoder(format)
            }

        val renderersFactory =
            object : DefaultRenderersFactory(this) {
                override fun buildTextRenderers(
                    context: Context,
                    output: TextOutput,
                    outputLooper: Looper,
                    extensionRendererMode: Int,
                    out: ArrayList<Renderer>,
                ) {
                    out.add(TextRenderer(output, outputLooper, safeSubtitleDecoderFactory))
                }
            }

        val player =
            ExoPlayer
                .Builder(this, renderersFactory)
                .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
                .build()
                .also { exoPlayer = it }

        val mediaItems =
            cola.map { entry ->
                val subsParaEntry =
                    MediaClassifier.buscarSubtitulosParaVideo(
                        nombreVideo = entry.nombre,
                        urlActual = "http://local/",
                        paths = rutasSubParaMatcher,
                    )
                val subsConfig =
                    subsParaEntry.mapNotNull { sub ->
                        val subPlayUrl = playSubUrlPorNombre[sub.nombre] ?: return@mapNotNull null
                        MediaItem.SubtitleConfiguration
                            .Builder(Uri.parse(subPlayUrl))
                            .setMimeType(ExoPlayerUtils.inferirMimeSubtitulo(sub.nombre))
                            .setLabel(sub.nombre)
                            .setSelectionFlags(if (sub.coincideNombre) C.SELECTION_FLAG_DEFAULT else 0)
                            .build()
                    }
                MediaItem
                    .Builder()
                    .setMediaId(entry.cleanUrl)
                    .setUri(Uri.parse(entry.playUrl))
                    .setSubtitleConfigurations(subsConfig)
                    .build()
            }

        player.setMediaItems(mediaItems, startIndex, startPosSeg * 1000L)
        player.shuffleModeEnabled = shuffleInicial
        player.playWhenReady = true
        player.prepare()

        setContent {
            CarpinchoTheme {
                var indiceActual by indiceActualState
                val itemActual = cola[indiceActual]
                var posSeg by remember { mutableLongStateOf(startPosSeg) }
                var durSeg by remember { mutableLongStateOf(0L) }
                var pausado by remember { mutableStateOf(false) }
                var cargando by remember { mutableStateOf(true) }
                var shuffleActivo by remember { mutableStateOf(shuffleInicial) }
                var hasNextItem by remember { mutableStateOf(player.hasNextMediaItem()) }
                var hasPreviousItem by remember { mutableStateOf(player.hasPreviousMediaItem()) }
                var mostrarStats by remember { mutableStateOf(false) }
                var statsLineas by remember { mutableStateOf<List<String>>(emptyList()) }
                var autoAudioAplicado by remember { mutableStateOf(false) }
                var autoSubAplicado by remember { mutableStateOf(false) }
                var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
                var osdVisible by osdVisibleState
                var enfocarSeekbarAlMostrar by seekFocusRequestedState
                var tipoModalPistas by trackModalState
                val osdTick by osdInteractionTick

                LaunchedEffect(osdVisible, pausado, osdTick, tipoModalPistas) {
                    if (osdVisible && !pausado && tipoModalPistas == null) {
                        delay(4000)
                        osdVisible = false
                    }
                }

                LaunchedEffect(player) {
                    while (true) {
                        if (!playerReleased) {
                            val durMs = player.duration
                            val posMs = player.currentPosition
                            if (durMs > 0 && durMs != C.TIME_UNSET) {
                                durSeg = durMs / 1000L
                                ultimaDurSeg = durSeg
                            }
                            if (posMs >= 0) {
                                posSeg = posMs / 1000L
                                ultimaPosSeg = posSeg
                            }
                            if (mostrarStats) {
                                statsLineas = ExoPlayerUtils.construirStatsExo(player)
                            }
                        }
                        delay(500)
                    }
                }

                DisposableEffect(player) {
                    val listener =
                        object : Player.Listener {
                            override fun onPlaybackStateChanged(playbackState: Int) {
                                cargando = playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_IDLE
                                if (playbackState == Player.STATE_ENDED) {
                                    cerrarReproductor()
                                }
                            }

                            override fun onMediaItemTransition(
                                mediaItem: MediaItem?,
                                reason: Int,
                            ) {
                                val idx = player.currentMediaItemIndex.coerceIn(0, cola.lastIndex)
                                indiceActual = idx
                                urlLimpiaActual = cola[idx].cleanUrl
                                audioTrackKeyActual = null
                                subTrackKeyActual = null
                                autoAudioAplicado = false
                                autoSubAplicado = false
                                hasNextItem = player.hasNextMediaItem()
                                hasPreviousItem = player.hasPreviousMediaItem()
                                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                                ) {
                                    posSeg = 0L
                                    durSeg = 0L
                                    ultimaPosSeg = 0L
                                    ultimaDurSeg = 0L
                                }
                            }

                            override fun onIsPlayingChanged(isPlaying: Boolean) {
                                pausado = !isPlaying
                                PlayerMediaSessionHelper.actualizarEstado(mediaSession, !isPlaying, ultimaPosSeg)
                            }

                            override fun onTracksChanged(tracks: Tracks) {
                                if (!autoAudioAplicado && !audioTrackKeyActual.isNullOrBlank()) {
                                    val audioOpciones = ExoPlayerUtils.extraerPistas(tracks, C.TRACK_TYPE_AUDIO)
                                    if (audioOpciones.isNotEmpty()) {
                                        autoAudioAplicado = true
                                        val audioCands =
                                            audioOpciones.mapIndexed { idx, opt ->
                                                val fmt = opt.group.getTrackFormat(opt.trackIndex)
                                                TrackPreferenceCandidate(
                                                    id = idx.toString(),
                                                    lang = fmt.language.orEmpty(),
                                                    title = fmt.label ?: opt.etiqueta,
                                                )
                                            }
                                        TrackPreferenceHelper.encontrarMejorIndice(audioTrackKeyActual, audioCands)?.let { mejorIdx ->
                                            val elegida = audioOpciones[mejorIdx]
                                            player.trackSelectionParameters =
                                                player.trackSelectionParameters
                                                    .buildUpon()
                                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(elegida.group.mediaTrackGroup, elegida.trackIndex),
                                                    ).build()
                                        }
                                    }
                                }
                                if (autoSubAplicado) return
                                val opciones = ExoPlayerUtils.extraerPistas(tracks, C.TRACK_TYPE_TEXT)
                                if (opciones.isEmpty()) return
                                autoSubAplicado = true
                                if (TrackPreferenceHelper.esDesactivado(subTrackKeyActual)) {
                                    player.trackSelectionParameters =
                                        player.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                            .build()
                                    return
                                }
                                val subGuardado = subTrackKeyActual
                                if (!subGuardado.isNullOrBlank()) {
                                    val subPrefCands =
                                        opciones.mapIndexed { idx, opt ->
                                            val fmt = opt.group.getTrackFormat(opt.trackIndex)
                                            TrackPreferenceCandidate(
                                                id = idx.toString(),
                                                lang = fmt.language.orEmpty(),
                                                title = fmt.label ?: opt.etiqueta,
                                            )
                                        }
                                    val idxGuardado = TrackPreferenceHelper.encontrarMejorIndice(subGuardado, subPrefCands)
                                    if (idxGuardado != null) {
                                        val elegida = opciones[idxGuardado]
                                        player.trackSelectionParameters =
                                            player.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                .setOverrideForType(
                                                    TrackSelectionOverride(elegida.group.mediaTrackGroup, elegida.trackIndex),
                                                ).build()
                                        return
                                    }
                                }
                                if (opciones.any { it.seleccionada }) return

                                val actualesCoincidentes =
                                    MediaClassifier
                                        .buscarSubtitulosParaVideo(
                                            nombreVideo = cola[indiceActual].nombre,
                                            urlActual = "http://local/",
                                            paths = rutasSubParaMatcher,
                                        ).filter { it.coincideNombre }
                                        .map { it.nombre }
                                        .toSet()

                                val nombresExternosNoCoincidentes = subNames.filterNot { it in actualesCoincidentes }.toSet()
                                val opcionesElegibles =
                                    opciones.filter { opt ->
                                        val label = opt.group.getTrackFormat(opt.trackIndex).label
                                        label == null || label !in nombresExternosNoCoincidentes
                                    }
                                if (opcionesElegibles.isEmpty()) return

                                val candidatos =
                                    opcionesElegibles.mapIndexed { idx, opt ->
                                        val fmt = opt.group.getTrackFormat(opt.trackIndex)
                                        SubtitleCandidate(
                                            id = idx,
                                            lang = fmt.language.orEmpty(),
                                            title = fmt.label ?: opt.etiqueta,
                                            coincideNombre = fmt.label != null && fmt.label in actualesCoincidentes,
                                        )
                                    }
                                SubtitleAutoSelector.elegirMejorIndice(candidatos)?.let { mejorIdx ->
                                    val elegida = opcionesElegibles[mejorIdx]
                                    val params =
                                        player.trackSelectionParameters
                                            .buildUpon()
                                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                            .setOverrideForType(
                                                TrackSelectionOverride(elegida.group.mediaTrackGroup, elegida.trackIndex),
                                            ).build()
                                    player.trackSelectionParameters = params
                                }
                            }

                            override fun onPlayerError(error: PlaybackException) {
                                val esCodec = ExoFallbackPolicy.esErrorDeCodec(error.errorCode)
                                val msg =
                                    if (esCodec) {
                                        "ExoPlayer no soportó el códec (${error.errorCodeName}). Probá con libmpv."
                                    } else {
                                        "ExoPlayer no pudo reproducir este formato (${error.errorCodeName}). Probá con libmpv."
                                    }
                                Toast.makeText(this@ExoPlayerActivity, msg, Toast.LENGTH_LONG).show()
                                val resultIntent =
                                    PlaybackResultContract
                                        .buildResultIntent(
                                            posSeg = ultimaPosSeg,
                                            durSeg = ultimaDurSeg,
                                            errorMsg = msg,
                                            playedUrl = urlLimpiaActual,
                                            origin = intent.getStringExtra(PlaybackResultContract.EXTRA_ORIGIN),
                                        ).apply {
                                            if (esCodec) putExtra(PlaybackResultContract.EXTRA_FALLBACK_LIBMPV, true)
                                        }
                                setResult(RESULT_CANCELED, resultIntent)
                                finish()
                            }
                        }
                    player.addListener(listener)
                    onDispose {
                        runCatching { player.removeListener(listener) }
                        liberarPlayerSeguro()
                    }
                }

                BackHandler {
                    when {
                        tipoModalPistas != null -> tipoModalPistas = null
                        osdVisible -> osdVisible = false
                        else -> cerrarReproductor()
                    }
                }

                val tituloMostrar =
                    if (cola.size > 1) {
                        "${itemActual.nombre} · ${indiceActual + 1}/${cola.size} · ExoPlayer"
                    } else {
                        "${itemActual.nombre} · ExoPlayer"
                    }

                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black)
                            .onPreviewKeyEvent {
                                if (it.type == KeyEventType.KeyDown) {
                                    osdInteractionTick.longValue++
                                }
                                false
                            },
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                this.player = player
                                this.resizeMode = resizeMode
                                subtitleView?.apply {
                                    setApplyEmbeddedStyles(true)
                                    setFixedTextSize(
                                        TypedValue.COMPLEX_UNIT_SP,
                                        (subFontSize * 0.42f),
                                    )
                                    val colorInt = AndroidColor.parseColor(subColorHex)
                                    setStyle(
                                        CaptionStyleCompat(
                                            colorInt,
                                            AndroidColor.TRANSPARENT,
                                            AndroidColor.TRANSPARENT,
                                            CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                                            AndroidColor.BLACK,
                                            subTypeface,
                                        ),
                                    )
                                }
                            }
                        },
                        update = { pv -> pv.resizeMode = resizeMode },
                        modifier = Modifier.fillMaxSize(),
                    )

                    val modalAbierto = tipoModalPistas != null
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

                    if (cargando) {
                        PlayerLoadingOverlay(
                            mensaje = "Cargando ${itemActual.nombre} (ExoPlayer)...",
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }

                    if (mostrarStats && statsLineas.isNotEmpty()) {
                        Column(
                            modifier =
                                Modifier
                                    .align(Alignment.TopStart)
                                    .padding(start = 28.dp, top = 74.dp)
                                    .background(Color(0xCC120E0B), RoundedCornerShape(14.dp))
                                    .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = "ExoPlayer Stats",
                                color = CarpinchoColors.AmberMiel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            statsLineas.forEach { linea ->
                                Text(
                                    text = linea,
                                    color = CarpinchoColors.TextPrimary,
                                    fontSize = 11.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = osdVisible,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        ExoOsdOverlay(
                            titulo = tituloMostrar,
                            posSeg = posSeg,
                            durSeg = durSeg,
                            pausado = pausado,
                            hasPrevious = hasPreviousItem,
                            hasNext = hasNextItem,
                            mostrarShuffle = cola.size > 1,
                            shuffleActivo = shuffleActivo,
                            zoomActivo = resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                            mostrarStats = mostrarStats,
                            onPrevious = {
                                if (player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                                osdInteractionTick.longValue++
                            },
                            onNext = {
                                if (player.hasNextMediaItem()) player.seekToNextMediaItem()
                                osdInteractionTick.longValue++
                            },
                            onToggleShuffle = {
                                shuffleActivo = !shuffleActivo
                                player.shuffleModeEnabled = shuffleActivo
                                hasNextItem = player.hasNextMediaItem()
                                hasPreviousItem = player.hasPreviousMediaItem()
                                osdInteractionTick.longValue++
                            },
                            onTogglePause = {
                                if (player.isPlaying) player.pause() else player.play()
                                osdInteractionTick.longValue++
                            },
                            onSeek = { delta ->
                                player.seekTo((player.currentPosition + delta * 1000L).coerceAtLeast(0L))
                                osdInteractionTick.longValue++
                            },
                            onSeekAbsolute = { targetSeg ->
                                player.seekTo((targetSeg * 1000L).coerceAtLeast(0L))
                                posSeg = targetSeg
                                ultimaPosSeg = targetSeg
                                osdInteractionTick.longValue++
                            },
                            onToggleResize = {
                                resizeMode =
                                    if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                                        AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    } else {
                                        AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    }
                                osdInteractionTick.longValue++
                            },
                            onToggleStats = {
                                mostrarStats = !mostrarStats
                                if (mostrarStats) {
                                    statsLineas = ExoPlayerUtils.construirStatsExo(player)
                                }
                                osdInteractionTick.longValue++
                            },
                            onAbrirAudio = {
                                tipoModalPistas = C.TRACK_TYPE_AUDIO
                                osdInteractionTick.longValue++
                            },
                            onAbrirSubtitulos = {
                                tipoModalPistas = C.TRACK_TYPE_TEXT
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

                    tipoModalPistas?.let { tipo ->
                        ExoTrackSelectionOverlay(
                            player = player,
                            tipo = tipo,
                            onAplicado = {
                                if (tipo == C.TRACK_TYPE_AUDIO) {
                                    val opciones = ExoPlayerUtils.extraerPistas(player.currentTracks, C.TRACK_TYPE_AUDIO)
                                    val idxSel = opciones.indexOfFirst { it.seleccionada }
                                    if (idxSel >= 0) {
                                        val opt = opciones[idxSel]
                                        val fmt = opt.group.getTrackFormat(opt.trackIndex)
                                        audioTrackKeyActual =
                                            TrackPreferenceHelper.codificar(fmt.language, fmt.label ?: opt.etiqueta, idxSel.toString())
                                    }
                                } else {
                                    val disabled = C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes
                                    val opciones = ExoPlayerUtils.extraerPistas(player.currentTracks, C.TRACK_TYPE_TEXT)
                                    val idxSel = opciones.indexOfFirst { it.seleccionada }
                                    subTrackKeyActual =
                                        if (disabled || idxSel < 0) {
                                            TrackPreferenceHelper.SUB_DISABLED
                                        } else {
                                            val opt = opciones[idxSel]
                                            val fmt = opt.group.getTrackFormat(opt.trackIndex)
                                            TrackPreferenceHelper.codificar(fmt.language, fmt.label ?: opt.etiqueta, idxSel.toString())
                                        }
                                }
                                tipoModalPistas = null
                                osdInteractionTick.longValue++
                            },
                            onDismiss = { tipoModalPistas = null },
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_POS_SEG, ultimaPosSeg)
        outState.putInt(STATE_QUEUE_IDX, indiceActualState.intValue)
    }

    override fun onKeyDown(
        keyCode: Int,
        event: KeyEvent?,
    ): Boolean {
        osdInteractionTick.longValue++
        val accion =
            PlayerKeyHandler.resolverAccion(
                keyCode = keyCode,
                osdVisible = osdVisibleState.value,
                modalAbierto = trackModalState.value != null,
                salirFocused = salirFocusedState.value,
            )
        if (accion != null) {
            when (accion) {
                PlayerKeyAction.TOGGLE_PAUSE -> {
                    exoPlayer?.let { p -> if (p.isPlaying) p.pause() else p.play() }
                    osdVisibleState.value = true
                }
                PlayerKeyAction.PLAY -> {
                    exoPlayer?.play()
                    osdVisibleState.value = true
                }
                PlayerKeyAction.PAUSE -> {
                    exoPlayer?.pause()
                    osdVisibleState.value = true
                }
                PlayerKeyAction.SEEK_FORWARD -> {
                    exoPlayer?.let { p -> p.seekTo((p.currentPosition + 10_000L).coerceAtLeast(0L)) }
                    osdVisibleState.value = true
                }
                PlayerKeyAction.SEEK_REWIND -> {
                    exoPlayer?.let { p -> p.seekTo((p.currentPosition - 10_000L).coerceAtLeast(0L)) }
                    osdVisibleState.value = true
                }
                PlayerKeyAction.NEXT -> {
                    exoPlayer?.let { p -> if (p.hasNextMediaItem()) p.seekToNextMediaItem() }
                    osdVisibleState.value = true
                }
                PlayerKeyAction.PREVIOUS -> {
                    exoPlayer?.let { p -> if (p.hasPreviousMediaItem()) p.seekToPreviousMediaItem() }
                    osdVisibleState.value = true
                }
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

    override fun onPause() {
        super.onPause()
        runCatching { exoPlayer?.pause() }
    }

    override fun onDestroy() {
        PlayerMediaSessionHelper.liberar(mediaSession)
        mediaSession = null
        liberarPlayerSeguro()
        super.onDestroy()
    }

    private fun liberarPlayerSeguro() {
        if (playerReleased) return
        playerReleased = true
        runCatching { exoPlayer?.release() }
        exoPlayer = null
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
}
