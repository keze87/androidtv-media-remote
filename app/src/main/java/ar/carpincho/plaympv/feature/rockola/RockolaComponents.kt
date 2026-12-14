/**
 * RockolaComponents.kt — Panel de reproducción, listas y letra de La Rockola del Carpincho.
 */
package ar.carpincho.plaympv.feature.rockola

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.ui.CarpinchoBadgeChip
import ar.carpincho.plaympv.core.ui.CarpinchoHeroCard
import ar.carpincho.plaympv.core.ui.CarpinchoPingPongText
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvSurface
import ar.carpincho.plaympv.core.ui.theme.verticalFadingEdge

@Composable
internal fun RockolaActionsCapsule(
    uiState: RockolaUiState,
    mostrarBuscador: Boolean,
    hayFiltroActivo: Boolean,
    onAlternarDjBara: () -> Unit,
    onAlternarRadio: () -> Unit = {},
    onAlternarModoFogon: () -> Unit = {},
    onAlternarVistaCola: () -> Unit,
    onToggleBuscador: () -> Unit,
    onRecargar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val enFogon = uiState.modoFogon && !uiState.mostrarCola
        CarpinchoTvButton(
            onClick = onAlternarModoFogon,
            containerColor = if (enFogon) CarpinchoColors.AmberMielSoft else Color.Transparent,
            borderColor = if (enFogon) CarpinchoColors.AmberMiel.copy(alpha = 0.6f) else Color.Transparent,
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Icon(
                imageVector = if (enFogon) Icons.Rounded.LibraryMusic else Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = if (enFogon) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (enFogon) "Biblioteca" else "Fogón",
                color = if (enFogon) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        val djActivo = uiState.remoteState.djCarpinchoEnabled
        CarpinchoTvButton(
            onClick = onAlternarDjBara,
            containerColor = if (djActivo) CarpinchoColors.MateGreenSoft else Color.Transparent,
            borderColor = if (djActivo) CarpinchoColors.MateGreen.copy(alpha = 0.6f) else Color.Transparent,
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = if (djActivo) CarpinchoColors.MateGreen else CarpinchoColors.TextSecondary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = "DJ Bara",
                color = if (djActivo) CarpinchoColors.MateGreen else CarpinchoColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (djActivo) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
        val radioActivo =
            uiState.remoteState.radioModeEnabled ||
                uiState.remoteState.isPlayingRadioAnnouncement ||
                uiState.remoteState.isSynthesizingRadio
        CarpinchoTvButton(
            onClick = onAlternarRadio,
            containerColor = if (radioActivo) CarpinchoColors.AmberMielSoft else Color.Transparent,
            borderColor = if (radioActivo) CarpinchoColors.AmberMiel.copy(alpha = 0.6f) else Color.Transparent,
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Icon(
                Icons.Rounded.Radio,
                contentDescription = null,
                tint = if (radioActivo) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(5.dp))
            Text(
                text = if (uiState.remoteState.isSynthesizingRadio) "Cabina..." else "Radio",
                color = if (radioActivo) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                fontSize = 12.sp,
                fontWeight = if (radioActivo) FontWeight.SemiBold else FontWeight.Medium,
            )
        }
        CarpinchoTvButton(
            onClick = onAlternarVistaCola,
            containerColor = if (uiState.mostrarCola) CarpinchoColors.AmberMielSoft else Color.Transparent,
            borderColor = if (uiState.mostrarCola) CarpinchoColors.AmberMiel.copy(alpha = 0.45f) else Color.Transparent,
            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(5.dp))
            Text("Cola (${uiState.remoteState.queue.size})", fontSize = 12.sp, maxLines = 1, softWrap = false)
        }
        CarpinchoTvButton(
            onClick = onToggleBuscador,
            containerColor = if (mostrarBuscador || hayFiltroActivo) CarpinchoColors.AmberMielSoft else Color.Transparent,
            borderColor = if (hayFiltroActivo && !mostrarBuscador) CarpinchoColors.AmberMiel.copy(alpha = 0.45f) else Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = "Buscar", modifier = Modifier.size(16.dp))
        }
        CarpinchoTvButton(
            onClick = onRecargar,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Recargar", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun RockolaEmptyState(
    hayFiltroActivo: Boolean,
    sinServidor: Boolean,
    onLimpiarFiltros: () -> Unit,
    onReintentar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text =
                if (hayFiltroActivo) {
                    "No encontré temas con ese filtro"
                } else {
                    "No hay canciones en La Rockola"
                },
            color = CarpinchoColors.TextSecondary,
            fontSize = 15.sp,
        )
        if (hayFiltroActivo) {
            CarpinchoTvButton(onClick = onLimpiarFiltros) {
                Text("Limpiar filtros", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        } else if (sinServidor) {
            CarpinchoTvButton(onClick = onReintentar) {
                Text("Buscar Rockola", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
internal fun RockolaTrackList(
    tracks: List<RockolaTrackItem>,
    currentTrackPath: String?,
    queuePaths: Set<String>,
    favorites: Set<String>,
    ultimoFocusPath: String?,
    primerFocus: FocusRequester,
    onFocusTrack: (RockolaTrackItem) -> Unit,
    onClickTrack: (RockolaTrackItem) -> Unit,
    onLongClickTrack: (RockolaTrackItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val idxFoco = tracks.indexOfFirst { it.path == ultimoFocusPath }.takeIf { it >= 0 } ?: 0
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = modifier.verticalFadingEdge(listState),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp, start = 4.dp, end = 4.dp),
    ) {
        itemsIndexed(tracks, key = { idx, it -> "${idx}_${it.path}" }) { idx, track ->
            val sonando = track.path == currentTrackPath
            val enCola = track.path in queuePaths
            val esFav = track.path in favorites

            CarpinchoTvSurface(
                onClick = { onClickTrack(track) },
                onLongClick = { onLongClickTrack(track) },
                shapeRadius = 14,
                scaleOnFocus = 1.015f,
                containerColor = if (sonando) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgElevated.copy(alpha = 0.72f),
                focusedContainerColor = CarpinchoColors.BgFocusedRow,
                borderColor = if (sonando) CarpinchoColors.AmberMiel.copy(alpha = 0.6f) else CarpinchoColors.Hairline,
                focusedBorderColor = CarpinchoColors.AmberMiel,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (idx == idxFoco) Modifier.focusRequester(primerFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocusTrack(track) },
            ) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (sonando) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (sonando) Icons.Rounded.PlayArrow else Icons.Rounded.MusicNote,
                            contentDescription = null,
                            tint = if (sonando) CarpinchoColors.BgCanvas else CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.tituloVisible,
                            color = if (sonando) CarpinchoColors.AmberMiel else CarpinchoColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = if (sonando) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val meta =
                            listOfNotNull(
                                track.artistaVisible.takeIf { it.isNotBlank() },
                                track.album.takeIf { it.isNotBlank() && it != "Desconocido" },
                                track.durationStr.takeIf { it.isNotBlank() && it != "0:00" },
                            ).joinToString(" · ")
                        Text(
                            text = meta,
                            color = CarpinchoColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    CarpinchoBadgeChip("En cola", usarVerdeMate = true)
                    if (esFav) {
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            Icons.Rounded.Favorite,
                            contentDescription = "Favorita",
                            tint = CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RockolaQueueList(
    cola: List<RockolaTrackItem>,
    primerFocus: FocusRequester,
    onQuitar: (Int) -> Unit,
    onVolverBiblioteca: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Cola compartida (${cola.size})",
                color = CarpinchoColors.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            CarpinchoTvButton(
                onClick = onVolverBiblioteca,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text("Ver biblioteca", fontSize = 12.sp)
            }
        }
        if (cola.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "La cola está vacía. Mantené apretado cualquier tema para sumarlo.",
                    color = CarpinchoColors.TextSecondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(cola, key = { idx, it -> "q_${idx}_${it.path}" }) { idx, track ->
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.BgElevated.copy(alpha = 0.72f), RoundedCornerShape(14.dp))
                                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(14.dp))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "#${idx + 1}",
                            color = CarpinchoColors.AmberMiel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(34.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.tituloVisible,
                                color = CarpinchoColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artistaVisible,
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        CarpinchoTvButton(
                            onClick = { onQuitar(idx) },
                            containerColor = CarpinchoColors.CoralDangerSoft,
                            borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.5f),
                            focusedContainerColor = CarpinchoColors.CoralDanger,
                            focusedContentColor = Color.White,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = if (idx == 0) Modifier.focusRequester(primerFocus) else Modifier,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Quitar de cola",
                                tint = CarpinchoColors.CoralDanger,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun RockolaSeekBar(
    posSec: Double,
    durSec: Double,
    posFmt: String,
    durFmt: String,
    seekbarFocus: FocusRequester,
    downFocus: FocusRequester,
    onBuscarPosicion: (Double) -> Unit,
    onAlternarPausa: () -> Unit,
    modifier: Modifier = Modifier,
    upFocus: FocusRequester? = null,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        var seekbarFocused by remember { mutableStateOf(false) }
        var seekbarWidthPx by remember { mutableIntStateOf(0) }
        val frac = if (durSec > 0.0) (posSec / durSec).toFloat().coerceIn(0f, 1f) else 0f
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(28.dp)
                    .onSizeChanged { seekbarWidthPx = it.width }
                    .focusRequester(seekbarFocus)
                    .focusProperties {
                        up = upFocus ?: seekbarFocus
                        down = downFocus
                    }
                    .onFocusChanged { seekbarFocused = it.isFocused }
                    .focusable()
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (keyEvent.nativeKeyEvent.keyCode) {
                            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> {
                                onBuscarPosicion((posSec - 10.0).coerceAtLeast(0.0))
                                true
                            }
                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> {
                                onBuscarPosicion((posSec + 10.0).coerceAtMost(durSec))
                                true
                            }
                            android.view.KeyEvent.KEYCODE_DPAD_CENTER,
                            android.view.KeyEvent.KEYCODE_ENTER,
                            -> {
                                onAlternarPausa()
                                true
                            }
                            else -> false
                        }
                    }.pointerInput(durSec, seekbarWidthPx) {
                        if (durSec <= 0.0 || seekbarWidthPx <= 0) return@pointerInput
                        detectTapGestures { offset ->
                            val ratio = (offset.x / seekbarWidthPx.toFloat()).coerceIn(0f, 1f)
                            onBuscarPosicion(durSec * ratio)
                        }
                    },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(if (seekbarFocused) 10.dp else 6.dp)
                        .clip(CircleShape)
                        .background(CarpinchoColors.HairlineStrong)
                        .then(
                            if (seekbarFocused) {
                                Modifier.border(1.5.dp, CarpinchoColors.AmberMiel, CircleShape)
                            } else {
                                Modifier
                            },
                        ),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth(frac)
                            .fillMaxHeight()
                            .background(CarpinchoColors.AmberMiel),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(posFmt, color = CarpinchoColors.TextSecondary, fontSize = 11.sp)
            Text(durFmt, color = CarpinchoColors.TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun RockolaNowPlayingPanel(
    uiState: RockolaUiState,
    track: RockolaTrackItem?,
    caratula: Bitmap?,
    cargandoCaratula: Boolean,
    onAlternarPausa: () -> Unit,
    onSiguiente: () -> Unit,
    onAnterior: () -> Unit,
    onAlternarDjBara: () -> Unit,
    onBuscarPosicion: (Double) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    CarpinchoHeroCard(modifier = modifier) {
        if (track == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Elegí una canción para reproducir en la TV", color = CarpinchoColors.TextSecondary)
            }
            return
        }

        // Carátula cuadrada / panorámica compacta arriba para dejar espacio a controles y letras
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(138.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(CarpinchoColors.BgGrouped)
                        .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(16.dp)),
            ) {
                Crossfade(targetState = caratula, animationSpec = tween(260), label = "rockolaCover") { bmp ->
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = track.tituloVisible,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .background(Brush.linearGradient(listOf(CarpinchoColors.BgGrouped, CarpinchoColors.BgCanvas))),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = CarpinchoColors.AmberMiel,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                }
                if (cargandoCaratula) {
                    CircularProgressIndicator(
                        color = CarpinchoColors.AmberMiel,
                        modifier =
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp)
                                .size(16.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CarpinchoPingPongText(
                    text = track.tituloVisible,
                    color = CarpinchoColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    centrarSiEntra = false,
                )
                Text(
                    text = track.artistaVisible,
                    color = CarpinchoColors.AmberMiel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (track.album.isNotBlank() && track.album != "Desconocido") {
                        CarpinchoBadgeChip(track.album, usarVerdeMate = true)
                    }
                    if (uiState.esLocalPlayer) {
                        CarpinchoBadgeChip("TV sincronizada", destacado = true, usarVerdeMate = true)
                    }
                    if (uiState.remoteState.djCarpinchoEnabled) {
                        CarpinchoBadgeChip("DJ Bara ON", destacado = true, usarVerdeMate = true)
                    }
                }
            }
        }

        // Progreso + Controles de reproducción sincronizados
        val dur = uiState.duracionActualSeg.takeIf { it > 0.0 } ?: (track.duration ?: 0.0)
        val pos = uiState.posicionActualSeg.coerceIn(0.0, dur.coerceAtLeast(1.0))
        val posFmt = MediaInspector.formatearDuracion((pos * 1000.0).toLong()) ?: "0:00"
        val durFmt = MediaInspector.formatearDuracion((dur * 1000.0).toLong()) ?: track.durationStr

        val seekbarFocus = remember { FocusRequester() }
        val playPauseFocus = remember { FocusRequester() }

        RockolaSeekBar(
            posSec = pos,
            durSec = dur,
            posFmt = posFmt,
            durFmt = durFmt,
            seekbarFocus = seekbarFocus,
            downFocus = playPauseFocus,
            onBuscarPosicion = onBuscarPosicion,
            onAlternarPausa = onAlternarPausa,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CarpinchoTvButton(
                onClick = onAnterior,
                contentPadding = PaddingValues(10.dp),
                modifier = Modifier.focusProperties { up = seekbarFocus },
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Anterior", modifier = Modifier.size(20.dp))
            }
            CarpinchoTvButton(
                onClick = onAlternarPausa,
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                modifier =
                    Modifier
                        .focusRequester(playPauseFocus)
                        .focusProperties { up = seekbarFocus },
            ) {
                Icon(
                    imageVector = if (uiState.remoteState.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = if (uiState.remoteState.paused) "Reanudar" else "Pausar",
                    modifier = Modifier.size(22.dp),
                )
            }
            CarpinchoTvButton(
                onClick = onSiguiente,
                contentPadding = PaddingValues(10.dp),
                modifier = Modifier.focusProperties { up = seekbarFocus },
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Siguiente", modifier = Modifier.size(20.dp))
            }
            CarpinchoTvButton(
                onClick = onAlternarDjBara,
                containerColor = if (uiState.remoteState.djCarpinchoEnabled) CarpinchoColors.MateGreenSoft else CarpinchoColors.BgGrouped,
                borderColor =
                    if (uiState.remoteState.djCarpinchoEnabled) {
                        CarpinchoColors.MateGreen.copy(
                            alpha = 0.6f,
                        )
                    } else {
                        CarpinchoColors.Hairline
                    },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = "DJ Bara",
                    tint = if (uiState.remoteState.djCarpinchoEnabled) CarpinchoColors.MateGreen else CarpinchoColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Letras sincronizadas (.lrc / .ass)
        RockolaLyricsCard(
            lineas = uiState.letrasActuales,
            indiceActivo = uiState.indiceLetraActiva,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f),
        )
    }
}

@Composable
internal fun RockolaLyricsCard(
    lineas: List<RockolaLrcLine>,
    indiceActivo: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(14.dp))
                .background(CarpinchoColors.BgCanvas.copy(alpha = 0.55f))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(14.dp))
                .padding(14.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (lineas.isEmpty()) {
            Text(
                text = "Sin letra sincronizada para este tema",
                color = CarpinchoColors.TextTertiary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        } else {
            val idxPrev = if (indiceActivo > 0) indiceActivo - 1 else -1
            val idxNext =
                if (indiceActivo in 0 until lineas.lastIndex) {
                    indiceActivo + 1
                } else if (indiceActivo < 0) {
                    0
                } else {
                    -1
                }

            if (idxPrev >= 0) {
                Text(
                    text = lineas[idxPrev].text,
                    color = CarpinchoColors.TextTertiary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
            }
            if (indiceActivo in lineas.indices) {
                Text(
                    text = lineas[indiceActivo].text,
                    color = CarpinchoColors.AmberMiel,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            if (idxNext in lineas.indices) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = lineas[idxNext].text,
                    color = CarpinchoColors.TextSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun RockolaCompactPlayerBar(
    uiState: RockolaUiState,
    track: RockolaTrackItem?,
    onAlternarPausa: () -> Unit,
    onSiguiente: () -> Unit,
    onAnterior: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CarpinchoColors.BgElevated)
                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track?.tituloVisible ?: "Reproduciendo",
                color = CarpinchoColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track?.artistaVisible ?: "",
                color = CarpinchoColors.TextSecondary,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        CarpinchoTvButton(onClick = onAnterior, contentPadding = PaddingValues(8.dp)) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        CarpinchoTvButton(
            onClick = onAlternarPausa,
            containerColor = CarpinchoColors.AmberMiel,
            contentColor = CarpinchoColors.BgCanvas,
            contentPadding = PaddingValues(8.dp),
        ) {
            Icon(
                imageVector = if (uiState.remoteState.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
        }
        CarpinchoTvButton(onClick = onSiguiente, contentPadding = PaddingValues(8.dp)) {
            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
        }
    }
}
