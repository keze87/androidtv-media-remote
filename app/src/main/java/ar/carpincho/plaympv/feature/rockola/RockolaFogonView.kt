/**
 * RockolaFogonView.kt — Vista inmersiva Modo Fogón para La Rockola del Carpincho.
 *
 * Inspirada en `FogonMode.vue` de La Rockola original: muestra carátula protagónica con escala
 * al pausar, título/artista, estado de Radio / DJ Bara, barra de progreso, controles grandes de
 * transporte y letras sincronizadas centradas cuando están disponibles, con acceso directo a la
 * vista de biblioteca/ronda.
 */
package ar.carpincho.plaympv.feature.rockola

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.ui.CarpinchoBadgeChip
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.CarpinchoPingPongText
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.core.ui.theme.verticalFadingEdge

@Composable
internal fun RockolaFogonView(
    uiState: RockolaUiState,
    trackHero: RockolaTrackItem?,
    caratulaBitmap: Bitmap?,
    esPantallaAncha: Boolean,
    playFocus: FocusRequester,
    topBarFocus: FocusRequester? = null,
    onAlternarPausa: () -> Unit,
    onAnterior: () -> Unit,
    onSiguiente: () -> Unit,
    onAlternarFavorito: (RockolaTrackItem) -> Unit,
    onAlternarPausarAlTerminar: (RockolaTrackItem) -> Unit = {},
    onBuscarPosicion: (Double) -> Unit = {},
) {
    val hayLetras = uiState.letrasActuales.isNotEmpty()
    val hayChipEstado = tieneChipEstadoFogon(uiState)
    val estaSonando = uiState.remoteState.currentTrack != null && !uiState.remoteState.paused
    val escalaCaratula by animateFloatAsState(
        targetValue = if (estaSonando || trackHero == null) 1f else 0.92f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "fogonCoverScale",
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val esAlturaCompacta = CarpinchoNavHelper.esAlturaCompacta(maxHeight.value)
        val fogonHorizontal = CarpinchoNavHelper.usarFogonHorizontal(maxHeight.value, hayLetras)
        val fontScale = LocalDensity.current.fontScale
        val coverSizeObjetivo =
            CarpinchoNavHelper
                .tamanoCaratulaFogonAdaptativoDp(
                    esPantallaAncha = esPantallaAncha,
                    esAlturaCompacta = esAlturaCompacta,
                    hayLetras = hayLetras,
                    maxHeightDp = maxHeight.value,
                    hayChipEstado = hayChipEstado,
                    fontScale = fontScale,
                ).dp
        val coverSize by animateDpAsState(
            targetValue = coverSizeObjetivo,
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "fogonCoverSize",
        )

        if (esPantallaAncha && hayLetras) {
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier =
                        Modifier
                            .weight(0.46f)
                            .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    FogonPlayerColumn(
                        uiState = uiState,
                        trackHero = trackHero,
                        caratulaBitmap = caratulaBitmap,
                        escalaCaratula = escalaCaratula,
                        esCompacto = esAlturaCompacta,
                        coverSize = coverSize,
                        scrollable = CarpinchoNavHelper.permiteScrollInternoFogon(esPantallaAncha, hayLetras),
                        playFocus = playFocus,
                        topBarFocus = topBarFocus,
                        onAlternarPausa = onAlternarPausa,
                        onAnterior = onAnterior,
                        onSiguiente = onSiguiente,
                        onAlternarFavorito = onAlternarFavorito,
                        onAlternarPausarAlTerminar = onAlternarPausarAlTerminar,
                        onBuscarPosicion = onBuscarPosicion,
                    )
                }
                Box(
                    modifier =
                        Modifier
                            .weight(0.54f)
                            .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    FogonLyricsStage(
                        lineas = uiState.letrasActuales,
                        indiceActivo = uiState.indiceLetraActiva,
                        posicionSeg = uiState.posicionActualSeg,
                    )
                }
            }
        } else if (fogonHorizontal) {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier =
                        Modifier
                            .widthIn(max = 820.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FogonCoverArt(
                        caratulaBitmap = caratulaBitmap,
                        tituloPrincipal = tituloFogon(uiState, trackHero),
                        coverSize = coverSize,
                        escalaCaratula = escalaCaratula,
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        FogonControlsAndMeta(
                            uiState = uiState,
                            trackHero = trackHero,
                            esCompacto = true,
                            playFocus = playFocus,
                            topBarFocus = topBarFocus,
                            onAlternarPausa = onAlternarPausa,
                            onAnterior = onAnterior,
                            onSiguiente = onSiguiente,
                            onAlternarFavorito = onAlternarFavorito,
                            onAlternarPausarAlTerminar = onAlternarPausarAlTerminar,
                            onBuscarPosicion = onBuscarPosicion,
                        )
                    }
                }
            }
        } else {
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = 560.dp)
                            .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    FogonPlayerColumn(
                        uiState = uiState,
                        trackHero = trackHero,
                        caratulaBitmap = caratulaBitmap,
                        escalaCaratula = escalaCaratula,
                        esCompacto = esAlturaCompacta || !esPantallaAncha,
                        coverSize = coverSize,
                        scrollable = CarpinchoNavHelper.permiteScrollInternoFogon(esPantallaAncha, hayLetras),
                        playFocus = playFocus,
                        topBarFocus = topBarFocus,
                        onAlternarPausa = onAlternarPausa,
                        onAnterior = onAnterior,
                        onSiguiente = onSiguiente,
                        onAlternarFavorito = onAlternarFavorito,
                        onAlternarPausarAlTerminar = onAlternarPausarAlTerminar,
                        onBuscarPosicion = onBuscarPosicion,
                    )
                    if (hayLetras) {
                        FogonCompactLyricsPreview(
                            lineas = uiState.letrasActuales,
                            indiceActivo = uiState.indiceLetraActiva,
                            posicionSeg = uiState.posicionActualSeg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FogonPlayerColumn(
    uiState: RockolaUiState,
    trackHero: RockolaTrackItem?,
    caratulaBitmap: Bitmap?,
    escalaCaratula: Float,
    esCompacto: Boolean,
    coverSize: androidx.compose.ui.unit.Dp,
    scrollable: Boolean,
    playFocus: FocusRequester,
    topBarFocus: FocusRequester?,
    onAlternarPausa: () -> Unit,
    onAnterior: () -> Unit,
    onSiguiente: () -> Unit,
    onAlternarFavorito: (RockolaTrackItem) -> Unit,
    onAlternarPausarAlTerminar: (RockolaTrackItem) -> Unit = {},
    onBuscarPosicion: (Double) -> Unit = {},
) {
    val tituloPrincipal = tituloFogon(uiState, trackHero)

    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()).padding(vertical = 6.dp) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FogonCoverArt(
            caratulaBitmap = caratulaBitmap,
            tituloPrincipal = tituloPrincipal,
            coverSize = coverSize,
            escalaCaratula = escalaCaratula,
        )
        FogonControlsAndMeta(
            uiState = uiState,
            trackHero = trackHero,
            esCompacto = esCompacto,
            playFocus = playFocus,
            topBarFocus = topBarFocus,
            onAlternarPausa = onAlternarPausa,
            onAnterior = onAnterior,
            onSiguiente = onSiguiente,
            onAlternarFavorito = onAlternarFavorito,
            onAlternarPausarAlTerminar = onAlternarPausarAlTerminar,
            onBuscarPosicion = onBuscarPosicion,
        )
    }
}

