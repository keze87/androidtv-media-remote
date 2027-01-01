/**
 * DragonComponents.kt — Componentes visuales y tarjetas de Las Series del Dr@gón.
 */
package ar.carpincho.plaympv.feature.dragon

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.ui.CarpinchoBadgeChip
import ar.carpincho.plaympv.core.ui.CarpinchoCatalogCarousel
import ar.carpincho.plaympv.core.ui.CarpinchoHeroCard
import ar.carpincho.plaympv.core.ui.CarpinchoPingPongText
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvSurface
import ar.carpincho.plaympv.core.ui.theme.verticalFadingEdge
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun DragonActionsCapsule(
    enDetalleSerie: Boolean,
    mostrarBuscador: Boolean,
    hayFiltroActivo: Boolean,
    onVolverSeries: () -> Unit,
    onToggleBuscador: () -> Unit,
    onRecargar: () -> Unit,
    onAbrirAjustes: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (enDetalleSerie) {
            CarpinchoTvButton(
                onClick = onVolverSeries,
                containerColor = CarpinchoColors.BgGrouped,
                borderColor = CarpinchoColors.Hairline,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Series", fontSize = 12.sp)
            }
        }
        CarpinchoTvButton(
            onClick = onToggleBuscador,
            containerColor = if (mostrarBuscador || hayFiltroActivo) CarpinchoColors.AmberMielSoft else Color.Transparent,
            borderColor = if (hayFiltroActivo && !mostrarBuscador) CarpinchoColors.AmberMiel.copy(alpha = 0.45f) else Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.Search, contentDescription = "Buscar y filtrar", modifier = Modifier.size(16.dp))
        }
        CarpinchoTvButton(
            onClick = onRecargar,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Recargar", modifier = Modifier.size(16.dp))
        }
        CarpinchoTvButton(
            onClick = onAbrirAjustes,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = "Ajustes", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun DragonDownloadBanner(
    status: DragonDownloadStatus,
    onDetener: () -> Unit,
) {
    val pct = status.progressPct.coerceIn(0.0, 100.0)
    val descargado = MediaClassifier.formatearTamano(status.downloadedBytes)
    val total = MediaClassifier.formatearTamano(status.totalBytes)
    val vel = DragonUrlHelper.formatearVelocidad(status.downloadRate)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(CarpinchoColors.BgElevated, RoundedCornerShape(14.dp))
                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CarpinchoPingPongText(
                text = "⬇️ ${status.filename.ifBlank { status.title }} · ${pct.roundToInt()}%",
                color = CarpinchoColors.TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                centrarSiEntra = false,
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(CarpinchoColors.BgGrouped),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth((pct / 100.0).toFloat().coerceIn(0.02f, 1f))
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(CarpinchoColors.AmberMiel),
                )
            }
            CarpinchoPingPongText(
                text =
                    "$descargado / $total · $vel · ${status.numPeers} peers" +
                        if (status.fileReady) " · Listo para reproducir" else "",
                color = CarpinchoColors.TextSecondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Normal,
                centrarSiEntra = false,
            )
        }
        CarpinchoTvButton(
            onClick = onDetener,
            containerColor = CarpinchoColors.CoralDangerSoft,
            borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.5f),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.Stop, contentDescription = "Detener", modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text("Frenar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun DragonSeriesList(
    series: List<DragonTorrentItem>,
    ultimoMd5: String?,
    primerFocus: FocusRequester,
    onFocusSerie: (DragonTorrentItem) -> Unit,
    onClickSerie: (DragonTorrentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetIdx =
        remember(series, ultimoMd5) {
            series.indexOfFirst { it.md5 == ultimoMd5 }.takeIf { it >= 0 } ?: 0
        }
    val listState = rememberLazyListState()

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = modifier.verticalFadingEdge(listState),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp, start = 4.dp, end = 4.dp),
    ) {
        itemsIndexed(series, key = { _, it -> it.md5 }) { idx, serie ->
            val pct = serie.playbackPct.roundToInt().coerceIn(0, 100)
            CarpinchoTvSurface(
                onClick = { onClickSerie(serie) },
                shapeRadius = 14,
                scaleOnFocus = 1.015f,
                containerColor = CarpinchoColors.BgElevated.copy(alpha = 0.72f),
                focusedContainerColor = CarpinchoColors.BgFocusedRow,
                borderColor = CarpinchoColors.Hairline,
                focusedBorderColor = CarpinchoColors.AmberMiel,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (idx == targetIdx) Modifier.focusRequester(primerFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocusSerie(serie) },
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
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
                                    .background(CarpinchoColors.AmberMielSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = CarpinchoColors.AmberMiel,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            CarpinchoPingPongText(
                                text = serie.tituloVisible,
                                color = CarpinchoColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                centrarSiEntra = false,
                            )
                            val metaLinea =
                                buildList {
                                    serie.category?.takeIf { it.isNotBlank() }?.let { add(it) }
                                    add("${serie.descargadosCount}/${serie.numFiles} descargados")
                                    add(MediaClassifier.formatearTamano(serie.totalSize))
                                }.joinToString(" · ")
                            CarpinchoPingPongText(
                                text = metaLinea,
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                centrarSiEntra = false,
                            )
                        }
                        if (pct > 0) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "$pct%",
                                color = CarpinchoColors.AmberMiel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (pct > 0) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .background(CarpinchoColors.Hairline),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth((pct / 100f).coerceIn(0.02f, 1f))
                                        .height(3.dp)
                                        .background(CarpinchoColors.AmberMiel),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DragonEpisodesList(
    serie: DragonTorrentItem,
    subfolders: List<DragonFolderEntry>,
    episodios: List<DragonFileItem>,
    downloadStatus: DragonDownloadStatus?,
    scrollTargetFileIndex: Int?,
    primerFocus: FocusRequester,
    onEntrarSubcarpeta: (String) -> Unit,
    onConsumirScrollTarget: () -> Unit,
    onFocusEpisodio: (DragonFileItem) -> Unit,
    onClickEpisodio: (DragonFileItem) -> Unit,
    onLongClickEpisodio: (DragonFileItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val idxHistorial = episodios.indexOfFirst { it.index == serie.historyIndex }.takeIf { it >= 0 } ?: 0
    val listState = rememberLazyListState()
    val targetFocus = remember { FocusRequester() }

    LaunchedEffect(scrollTargetFileIndex, episodios) {
        val targetIdx = scrollTargetFileIndex ?: return@LaunchedEffect
        val posEp = episodios.indexOfFirst { it.index == targetIdx }
        if (posEp >= 0) {
            val lazyIdx = subfolders.size + posEp
            listState.animateScrollToItem(lazyIdx)
            runCatching { targetFocus.requestFocus() }
        }
        onConsumirScrollTarget()
    }

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = modifier.verticalFadingEdge(listState),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp, start = 4.dp, end = 4.dp),
    ) {
        itemsIndexed(subfolders, key = { _, it -> "folder_${serie.md5}_${it.name}" }) { idx, folder ->
            CarpinchoTvSurface(
                onClick = { onEntrarSubcarpeta(folder.name) },
                shapeRadius = 14,
                scaleOnFocus = 1.015f,
                containerColor = CarpinchoColors.BgElevated.copy(alpha = 0.78f),
                focusedContainerColor = CarpinchoColors.BgFocusedRow,
                borderColor = if (folder.hasActiveHistory) CarpinchoColors.AmberMiel.copy(alpha = 0.45f) else CarpinchoColors.Hairline,
                focusedBorderColor = CarpinchoColors.AmberMiel,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (idx == 0 && scrollTargetFileIndex == null) Modifier.focusRequester(primerFocus) else Modifier),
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
                                .background(CarpinchoColors.AmberMielSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        CarpinchoPingPongText(
                            text = folder.name,
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            centrarSiEntra = false,
                        )
                        Text(
                            text = "${folder.itemCount} elemento(s)",
                            color = CarpinchoColors.TextSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (folder.hasActiveHistory) {
                        CarpinchoBadgeChip("Actual", destacado = true)
                        Spacer(Modifier.width(8.dp))
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = CarpinchoColors.TextTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        itemsIndexed(episodios, key = { _, it -> "${serie.md5}_${it.index}" }) { idx, ep ->
            val descargandoEste =
                downloadStatus?.state == "downloading" &&
                    downloadStatus.md5 == serie.md5 &&
                    downloadStatus.filename == ep.filename
            val listo = ep.downloaded || (descargandoEste && downloadStatus.fileReady)
            val esUltimo = serie.historyIndex == ep.index
            val pct = if (esUltimo) serie.playbackPct.roundToInt().coerceIn(0, 100) else 0
            val esPrimerFocus = subfolders.isEmpty() && idx == idxHistorial && scrollTargetFileIndex == null
            val esTargetScroll = scrollTargetFileIndex == ep.index

            CarpinchoTvSurface(
                onClick = { onClickEpisodio(ep) },
                onLongClick = { onLongClickEpisodio(ep) },
                shapeRadius = 14,
                scaleOnFocus = 1.015f,
                containerColor = CarpinchoColors.BgElevated.copy(alpha = 0.72f),
                focusedContainerColor = CarpinchoColors.BgFocusedRow,
                borderColor = if (esUltimo) CarpinchoColors.AmberMiel.copy(alpha = 0.45f) else CarpinchoColors.Hairline,
                focusedBorderColor = CarpinchoColors.AmberMiel,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .then(if (esPrimerFocus) Modifier.focusRequester(primerFocus) else Modifier)
                        .then(if (esTargetScroll) Modifier.focusRequester(targetFocus) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocusEpisodio(ep) },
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
                                .background(if (listo) CarpinchoColors.MateGreenSoft else CarpinchoColors.BgGrouped),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (listo) Icons.Rounded.PlayArrow else Icons.Rounded.Download,
                            contentDescription = null,
                            tint = if (listo) CarpinchoColors.MateGreen else CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        CarpinchoPingPongText(
                            text = ep.filename,
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            centrarSiEntra = false,
                        )
                        val estadoTxt =
                            when {
                                descargandoEste && !listo -> "Descargando ${downloadStatus.progressPct.roundToInt()}%"
                                listo -> "Listo en Dufs · ${MediaClassifier.formatearTamano(ep.size)}"
                                else -> "Tocar para descargar · ${MediaClassifier.formatearTamano(ep.size)}"
                            }
                        CarpinchoPingPongText(
                            text = estadoTxt,
                            color = if (descargandoEste) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Normal,
                            centrarSiEntra = false,
                        )
                    }
                    if (pct > 0) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "$pct%",
                            color = CarpinchoColors.AmberMiel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DragonSeriesCarousel(
    series: List<DragonTorrentItem>,
    ultimoMd5: String?,
    cardWidthDp: Float,
    serieActivaMd5: String?,
    caratulaActiva: Bitmap?,
    cargandoCaratula: Boolean,
    onFocusSerie: (DragonTorrentItem) -> Unit,
    onClickSerie: (DragonTorrentItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetIdx =
        remember(series, ultimoMd5) {
            series.indexOfFirst { it.md5 == ultimoMd5 }.takeIf { it >= 0 } ?: 0
        }

    CarpinchoCatalogCarousel(
        items = series,
        key = { it.md5 },
        initialIndex = targetIdx,
        cardWidthDp = cardWidthDp,
        onActiveItemChanged = onFocusSerie,
        modifier = modifier,
    ) { serie, isDominant ->
        val pct = serie.playbackPct.roundToInt().coerceIn(0, 100)
        val caratulaCard = if (serie.md5 == serieActivaMd5) caratulaActiva else null
        CarpinchoTvSurface(
            onClick = { onClickSerie(serie) },
            shapeRadius = 18,
            scaleOnFocus = 1.015f,
            containerColor = CarpinchoColors.BgElevated.copy(alpha = if (isDominant) 0.86f else 0.62f),
            focusedContainerColor = CarpinchoColors.BgFocusedRow,
            borderColor = if (isDominant) CarpinchoColors.AmberMiel.copy(alpha = 0.65f) else CarpinchoColors.Hairline,
            focusedBorderColor = CarpinchoColors.AmberMiel,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(CarpinchoColors.BgCanvas)
                            .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(targetState = caratulaCard, animationSpec = tween(250), label = "dragonCarouselCover") { bmp ->
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = serie.tituloVisible,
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
                                    imageVector = Icons.Rounded.Movie,
                                    contentDescription = null,
                                    tint = CarpinchoColors.AmberMiel,
                                    modifier = Modifier.size(48.dp),
                                )
                            }
                        }
                    }
                    if (cargandoCaratula && serie.md5 == serieActivaMd5) {
                        CircularProgressIndicator(
                            color = CarpinchoColors.AmberMiel,
                            modifier =
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(10.dp)
                                    .size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                    if (pct > 0) {
                        Box(
                            modifier =
                                Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .background(CarpinchoColors.Hairline),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth((pct / 100f).coerceIn(0.02f, 1f))
                                        .height(4.dp)
                                        .background(CarpinchoColors.AmberMiel),
                            )
                        }
                    }
                }

                CarpinchoPingPongText(
                    text = serie.tituloVisible,
                    color = CarpinchoColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    centrarSiEntra = false,
                )

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    serie.category?.takeIf { it.isNotBlank() }?.let { CarpinchoBadgeChip(it, destacado = true) }
                    CarpinchoBadgeChip("${serie.descargadosCount}/${serie.numFiles}")
                    CarpinchoBadgeChip(MediaClassifier.formatearTamano(serie.totalSize))
                    if (pct > 0) CarpinchoBadgeChip("$pct%", destacado = true)
                }
            }
        }
    }
}

@Composable
internal fun DragonHeroPanel(
    serie: DragonTorrentItem?,
    caratula: Bitmap?,
    cargandoCaratula: Boolean,
    modifier: Modifier = Modifier,
    esAlturaCompacta: Boolean = false,
) {
    val alturaCaratula = if (esAlturaCompacta) 136.dp else 260.dp
    val scrollPreview = rememberScrollState()
    val scope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    var previewEnFoco by remember { mutableStateOf(false) }
    val pasoScrollPx = with(density) { 144.dp.toPx() }
    CarpinchoHeroCard(
        modifier =
            modifier
                .padding(top = 4.dp)
                .then(
                    if (previewEnFoco) {
                        Modifier.border(1.5.dp, CarpinchoColors.AmberMiel, RoundedCornerShape(20.dp))
                    } else {
                        Modifier
                    },
                ).onFocusChanged { previewEnFoco = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key) {
                        Key.DirectionUp -> {
                            if (!scrollPreview.canScrollBackward) return@onPreviewKeyEvent false
                            scope.launch { scrollPreview.animateScrollBy(-pasoScrollPx) }
                            true
                        }
                        Key.DirectionDown -> {
                            if (!scrollPreview.canScrollForward) return@onPreviewKeyEvent false
                            scope.launch { scrollPreview.animateScrollBy(pasoScrollPx) }
                            true
                        }
                        else -> false
                    }
                }.focusable(),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollPreview),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (serie == null) {
                Box(
                    modifier =
                        Modifier
                            .height(alturaCaratula)
                            .aspectRatio(2f / 3f)
                            .align(Alignment.CenterHorizontally)
                            .clip(RoundedCornerShape(18.dp))
                            .background(CarpinchoColors.BgElevated)
                            .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Seleccioná una serie", color = CarpinchoColors.TextSecondary, fontSize = 14.sp)
                }
                return@Column
            }

            Box(
                modifier =
                    Modifier
                        .height(alturaCaratula)
                        .aspectRatio(2f / 3f)
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CarpinchoColors.BgElevated)
                        .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(targetState = caratula, animationSpec = tween(250), label = "dragonCover") { bmp ->
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = serie.tituloVisible,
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
                                imageVector = Icons.Rounded.Movie,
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
                                .padding(12.dp)
                                .size(18.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }

            CarpinchoPingPongText(
                text = serie.tituloVisible,
                color = CarpinchoColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                centrarSiEntra = false,
            )

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                serie.category?.takeIf { it.isNotBlank() }?.let { CarpinchoBadgeChip(it, destacado = true) }
                CarpinchoBadgeChip("${serie.descargadosCount}/${serie.numFiles} descargados")
                CarpinchoBadgeChip(MediaClassifier.formatearTamano(serie.totalSize))
                if (serie.playbackTime >= 5.0 && serie.duration > 0.0) {
                    val tPos = MediaInspector.formatearDuracion((serie.playbackTime * 1000.0).toLong()) ?: "00:00"
                    CarpinchoBadgeChip("Visto $tPos", destacado = true)
                }
            }

            serie.lastFilename?.takeIf { it.isNotBlank() }?.let { ultimo ->
                CarpinchoPingPongText(
                    text = "Último: $ultimo",
                    color = CarpinchoColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    centrarSiEntra = false,
                )
            }

            serie.notes.takeIf { it.isNotBlank() }?.let { notas ->
                Text(
                    text = notas,
                    color = CarpinchoColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
