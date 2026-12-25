/**
 * RockolaScreen.kt — Vista integrada de La Rockola del Carpincho sincronizada en la TV.
 *
 * Muestra la biblioteca musical o la cola compartida a la izquierda y, a la derecha, el panel
 * Now Playing con carátula (`/api/v1/cover`), controles remotos sincronizados por WebSocket
 * (Play/Pausa, Anterior/Siguiente, DJ Bara, barra de tiempo) y letras sincronizadas (`.lrc`/`.ass`).
 *
 * Uso: renderizada desde `MainActivity` cuando `tabActiva == AppTab.ROCKOLA`.
 */
package ar.carpincho.plaympv.feature.rockola

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
fun RockolaScreen(
    uiState: RockolaUiState,
    thumbnailManager: ThumbnailManager,
    urlCaratulaProvider: (String?) -> String?,
    onVolverDufs: () -> Unit,
    onAbrirDragon: () -> Unit,
    onAbrirLinks: () -> Unit,
    onVolverServidores: () -> Unit,
    onVolverSeleccionServicio: () -> Unit = onVolverServidores,
    onReintentarConexion: () -> Unit,
    onRecargar: () -> Unit,
    onReproducirTrack: (RockolaTrackItem) -> Unit,
    onAlternarCola: (RockolaTrackItem) -> Unit,
    onQuitarDeCola: (Int) -> Unit,
    onAlternarFavorito: (RockolaTrackItem) -> Unit,
    onAlternarPausarAlTerminar: (RockolaTrackItem) -> Unit = {},
    onAlternarPausa: () -> Unit,
    onBuscarPosicion: (Double) -> Unit = {},
    onSiguiente: () -> Unit,
    onAnterior: () -> Unit,
    onAlternarDjBara: () -> Unit,
    onAlternarRadio: () -> Unit = {},
    onAlternarModoFogon: () -> Unit = {},
    onAlternarVistaCola: () -> Unit,
    onActualizarFiltro: (String) -> Unit,
    onAlternarSoloFavoritos: () -> Unit,
    onLimpiarFiltros: () -> Unit,
    onSeleccionarOrden: (RockolaSortMode) -> Unit,
    onFocoItem: (String) -> Unit,
    onLimpiarInfoMensaje: () -> Unit,
    onReintentarWs: () -> Unit = {},
    onReclamarAudio: () -> Unit = {},
    onManejarTeclaMedia: (Int) -> Boolean = { false },
    onNavegarAtras: () -> Boolean,
    seccionesDisponibles: Set<AppSection> = AppSection.entries.toSet(),
) {
    var mostrarBuscador by remember { mutableStateOf(false) }
    var mostrarMenuOrden by remember { mutableStateOf(false) }
    var mostrarBarraSuperiorFogon by remember { mutableStateOf(false) }
    var barraTuvoFoco by remember(mostrarBarraSuperiorFogon) { mutableStateOf(false) }
    var trackContextMenu by remember { mutableStateOf<RockolaTrackItem?>(null) }
    val listaFocus = remember { FocusRequester() }
    val barraFocus = remember { FocusRequester() }
    val buscadorFocus = remember { FocusRequester() }

    val tracks = uiState.tracksFiltrados
    val colaTracks = uiState.colaTracks
    val hayFiltroActivo = uiState.filtroQuery.isNotBlank() || uiState.soloFavoritos
    val enFogon = uiState.modoFogon && !uiState.mostrarCola
    val mostrarBarraSuperior = !enFogon || mostrarBarraSuperiorFogon

    val trackHero = uiState.trackActual

    BackHandler {
        when (
            RockolaBackPolicy.resolverAtras(
                mostrarBuscador = mostrarBuscador,
                filtroQuery = uiState.filtroQuery,
                modoFogon = uiState.modoFogon,
                mostrarCola = uiState.mostrarCola,
                barraSuperiorVisible = mostrarBarraSuperiorFogon,
            )
        ) {
            RockolaBackAction.CLOSE_SEARCH -> mostrarBuscador = false
            RockolaBackAction.RETURN_TO_FOGON -> {
                mostrarBarraSuperiorFogon = false
                if (uiState.mostrarCola) onAlternarVistaCola() else onAlternarModoFogon()
            }
            RockolaBackAction.SHOW_TOP_BAR -> mostrarBarraSuperiorFogon = true
            RockolaBackAction.EXIT_ROCKOLA -> {
                if (!onNavegarAtras()) {
                    onVolverSeleccionServicio()
                }
            }
        }
    }

    LaunchedEffect(uiState.infoMensaje) {
        if (uiState.infoMensaje != null) {
            delay(3500L)
            onLimpiarInfoMensaje()
        }
    }

    LaunchedEffect(enFogon) {
        if (enFogon) {
            mostrarBarraSuperiorFogon = false
            runCatching { listaFocus.requestFocus() }
        }
    }

    LaunchedEffect(mostrarBarraSuperiorFogon) {
        if (mostrarBarraSuperiorFogon && enFogon) {
            runCatching { barraFocus.requestFocus() }
        }
    }

    LaunchedEffect(uiState.apiBaseUrl, tracks.isNotEmpty()) {
        if (!mostrarBuscador && (enFogon || tracks.isNotEmpty())) {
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

    LaunchedEffect(trackHero?.path, uiState.apiBaseUrl) {
        caratulaBitmap = null
        val target =
            trackHero ?: run {
                cargandoCaratula = false
                return@LaunchedEffect
            }
        val coverUrl = urlCaratulaProvider(target.path)
        if (coverUrl.isNullOrBlank()) {
            cargandoCaratula = false
            return@LaunchedEffect
        }
        cargandoCaratula = true
        caratulaBitmap =
            thumbnailManager.obtenerImagenUrl(
                url = coverUrl,
                versionKey = target.trackHash ?: target.path,
            )
        cargandoCaratula = false
    }

    CarpinchoAmbientBackground(
        ambientBitmap = caratulaBitmap,
        ambientIntenso = enFogon,
    ) {
        BoxWithConstraints(
            modifier =
                Modifier
                    .fillMaxSize()
                    .onPreviewKeyEvent { keyEvent ->
                        keyEvent.type == KeyEventType.KeyDown &&
                            onManejarTeclaMedia(keyEvent.nativeKeyEvent.keyCode)
                    },
        ) {
            val esPantallaAncha = maxWidth >= 700.dp

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (esPantallaAncha) 30.dp else 16.dp,
                            vertical = if (esPantallaAncha) 20.dp else 12.dp,
                        ),
            ) {
                AnimatedVisibility(
                    visible = mostrarBarraSuperior,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    CarpinchoTopBar(
                        esPantallaAncha = esPantallaAncha,
                        seccionActiva = AppSection.ROCKOLA,
                        serverAlias = uiState.serverAlias,
                        onSeleccionarArchivos = onVolverDufs,
                        onSeleccionarDragon = onAbrirDragon,
                        onSeleccionarLinks = onAbrirLinks,
                        onSeleccionarRockola = {},
                        onVolverServidores = onVolverServidores,
                        seccionesDisponibles = seccionesDisponibles,
                        modifier =
                            Modifier
                                .focusRequester(barraFocus)
                                .focusProperties { down = listaFocus }
                                .onFocusChanged { state ->
                                    if (state.hasFocus) {
                                        barraTuvoFoco = true
                                    } else if (
                                        RockolaBackPolicy.debeOcultarBarraPorPerdidaFoco(
                                            enFogon = enFogon,
                                            barraSuperiorVisible = mostrarBarraSuperiorFogon,
                                            barraTuvoFoco = barraTuvoFoco,
                                            barraTieneFoco = false,
                                        )
                                    ) {
                                        mostrarBarraSuperiorFogon = false
                                    }
                                },
                    ) {
                        RockolaActionsCapsule(
                            uiState = uiState,
                            mostrarBuscador = mostrarBuscador,
                            hayFiltroActivo = hayFiltroActivo,
                            onAlternarDjBara = onAlternarDjBara,
                            onAlternarRadio = onAlternarRadio,
                            onAlternarModoFogon = {
                                mostrarBarraSuperiorFogon = false
                                onAlternarModoFogon()
                            },
                            onAlternarVistaCola = onAlternarVistaCola,
                            onToggleBuscador = { mostrarBuscador = !mostrarBuscador },
                            onRecargar = onRecargar,
                        )
                    }
                }

                if (mostrarBuscador) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CarpinchoSearchField(
                            query = uiState.filtroQuery,
                            onQueryChange = onActualizarFiltro,
                            placeholder = "Buscar tema, artista o álbum...",
                            focusRequester = buscadorFocus,
                            modifier = Modifier.weight(0.42f),
                        )
                        Row(
                            modifier =
                                Modifier
                                    .weight(0.58f)
                                    .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            CarpinchoFilterChip(
                                texto = "Todas",
                                activo = !uiState.soloFavoritos,
                                onClick = { if (uiState.soloFavoritos) onAlternarSoloFavoritos() },
                            )
                            CarpinchoFilterChip(
                                texto = "Favoritas (${uiState.favoritosSet.size})",
                                activo = uiState.soloFavoritos,
                                onClick = { if (!uiState.soloFavoritos) onAlternarSoloFavoritos() },
                            )
                            Spacer(Modifier.width(4.dp))
                            CarpinchoViewControlsBar(
                                etiquetaOrden = uiState.sortMode.etiqueta,
                                onAlternarOrden = { mostrarMenuOrden = true },
                            )
                        }
                    }
                }

                if (uiState.errorMensaje != null) {
                    Spacer(Modifier.height(10.dp))
                    CarpinchoStatusBanner(
                        texto = uiState.errorMensaje,
                        esError = true,
                        accionTexto = if (uiState.apiBaseUrl.isBlank()) "Reintentar" else null,
                        onAccion = if (uiState.apiBaseUrl.isBlank()) onReintentarConexion else null,
                    )
                } else if (uiState.infoMensaje != null) {
                    Spacer(Modifier.height(10.dp))
                    CarpinchoStatusBanner(texto = uiState.infoMensaje, esError = false)
                }

                Spacer(Modifier.height(14.dp))

                if (uiState.desalojadoDeAudio && !uiState.esLocalPlayer && uiState.apiBaseUrl.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.AmberMielSoft, RoundedCornerShape(12.dp))
                                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Otro cliente o el servidor tomó el control del audio.",
                            color = CarpinchoColors.AmberMiel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        CarpinchoTvButton(onClick = onReclamarAudio) {
                            Text("Tomar control del audio", fontSize = 12.sp)
                        }
                    }
                }

                if (uiState.wsReconectando && !uiState.wsConectado && uiState.apiBaseUrl.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.AmberMielSoft, RoundedCornerShape(12.dp))
                                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Reconectando con La Rockola...",
                            color = CarpinchoColors.AmberMiel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        CarpinchoTvButton(onClick = onReintentarWs) {
                            Text("Reintentar", fontSize = 12.sp)
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    if ((uiState.conectando || uiState.cargando) && uiState.tracks.isEmpty()) {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = CarpinchoColors.AmberMiel)
                            Text(
                                text =
                                    if (uiState.conectando) {
                                        "🎵 Buscando La Rockola del Carpincho..."
                                    } else {
                                        "Cargando biblioteca musical..."
                                    },
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 14.sp,
                            )
                        }
                    } else if (uiState.modoFogon && !uiState.mostrarCola) {
                        RockolaFogonView(
                            uiState = uiState,
                            trackHero = trackHero,
                            caratulaBitmap = caratulaBitmap,
                            esPantallaAncha = esPantallaAncha,
                            playFocus = listaFocus,
                            topBarFocus = if (mostrarBarraSuperior) barraFocus else null,
                            onAlternarPausa = onAlternarPausa,
                            onAnterior = onAnterior,
                            onSiguiente = onSiguiente,
                            onAlternarFavorito = onAlternarFavorito,
                            onAlternarPausarAlTerminar = onAlternarPausarAlTerminar,
                            onBuscarPosicion = onBuscarPosicion,
                        )
                    } else if (esPantallaAncha) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(24.dp),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_LIST_WEIGHT)
                                        .fillMaxHeight(),
                            ) {
                                if (uiState.mostrarCola) {
                                    RockolaQueueList(
                                        cola = colaTracks,
                                        primerFocus = listaFocus,
                                        onQuitar = onQuitarDeCola,
                                        onVolverBiblioteca = onAlternarVistaCola,
                                    )
                                } else if (tracks.isEmpty()) {
                                    RockolaEmptyState(
                                        hayFiltroActivo = hayFiltroActivo,
                                        sinServidor = uiState.apiBaseUrl.isBlank(),
                                        onLimpiarFiltros = onLimpiarFiltros,
                                        onReintentar = onReintentarConexion,
                                        modifier = Modifier.align(Alignment.Center),
                                    )
                                } else {
                                    RockolaTrackList(
                                        tracks = tracks,
                                        currentTrackPath = uiState.remoteState.currentTrack,
                                        queuePaths = uiState.remoteState.queue.toSet(),
                                        favorites = uiState.favoritosSet,
                                        ultimoFocusPath = uiState.ultimoItemFocoKey,
                                        primerFocus = listaFocus,
                                        onFocusTrack = { onFocoItem(it.path) },
                                        onClickTrack = onAlternarCola,
                                        onLongClickTrack = { trackContextMenu = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }

                            RockolaNowPlayingPanel(
                                uiState = uiState,
                                track = trackHero,
                                caratula = caratulaBitmap,
                                cargandoCaratula = cargandoCaratula,
                                onAlternarPausa = onAlternarPausa,
                                onBuscarPosicion = onBuscarPosicion,
                                onSiguiente = onSiguiente,
                                onAnterior = onAnterior,
                                onAlternarDjBara = onAlternarDjBara,
                                modifier =
                                    Modifier
                                        .weight(CarpinchoNavHelper.SPLIT_HERO_WEIGHT)
                                        .fillMaxHeight(),
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (uiState.remoteState.currentTrack != null) {
                                RockolaCompactPlayerBar(
                                    uiState = uiState,
                                    track = trackHero,
                                    onAlternarPausa = onAlternarPausa,
                                    onSiguiente = onSiguiente,
                                    onAnterior = onAnterior,
                                )
                            }
                            if (uiState.wsReconectando && !uiState.wsConectado && uiState.apiBaseUrl.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .background(CarpinchoColors.AmberMielSoft, RoundedCornerShape(12.dp))
                                            .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                            .padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = "Reconectando con La Rockola...",
                                        color = CarpinchoColors.AmberMiel,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    CarpinchoTvButton(onClick = onReintentarWs) {
                                        Text("Reintentar", fontSize = 12.sp)
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f)) {
                                if (uiState.mostrarCola) {
                                    RockolaQueueList(
                                        cola = colaTracks,
                                        primerFocus = listaFocus,
                                        onQuitar = onQuitarDeCola,
                                        onVolverBiblioteca = onAlternarVistaCola,
                                    )
                                } else if (tracks.isEmpty()) {
                                    RockolaEmptyState(
                                        hayFiltroActivo = hayFiltroActivo,
                                        sinServidor = uiState.apiBaseUrl.isBlank(),
                                        onLimpiarFiltros = onLimpiarFiltros,
                                        onReintentar = onReintentarConexion,
                                        modifier = Modifier.align(Alignment.Center),
                                    )
                                } else {
                                    RockolaTrackList(
                                        tracks = tracks,
                                        currentTrackPath = uiState.remoteState.currentTrack,
                                        queuePaths = uiState.remoteState.queue.toSet(),
                                        favorites = uiState.favoritosSet,
                                        ultimoFocusPath = uiState.ultimoItemFocoKey,
                                        primerFocus = listaFocus,
                                        onFocusTrack = { onFocoItem(it.path) },
                                        onClickTrack = onAlternarCola,
                                        onLongClickTrack = { trackContextMenu = it },
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    trackContextMenu?.let { item ->
        val enCola = item.path in uiState.remoteState.queue
        val esFav = item.path in uiState.favoritosSet
        AlertDialog(
            onDismissRequest = { trackContextMenu = null },
            containerColor = CarpinchoColors.BgElevated,
            titleContentColor = CarpinchoColors.TextPrimary,
            textContentColor = CarpinchoColors.TextSecondary,
            title = {
                Text(
                    text = item.tituloVisible,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CarpinchoTvButton(
                        onClick = {
                            trackContextMenu = null
                            onReproducirTrack(item)
                        },
                        containerColor = CarpinchoColors.AmberMielSoft,
                        borderColor = CarpinchoColors.AmberMiel.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Reproducir ahora", color = CarpinchoColors.AmberMiel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    CarpinchoTvButton(
                        onClick = {
                            trackContextMenu = null
                            onAlternarCola(item)
                        },
                        containerColor = CarpinchoColors.BgGrouped,
                        borderColor = CarpinchoColors.HairlineStrong,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.PlaylistAdd,
                            contentDescription = null,
                            tint = CarpinchoColors.TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (enCola) "Sacar de la cola" else "Agregar a la cola",
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 13.sp,
                        )
                    }
                    CarpinchoTvButton(
                        onClick = {
                            trackContextMenu = null
                            onAlternarFavorito(item)
                        },
                        containerColor = CarpinchoColors.BgGrouped,
                        borderColor = CarpinchoColors.HairlineStrong,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = if (esFav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = null,
                            tint = if (esFav) CarpinchoColors.AmberMiel else CarpinchoColors.TextPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (esFav) "Quitar de favoritas" else "Marcar como favorita",
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 13.sp,
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                CarpinchoTvButton(onClick = { trackContextMenu = null }) {
                    Text("Cerrar", fontSize = 13.sp)
                }
            },
        )
    }

    if (mostrarMenuOrden) {
        val modos = RockolaSortMode.entries
        SortMenuDialog(
            titulo = "Ordenar canciones",
            opciones = modos.map { it.etiqueta to (uiState.sortMode == it) },
            onSeleccionar = { idx ->
                mostrarMenuOrden = false
                onSeleccionarOrden(modos[idx])
            },
            onCancelar = { mostrarMenuOrden = false },
        )
    }
}