@Composable
private fun FogonCoverArt(
    caratulaBitmap: Bitmap?,
    tituloPrincipal: String,
    coverSize: androidx.compose.ui.unit.Dp,
    escalaCaratula: Float,
) {
    Box(
        modifier =
            Modifier
                .size(coverSize)
                .aspectRatio(1f)
                .scale(escalaCaratula)
                .clip(RoundedCornerShape(22.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(CarpinchoColors.AmberMielSoft, CarpinchoColors.BgGrouped),
                    ),
                ).border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(22.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (caratulaBitmap != null) {
            Image(
                bitmap = caratulaBitmap.asImageBitmap(),
                contentDescription = tituloPrincipal,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = CarpinchoColors.AmberMiel,
                modifier = Modifier.size(if (coverSize < 160.dp) 48.dp else 64.dp),
            )
        }
    }
}

@Composable
private fun FogonControlsAndMeta(
    uiState: RockolaUiState,
    trackHero: RockolaTrackItem?,
    esCompacto: Boolean,
    playFocus: FocusRequester,
    topBarFocus: FocusRequester?,
    onAlternarPausa: () -> Unit,
    onAnterior: () -> Unit,
    onSiguiente: () -> Unit,
    onAlternarFavorito: (RockolaTrackItem) -> Unit,
    onAlternarPausarAlTerminar: (RockolaTrackItem) -> Unit = {},
    onBuscarPosicion: (Double) -> Unit = {},
) {
    val tituloPrincipal = tituloFogon(uiState, trackHero)
    val artistaPrincipal =
        when {
            uiState.remoteState.isSynthesizingRadio || uiState.remoteState.isPlayingRadioAnnouncement ->
                "Radio del Carpincho"
            trackHero != null -> trackHero.artistaVisible.ifBlank { trackHero.album.ifBlank { "Carpincho Rockola" } }
            else -> "Elegí un tema de la biblioteca o prendé DJ Bara"
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (esCompacto) 8.dp else 12.dp),
    ) {

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (uiState.remoteState.isPlayingRadioAnnouncement || uiState.remoteState.isSynthesizingRadio) {
                CarpinchoBadgeChip(
                    texto = "En vivo · Radio",
                    destacado = true,
                )
            } else if (uiState.remoteState.djCarpinchoEnabled && uiState.remoteState.currentTrack == null) {
                CarpinchoBadgeChip(
                    texto = "DJ Bara listo",
                    destacado = true,
                    usarVerdeMate = true,
                )
            }

            CarpinchoPingPongText(
                text = tituloPrincipal,
                color = CarpinchoColors.TextPrimary,
                fontSize = if (esCompacto) 22.sp else 26.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                text = artistaPrincipal,
                color = CarpinchoColors.TextSecondary,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }

        val seekbarFocus = remember { FocusRequester() }
        val favFocus = remember { FocusRequester() }
        val prevFocus = remember { FocusRequester() }
        val nextFocus = remember { FocusRequester() }
        val pauseAfterFocus = remember { FocusRequester() }
        val duracion = uiState.duracionActualSeg.takeIf { it > 0.0 } ?: (trackHero?.duration ?: 0.0)
        val pos = uiState.posicionActualSeg.coerceIn(0.0, duracion.coerceAtLeast(1.0))
        val posFmt = MediaInspector.formatearDuracion((pos * 1000.0).toLong()) ?: "0:00"
        val durFmt = MediaInspector.formatearDuracion((duracion * 1000.0).toLong()) ?: (trackHero?.durationStr ?: "--:--")

        RockolaSeekBar(
            posSec = pos,
            durSec = duracion,
            posFmt = posFmt,
            durFmt = durFmt,
            seekbarFocus = seekbarFocus,
            downFocus = playFocus,
            upFocus = topBarFocus,
            onBuscarPosicion = onBuscarPosicion,
            onAlternarPausa = onAlternarPausa,
            modifier = Modifier.widthIn(max = 380.dp).fillMaxWidth(),
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val esFav = trackHero != null && trackHero.path in uiState.favoritosSet
            CarpinchoTvButton(
                onClick = {
                    if (trackHero != null && !uiState.remoteState.isPlayingRadioAnnouncement) {
                        onAlternarFavorito(trackHero)
                    }
                },
                containerColor = if (esFav) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
                contentPadding = PaddingValues(12.dp),
                modifier =
                    Modifier
                        .focusRequester(favFocus)
                        .focusProperties {
                            up = seekbarFocus
                            right = prevFocus
                        },
            ) {
                Icon(
                    imageVector = if (esFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favorito",
                    tint = if (esFav) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            CarpinchoTvButton(
                onClick = onAnterior,
                contentPadding = PaddingValues(12.dp),
                modifier =
                    Modifier
                        .focusRequester(prevFocus)
                        .focusProperties {
                            up = seekbarFocus
                            left = favFocus
                            right = playFocus
                        },
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Anterior", modifier = Modifier.size(24.dp))
            }
            CarpinchoTvButton(
                onClick = onAlternarPausa,
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                contentPadding = PaddingValues(18.dp),
                modifier =
                    Modifier
                        .focusRequester(playFocus)
                        .focusProperties {
                            up = seekbarFocus
                            left = prevFocus
                            right = nextFocus
                        },
            ) {
                Icon(
                    imageVector =
                        if (uiState.remoteState.currentTrack != null && !uiState.remoteState.paused) {
                            Icons.Rounded.Pause
                        } else {
                            Icons.Rounded.PlayArrow
                        },
                    contentDescription = "Reproducir o pausar",
                    modifier = Modifier.size(30.dp),
                )
            }
            CarpinchoTvButton(
                onClick = onSiguiente,
                contentPadding = PaddingValues(12.dp),
                modifier =
                    Modifier
                        .focusRequester(nextFocus)
                        .focusProperties {
                            up = seekbarFocus
                            left = playFocus
                            right = pauseAfterFocus
                        },
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Siguiente", modifier = Modifier.size(24.dp))
            }
            val pausaAlTerminar = trackHero != null && uiState.remoteState.pauseAfterPath == trackHero.path
            CarpinchoTvButton(
                onClick = {
                    if (trackHero != null && !uiState.remoteState.isPlayingRadioAnnouncement) {
                        onAlternarPausarAlTerminar(trackHero)
                    }
                },
                containerColor = if (pausaAlTerminar) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
                contentPadding = PaddingValues(12.dp),
                modifier =
                    Modifier
                        .focusRequester(pauseAfterFocus)
                        .focusProperties {
                            up = seekbarFocus
                            left = nextFocus
                        },
            ) {
                Icon(
                    imageVector = Icons.Rounded.HourglassBottom,
                    contentDescription = "Pausar al terminar este tema",
                    tint = if (pausaAlTerminar) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun FogonLyricsStage(
    lineas: List<RockolaLrcLine>,
    indiceActivo: Int,
    posicionSeg: Double,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(indiceActivo) {
        if (indiceActivo >= 0) {
            listState.animateScrollToItem((indiceActivo - 2).coerceAtLeast(0))
        }
    }
    LazyColumn(
        state = listState,
        modifier =
            Modifier
                .fillMaxSize()
                .padding(vertical = 16.dp)
                .verticalFadingEdge(listState),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        itemsIndexed(lineas) { idx, linea ->
            val activa = idx == indiceActivo
            val pasada = indiceActivo >= 0 && idx < indiceActivo
            if (activa && linea.syllables.isNotEmpty()) {
                Text(
                    text = construirTextoKaraoke(linea.syllables, posicionSeg),
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                )
            } else {
                Text(
                    text = linea.text,
                    color =
                        when {
                            activa -> CarpinchoColors.AmberMiel
                            pasada -> CarpinchoColors.TextSecondary.copy(alpha = 0.45f)
                            else -> CarpinchoColors.TextSecondary.copy(alpha = 0.78f)
                        },
                    fontSize = if (activa) 26.sp else 20.sp,
                    fontWeight = if (activa) FontWeight.Black else FontWeight.SemiBold,
                    lineHeight = if (activa) 32.sp else 26.sp,
                )
            }
        }
    }
}

@Composable
private fun FogonCompactLyricsPreview(
    lineas: List<RockolaLrcLine>,
    indiceActivo: Int,
    posicionSeg: Double,
) {
    val base = if (indiceActivo >= 0) (indiceActivo - 1).coerceAtLeast(0) else 0
    val fin = (base + 3).coerceAtMost(lineas.size)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(CarpinchoColors.BgGrouped.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (i in base until fin) {
            val activa = i == indiceActivo
            val linea = lineas[i]
            if (activa && linea.syllables.isNotEmpty()) {
                Text(
                    text = construirTextoKaraoke(linea.syllables, posicionSeg),
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = linea.text,
                    color = if (activa) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                    fontSize = if (activa) 15.sp else 12.sp,
                    fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun construirTextoKaraoke(
    syllables: List<RockolaLyricSyllable>,
    posSeg: Double,
): AnnotatedString =
    buildAnnotatedString {
        for (syl in syllables) {
            val style =
                when {
                    posSeg >= syl.endSec ->
                        SpanStyle(
                            color = CarpinchoColors.AmberMiel,
                            fontWeight = FontWeight.Black,
                        )
                    posSeg >= syl.startSec ->
                        SpanStyle(
                            color = CarpinchoColors.TextPrimary,
                            fontWeight = FontWeight.Black,
                            shadow =
                                Shadow(
                                    color = CarpinchoColors.AmberMiel.copy(alpha = 0.85f),
                                    blurRadius = 14f,
                                ),
                        )
                    else ->
                        SpanStyle(
                            color = CarpinchoColors.TextSecondary.copy(alpha = 0.45f),
                            fontWeight = FontWeight.Bold,
                        )
                }
            pushStyle(style)
            append(syl.text)
            pop()
        }
    }

private fun tieneChipEstadoFogon(uiState: RockolaUiState): Boolean =
    uiState.remoteState.isPlayingRadioAnnouncement ||
        uiState.remoteState.isSynthesizingRadio ||
        (uiState.remoteState.djCarpinchoEnabled && uiState.remoteState.currentTrack == null)

private fun tituloFogon(
    uiState: RockolaUiState,
    trackHero: RockolaTrackItem?,
): String =
    when {
        uiState.remoteState.isSynthesizingRadio -> "Acomodando los micrófonos..."
        uiState.remoteState.isPlayingRadioAnnouncement -> "Transmisión de Cabina"
        trackHero != null -> trackHero.tituloVisible
        else -> "El Fogón está listo"
    }
