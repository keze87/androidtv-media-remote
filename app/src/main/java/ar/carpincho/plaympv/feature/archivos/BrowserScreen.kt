/**
 * BrowserScreen.kt — Explorador multimedia estilo Apple TV + La Rockola del Carpincho.
 *
 * Combina barra superior responsiva con breadcrumbs, cápsula de acciones (incluyendo
 * "Seguir viendo"), filtros rápidos por tipo multimedia y buscador sin tildes, split-view
 * con filas limpias a la izquierda y panel hero a la derecha con fondo ambiental dinámico.
 *
 * Uso: renderizada desde `MainActivity` cuando `uiState.screen == ScreenMode.BROWSING`.
 */
package ar.carpincho.plaympv.feature.archivos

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.Breadcrumb
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.MediaFilter
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.MediaTechInfo
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.media.ThumbnailDelayHelper
import ar.carpincho.plaympv.core.media.ThumbnailManager
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.ui.AppSection
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.CarpinchoSearchField
import ar.carpincho.plaympv.core.ui.CarpinchoStatusBanner
import ar.carpincho.plaympv.core.ui.CarpinchoTopBar
import ar.carpincho.plaympv.core.ui.CarpinchoViewControlsBar
import ar.carpincho.plaympv.core.ui.SortMenuDialog
import ar.carpincho.plaympv.core.ui.theme.CarpinchoAmbientBackground
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.player.ContinueWatchingDialog
import ar.carpincho.plaympv.player.PlayerSettingsDialog
import kotlinx.coroutines.delay

