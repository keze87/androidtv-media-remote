/**
 * LinksScreen.kt — Pestaña separada para explorar y reproducir Los Links del Carpincho.
 *
 * Conserva la identidad visual Apple TV + La Rockola del Carpincho (`CarpinchoAmbientBackground`,
 * split-view en TV y lista adaptativa en móvil), permitiendo cambiar a la pestaña Dufs,
 * filtrar por tipo y búsqueda sin tildes, iniciar sesión en YouTube para cookies del embed,
 * y reproducir con progreso y autoplay/shuffle.
 *
 * Uso: renderizada desde `MainActivity` cuando `tabActiva == AppTab.LINKS`.
 */
package ar.carpincho.plaympv.feature.links

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.ui.AppSection
import ar.carpincho.plaympv.core.ui.CarpinchoFilterChip
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.CarpinchoSearchField
import ar.carpincho.plaympv.core.ui.CarpinchoStatusBanner
import ar.carpincho.plaympv.core.ui.CarpinchoTopBar
import ar.carpincho.plaympv.core.ui.CarpinchoViewControlsBar
import ar.carpincho.plaympv.core.ui.SortMenuDialog
import ar.carpincho.plaympv.core.ui.theme.CarpinchoAmbientBackground
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import kotlinx.coroutines.delay

