/**
 * MainPlaybackDialogs.kt — Overlays modales de Dufs, Dr@gón y Links extraídos de `MainActivity`.
 */
package ar.carpincho.plaympv

import androidx.compose.runtime.Composable
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.PlaybackProgressPolicy
import ar.carpincho.plaympv.core.media.PlayerEngine
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.ui.DeleteConfirmDialog
import ar.carpincho.plaympv.feature.archivos.AppUiState
import ar.carpincho.plaympv.feature.archivos.BrowserViewModel
import ar.carpincho.plaympv.feature.dragon.DragonEpisodeContextDialog
import ar.carpincho.plaympv.feature.dragon.DragonFileItem
import ar.carpincho.plaympv.feature.dragon.DragonTorrentItem
import ar.carpincho.plaympv.feature.dragon.DragonViewModel
import ar.carpincho.plaympv.feature.links.LinkContextMenuDialog
import ar.carpincho.plaympv.feature.links.LinkItem
import ar.carpincho.plaympv.feature.links.LinksPostPlaybackDialog
import ar.carpincho.plaympv.feature.links.LinksUiState
import ar.carpincho.plaympv.feature.links.LinksViewModel
import ar.carpincho.plaympv.feature.links.SetLinkPositionDialog
import ar.carpincho.plaympv.player.ChoosePlayerDialog
import ar.carpincho.plaympv.player.PostPlaybackDialog
import ar.carpincho.plaympv.player.ResumeStateDialog
import ar.carpincho.plaympv.player.ResumeVideoDialog

@Composable
internal fun DufsModalsOverlay(
    uiState: AppUiState,
    vm: BrowserViewModel,
    modalState: MainModalState,
    onEjecutarReproduccion: (BrowserItem, Long, PlayerEngine?, Boolean) -> Unit,
    onSalirApp: () -> Unit,
) {
    uiState.resumePromptRelativePath?.let { ruta ->
        ResumeStateDialog(
            rutaRelativa = ruta,
            onRetomar = { vm.responderRetomar(retomar = true) },
            onDesdeCero = { vm.responderRetomar(retomar = false) },
        )
    }

    val postUrl = uiState.postPlaybackUrl
    if (postUrl != null && uiState.deleteConfirmUrl == null) {
        PostPlaybackDialog(
            urlArchivo = postUrl,
            permiteBorrar = uiState.allowDelete,
            onSeguir = vm::cerrarPostReproduccion,
            onPedirBorrado = vm::solicitarConfirmacionBorrado,
            onSalirApp = onSalirApp,
        )
    }

    uiState.deleteConfirmUrl?.let { urlBorrar ->
        val info = uiState.deleteConfirmInfo
        val detallesArchivo =
            if (info != null) {
                listOf(
                    "Servidor" to "${info.servidorAlias} (${info.servidorHost})",
                    "Ruta" to info.rutaCompletaDecodificada,
                    "Tamaño" to info.tamanoFormateado,
                    "Fecha" to info.fechaFormateada,
                )
            } else {
                emptyList()
            }
        DeleteConfirmDialog(
            urlArchivo = urlBorrar,
            subtituloCustom = "Se borrará del servidor este archivo; no se puede deshacer",
            detalles = detallesArchivo,
            requiereSegundoGesto = false,
            onConfirmar = vm::confirmarBorrado,
            onCancelar = vm::cancelarConfirmacionBorrado,
        )
    }

    modalState.itemParaReanudar?.let { (item, prog) ->
        ResumeVideoDialog(
            nombreArchivo = item.nombre,
            posSeg = prog.posSeg,
            durSeg = prog.durSeg,
            onContinuar = {
                modalState.itemParaReanudar = null
                onEjecutarReproduccion(item, prog.posSeg, null, false)
            },
            onDesdePrincipio = {
                modalState.itemParaReanudar = null
                onEjecutarReproduccion(item, 0L, null, false)
            },
            onCancelar = { modalState.itemParaReanudar = null },
        )
    }

    modalState.itemParaElegirMotor?.let { item ->
        ChoosePlayerDialog(
            nombreArchivo = item.nombre,
            onElegirMotor = { motor ->
                modalState.itemParaElegirMotor = null
                val prog: VideoProgress? = vm.progresoPara(item.url)
                val startSeg =
                    if (prog != null &&
                        PlaybackProgressPolicy.esReanudable(prog) &&
                        motor != PlayerEngine.EXTERNAL
                    ) {
                        prog.posSeg
                    } else {
                        0L
                    }
                onEjecutarReproduccion(item, startSeg, motor, false)
            },
            onCancelar = { modalState.itemParaElegirMotor = null },
        )
    }
}