@Composable
fun BrowserScreen(
    uiState: AppUiState,
    thumbnailManager: ThumbnailManager,
    mediaInspector: MediaInspector,
    onAbrirCarpeta: (BrowserItem) -> Unit,
    onReproducirItem: (BrowserItem) -> Unit,
    onLongClickItem: (BrowserItem) -> Unit,
    onSorprendeme: () -> Unit,
    onSeleccionarOrden: (SortMode, SortDirection) -> Unit,
    onAlternarAutoplay: () -> Unit,
    onAlternarShuffle: () -> Unit,
    onAlternarOcultos: () -> Unit,
    onLimpiarInfoMensaje: () -> Unit,
    onRecargar: () -> Unit,
    onBreadcrumb: (Breadcrumb) -> Unit,
    onActualizarFiltro: (String) -> Unit,
    onActualizarFiltroTipo: (MediaFilter) -> Unit,
    onLimpiarFiltros: () -> Unit,
    onReanudarDesdeHistorial: (String, VideoProgress) -> Unit,
    onEliminarProgreso: (String) -> Unit,
    onFocoItem: (String) -> Unit,
    onActualizarPlayerSettings: (PlayerSettings) -> Unit,
    onAbrirDragon: () -> Unit,
    onAbrirLinks: () -> Unit,
    onAbrirRockola: () -> Unit = {},
    onVolverLagunas: () -> Unit,
    onNavegarAtras: () -> Boolean,
    seccionesDisponibles: Set<AppSection> = AppSection.entries.toSet(),
) {
    var mostrarBuscador by remember { mutableStateOf(false) }
    var mostrarMenuOrden by remember { mutableStateOf(false) }
    var mostrarAjustesPlayer by remember { mutableStateOf(false) }
    var mostrarSeguirViendo by remember { mutableStateOf(false) }
    val listaFocus = remember { FocusRequester() }
    val barraDireccionesFocus = remember { FocusRequester() }
    val buscadorFocus = remember { FocusRequester() }
    val items = uiState.itemsFiltrados
    val hayFiltroActivo = uiState.filtroQuery.isNotBlank() || uiState.filtroTipo != MediaFilter.ALL

    val itemEnfocado =
        remember(items, uiState.ultimoItemFocoUrl) {
            items.firstOrNull { it.url == uiState.ultimoItemFocoUrl } ?: items.firstOrNull()
        }

    BackHandler {
        if (mostrarBuscador && uiState.filtroQuery.isEmpty()) {
            mostrarBuscador = false
        } else {
            onNavegarAtras()
        }
    }

    LaunchedEffect(uiState.urlActual, items.isNotEmpty()) {
        if (items.isNotEmpty() && !mostrarBuscador && uiState.resumePromptRelativePath == null) {
            runCatching { listaFocus.requestFocus() }
        }
    }

    LaunchedEffect(mostrarBuscador) {
        if (mostrarBuscador) {
            runCatching { buscadorFocus.requestFocus() }
        }
    }

    // Auto-oculta el aviso de confirmación (ej. tras borrar un archivo) para que no quede pegado
    LaunchedEffect(uiState.infoMensaje) {
        if (uiState.infoMensaje != null) {
            delay(3500L)
            onLimpiarInfoMensaje()
        }
    }

    var thumbnailBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var techInfo by remember { mutableStateOf<MediaTechInfo?>(null) }
    var cargandoThumb by remember { mutableStateOf(false) }

    LaunchedEffect(itemEnfocado?.url, uiState.credsActivas) {
        thumbnailBitmap = null
        techInfo = null
        val target = itemEnfocado
        if (target == null || target.tipo == MediaKind.DIRECTORY) {
            cargandoThumb = false
            return@LaunchedEffect
        }
        cargandoThumb = true
        val enCache = thumbnailManager.estaEnCache(target)
        val delayMs = if (enCache) 0L else maxOf(450L, ThumbnailDelayHelper.calcularDelayMs(target.url))
        if (delayMs > 0L) {
            delay(delayMs)
        }
        thumbnailBitmap = thumbnailManager.obtenerThumbnail(target, uiState.credsActivas)
        techInfo = mediaInspector.inspeccionar(target, uiState.credsActivas)
        cargandoThumb = false
    }

    CarpinchoAmbientBackground(ambientBitmap = thumbnailBitmap) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val esPantallaAncha = maxWidth >= 700.dp
            val esAlturaCompacta = CarpinchoNavHelper.esAlturaCompacta(maxHeight.value)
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
                    seccionActiva = AppSection.FILES,
                    serverAlias = uiState.serverAliasConectado,
                    onSeleccionarArchivos = {},
                    onSeleccionarDragon = onAbrirDragon,
                    onSeleccionarLinks = onAbrirLinks,
                    onSeleccionarRockola = onAbrirRockola,
                    onVolverServidores = onVolverLagunas,
                    seccionesDisponibles = seccionesDisponibles,
                ) {
                    BrowserActionsCapsule(
                        uiState = uiState,
                        mostrarBuscador = mostrarBuscador,
                        hayFiltroActivo = hayFiltroActivo,
                        mostrarControlesPlayback = mostrarControlesPlayback,
                        onToggleBuscador = {
                            mostrarBuscador = !mostrarBuscador
                        },
                        onAbrirSeguirViendo = { mostrarSeguirViendo = true },
                        onSorprendeme = onSorprendeme,
                        onAlternarAutoplay = onAlternarAutoplay,
                        onAlternarShuffle = onAlternarShuffle,
                        onRecargar = onRecargar,
                        onAbrirAjustes = { mostrarAjustesPlayer = true },
                    )
                }

                // Buscador y filtros en una sola fila en pantalla ancha al tocar Buscar
                if (mostrarBuscador) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    val mostrarChips = uiState.items.isNotEmpty() || uiState.filtroTipo != MediaFilter.ALL
                    if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CarpinchoSearchField(
                                query = uiState.filtroQuery,
                                onQueryChange = onActualizarFiltro,
                                placeholder = "Filtrar...",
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
                                    MediaFilter.entries.forEach { filtro ->
                                        val activo = uiState.filtroTipo == filtro
                                        CarpinchoTvButton(
                                            onClick = { onActualizarFiltroTipo(filtro) },
                                            containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgElevated,
                                            contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextSecondary,
                                            borderColor = if (activo) Color.Transparent else CarpinchoColors.Hairline,
                                            contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = filtro.etiqueta,
                                                fontSize = 12.sp,
                                                fontWeight = if (activo) FontWeight.SemiBold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    CarpinchoViewControlsBar(
                                        etiquetaOrden = "${uiState.sortMode.etiqueta} (${uiState.sortDirection.apiValue})",
                                        onAlternarOrden = { mostrarMenuOrden = true },
                                        mostrarToggleOcultos = true,
                                        ocultosActivos = uiState.mostrarOcultos,
                                        onAlternarOcultos = onAlternarOcultos,
                                    )
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CarpinchoSearchField(
                                query = uiState.filtroQuery,
                                onQueryChange = onActualizarFiltro,
                                placeholder = "Filtrar archivos o carpetas...",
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
                                    MediaFilter.entries.forEach { filtro ->
                                        val activo = uiState.filtroTipo == filtro
                                        CarpinchoTvButton(
                                            onClick = { onActualizarFiltroTipo(filtro) },
                                            containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgElevated,
                                            contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextSecondary,
                                            borderColor = if (activo) Color.Transparent else CarpinchoColors.Hairline,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = filtro.etiqueta,
                                                fontSize = 12.sp,
                                                fontWeight = if (activo) FontWeight.SemiBold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                    CarpinchoViewControlsBar(
                                        etiquetaOrden = "${uiState.sortMode.etiqueta} (${uiState.sortDirection.apiValue})",
                                        onAlternarOrden = { mostrarMenuOrden = true },
                                        mostrarToggleOcultos = true,
                                        ocultosActivos = uiState.mostrarOcultos,
                                        onAlternarOcultos = onAlternarOcultos,
                                    )
                                }
                            }
                        }
                    }
                }

                // Fila 3: Ruta (Breadcrumbs) en ancho completo
                Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                BreadcrumbsBar(
                    uiState = uiState,
                    barraDireccionesFocus = barraDireccionesFocus,
                    onBreadcrumb = onBreadcrumb,
                    modifier = Modifier.fillMaxWidth(),
                )

                // Mensajes de estado o error
                if (uiState.errorMensaje != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    CarpinchoStatusBanner(texto = uiState.errorMensaje, esError = true)
                } else if (uiState.infoMensaje != null) {
                    Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 10.dp))
                    CarpinchoStatusBanner(texto = uiState.infoMensaje, esError = false)
                }

                Spacer(Modifier.height(if (esAlturaCompacta) 6.dp else 14.dp))

                Box(modifier = Modifier.weight(1f)) {
                    if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            BrowserItemsList(
                                items = items,
                                ultimoItemFocoUrl = uiState.ultimoItemFocoUrl,
                                progresos = uiState.progresosVideos,
                                cargando = uiState.cargandoDirectorio,
                                hayFiltroActivo = hayFiltroActivo,
                                primerFocus = listaFocus,
                                onLimpiarFiltros = onLimpiarFiltros,
                                onFocoBarraDirecciones = {
                                    runCatching { barraDireccionesFocus.requestFocus() }
                                },
                                onFocusItem = { onFocoItem(it.url) },
                                onClickItem = { item ->
                                    when {
                                        item.tipo == MediaKind.DIRECTORY -> onAbrirCarpeta(item)
                                        CarpinchoNavHelper.debeSeleccionarAntesDeReproducir(
                                            esPantallaAncha = true,
                                            esCarpeta = false,
                                            itemUrl = item.url,
                                            itemEnfocadoUrl = itemEnfocado?.url,
                                        ) -> onFocoItem(item.url)
                                        else -> onReproducirItem(item)
                                    }
                                },
                                onLongClickItem = onLongClickItem,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_LIST_WEIGHT)
                                        .fillMaxHeight(),
                            )

                            HeroPreviewPanel(
                                item = itemEnfocado,
                                rutaRelativa = UrlAuthHelper.obtenerRutaRelativa(uiState.urlBase, uiState.urlActual),
                                thumbnail = thumbnailBitmap,
                                techInfo = techInfo,
                                progreso = itemEnfocado?.let { uiState.progresosVideos[UrlAuthHelper.despojarAuthUrl(it.url).urlLimpia] },
                                cargandoThumbnail = cargandoThumb,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_HERO_WEIGHT)
                                        .fillMaxHeight(),
                            )
                        }
                    } else {
                        BrowserItemsList(
                            items = items,
                            ultimoItemFocoUrl = uiState.ultimoItemFocoUrl,
                            progresos = uiState.progresosVideos,
                            cargando = uiState.cargandoDirectorio,
                            hayFiltroActivo = hayFiltroActivo,
                            primerFocus = listaFocus,
                            onLimpiarFiltros = onLimpiarFiltros,
                            onFocoBarraDirecciones = {
                                runCatching { barraDireccionesFocus.requestFocus() }
                            },
                            onFocusItem = { onFocoItem(it.url) },
                            onClickItem = { item ->
                                if (item.tipo == MediaKind.DIRECTORY) onAbrirCarpeta(item) else onReproducirItem(item)
                            },
                            onLongClickItem = onLongClickItem,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        }
    }

    if (mostrarAjustesPlayer) {
        PlayerSettingsDialog(
            settingsActual = uiState.playerSettings,
            onGuardar = { nuevos ->
                mostrarAjustesPlayer = false
                onActualizarPlayerSettings(nuevos)
            },
            onCancelar = { mostrarAjustesPlayer = false },
        )
    }

    if (mostrarSeguirViendo) {
        ContinueWatchingDialog(
            elementos = uiState.continuarViendo,
            onReproducir = { url, prog ->
                mostrarSeguirViendo = false
                onReanudarDesdeHistorial(url, prog)
            },
            onQuitar = onEliminarProgreso,
            onCerrar = { mostrarSeguirViendo = false },
        )
    }

    if (mostrarMenuOrden) {
        val opcionesOrden =
            listOf(
                Triple("Tamaño · Mayor a menor", SortMode.SIZE, SortDirection.DESC),
                Triple("Tamaño · Menor a mayor", SortMode.SIZE, SortDirection.ASC),
                Triple("Nombre · A → Z", SortMode.NAME, SortDirection.ASC),
                Triple("Nombre · Z → A", SortMode.NAME, SortDirection.DESC),
                Triple("Fecha · Más recientes", SortMode.MTIME, SortDirection.DESC),
                Triple("Fecha · Más antiguas", SortMode.MTIME, SortDirection.ASC),
            )
        SortMenuDialog(
            titulo = "Ordenar archivos",
            opciones =
                opcionesOrden.map { (etiqueta, modo, dir) ->
                    etiqueta to (uiState.sortMode == modo && uiState.sortDirection == dir)
                },
            onSeleccionar = { idx ->
                mostrarMenuOrden = false
                val (_, modo, dir) = opcionesOrden[idx]
                onSeleccionarOrden(modo, dir)
            },
            onCancelar = { mostrarMenuOrden = false },
        )
    }
}
