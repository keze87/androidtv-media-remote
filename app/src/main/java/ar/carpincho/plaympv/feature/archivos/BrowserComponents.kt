/**
 * BrowserComponents.kt — Breadcrumbs, lista y panel lateral del navegador de archivos.
 */
package ar.carpincho.plaympv.feature.archivos

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.Breadcrumb
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.MediaTechInfo
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.ui.CarpinchoBadgeChip
import ar.carpincho.plaympv.core.ui.CarpinchoHeroCard
import ar.carpincho.plaympv.core.ui.CarpinchoPingPongText
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvSurface
import ar.carpincho.plaympv.core.ui.theme.verticalFadingEdge
import java.util.Locale

@Composable
internal fun BreadcrumbsBar(
    uiState: AppUiState,
    barraDireccionesFocus: FocusRequester,
    onBreadcrumb: (Breadcrumb) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (uiState.credsActivas != null) {
            Box(
                modifier =
                    Modifier
                        .size(28.dp)
                        .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                        .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Autenticado",
                    tint = CarpinchoColors.AmberMiel,
                    modifier = Modifier.size(14.dp),
                )
            }
            Spacer(Modifier.width(4.dp))
        }

        uiState.breadcrumbs.forEachIndexed { idx, crumb ->
            if (idx > 0) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = CarpinchoColors.TextTertiary,
                    modifier = Modifier.size(16.dp),
                )
            }
            val esActual = idx == uiState.breadcrumbs.lastIndex
            CarpinchoTvButton(
                onClick = { onBreadcrumb(crumb) },
                containerColor = if (esActual) CarpinchoColors.BgGrouped else Color.Transparent,
                borderColor = if (esActual) CarpinchoColors.HairlineStrong else Color.Transparent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = if (esActual) Modifier.focusRequester(barraDireccionesFocus) else Modifier,
            ) {
                Text(
                    text = crumb.etiqueta,
                    fontSize = 13.sp,
                    fontWeight = if (esActual) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun BrowserActionsCapsule(
    uiState: AppUiState,
    mostrarBuscador: Boolean,
    hayFiltroActivo: Boolean,
    mostrarControlesPlayback: Boolean = uiState.reproduciblesCount > 1,
    onToggleBuscador: () -> Unit,
    onAbrirSeguirViendo: () -> Unit,
    onSorprendeme: () -> Unit,
    onAlternarAutoplay: () -> Unit,
    onAlternarShuffle: () -> Unit,
    onRecargar: () -> Unit,
    onAbrirAjustes: () -> Unit,
) {
    val autoplayActivo = uiState.playerSettings.autoplayEnabled
    val shuffleActivo = uiState.playerSettings.shuffleEnabled

    Row(
        modifier =
            Modifier
                .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                .padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (uiState.continuarViendo.isNotEmpty()) {
            CarpinchoTvButton(
                onClick = onAbrirSeguirViendo,
                containerColor = CarpinchoColors.MateGreenSoft,
                borderColor = CarpinchoColors.MateGreen.copy(alpha = 0.55f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Seguir (${uiState.continuarViendo.size})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        if (uiState.reproduciblesCount > 1) {
            CarpinchoTvButton(
                onClick = onSorprendeme,
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                focusedContainerColor = CarpinchoColors.TextPrimary,
                focusedContentColor = CarpinchoColors.BgCanvas,
                borderColor = Color.Transparent,
                contentPadding = PaddingValues(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Icon(Icons.Rounded.Casino, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Al azar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            if (mostrarControlesPlayback) {
                CarpinchoTvButton(
                    onClick = onAlternarAutoplay,
                    containerColor = if (autoplayActivo) CarpinchoColors.MateGreenSoft else Color.Transparent,
                    borderColor = if (autoplayActivo) CarpinchoColors.MateGreen.copy(alpha = 0.55f) else Color.Transparent,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.PlaylistPlay,
                        contentDescription = if (autoplayActivo) "Autoplay activado" else "Autoplay desactivado",
                        modifier = Modifier.size(16.dp),
                    )
                }

                CarpinchoTvButton(
                    onClick = onAlternarShuffle,
                    containerColor = if (shuffleActivo) CarpinchoColors.AmberMielSoft else Color.Transparent,
                    borderColor = if (shuffleActivo) CarpinchoColors.AmberMiel.copy(alpha = 0.55f) else Color.Transparent,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = if (shuffleActivo) "Aleatorio activado" else "Aleatorio desactivado",
                        modifier = Modifier.size(15.dp),
                    )
                }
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
            Icon(Icons.Rounded.Tune, contentDescription = "Ajustes de reproductor", modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun BrowserItemsList(
    items: List<BrowserItem>,
    ultimoItemFocoUrl: String?,
    progresos: Map<String, VideoProgress>,
    cargando: Boolean,
    hayFiltroActivo: Boolean,
    primerFocus: FocusRequester,
    onLimpiarFiltros: () -> Unit,
    onFocoBarraDirecciones: () -> Unit,
    onFocusItem: (BrowserItem) -> Unit,
    onClickItem: (BrowserItem) -> Unit,
    onLongClickItem: (BrowserItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetIndex =
        remember(items, ultimoItemFocoUrl) {
            items.indexOfFirst { it.url == ultimoItemFocoUrl }.takeIf { it >= 0 } ?: 0
        }

    Box(modifier = modifier) {
        if (cargando && items.isEmpty()) {
            CircularProgressIndicator(
                color = CarpinchoColors.AmberMiel,
                modifier = Modifier.align(Alignment.Center),
            )
        } else if (items.isEmpty()) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text =
                        if (hayFiltroActivo) {
                            "No encontré coincidencias con el filtro actual"
                        } else {
                            "Carpeta vacía o sin archivos multimedia compatibles"
                        },
                    color = CarpinchoColors.TextSecondary,
                    fontSize = 15.sp,
                )
                if (hayFiltroActivo) {
                    CarpinchoTvButton(onClick = onLimpiarFiltros) {
                        Text("Limpiar filtros", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else {
            val listState = rememberLazyListState()
            LazyColumn(
                state = listState,
                flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalFadingEdge(listState)
                        .onPreviewKeyEvent { event ->
                            if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionLeft) {
                                onFocoBarraDirecciones()
                                true
                            } else {
                                false
                            }
                        },
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 10.dp, bottom = 16.dp, start = 6.dp, end = 6.dp),
            ) {
                itemsIndexed(items, key = { _, it -> it.url }) { idx, item ->
                    val esReproducible = item.tipo == MediaKind.VIDEO || item.tipo == MediaKind.AUDIO
                    val estaSeleccionado = item.url == ultimoItemFocoUrl
                    CarpinchoTvSurface(
                        onClick = { onClickItem(item) },
                        onLongClick =
                            if (esReproducible) {
                                { onLongClickItem(item) }
                            } else {
                                null
                            },
                        shapeRadius = 14,
                        scaleOnFocus = 1.015f,
                        containerColor =
                            if (estaSeleccionado) {
                                CarpinchoColors.AmberMielSoft.copy(alpha = 0.35f)
                            } else {
                                CarpinchoColors.BgElevated.copy(alpha = 0.72f)
                            },
                        focusedContainerColor = CarpinchoColors.BgFocusedRow,
                        borderColor =
                            if (estaSeleccionado) {
                                CarpinchoColors.AmberMiel.copy(alpha = 0.65f)
                            } else {
                                CarpinchoColors.Hairline
                            },
                        focusedBorderColor = CarpinchoColors.AmberMiel,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .then(if (idx == targetIndex) Modifier.focusRequester(primerFocus) else Modifier)
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) {
                                        onFocusItem(item)
                                    }
                                },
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
                                            .background(fondoIconoPara(item.tipo)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = iconoPara(item.tipo),
                                        contentDescription = null,
                                        tint = colorIconoPara(item.tipo),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                CarpinchoPingPongText(
                                    text = item.nombre,
                                    color = CarpinchoColors.TextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = if (item.tipo == MediaKind.DIRECTORY) FontWeight.Medium else FontWeight.Normal,
                                    centrarSiEntra = false,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = item.tamanoFormateado,
                                    color = CarpinchoColors.TextSecondary,
                                    fontSize = 12.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }
                            val prog = progresos[UrlAuthHelper.despojarAuthUrl(item.url).urlLimpia]
                            if (prog != null && prog.durSeg > 0L) {
                                val pct = (prog.posSeg.toFloat() / prog.durSeg.toFloat()).coerceIn(0f, 1f)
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
                                                .fillMaxWidth(pct)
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
    }
}

@Composable
internal fun HeroPreviewPanel(
    item: BrowserItem?,
    rutaRelativa: String,
    thumbnail: Bitmap?,
    techInfo: MediaTechInfo?,
    progreso: VideoProgress?,
    cargandoThumbnail: Boolean,
    modifier: Modifier = Modifier,
) {
    CarpinchoHeroCard(
        modifier = modifier.padding(top = 4.dp),
    ) {
        if (item == null) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CarpinchoColors.BgElevated)
                        .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("Seleccioná un ítem para ver los detalles", color = CarpinchoColors.TextSecondary, fontSize = 14.sp)
            }
            return
        }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(CarpinchoColors.BgElevated)
                    .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(
                targetState = thumbnail,
                animationSpec = tween(durationMillis = 300),
                label = "heroThumb",
            ) { bmp ->
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.nombre,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors =
                                            listOf(
                                                CarpinchoColors.BgGrouped,
                                                CarpinchoColors.BgCanvas,
                                            ),
                                    ),
                                ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(76.dp)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(fondoIconoPara(item.tipo)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = iconoPara(item.tipo),
                                contentDescription = null,
                                tint = colorIconoPara(item.tipo),
                                modifier = Modifier.size(40.dp),
                            )
                        }
                    }
                }
            }

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, CarpinchoColors.BgCanvas.copy(alpha = 0.72f)),
                            ),
                        ),
            )

            if (cargandoThumbnail) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(12.dp)
                            .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                            .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                            .padding(7.dp),
                ) {
                    CircularProgressIndicator(
                        color = CarpinchoColors.AmberMiel,
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                    )
                }
            }
        }

        val tituloMetadata = techInfo?.title?.takeIf { it.isNotBlank() }
        val tituloMostrar = tituloMetadata ?: item.nombre

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = tituloMostrar,
                color = CarpinchoColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 25.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            val ext =
                remember(item.nombre, item.tipo) {
                    if (item.tipo == MediaKind.DIRECTORY) {
                        "CARPETA"
                    } else {
                        item.nombre
                            .substringAfterLast('.', "")
                            .uppercase(Locale.ROOT)
                            .ifEmpty { "MEDIA" }
                    }
                }

            val chipsTecnicos = remember(techInfo) { techInfo?.chipsResumen().orEmpty() }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CarpinchoBadgeChip(ext, destacado = true)
                CarpinchoBadgeChip(item.tamanoFormateado)
                if (item.fechaFormateada != "-") {
                    CarpinchoBadgeChip(item.fechaFormateada)
                }
                if (progreso != null && progreso.durSeg > 0L) {
                    val tPos = MediaInspector.formatearDuracion(progreso.posSeg * 1000L) ?: "00:00"
                    CarpinchoBadgeChip("Visto $tPos", destacado = true)
                }
                chipsTecnicos.forEach { chip ->
                    CarpinchoBadgeChip(chip)
                }
            }

            if (tituloMetadata != null && tituloMetadata != item.nombre) {
                CarpinchoPingPongText(
                    text = item.nombre,
                    color = CarpinchoColors.TextTertiary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    centrarSiEntra = false,
                )
            }

            Text(
                text = rutaRelativa,
                color = CarpinchoColors.TextTertiary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        }
    }
}

internal fun iconoPara(tipo: MediaKind) =
    when (tipo) {
        MediaKind.DIRECTORY -> Icons.Rounded.Folder
        MediaKind.VIDEO -> Icons.Rounded.Movie
        MediaKind.AUDIO -> Icons.Rounded.MusicNote
        MediaKind.IMAGE -> Icons.Rounded.Image
    }

internal fun colorIconoPara(tipo: MediaKind): Color =
    when (tipo) {
        MediaKind.DIRECTORY -> CarpinchoColors.MateGreen
        MediaKind.VIDEO -> CarpinchoColors.AmberMiel
        MediaKind.AUDIO -> CarpinchoColors.AudioSlate
        MediaKind.IMAGE -> CarpinchoColors.ImageRose
    }

internal fun fondoIconoPara(tipo: MediaKind): Color =
    when (tipo) {
        MediaKind.DIRECTORY -> CarpinchoColors.MateGreenSoft
        MediaKind.VIDEO -> CarpinchoColors.AmberMielSoft
        MediaKind.AUDIO -> CarpinchoColors.AudioSlateSoft
        MediaKind.IMAGE -> CarpinchoColors.ImageRoseSoft
    }
