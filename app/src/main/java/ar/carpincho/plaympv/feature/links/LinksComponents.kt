/**
 * LinksComponents.kt — Lista, cápsula de acciones y panel lateral de Los Links del Carpincho.
 */
package ar.carpincho.plaympv.feature.links

import android.graphics.Bitmap
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Casino
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.ui.CarpinchoBadgeChip
import ar.carpincho.plaympv.core.ui.CarpinchoCatalogCarousel
import ar.carpincho.plaympv.core.ui.CarpinchoHeroCard
import ar.carpincho.plaympv.core.ui.CarpinchoPingPongText
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvSurface
import ar.carpincho.plaympv.core.ui.theme.verticalFadingEdge

@Composable
internal fun LinksActionsCapsule(
    uiState: LinksUiState,
    playerSettings: PlayerSettings,
    mostrarBuscador: Boolean,
    hayFiltroActivo: Boolean,
    mostrarControlesPlayback: Boolean = uiState.reproduciblesCount > 1,
    esAndroidTv: Boolean = false,
    onElegirAlAzar: () -> Unit,
    onAlternarAutoplay: () -> Unit,
    onAlternarShuffle: () -> Unit,
    onToggleBuscador: () -> Unit,
    onAbrirCookiesYouTube: () -> Unit,
    onAlternarAbrirYouTubeEnApp: () -> Unit = {},
    onRecargar: () -> Unit,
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
        if (uiState.reproduciblesCount > 1) {
            CarpinchoTvButton(
                onClick = onElegirAlAzar,
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                borderColor = Color.Transparent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Icon(Icons.Rounded.Casino, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text("Al azar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
            if (mostrarControlesPlayback) {
                CarpinchoTvButton(
                    onClick = onAlternarAutoplay,
                    containerColor = if (playerSettings.autoplayEnabled) CarpinchoColors.MateGreenSoft else Color.Transparent,
                    borderColor = if (playerSettings.autoplayEnabled) CarpinchoColors.MateGreen.copy(alpha = 0.55f) else Color.Transparent,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = "Autoplay", modifier = Modifier.size(16.dp))
                }
                CarpinchoTvButton(
                    onClick = onAlternarShuffle,
                    containerColor = if (playerSettings.shuffleEnabled) CarpinchoColors.AmberMielSoft else Color.Transparent,
                    borderColor = if (playerSettings.shuffleEnabled) CarpinchoColors.AmberMiel.copy(alpha = 0.55f) else Color.Transparent,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = "Aleatorio", modifier = Modifier.size(15.dp))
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

        if (!esAndroidTv) {
            val enAppExterna = playerSettings.openYouTubeInApp
            CarpinchoTvButton(
                onClick = onAlternarAbrirYouTubeEnApp,
                containerColor = if (enAppExterna) CarpinchoColors.AmberMielSoft else Color.Transparent,
                borderColor = if (enAppExterna) CarpinchoColors.AmberMiel.copy(alpha = 0.55f) else Color.Transparent,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(5.dp))
                Text(if (enAppExterna) "App YT" else "Visor YT", fontSize = 12.sp)
            }
        }

        CarpinchoTvButton(
            onClick = onAbrirCookiesYouTube,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
            Text("Cuenta YT", fontSize = 12.sp)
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
internal fun LinksList(
    items: List<LinkItem>,
    progresos: Map<String, LinkProgress>,
    ultimoKey: String?,
    primerFocus: FocusRequester,
    onFocusItem: (LinkItem) -> Unit,
    onClickItem: (LinkItem) -> Unit,
    onLongClickItem: (LinkItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetIdx =
        remember(items, ultimoKey) {
            items.indexOfFirst { YouTubeEmbedHelper.itemKeyPara(it) == ultimoKey }.takeIf { it >= 0 } ?: 0
        }
    val listState = rememberLazyListState()

    LaunchedEffect(targetIdx, items.size) {
        if (items.isNotEmpty() && targetIdx in items.indices) {
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
            if (!visible) {
                listState.scrollToItem(targetIdx)
            }
        }
    }

    LazyColumn(
        state = listState,
        flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
        modifier = modifier.verticalFadingEdge(listState),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp, start = 4.dp, end = 4.dp),
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { idx, item ->
            val key = YouTubeEmbedHelper.itemKeyPara(item)
            val prog = progresos[key]
            val icono =
                when {
                    item.isShort -> Icons.Rounded.Bolt
                    item.isYouTube -> Icons.Rounded.PlayCircle
                    else -> Icons.Rounded.Link
                }
            val colorIcono =
                when {
                    item.isShort -> CarpinchoColors.ImageRose
                    item.isYouTube -> CarpinchoColors.AmberMiel
                    else -> CarpinchoColors.AudioSlate
                }

            CarpinchoTvSurface(
                onClick = { onClickItem(item) },
                onLongClick = { onLongClickItem(item) },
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
                        .onFocusChanged { if (it.isFocused) onFocusItem(item) },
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
                                    .background(colorIcono.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(icono, contentDescription = null, tint = colorIcono, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            CarpinchoPingPongText(
                                text = item.tituloVisible,
                                color = CarpinchoColors.TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                centrarSiEntra = false,
                            )
                            item.author?.takeIf { it.isNotBlank() }?.let { canal ->
                                Text(
                                    text = canal,
                                    color = CarpinchoColors.TextSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (prog != null && prog.percent > 0) {
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = if (prog.completed) "Visto" else "${prog.percent}%",
                                color = if (prog.completed) CarpinchoColors.MateGreen else CarpinchoColors.AmberMiel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (prog != null && prog.percent > 0) {
                        val frac = (prog.percent / 100f).coerceIn(0f, 1f)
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
                                        .fillMaxWidth(frac)
                                        .height(3.dp)
                                        .background(if (prog.completed) CarpinchoColors.MateGreen else CarpinchoColors.AmberMiel),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinksCarousel(
    items: List<LinkItem>,
    progresos: Map<String, LinkProgress>,
    ultimoKey: String?,
    cardWidthDp: Float,
    itemActivoKey: String?,
    thumbnailActivo: Bitmap?,
    cargandoThumb: Boolean,
    onFocusItem: (LinkItem) -> Unit,
    onClickItem: (LinkItem) -> Unit,
    onLongClickItem: (LinkItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetIdx =
        remember(items, ultimoKey) {
            items.indexOfFirst { YouTubeEmbedHelper.itemKeyPara(it) == ultimoKey }.takeIf { it >= 0 } ?: 0
        }

    CarpinchoCatalogCarousel(
        items = items,
        key = { it.id },
        initialIndex = targetIdx,
        cardWidthDp = cardWidthDp,
        onActiveItemChanged = onFocusItem,
        modifier = modifier,
    ) { item, isDominant ->
        val itemKey = YouTubeEmbedHelper.itemKeyPara(item)
        val prog = progresos[itemKey]
        val thumbCard = if (itemKey == itemActivoKey) thumbnailActivo else null
        val tipoEtiqueta =
            when {
                item.isShort -> "SHORT"
                item.isPlaylist -> "PLAYLIST"
                item.isYouTube -> "YOUTUBE"
                else -> "WEB"
            }

        CarpinchoTvSurface(
            onClick = { onClickItem(item) },
            onLongClick = { onLongClickItem(item) },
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
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(CarpinchoColors.BgCanvas)
                            .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Crossfade(targetState = thumbCard, animationSpec = tween(250), label = "linkCarouselThumb") { bmp ->
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = item.tituloVisible,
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
                                    imageVector =
                                        when {
                                            item.isShort -> Icons.Rounded.Bolt
                                            item.isYouTube -> Icons.Rounded.PlayCircle
                                            else -> Icons.Rounded.Link
                                        },
                                    contentDescription = null,
                                    tint = CarpinchoColors.AmberMiel,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                        }
                    }
                    if (cargandoThumb && itemKey == itemActivoKey) {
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
                    if (prog != null && prog.percent > 0) {
                        val frac = (prog.percent / 100f).coerceIn(0f, 1f)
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
                                        .fillMaxWidth(frac)
                                        .height(4.dp)
                                        .background(if (prog.completed) CarpinchoColors.MateGreen else CarpinchoColors.AmberMiel),
                            )
                        }
                    }
                }

                Text(
                    text = item.tituloVisible,
                    color = CarpinchoColors.TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CarpinchoBadgeChip(tipoEtiqueta, destacado = true)
                    item.author?.takeIf { it.isNotBlank() }?.let { CarpinchoBadgeChip(it) }
                    if (prog != null && prog.percent > 0) {
                        CarpinchoBadgeChip(
                            if (prog.completed) "Visto" else "${prog.percent}%",
                            destacado = true,
                        )
                    }
                }

                item.description?.takeIf { it.isNotBlank() }?.let { desc ->
                    Text(
                        text = desc,
                        color = CarpinchoColors.TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun LinksHeroPanel(
    item: LinkItem?,
    progreso: LinkProgress?,
    thumbnail: Bitmap?,
    cargandoThumb: Boolean,
    modifier: Modifier = Modifier,
    esAlturaCompacta: Boolean = false,
) {
    val ratioThumb = if (esAlturaCompacta) 21f / 9f else 16f / 9f
    CarpinchoHeroCard(
        modifier = modifier.padding(top = 4.dp),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (item == null) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratioThumb)
                            .clip(RoundedCornerShape(18.dp))
                            .background(CarpinchoColors.BgElevated)
                            .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Seleccioná un enlace", color = CarpinchoColors.TextSecondary, fontSize = 14.sp)
                }
                return@Column
            }

            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratioThumb)
                        .clip(RoundedCornerShape(18.dp))
                        .background(CarpinchoColors.BgElevated)
                        .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Crossfade(targetState = thumbnail, animationSpec = tween(250), label = "linkThumb") { bmp ->
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = item.tituloVisible,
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
                                imageVector = if (item.isYouTube) Icons.Rounded.PlayCircle else Icons.Rounded.Link,
                                contentDescription = null,
                                tint = CarpinchoColors.AmberMiel,
                                modifier = Modifier.size(44.dp),
                            )
                        }
                    }
                }
                if (cargandoThumb) {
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

            Text(
                text = item.tituloVisible,
                color = CarpinchoColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )

            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val tipoEtiqueta =
                    when {
                        item.isShort -> "SHORT"
                        item.isPlaylist -> "PLAYLIST"
                        item.isYouTube -> "YOUTUBE"
                        else -> "WEB"
                    }
                CarpinchoBadgeChip(tipoEtiqueta, destacado = true)
                if (item.isHidden) CarpinchoBadgeChip("Oculto")
                item.author?.takeIf { it.isNotBlank() }?.let { CarpinchoBadgeChip(it) }
                if (progreso != null && progreso.currentSec >= 5.0 && progreso.durationSec > 0.0) {
                    val tPos = MediaInspector.formatearDuracion((progreso.currentSec * 1000.0).toLong()) ?: "00:00"
                    CarpinchoBadgeChip("Visto $tPos", destacado = true)
                }
                item.publishedAt?.takeIf { it.length >= 10 }?.let { CarpinchoBadgeChip(it.take(10)) }
            }

            item.description?.takeIf { it.isNotBlank() }?.let { desc ->
                Text(
                    text = desc,
                    color = CarpinchoColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