@Composable
fun LinksScreen(
    uiState: LinksUiState,
    playerSettings: PlayerSettings,
    thumbnailManager: ThumbnailManager,
    urlImagenProvider: (LinkItem) -> String?,
    onVolverDufs: () -> Unit,
    onAbrirDragon: () -> Unit,
    onAbrirRockola: () -> Unit = {},
    onVolverServidores: () -> Unit,
    onVolverSeleccionServicio: () -> Unit = onVolverServidores,
    onReintentarConexion: () -> Unit,
    onRecargar: () -> Unit,
    onReproducirLink: (LinkItem, Boolean) -> Unit,
    onLongClickLink: (LinkItem) -> Unit,
    onAbrirCookiesYouTube: () -> Unit,
    onSeleccionarOrden: (LinksSortMode) -> Unit,
    onAlternarAutoplay: () -> Unit,
    onAlternarShuffle: () -> Unit,
    onActualizarFiltro: (String) -> Unit,
    onActualizarFiltroTipo: (LinksFilter) -> Unit,
    onLimpiarFiltros: () -> Unit,
    onFocoItem: (String) -> Unit,
    onLimpiarInfoMensaje: () -> Unit,
    onElegirAlAzar: () -> Unit,
    onNavegarAtras: () -> Boolean,
    esAndroidTv: Boolean = false,
    onAlternarAbrirYouTubeEnApp: () -> Unit = {},
    seccionesDisponibles: Set<AppSection> = AppSection.entries.toSet(),
) {
    var mostrarBuscador by remember { mutableStateOf(false) }
    var mostrarMenuOrden by remember { mutableStateOf(false) }
    val listaFocus = remember { FocusRequester() }
    val buscadorFocus = remember { FocusRequester() }
    val items = uiState.linksFiltrados
    val hayFiltroActivo = uiState.filtroQuery.isNotBlank() || uiState.filtroTipo != LinksFilter.ALL

    val itemEnfocado =
        remember(items, uiState.ultimoItemFocoKey) {
            items.firstOrNull { YouTubeEmbedHelper.itemKeyPara(it) == uiState.ultimoItemFocoKey }
                ?: items.firstOrNull()
        }

    BackHandler {
        if (mostrarBuscador && uiState.filtroQuery.isEmpty()) {
            mostrarBuscador = false
        } else if (!onNavegarAtras()) {
            onVolverSeleccionServicio()
        }
    }

    LaunchedEffect(uiState.infoMensaje) {
        if (uiState.infoMensaje != null) {
            delay(3500L)
            onLimpiarInfoMensaje()
        }
    }

    LaunchedEffect(uiState.apiBaseUrl, items.isNotEmpty(), items.size, uiState.deleteConfirmLink) {
        if (items.isNotEmpty() && !mostrarBuscador && uiState.deleteConfirmLink == null) {
            androidx.compose.runtime.withFrameNanos { }
            runCatching { listaFocus.requestFocus() }
        }
    }

    LaunchedEffect(mostrarBuscador) {
        if (mostrarBuscador) {
            runCatching { buscadorFocus.requestFocus() }
        }
    }

    var thumbnailBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cargandoThumb by remember { mutableStateOf(false) }

    LaunchedEffect(itemEnfocado?.id, itemEnfocado?.updatedAt) {
        thumbnailBitmap = null
        val target =
            itemEnfocado ?: run {
                cargandoThumb = false
                return@LaunchedEffect
            }
        val thumbUrl =
            urlImagenProvider(target)?.takeIf { it.isNotBlank() }
                ?: YouTubeEmbedHelper.urlThumbnailFallback(target)
        if (thumbUrl.isNullOrBlank()) {
            cargandoThumb = false
            return@LaunchedEffect
        }
        cargandoThumb = true
        val versionKey = target.updatedAt ?: target.id.toString()
        val principal =
            thumbnailManager.obtenerImagenUrl(
                url = thumbUrl,
                versionKey = versionKey,
            )
        val fallbackUrl = if (principal == null) YouTubeEmbedHelper.urlThumbnailFallback(target) else null
        thumbnailBitmap =
            principal ?: fallbackUrl?.takeIf { it != thumbUrl }?.let { fb ->
                thumbnailManager.obtenerImagenUrl(
                    url = fb,
                    versionKey = versionKey,
                )
            }
        cargandoThumb = false
    }

    CarpinchoAmbientBackground(ambientBitmap = thumbnailBitmap) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val esPantallaAncha = maxWidth >= 700.dp
            val esAlturaCompacta = CarpinchoNavHelper.esAlturaCompacta(maxHeight.value)
            val anchoTarjetaCarrusel = CarpinchoNavHelper.anchoTarjetaCarruselDp(maxWidth.value)
            val mostrarControlesPlayback =
                CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(
                    maxWidthDp = maxWidth.value,
                    reproduciblesCount = uiState.reproduciblesCount,
                )

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (esPantallaAncha) 30.dp else 16.dp,
                            vertical =
                                when {
                                    esAlturaCompacta -> 6.dp
                                    esPantallaAncha -> 20.dp
                                    else -> 12.dp
                                },
                        ),
            ) {
                CarpinchoTopBar(
                    esPantallaAncha = esPantallaAncha,
                    seccionActiva = AppSection.LINKS,
                    serverAlias = uiState.serverAlias,
                    onSeleccionarArchivos = onVolverDufs,
                    onSeleccionarDragon = onAbrirDragon,
                    onSeleccionarLinks = {},
                    onSeleccionarRockola = onAbrirRockola,
                    onVolverServidores = onVolverServidores,
                    seccionesDisponibles = seccionesDisponibles,
                ) {
                    LinksActionsCapsule(
                        uiState = uiState,
                        playerSettings = playerSettings,
                        mostrarBuscador = mostrarBuscador,
                        hayFiltroActivo = hayFiltroActivo,
                        mostrarControlesPlayback = mostrarControlesPlayback,
                        esAndroidTv = esAndroidTv,
                        onElegirAlAzar = onElegirAlAzar,
                        onAlternarAutoplay = onAlternarAutoplay,
                        onAlternarShuffle = onAlternarShuffle,
                        onToggleBuscador = {
                            mostrarBuscador = !mostrarBuscador
                        },
                        onAbrirCookiesYouTube = onAbrirCookiesYouTube,
                        onAlternarAbrirYouTubeEnApp = onAlternarAbrirYouTubeEnApp,
                        onRecargar = onRecargar,
                    )
                }

                if (mostrarBuscador) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    val mostrarChips = uiState.links.isNotEmpty() || uiState.filtroTipo != LinksFilter.ALL
                    if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CarpinchoSearchField(
                                query = uiState.filtroQuery,
                                onQueryChange = onActualizarFiltro,
                                placeholder = "Buscar...",
                                focusRequester = buscadorFocus,
                                modifier = Modifier.weight(0.34f),
                            )

                            if (mostrarChips) {
                                Row(
                                    modifier =
                                        Modifier
                                            .weight(0.66f)
                                            .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    LinksFilter.entries
                                        .filter {
                                            it != LinksFilter.HIDDEN ||
                                                uiState.ocultosCount > 0 ||
                                                uiState.filtroTipo == LinksFilter.HIDDEN
                                        }.forEach { filtro ->
                                            val etiqueta =
                                                if (filtro == LinksFilter.HIDDEN && uiState.ocultosCount > 0) {
                                                    "Ocultos (${uiState.ocultosCount})"
                                                } else {
                                                    filtro.etiqueta
                                                }
                                            CarpinchoFilterChip(
                                                texto = etiqueta,
                                                activo = uiState.filtroTipo == filtro,
                                                onClick = { onActualizarFiltroTipo(filtro) },
                                            )
                                        }
                                    Spacer(Modifier.width(4.dp))
                                    CarpinchoViewControlsBar(
                                        etiquetaOrden = uiState.sortMode.etiqueta,
                                        onAlternarOrden = { mostrarMenuOrden = true },
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CarpinchoSearchField(
                                query = uiState.filtroQuery,
                                onQueryChange = onActualizarFiltro,
                                placeholder = "Buscar por título, canal o URL...",
                                focusRequester = buscadorFocus,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (mostrarChips) {
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    LinksFilter.entries
                                        .filter {
                                            it != LinksFilter.HIDDEN ||
                                                uiState.ocultosCount > 0 ||
                                                uiState.filtroTipo == LinksFilter.HIDDEN
                                        }.forEach { filtro ->
                                            val etiqueta =
                                                if (filtro == LinksFilter.HIDDEN && uiState.ocultosCount > 0) {
                                                    "Ocultos (${uiState.ocultosCount})"
                                                } else {
                                                    filtro.etiqueta
                                                }
                                            CarpinchoFilterChip(
                                                texto = etiqueta,
                                                activo = uiState.filtroTipo == filtro,
                                                onClick = { onActualizarFiltroTipo(filtro) },
                                            )
                                        }
                                    CarpinchoViewControlsBar(
                                        etiquetaOrden = uiState.sortMode.etiqueta,
                                        onAlternarOrden = { mostrarMenuOrden = true },
                                    )
                                }
                            }
                        }
                    }
                }

                if (uiState.errorMensaje != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    CarpinchoStatusBanner(
                        texto = uiState.errorMensaje,
                        esError = true,
                        accionTexto = "Reintentar",
                        onAccion = onReintentarConexion,
                    )
                } else if (uiState.infoMensaje != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    CarpinchoStatusBanner(texto = uiState.infoMensaje, esError = false)
                }

                Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 14.dp))

                Box(modifier = Modifier.weight(1f)) {
                    if ((uiState.conectando || uiState.cargando) && items.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = CarpinchoColors.AmberMiel)
                            Text(
                                text =
                                    if (uiState.conectando) {
                                        "🐾 Buscando Los Links del Carpincho en puerto 17292..."
                                    } else {
                                        "Cargando enlaces..."
                                    },
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    } else if (items.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text =
                                    if (hayFiltroActivo) {
                                        "No encontré enlaces con el filtro actual"
                                    } else {
                                        "No hay enlaces cargados"
                                    },
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 15.sp,
                            )
                            if (hayFiltroActivo) {
                                CarpinchoTvButton(onClick = onLimpiarFiltros) {
                                    Text("Limpiar filtros", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            } else if (uiState.apiBaseUrl.isBlank()) {
                                CarpinchoTvButton(onClick = onReintentarConexion) {
                                    Text("Buscar servidor :17292", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    } else if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            LinksList(
                                items = items,
                                progresos = uiState.progresos,
                                ultimoKey = uiState.ultimoItemFocoKey,
                                primerFocus = listaFocus,
                                onFocusItem = { onFocoItem(YouTubeEmbedHelper.itemKeyPara(it)) },
                                onClickItem = { onReproducirLink(it, false) },
                                onLongClickItem = onLongClickLink,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_LIST_WEIGHT)
                                        .fillMaxHeight(),
                            )
                            LinksHeroPanel(
                                item = itemEnfocado,
                                progreso = itemEnfocado?.let { uiState.progresos[YouTubeEmbedHelper.itemKeyPara(it)] },
                                thumbnail = thumbnailBitmap,
                                cargandoThumb = cargandoThumb,
                                esAlturaCompacta = esAlturaCompacta,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_HERO_WEIGHT)
                                        .fillMaxHeight(),
                            )
                        }
                    } else {
                        LinksCarousel(
                            items = items,
                            progresos = uiState.progresos,
                            ultimoKey = uiState.ultimoItemFocoKey,
                            cardWidthDp = anchoTarjetaCarrusel,
                            itemActivoKey = itemEnfocado?.let { YouTubeEmbedHelper.itemKeyPara(it) },
                            thumbnailActivo = thumbnailBitmap,
                            cargandoThumb = cargandoThumb,
                            onFocusItem = { onFocoItem(YouTubeEmbedHelper.itemKeyPara(it)) },
                            onClickItem = { onReproducirLink(it, false) },
                            onLongClickItem = onLongClickLink,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    if (mostrarMenuOrden) {
        val modos = LinksSortMode.entries
        SortMenuDialog(
            titulo = "Ordenar enlaces",
            opciones = modos.map { it.etiqueta to (uiState.sortMode == it) },
            onSeleccionar = { idx ->
                mostrarMenuOrden = false
                onSeleccionarOrden(modos[idx])
            },
            onCancelar = { mostrarMenuOrden = false },
        )
    }
}
