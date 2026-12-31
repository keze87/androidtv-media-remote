/**
 * DragonScreen.kt — Vista integrada de Las Series del Dr@gón para El Quincho del Carpincho.
 *
 * Presenta catálogo de series/animes con portadas, categorías, progreso guardado en `DB/dragon.db`,
 * banner de descarga activa con porcentaje/velocidad/peers en vivo y listado de episodios que se
 * reproducen directamente por Dufs (`libmpv` por defecto o el motor elegido con long-press).
 *
 * Uso: renderizada desde `MainActivity` cuando `tabActiva == AppTab.DRAGON`.
 */
package ar.carpincho.plaympv.feature.dragon

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.ui.AppSection
import ar.carpincho.plaympv.core.ui.CarpinchoFilterChip
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.CarpinchoPingPongText
import ar.carpincho.plaympv.core.ui.CarpinchoSearchField
import ar.carpincho.plaympv.core.ui.CarpinchoStatusBanner
import ar.carpincho.plaympv.core.ui.CarpinchoTopBar
import ar.carpincho.plaympv.core.ui.CarpinchoViewControlsBar
import ar.carpincho.plaympv.core.ui.SortMenuDialog
import ar.carpincho.plaympv.core.ui.theme.CarpinchoAmbientBackground
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.player.PlayerSettingsDialog
import kotlinx.coroutines.delay

