/**
 * PlayerSharedComponents.kt — Contrato de resultados, MediaSession, fuentes y UI OSD compartida.
 *
 * Centraliza los extras de resultado entre `MainActivity` y ambos reproductores embebidos,
 * el ciclo de `MediaSession`, la resolución dinámica de fuentes embebidas en `assets/fonts/`
 * y los bloques visuales comunes del OSD (barra superior, barra de búsqueda, controles de transporte).
 *
 * Uso: utilizado por `PlayerActivity`, `ExoPlayerActivity`, `CarpinchoMpvView` y `MainActivity`.
 */
package ar.carpincho.plaympv.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Typeface
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.SystemFontScanner
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.CarpinchoWindowHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoSeekBar
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import java.io.File

object PlaybackResultContract {
    const val EXTRA_ORIGIN = "extra_player_origin"
    const val EXTRA_FALLBACK_LIBMPV = "extra_fallback_libmpv"
    const val EXTRA_INITIAL_AUDIO_KEY = "extra_initial_audio_key"
    const val EXTRA_INITIAL_SUB_KEY = "extra_initial_sub_key"
    const val EXTRA_RESULT_POS_SEG = "extra_result_pos_seg"
    const val EXTRA_RESULT_DUR_SEG = "extra_result_dur_seg"
    const val EXTRA_RESULT_ERROR = "extra_result_error"
    const val EXTRA_RESULT_URL = "extra_result_url"
    const val EXTRA_RESULT_AUDIO_KEY = "extra_result_audio_key"
    const val EXTRA_RESULT_SUB_KEY = "extra_result_sub_key"

    fun configurarVentanaReproductor(activity: Activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            activity.window.colorMode = ActivityInfo.COLOR_MODE_HDR
        }
        CarpinchoWindowHelper.configurarPantallaCompletaInmersiva(activity.window)
    }

    fun finalizarConResultado(
        activity: Activity,
        ok: Boolean,
        posSeg: Long,
        durSeg: Long,
        playedUrl: String,
        errorMsg: String? = null,
        audioTrackKey: String? = null,
        subTrackKey: String? = null,
    ) {
        val origin = activity.intent?.getStringExtra(EXTRA_ORIGIN)
        activity.setResult(
            if (ok) Activity.RESULT_OK else Activity.RESULT_CANCELED,
            buildResultIntent(
                posSeg = posSeg,
                durSeg = durSeg,
                errorMsg = errorMsg,
                playedUrl = playedUrl,
                origin = origin,
                audioTrackKey = audioTrackKey,
                subTrackKey = subTrackKey,
            ),
        )
        activity.finish()
    }

    fun buildResultIntent(
        posSeg: Long,
        durSeg: Long,
        errorMsg: String? = null,
        playedUrl: String? = null,
        origin: String? = null,
        audioTrackKey: String? = null,
        subTrackKey: String? = null,
    ): Intent =
        Intent().apply {
            putExtra(EXTRA_RESULT_POS_SEG, posSeg)
            putExtra(EXTRA_RESULT_DUR_SEG, durSeg)
            if (!errorMsg.isNullOrBlank()) {
                putExtra(EXTRA_RESULT_ERROR, errorMsg)
            }
            if (!playedUrl.isNullOrBlank()) {
                putExtra(EXTRA_RESULT_URL, playedUrl)
            }
            if (!origin.isNullOrBlank()) {
                putExtra(EXTRA_ORIGIN, origin)
            }
            if (!audioTrackKey.isNullOrBlank()) {
                putExtra(EXTRA_RESULT_AUDIO_KEY, audioTrackKey)
            }
            if (!subTrackKey.isNullOrBlank()) {
                putExtra(EXTRA_RESULT_SUB_KEY, subTrackKey)
            }
        }
}