@Composable
internal fun DragonModalsOverlay(
    dragonVm: DragonViewModel,
    modalState: MainModalState,
    onEjecutarReproduccionDragon: (DragonTorrentItem, DragonFileItem, Long, PlayerEngine?) -> Unit,
) {
    modalState.episodioParaReanudar?.let { (serie, file) ->
        ResumeVideoDialog(
            nombreArchivo = file.filename,
            posSeg = serie.playbackTime.toLong(),
            durSeg = 0L,
            onContinuar = {
                modalState.episodioParaReanudar = null
                onEjecutarReproduccionDragon(serie, file, serie.playbackTime.toLong(), null)
            },
            onDesdePrincipio = {
                modalState.episodioParaReanudar = null
                onEjecutarReproduccionDragon(serie, file, 0L, null)
            },
            onCancelar = { modalState.episodioParaReanudar = null },
        )
    }

    modalState.episodioParaMenuContextual?.let { (serie, file) ->
        DragonEpisodeContextDialog(
            file = file,
            esActual = serie.historyIndex == file.index,
            onElegirReproductor = {
                modalState.episodioParaMenuContextual = null
                modalState.episodioParaElegirMotor = serie to file
            },
            onDescargar = {
                modalState.episodioParaMenuContextual = null
                dragonVm.iniciarDescarga(serie, file)
            },
            onMarcarActual = {
                modalState.episodioParaMenuContextual = null
                dragonVm.marcarComoActual(serie, file)
            },
            onCancelar = { modalState.episodioParaMenuContextual = null },
        )
    }

    modalState.episodioParaElegirMotor?.let { (serie, file) ->
        ChoosePlayerDialog(
            nombreArchivo = file.filename,
            onElegirMotor = { motor ->
                modalState.episodioParaElegirMotor = null
                val startSeg =
                    if (
                        motor != PlayerEngine.EXTERNAL &&
                        serie.historyIndex == file.index &&
                        serie.playbackTime >= 5.0
                    ) {
                        serie.playbackTime.toLong()
                    } else {
                        0L
                    }
                onEjecutarReproduccionDragon(serie, file, startSeg, motor)
            },
            onCancelar = { modalState.episodioParaElegirMotor = null },
        )
    }
}