@Composable
fun DragonScreen(
    uiState: DragonUiState,
    playerSettings: PlayerSettings,
    thumbnailManager: ThumbnailManager,
    urlCaratulaProvider: (DragonTorrentItem) -> String?,
    onVolverDufs: () -> Unit,
    onAbrirLinks: () -> Unit,
    onAbrirRockola: () -> Unit = {},
    onVolverServidores: () -> Unit,
    onVolverSeleccionServicio: () -> Unit = onVolverServidores,
    onReintentarConexion: () -> Unit,
    onRecargar: () -> Unit,
    onAbrirSerie: (DragonTorrentItem) -> Unit,
    onVolverListaSeries: () -> Unit,
    onEntrarSubcarpeta: (String) -> Unit,
    onNavegarCarpeta: (Int) -> Unit,
    onIrAlActual: () -> Unit,
    onConsumirScrollTarget: () -> Unit,
    onAlternarSoloVideos: () -> Unit,
    onSeleccionarOrdenArchivos: (String) -> Unit,
    onClickEpisodio: (DragonTorrentItem, DragonFileItem) -> Unit,
    onLongClickEpisodio: (DragonTorrentItem, DragonFileItem) -> Unit,
    onDetenerDescarga: () -> Unit,
    onActualizarFiltro: (String) -> Unit,
    onActualizarCategoria: (String?) -> Unit,
    onAlternarCompletados: () -> Unit,
    onAlternarOcultos: () -> Unit,
    onLimpiarFiltros: () -> Unit,
    onSeleccionarOrden: (DragonSortMode) -> Unit,
    onFocoItem: (String) -> Unit,
    onLimpiarInfoMensaje: () -> Unit,
    onActualizarPlayerSettings: (PlayerSettings) -> Unit,
    onNavegarAtras: () -> Boolean,
    seccionesDisponibles: Set<AppSection> = AppSection.entries.toSet(),
) {
    var mostrarBuscador by remember { mutableStateOf(false) }
    var mostrarMenuOrden by remember { mutableStateOf(false) }
    var mostrarAjustesPlayer by remember { mutableStateOf(false) }
    val listaFocus = remember { FocusRequester() }
    val buscadorFocus = remember { FocusRequester() }

    val serieActual = uiState.serieActual
    val series = uiState.seriesFiltradas
    val folderContents = uiState.folderContents
    val episodios = uiState.episodiosOrdenados
    val hayFiltroActivo =
        if (serieActual != null) {
            uiState.filtroQuery.isNotBlank() || uiState.soloVideos
        } else {
            uiState.filtroQuery.isNotBlank() || uiState.filtroCategoria != null
        }

    val serieHero =
        remember(serieActual, series, uiState.ultimoItemFocoKey) {
            serieActual
                ?: series.firstOrNull { it.md5 == uiState.ultimoItemFocoKey }
                ?: series.firstOrNull()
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

    LaunchedEffect(
        uiState.apiBaseUrl,
        uiState.serieSeleccionadaMd5,
        uiState.currentFolderPath,
        series.isNotEmpty(),
        episodios.isNotEmpty(),
    ) {
        if (!mostrarBuscador &&
            uiState.scrollTargetFileIndex == null &&
            (series.isNotEmpty() || folderContents.subfolders.isNotEmpty() || episodios.isNotEmpty())
        ) {
            runCatching { listaFocus.requestFocus() }
        }
    }

    LaunchedEffect(mostrarBuscador) {
        if (mostrarBuscador) {
            runCatching { buscadorFocus.requestFocus() }
        }
    }

    var caratulaBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var cargandoCaratula by remember { mutableStateOf(false) }

    LaunchedEffect(serieHero?.md5, serieHero?.coverUrl) {
        caratulaBitmap = null
        val target =
            serieHero ?: run {
                cargandoCaratula = false
                return@LaunchedEffect
            }
        val coverUrl = urlCaratulaProvider(target)
        if (coverUrl.isNullOrBlank()) {
            cargandoCaratula = false
            return@LaunchedEffect
        }
        cargandoCaratula = true
        caratulaBitmap =
            thumbnailManager.obtenerImagenUrl(
                url = coverUrl,
                versionKey = target.coverUrl ?: target.md5,
            )
        cargandoCaratula = false
    }

    CarpinchoAmbientBackground(ambientBitmap = caratulaBitmap) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val esPantallaAncha = maxWidth >= 700.dp
            val esAlturaCompacta = CarpinchoNavHelper.esAlturaCompacta(maxHeight.value)
            val anchoTarjetaCarrusel = CarpinchoNavHelper.anchoTarjetaCarruselDp(maxWidth.value)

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
                    seccionActiva = AppSection.DRAGON,
                    serverAlias = uiState.serverAlias,
                    onSeleccionarArchivos = onVolverDufs,
                    onSeleccionarDragon = {},
                    onSeleccionarLinks = onAbrirLinks,
                    onSeleccionarRockola = onAbrirRockola,
                    onVolverServidores = onVolverServidores,
                    seccionesDisponibles = seccionesDisponibles,
                ) {
                    DragonActionsCapsule(
                        enDetalleSerie = serieActual != null,
                        mostrarBuscador = mostrarBuscador,
                        hayFiltroActivo = hayFiltroActivo,
                        onVolverSeries = onVolverListaSeries,
                        onToggleBuscador = { mostrarBuscador = !mostrarBuscador },
                        onRecargar = onRecargar,
                        onAbrirAjustes = { mostrarAjustesPlayer = true },
                    )
                }

                if (serieActual == null && mostrarBuscador) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    val categorias = uiState.categoriasDisponibles
                    if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CarpinchoSearchField(
                                query = uiState.filtroQuery,
                                onQueryChange = onActualizarFiltro,
                                placeholder = "Filtrar series...",
                                focusRequester = buscadorFocus,
                                modifier = Modifier.weight(0.34f),
                            )
                            Row(
                                modifier =
                                    Modifier
                                        .weight(0.66f)
                                        .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CarpinchoFilterChip(
                                    texto = "Todas",
                                    activo = uiState.filtroCategoria == null,
                                    onClick = { onActualizarCategoria(null) },
                                )
                                categorias.forEach { cat ->
                                    CarpinchoFilterChip(
                                        texto = cat,
                                        activo = uiState.filtroCategoria.equals(cat, ignoreCase = true),
                                        onClick = { onActualizarCategoria(cat) },
                                    )
                                }
                                if (uiState.completadosCount > 0) {
                                    CarpinchoFilterChip(
                                        texto = "Completados (${uiState.completadosCount})",
                                        activo = uiState.mostrarCompletados,
                                        onClick = onAlternarCompletados,
                                    )
                                }
                                if (uiState.ocultosCount > 0) {
                                    CarpinchoFilterChip(
                                        texto = "Ocultos (${uiState.ocultosCount})",
                                        activo = uiState.mostrarOcultos,
                                        onClick = onAlternarOcultos,
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                CarpinchoViewControlsBar(
                                    etiquetaOrden = uiState.sortMode.etiqueta,
                                    onAlternarOrden = { mostrarMenuOrden = true },
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (mostrarBuscador) {
                                CarpinchoSearchField(
                                    query = uiState.filtroQuery,
                                    onQueryChange = onActualizarFiltro,
                                    placeholder = "Filtrar series...",
                                    focusRequester = buscadorFocus,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CarpinchoFilterChip("Todas", uiState.filtroCategoria == null) { onActualizarCategoria(null) }
                                categorias.forEach { cat ->
                                    CarpinchoFilterChip(cat, uiState.filtroCategoria.equals(cat, ignoreCase = true)) {
                                        onActualizarCategoria(cat)
                                    }
                                }
                                if (uiState.completadosCount > 0) {
                                    CarpinchoFilterChip(
                                        texto = "Completados (${uiState.completadosCount})",
                                        activo = uiState.mostrarCompletados,
                                        onClick = onAlternarCompletados,
                                    )
                                }
                                if (uiState.ocultosCount > 0) {
                                    CarpinchoFilterChip(
                                        texto = "Ocultos (${uiState.ocultosCount})",
                                        activo = uiState.mostrarOcultos,
                                        onClick = onAlternarOcultos,
                                    )
                                }
                                CarpinchoViewControlsBar(
                                    etiquetaOrden = uiState.sortMode.etiqueta,
                                    onAlternarOrden = { mostrarMenuOrden = true },
                                )
                            }
                        }
                    }
                } else if (mostrarBuscador) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    run {
                        val fileSortEtiqueta = DragonFileSortMode.fromApiKey(uiState.fileSortActivo).etiqueta
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CarpinchoSearchField(
                                query = uiState.filtroQuery,
                                onQueryChange = onActualizarFiltro,
                                placeholder = "Filtrar capitulito...",
                                focusRequester = buscadorFocus,
                                modifier = Modifier.weight(if (esPantallaAncha) 0.42f else 0.5f),
                            )
                            Row(
                                modifier =
                                    Modifier
                                        .weight(if (esPantallaAncha) 0.58f else 0.5f)
                                        .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CarpinchoFilterChip(
                                    texto = "Todo",
                                    activo = !uiState.soloVideos,
                                    onClick = { if (uiState.soloVideos) onAlternarSoloVideos() },
                                )
                                CarpinchoFilterChip(
                                    texto = "Videos",
                                    activo = uiState.soloVideos,
                                    onClick = { if (!uiState.soloVideos) onAlternarSoloVideos() },
                                )
                                Spacer(Modifier.width(4.dp))
                                CarpinchoViewControlsBar(
                                    etiquetaOrden = fileSortEtiqueta,
                                    onAlternarOrden = { mostrarMenuOrden = true },
                                )
                            }
                        }
                    }
                }

                // Banner de descarga activa
                val dl = uiState.downloadStatus
                if (dl != null && dl.state == "downloading") {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    DragonDownloadBanner(status = dl, onDetener = onDetenerDescarga)
                }

                if (uiState.errorMensaje != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    CarpinchoStatusBanner(
                        texto = uiState.errorMensaje,
                        esError = true,
                        accionTexto = if (uiState.apiBaseUrl.isBlank()) "Reintentar" else null,
                        onAccion = if (uiState.apiBaseUrl.isBlank()) onReintentarConexion else null,
                    )
                } else if (uiState.infoMensaje != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    CarpinchoStatusBanner(texto = uiState.infoMensaje, esError = false)
                }

                if (serieActual != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CarpinchoTvButton(
                                onClick = onVolverListaSeries,
                                containerColor = CarpinchoColors.BgElevated,
                                borderColor = CarpinchoColors.Hairline,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Series", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            CarpinchoPingPongText(
                                text = serieActual.tituloVisible,
                                color = CarpinchoColors.TextPrimary,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                                centrarSiEntra = false,
                            )
                        }

                        // Botones del front del Dr@gón: Ir al siguiente / último visto + Breadcrumbs de carpetas
                        val sigEp = uiState.siguienteEpisodioActual
                        val ultEp = uiState.ultimoVistoActual
                        val mostrarBarraCarpetas =
                            uiState.filtroQuery.isBlank() &&
                                (
                                    sigEp != null ||
                                        ultEp != null ||
                                        folderContents.subfolders.isNotEmpty() ||
                                        uiState.currentFolderPath.isNotEmpty()
                                )
                        if (mostrarBarraCarpetas) {
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (sigEp != null) {
                                    CarpinchoTvButton(
                                        onClick = onIrAlActual,
                                        containerColor = CarpinchoColors.AmberMielSoft,
                                        borderColor = CarpinchoColors.AmberMiel.copy(alpha = 0.55f),
                                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Bolt,
                                            contentDescription = null,
                                            tint = CarpinchoColors.AmberMiel,
                                            modifier = Modifier.size(15.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Ir al siguiente (#${sigEp.index})",
                                            color = CarpinchoColors.AmberMiel,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                } else if (ultEp != null) {
                                    CarpinchoTvButton(
                                        onClick = onIrAlActual,
                                        containerColor = CarpinchoColors.BgElevated,
                                        borderColor = CarpinchoColors.HairlineStrong,
                                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Bookmark,
                                            contentDescription = null,
                                            tint = CarpinchoColors.AmberMiel,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Ir al último visto (#${ultEp.index})",
                                            color = CarpinchoColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }

                                if (folderContents.subfolders.isNotEmpty() || uiState.currentFolderPath.isNotEmpty()) {
                                    val enRaiz = uiState.currentFolderPath.isEmpty()
                                    CarpinchoTvButton(
                                        onClick = { onNavegarCarpeta(-1) },
                                        containerColor = if (enRaiz) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgElevated,
                                        borderColor =
                                            if (enRaiz) {
                                                CarpinchoColors.AmberMiel.copy(
                                                    alpha = 0.45f,
                                                )
                                            } else {
                                                CarpinchoColors.Hairline
                                            },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = "Raíz",
                                            color = if (enRaiz) CarpinchoColors.AmberMiel else CarpinchoColors.TextPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    uiState.currentFolderPath.forEachIndexed { idx, folder ->
                                        val esUltima = idx == uiState.currentFolderPath.lastIndex
                                        Icon(
                                            Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = CarpinchoColors.TextTertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        CarpinchoTvButton(
                                            onClick = { onNavegarCarpeta(idx) },
                                            containerColor = if (esUltima) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgElevated,
                                            borderColor =
                                                if (esUltima) {
                                                    CarpinchoColors.AmberMiel.copy(
                                                        alpha = 0.45f,
                                                    )
                                                } else {
                                                    CarpinchoColors.Hairline
                                                },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            Icon(
                                                Icons.Rounded.Folder,
                                                contentDescription = null,
                                                tint = if (esUltima) CarpinchoColors.AmberMiel else CarpinchoColors.TextSecondary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = folder,
                                                color = if (esUltima) CarpinchoColors.AmberMiel else CarpinchoColors.TextPrimary,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 14.dp))

                Box(modifier = Modifier.weight(1f)) {
                    if ((uiState.conectando || uiState.cargando) && uiState.series.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = CarpinchoColors.AmberMiel)
                            Text(
                                text =
                                    if (uiState.conectando) {
                                        "🐉 Buscando Las Series del Dr@gón..."
                                    } else {
                                        "Cargando catálogo..."
                                    },
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    } else if (serieActual != null) {
                        if (esPantallaAncha) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                DragonEpisodesList(
                                    serie = serieActual,
                                    subfolders = folderContents.subfolders,
                                    episodios = episodios,
                                    downloadStatus = dl,
                                    scrollTargetFileIndex = uiState.scrollTargetFileIndex,
                                    primerFocus = listaFocus,
                                    onEntrarSubcarpeta = onEntrarSubcarpeta,
                                    onConsumirScrollTarget = onConsumirScrollTarget,
                                    onFocusEpisodio = { onFocoItem("${serieActual.md5}_${it.index}") },
                                    onClickEpisodio = { onClickEpisodio(serieActual, it) },
                                    onLongClickEpisodio = { onLongClickEpisodio(serieActual, it) },
                                    modifier =
                                        Modifier
                                            .weight(CarpinchoNavHelper.SPLIT_LIST_WEIGHT)
                                            .fillMaxHeight(),
                                )
                                DragonHeroPanel(
                                    serie = serieActual,
                                    caratula = caratulaBitmap,
                                    cargandoCaratula = cargandoCaratula,
                                    esAlturaCompacta = esAlturaCompacta,
                                    modifier =
                                        Modifier
                                            .weight(CarpinchoNavHelper.SPLIT_HERO_WEIGHT)
                                            .fillMaxHeight(),
                                )
                            }
                        } else {
                            DragonEpisodesList(
                                serie = serieActual,
                                subfolders = folderContents.subfolders,
                                episodios = episodios,
                                downloadStatus = dl,
                                scrollTargetFileIndex = uiState.scrollTargetFileIndex,
                                primerFocus = listaFocus,
                                onEntrarSubcarpeta = onEntrarSubcarpeta,
                                onConsumirScrollTarget = onConsumirScrollTarget,
                                onFocusEpisodio = { onFocoItem("${serieActual.md5}_${it.index}") },
                                onClickEpisodio = { onClickEpisodio(serieActual, it) },
                                onLongClickEpisodio = { onLongClickEpisodio(serieActual, it) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else if (series.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text =
                                    if (hayFiltroActivo) {
                                        "No encontré series con el filtro actual"
                                    } else {
                                        "No hay series cargadas en Dr@gón"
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
                                    Text("Buscar servidor Dr@gón", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    } else if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            DragonSeriesList(
                                series = series,
                                ultimoMd5 = uiState.ultimoItemFocoKey,
                                primerFocus = listaFocus,
                                onFocusSerie = { onFocoItem(it.md5) },
                                onClickSerie = onAbrirSerie,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_LIST_WEIGHT)
                                        .fillMaxHeight(),
                            )
                            DragonHeroPanel(
                                serie = serieHero,
                                caratula = caratulaBitmap,
                                cargandoCaratula = cargandoCaratula,
                                esAlturaCompacta = esAlturaCompacta,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_HERO_WEIGHT)
                                        .fillMaxHeight(),
                            )
                        }
                    } else {
                        DragonSeriesCarousel(
                            series = series,
                            ultimoMd5 = uiState.ultimoItemFocoKey,
                            cardWidthDp = anchoTarjetaCarrusel,
                            serieActivaMd5 = serieHero?.md5,
                            caratulaActiva = caratulaBitmap,
                            cargandoCaratula = cargandoCaratula,
                            onFocusSerie = { onFocoItem(it.md5) },
                            onClickSerie = onAbrirSerie,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    if (mostrarAjustesPlayer) {
        PlayerSettingsDialog(
            settingsActual = playerSettings,
            onGuardar = { nuevos ->
                mostrarAjustesPlayer = false
                onActualizarPlayerSettings(nuevos)
            },
            onCancelar = { mostrarAjustesPlayer = false },
        )
    }

    if (mostrarMenuOrden) {
        if (serieActual != null) {
            val modosArchivos = DragonFileSortMode.entries
            val actual = DragonFileSortMode.fromApiKey(uiState.fileSortActivo)
            SortMenuDialog(
                titulo = "Ordenar episodios",
                opciones = modosArchivos.map { it.etiqueta to (actual == it) },
                onSeleccionar = { idx ->
                    mostrarMenuOrden = false
                    onSeleccionarOrdenArchivos(modosArchivos[idx].apiKey)
                },
                onCancelar = { mostrarMenuOrden = false },
            )
        } else {
            val modos = DragonSortMode.entries
            SortMenuDialog(
                titulo = "Ordenar series",
                opciones = modos.map { it.etiqueta to (uiState.sortMode == it) },
                onSeleccionar = { idx ->
                    mostrarMenuOrden = false
                    onSeleccionarOrden(modos[idx])
                },
                onCancelar = { mostrarMenuOrden = false },
            )
        }
    }
}