object PlayerFontHelper {
    fun asegurarFuentesEmbebidas(context: Context): File? =
        try {
            val destinoDir = File(context.filesDir, "fonts").apply { mkdirs() }
            context.assets.list("fonts").orEmpty().forEach { nombre ->
                val outFile = File(destinoDir, nombre)
                if (!outFile.exists()) {
                    context.assets.open("fonts/$nombre").use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            destinoDir
        } catch (_: java.io.IOException) {
            null
        }

    fun buscarArchivoFuenteEmbebida(
        context: Context,
        familyName: String,
    ): File? {
        val dir = asegurarFuentesEmbebidas(context) ?: return null
        val target = familyName.trim()
        if (target.isEmpty()) return null
        return dir
            .listFiles()
            ?.firstOrNull { file ->
                val familia = SystemFontScanner.leerFamiliaDesdeArchivo(file)
                familia != null && familia.equals(target, ignoreCase = true)
            }
    }

    fun resolverTypefaceExo(
        context: Context,
        familyName: String,
    ): Typeface? {
        val archivo = buscarArchivoFuenteEmbebida(context, familyName) ?: return null
        return runCatching { Typeface.createFromFile(archivo) }.getOrNull()
    }
}

object PlayerMediaSessionHelper {
    private const val MEDIA_ACTIONS =
        PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_FAST_FORWARD or
            PlaybackState.ACTION_REWIND or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_STOP

    fun crear(
        context: Context,
        tag: String,
        onPlay: () -> Unit,
        onPause: () -> Unit,
        onFastForward: () -> Unit,
        onRewind: () -> Unit,
        onStop: () -> Unit,
        onSkipToNext: (() -> Unit)? = null,
        onSkipToPrevious: (() -> Unit)? = null,
    ): MediaSession =
        MediaSession(context, tag).apply {
            setCallback(
                object : MediaSession.Callback() {
                    override fun onPlay() = onPlay()

                    override fun onPause() = onPause()

                    override fun onFastForward() = onFastForward()

                    override fun onRewind() = onRewind()

                    override fun onSkipToNext() {
                        onSkipToNext?.invoke()
                    }

                    override fun onSkipToPrevious() {
                        onSkipToPrevious?.invoke()
                    }

                    override fun onStop() = onStop()
                },
            )
            actualizarEstado(this, enPausa = false, posSeg = 0L)
            isActive = true
        }

    fun actualizarEstado(
        session: MediaSession?,
        enPausa: Boolean,
        posSeg: Long,
    ) {
        val state = if (enPausa) PlaybackState.STATE_PAUSED else PlaybackState.STATE_PLAYING
        session?.setPlaybackState(
            PlaybackState
                .Builder()
                .setActions(MEDIA_ACTIONS)
                .setState(state, posSeg.coerceAtLeast(0L) * 1000L, if (enPausa) 0f else 1f)
                .build(),
        )
    }

    fun liberar(session: MediaSession?) {
        session?.isActive = false
        session?.release()
    }
}

@Composable
fun PlayerLoadingOverlay(
    mensaje: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(color = CarpinchoColors.AmberMiel)
        Text(
            text = mensaje,
            color = CarpinchoColors.TextPrimary,
            fontSize = 14.sp,
        )
    }
}

@Composable
fun PlayerTopBar(
    titulo: String,
    onSalir: () -> Unit,
    onSalirFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xD9120E0B), Color.Transparent),
                    ),
                ).padding(horizontal = 32.dp, vertical = 22.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = titulo,
            color = CarpinchoColors.TextPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(16.dp))
        CarpinchoTvButton(
            onClick = onSalir,
            contentPadding = PaddingValues(10.dp),
            modifier = Modifier.onFocusChanged { onSalirFocusChanged(it.isFocused) },
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "Salir", modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun PlayerSeekSection(
    posSeg: Long,
    durSeg: Long,
    onSeekAbsolute: (Long) -> Unit,
    seekFocus: FocusRequester,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CarpinchoSeekBar(
            posSeg = posSeg,
            durSeg = durSeg,
            onSeekToSeg = onSeekAbsolute,
            modifier = Modifier.focusRequester(seekFocus),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = MediaInspector.formatearDuracion(posSeg * 1000L) ?: "00:00",
                color = CarpinchoColors.TextPrimary,
                fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            Text(
                text = MediaInspector.formatearDuracion(durSeg * 1000L) ?: "--:--",
                color = CarpinchoColors.TextSecondary,
                fontSize = 12.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
fun PlayerTransportControls(
    pausado: Boolean,
    focusPlay: FocusRequester,
    onSeek: (Int) -> Unit,
    onTogglePause: () -> Unit,
    hasPrevious: Boolean = false,
    hasNext: Boolean = false,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
) {
    val osdIconPad = PaddingValues(12.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onPrevious != null && hasPrevious) {
            CarpinchoTvButton(onClick = onPrevious, contentPadding = osdIconPad) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Anterior", modifier = Modifier.size(20.dp))
            }
        }
        CarpinchoTvButton(onClick = { onSeek(-10) }, contentPadding = osdIconPad) {
            Icon(Icons.Rounded.FastRewind, contentDescription = "Retroceder 10s", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(
            onClick = onTogglePause,
            containerColor = CarpinchoColors.AmberMiel,
            contentColor = CarpinchoColors.BgCanvas,
            contentPadding = osdIconPad,
            modifier = Modifier.focusRequester(focusPlay),
        ) {
            Icon(
                if (pausado) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                contentDescription = if (pausado) "Reproducir" else "Pausar",
                modifier = Modifier.size(22.dp),
            )
        }
        CarpinchoTvButton(onClick = { onSeek(10) }, contentPadding = osdIconPad) {
            Icon(Icons.Rounded.FastForward, contentDescription = "Adelantar 10s", modifier = Modifier.size(20.dp))
        }
        if (onNext != null && hasNext) {
            CarpinchoTvButton(onClick = onNext, contentPadding = osdIconPad) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Siguiente", modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
fun PlayerOsdScaffold(
    titulo: String,
    esImagen: Boolean,
    posSeg: Long,
    durSeg: Long,
    pausado: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    mostrarShuffle: Boolean,
    shuffleActivo: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onTogglePause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSeekAbsolute: (Long) -> Unit,
    onSalir: () -> Unit,
    onSalirFocusChanged: (Boolean) -> Unit,
    focusSeekOnShow: Boolean = false,
    onSeekFocusHandled: () -> Unit = {},
    leadingActions: @Composable RowScope.(focusPlay: FocusRequester, iconPad: PaddingValues) -> Unit = { _, _ -> },
    trailingActions: @Composable RowScope.(focusPlay: FocusRequester, iconPad: PaddingValues) -> Unit,
) {
    val focusPlay = remember { FocusRequester() }
    val focusSeek = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!focusSeekOnShow) runCatching { focusPlay.requestFocus() }
    }
    LaunchedEffect(focusSeekOnShow, esImagen) {
        if (focusSeekOnShow) {
            val destino = if (esImagen) focusPlay else focusSeek
            runCatching { destino.requestFocus() }
            onSeekFocusHandled()
        }
    }

    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .displayCutoutPadding(),
    ) {
        val esPantallaAncha = maxWidth >= 600.dp
        val desplazarControles = CarpinchoNavHelper.usarScrollControlesPlayer(maxWidth.value)
        PlayerTopBar(
            titulo = titulo,
            onSalir = onSalir,
            onSalirFocusChanged = onSalirFocusChanged,
            modifier = Modifier.align(Alignment.TopCenter),
        )

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color(0xE6120E0B)),
                        ),
                    ).padding(
                        horizontal = if (esPantallaAncha) 36.dp else 16.dp,
                        vertical = if (esPantallaAncha) 26.dp else 18.dp,
                    ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!esImagen) {
                PlayerSeekSection(
                    posSeg = posSeg,
                    durSeg = durSeg,
                    onSeekAbsolute = onSeekAbsolute,
                    seekFocus = focusSeek,
                )
            }

            val osdIconPad = PaddingValues(12.dp)
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (desplazarControles) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
                horizontalArrangement =
                    if (desplazarControles) Arrangement.spacedBy(10.dp) else Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leadingActions(focusPlay, osdIconPad)
                if (!esImagen) {
                    PlayerTransportControls(
                        pausado = pausado,
                        focusPlay = focusPlay,
                        onSeek = onSeek,
                        onTogglePause = onTogglePause,
                        hasPrevious = hasPrevious,
                        hasNext = hasNext,
                        onPrevious = onPrevious,
                        onNext = onNext,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (hasPrevious) {
                            CarpinchoTvButton(onClick = onPrevious, contentPadding = osdIconPad) {
                                Text("Anterior", fontSize = 13.sp)
                            }
                        }
                        if (hasNext) {
                            CarpinchoTvButton(onClick = onNext, contentPadding = osdIconPad) {
                                Text("Siguiente", fontSize = 13.sp)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (mostrarShuffle) {
                        CarpinchoTvButton(
                            onClick = onToggleShuffle,
                            containerColor = if (shuffleActivo) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
                            borderColor = if (shuffleActivo) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
                            contentPadding = osdIconPad,
                        ) {
                            Icon(Icons.Rounded.Shuffle, contentDescription = "Aleatorio", modifier = Modifier.size(20.dp))
                        }
                    }
                    trailingActions(focusPlay, osdIconPad)
                }
            }
        }
    }
}

data class PlayerTrackDialogItem<T>(
    val id: String,
    val label: String,
    val selected: Boolean,
    val payload: T,
)

@Composable
fun <T> PlayerTrackSelectorDialog(
    titulo: String,
    opciones: List<PlayerTrackDialogItem<T>>,
    permitirDesactivar: Boolean,
    textoDesactivar: String,
    onSeleccionar: (T?) -> Unit,
    onDismiss: () -> Unit,
    extraContent: (LazyListScope.() -> Unit)? = null,
    mostrarBotonCerrar: Boolean = false,
    usarAcentoAmberSeleccion: Boolean = false,
    dialogWidthDp: Int? = null,
    listHeightDp: Int? = null,
) {
    val primerFocus = remember { FocusRequester() }
    val primeraOpcionId = opciones.firstOrNull()?.id
    val altoPantalla = LocalConfiguration.current.screenHeightDp.dp
    val altoMaximoDialogo = altoPantalla * 0.84f
    val altoMaximoLista =
        minOf(
            listHeightDp?.dp ?: altoPantalla * 0.58f,
            altoPantalla * 0.58f,
            (altoMaximoDialogo - 150.dp).coerceAtLeast(32.dp),
        )
    LaunchedEffect(Unit) {
        runCatching { primerFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                (if (dialogWidthDp != null) Modifier.width(dialogWidthDp.dp) else Modifier.fillMaxWidth())
                    .heightIn(max = altoMaximoDialogo)
                    .background(CarpinchoColors.BgElevated, RoundedCornerShape(22.dp))
                    .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(22.dp))
                    .padding(if (dialogWidthDp != null) 22.dp else 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = titulo,
                color = CarpinchoColors.TextPrimary,
                fontSize = if (dialogWidthDp != null) 18.sp else 19.sp,
                fontWeight = if (dialogWidthDp != null) FontWeight.Bold else FontWeight.SemiBold,
            )

            if (opciones.isEmpty() && !permitirDesactivar && extraContent == null) {
                Text("No hay pistas disponibles.", color = CarpinchoColors.TextSecondary, fontSize = 14.sp)
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = altoMaximoLista),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (permitirDesactivar) {
                        item {
                            CarpinchoTvButton(
                                onClick = { onSeleccionar(null) },
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .focusRequester(primerFocus),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Text(textoDesactivar, fontSize = 14.sp)
                            }
                        }
                    }
                    items(opciones, key = { it.id }) { opcion ->
                        val bg =
                            when {
                                !opcion.selected -> CarpinchoColors.BgGrouped
                                usarAcentoAmberSeleccion -> CarpinchoColors.AmberMiel
                                else -> CarpinchoColors.MateGreenSoft
                            }
                        val fg =
                            if (opcion.selected && usarAcentoAmberSeleccion) {
                                CarpinchoColors.BgCanvas
                            } else {
                                CarpinchoColors.TextPrimary
                            }
                        val border =
                            when {
                                !opcion.selected -> CarpinchoColors.HairlineStrong
                                usarAcentoAmberSeleccion -> Color.Transparent
                                else -> CarpinchoColors.MateGreen
                            }
                        CarpinchoTvButton(
                            onClick = { onSeleccionar(opcion.payload) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (!permitirDesactivar && opcion.id == primeraOpcionId) {
                                            Modifier.focusRequester(primerFocus)
                                        } else {
                                            Modifier
                                        },
                                    ),
                            containerColor = bg,
                            contentColor = fg,
                            borderColor = border,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = if (opcion.selected && !usarAcentoAmberSeleccion) "✓  ${opcion.label}" else opcion.label,
                                fontSize = if (usarAcentoAmberSeleccion) 13.sp else 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    extraContent?.invoke(this)
                }
            }
            if (mostrarBotonCerrar) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    CarpinchoTvButton(onClick = onDismiss) {
                        Text("Cerrar", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