@Composable
internal fun LinksModalsOverlay(
    linksUiState: LinksUiState,
    linksVm: LinksViewModel,
    autoplayEnabled: Boolean,
    shuffleEnabled: Boolean,
    modalState: MainModalState,
    onLanzarReproduccionLink: (LinkItem, Boolean) -> Unit,
    onEjecutarReproduccionLink: (LinkItem, Long, Boolean) -> Unit,
) {
    modalState.linkParaReanudar?.let { (link, posSeg) ->
        val durSeg = linksVm.progresoPara(link)?.durationSec?.toLong() ?: 0L
        ResumeVideoDialog(
            nombreArchivo = link.tituloVisible,
            posSeg = posSeg,
            durSeg = durSeg,
            onContinuar = {
                modalState.linkParaReanudar = null
                onEjecutarReproduccionLink(link, posSeg, false)
            },
            onDesdePrincipio = {
                modalState.linkParaReanudar = null
                onEjecutarReproduccionLink(link, 0L, false)
            },
            onCancelar = { modalState.linkParaReanudar = null },
        )
    }

    val postLink = linksUiState.postPlaybackLink
    if (postLink != null && linksUiState.deleteConfirmLink == null) {
        val siguienteLink =
            linksVm.siguienteLinkPara(
                actual = postLink,
                shuffle = shuffleEnabled,
            )
        LinksPostPlaybackDialog(
            linkActual = postLink,
            siguienteLink = siguienteLink,
            autoplayCountdownActivo =
                linksUiState.postPlaybackAutoplayCountdown && autoplayEnabled,
            onReproducirSiguiente = { siguiente ->
                linksVm.cerrarPostReproduccion()
                onLanzarReproduccionLink(siguiente, false)
            },
            onCerrarYBorrar = linksVm::solicitarConfirmacionBorrado,
            onCancelar = linksVm::cerrarPostReproduccion,
        )
    }

    modalState.linkParaMenuContextual?.let { linkMenu ->
        val prog = linksVm.progresoPara(linkMenu)
        LinkContextMenuDialog(
            link = linkMenu,
            estaVisto = prog?.completed == true,
            onDefinirPosicion = {
                modalState.linkParaMenuContextual = null
                modalState.linkParaDefinirPosicion = linkMenu
            },
            onAlternarVisto = {
                modalState.linkParaMenuContextual = null
                linksVm.marcarComoVisto(linkMenu, visto = !(prog?.completed == true))
            },
            onAlternarOculto = {
                modalState.linkParaMenuContextual = null
                linksVm.alternarOculto(linkMenu)
            },
            onActualizarDatos = {
                modalState.linkParaMenuContextual = null
                linksVm.actualizarDatosLink(linkMenu)
            },
            onEliminar = {
                modalState.linkParaMenuContextual = null
                linksVm.solicitarBorradoDirecto(linkMenu)
            },
            onCancelar = { modalState.linkParaMenuContextual = null },
        )
    }

    modalState.linkParaDefinirPosicion?.let { linkPos ->
        val prog = linksVm.progresoPara(linkPos)
        SetLinkPositionDialog(
            link = linkPos,
            posInicialSeg = prog?.currentSec?.toLong() ?: linkPos.timestampSec,
            duracionSeg = prog?.durationSec?.toLong() ?: 0L,
            onGuardar = { seg ->
                modalState.linkParaDefinirPosicion = null
                linksVm.definirPosicion(linkPos, seg)
            },
            onCancelar = { modalState.linkParaDefinirPosicion = null },
        )
    }

    linksUiState.deleteConfirmLink?.let { delLink ->
        val ytId = delLink.youtubeId?.takeIf { it.isNotBlank() }
        val duplicados =
            if (ytId != null) {
                linksUiState.links.count { it.youtubeId == ytId }
            } else {
                0
            }
        val servidorLinks = linksUiState.serverAlias.ifBlank { linksUiState.apiBaseUrl }
        val detallesLink =
            listOf(
                "Título" to delLink.tituloVisible,
                "URL" to delLink.url,
                "ID" to "#${delLink.id}",
                "Servidor" to servidorLinks,
            )
        val advertenciaDuplicado =
            if (duplicados > 1) {
                "⚠️ Hay $duplicados enlaces con el mismo YouTube ID ($ytId). Solo se borrará el #${delLink.id}."
            } else {
                null
            }
        DeleteConfirmDialog(
            urlArchivo = delLink.url,
            nombreVisible = delLink.tituloVisible,
            detalles = detallesLink,
            advertenciaExtra = advertenciaDuplicado,
            onConfirmar = linksVm::confirmarBorrado,
            onCancelar = linksVm::cancelarConfirmacionBorrado,
        )
    }
}
