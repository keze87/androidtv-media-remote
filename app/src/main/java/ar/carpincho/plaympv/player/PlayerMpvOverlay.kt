/**
 * PlayerMpvOverlay.kt — OSD y diálogo de encuadre/geometría para libmpv.
 */
package ar.carpincho.plaympv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import java.util.Locale

@Composable
internal fun PlayerOsdOverlay(
    titulo: String,
    esImagen: Boolean,
    hayCapitulos: Boolean,
    posSeg: Long,
    durSeg: Long,
    pausado: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    mostrarShuffle: Boolean,
    shuffleActivo: Boolean,
    panscan: Double,
    zoom: Double,
    mostrarStats: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onTogglePause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSeekAbsolute: (Long) -> Unit,
    onCiclarPanscan: () -> Unit,
    onCiclarZoom: () -> Unit,
    onToggleStats: () -> Unit,
    onAbrirEncuadre: () -> Unit,
    onAbrirAudio: () -> Unit,
    onAbrirSubtitulos: () -> Unit,
    onAbrirCapitulos: () -> Unit,
    onSalir: () -> Unit,
    onSalirFocusChanged: (Boolean) -> Unit,
    focusSeekOnShow: Boolean = false,
    onSeekFocusHandled: () -> Unit = {},
) {
    PlayerOsdScaffold(
        titulo = titulo,
        esImagen = esImagen,
        posSeg = posSeg,
        durSeg = durSeg,
        pausado = pausado,
        hasPrevious = hasPrevious,
        hasNext = hasNext,
        mostrarShuffle = mostrarShuffle,
        shuffleActivo = shuffleActivo,
        onPrevious = onPrevious,
        onNext = onNext,
        onToggleShuffle = onToggleShuffle,
        onTogglePause = onTogglePause,
        onSeek = onSeek,
        onSeekAbsolute = onSeekAbsolute,
        onSalir = onSalir,
        onSalirFocusChanged = onSalirFocusChanged,
        focusSeekOnShow = focusSeekOnShow,
        onSeekFocusHandled = onSeekFocusHandled,
        leadingActions = { _, osdIconPad ->
            if (!esImagen && hayCapitulos) {
                CarpinchoTvButton(onClick = onAbrirCapitulos, contentPadding = osdIconPad) {
                    Icon(Icons.Rounded.VideoLibrary, contentDescription = "Capítulos", modifier = Modifier.size(20.dp))
                }
            }
        },
    ) { focusPlay, osdIconPad ->
        CarpinchoTvButton(
            onClick = onCiclarZoom,
            containerColor = if (zoom != 0.0) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
            borderColor = if (zoom != 0.0) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
            contentPadding = osdIconPad,
            modifier = if (esImagen) Modifier.focusRequester(focusPlay) else Modifier,
        ) {
            Icon(Icons.Rounded.ZoomIn, contentDescription = "Zoom", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(
            onClick = onCiclarPanscan,
            containerColor = if (panscan > 0.0) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
            borderColor = if (panscan > 0.0) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
            contentPadding = osdIconPad,
        ) {
            Icon(Icons.Rounded.AspectRatio, contentDescription = "Panscan", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(onClick = onAbrirEncuadre, contentPadding = osdIconPad) {
            Icon(Icons.Rounded.CropFree, contentDescription = "Encuadre X/Y y Flip", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(
            onClick = onToggleStats,
            containerColor = if (mostrarStats) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
            borderColor = if (mostrarStats) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
            contentPadding = osdIconPad,
        ) {
            Icon(Icons.Rounded.Info, contentDescription = "Stats", modifier = Modifier.size(20.dp))
        }
        if (!esImagen) {
            CarpinchoTvButton(onClick = onAbrirAudio, contentPadding = osdIconPad) {
                Icon(Icons.Rounded.Audiotrack, contentDescription = "Audio", modifier = Modifier.size(20.dp))
            }
            CarpinchoTvButton(onClick = onAbrirSubtitulos, contentPadding = osdIconPad) {
                Icon(Icons.Rounded.Subtitles, contentDescription = "Subtítulos", modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Selector de capítulos que salta directamente al índice de capítulo de libmpv. */
@Composable
internal fun MpvChapterSelectorOverlay(
    capitulos: List<MpvChapter>,
    indiceActual: Int,
    onSeleccionar: (MpvChapter) -> Unit,
    onDismiss: () -> Unit,
) {
    PlayerTrackSelectorDialog(
        titulo = "Capítulos",
        opciones =
            capitulos.map { capitulo ->
                PlayerTrackDialogItem(
                    id = capitulo.index.toString(),
                    label = "${MpvChapterHelper.formatearTiempo(capitulo.timeSeconds)} · ${capitulo.title}",
                    selected = capitulo.index == indiceActual,
                    payload = capitulo,
                )
            },
        permitirDesactivar = false,
        textoDesactivar = "",
        onSeleccionar = { capitulo -> capitulo?.let(onSeleccionar) },
        onDismiss = onDismiss,
    )
}

@Composable
internal fun VideoGeometryDialog(
    panX: Double,
    panY: Double,
    zoom: Double,
    flipX: Boolean,
    flipY: Boolean,
    onMover: (Double, Double) -> Unit,
    onAjustarZoom: (Double) -> Unit,
    onToggleFlipX: () -> Unit,
    onToggleFlipY: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val maxDialogHeight = (LocalConfiguration.current.screenHeightDp.dp * 0.84f)
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxDialogHeight)
                    .verticalScroll(rememberScrollState())
                    .background(CarpinchoColors.BgElevated, RoundedCornerShape(22.dp))
                    .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(22.dp))
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Encuadre, zoom y volteo", color = CarpinchoColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = String.format(Locale.US, "X: %.2f   Y: %.2f   Zoom: %.2f", panX, panY, zoom),
                color = CarpinchoColors.TextSecondary,
                fontSize = 13.sp,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CarpinchoTvButton(onClick = { onMover(0.0, -0.05) }) {
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Arriba", modifier = Modifier.size(20.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CarpinchoTvButton(onClick = { onMover(-0.05, 0.0) }) {
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                            contentDescription = "Izquierda",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    CarpinchoTvButton(onClick = onReset) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = "Restablecer", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Reset", fontSize = 13.sp)
                    }
                    CarpinchoTvButton(onClick = { onMover(0.05, 0.0) }) {
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Derecha", modifier = Modifier.size(20.dp))
                    }
                }
                CarpinchoTvButton(onClick = { onMover(0.0, 0.05) }) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Abajo", modifier = Modifier.size(20.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CarpinchoTvButton(onClick = { onAjustarZoom(-0.10) }, modifier = Modifier.weight(1f)) {
                    Text("Zoom -", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                CarpinchoTvButton(onClick = { onAjustarZoom(0.10) }, modifier = Modifier.weight(1f)) {
                    Text("Zoom +", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CarpinchoTvButton(
                    onClick = onToggleFlipX,
                    modifier = Modifier.weight(1f),
                    containerColor = if (flipX) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                    contentColor = if (flipX) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                ) {
                    Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Flip X", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                CarpinchoTvButton(
                    onClick = onToggleFlipY,
                    modifier = Modifier.weight(1f),
                    containerColor = if (flipY) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                    contentColor = if (flipY) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                ) {
                    Icon(Icons.Rounded.Flip, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Flip Y", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun MpvTrackSelectorOverlay(
    mpv: MPV,
    tipo: String,
    pistas: List<MpvTrack>,
    extrasManuales: List<ExternalSubExtra>,
    onPistasActualizadas: (List<MpvTrack>) -> Unit,
    onDismiss: () -> Unit,
) {
    val filtradas = pistas.filter { it.type == tipo }
    PlayerTrackSelectorDialog(
        titulo = if (tipo == "audio") "Pistas de audio" else "Subtítulos",
        opciones =
            filtradas.map { t ->
                PlayerTrackDialogItem(
                    id = t.id.toString(),
                    label = t.title,
                    selected = t.selected,
                    payload = t.id,
                )
            },
        permitirDesactivar = tipo == "sub",
        textoDesactivar = "Desactivados",
        onSeleccionar = { trackId ->
            if (tipo == "audio") {
                if (trackId != null) mpv.setPropertyInt("aid", trackId)
            } else if (trackId == null || trackId <= 0) {
                mpv.setPropertyString("sid", "no")
            } else {
                mpv.setPropertyInt("sid", trackId)
            }
            onPistasActualizadas(leerPistasMpv(mpv))
        },
        extraContent =
            if (extrasManuales.isNotEmpty()) {
                {
                    item {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Externos en esta carpeta",
                            color = CarpinchoColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    items(extrasManuales, key = { it.url }) { ext ->
                        CarpinchoTvButton(
                            onClick = {
                                mpv.command("sub-add", ext.url, "select", ext.nombre)
                                onPistasActualizadas(leerPistasMpv(mpv))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = "+  ${ext.nombre}",
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            } else {
                null
            },
        onDismiss = onDismiss,
    )
}

internal fun leerPistasMpv(mpv: MPV): List<MpvTrack> {
    val node = mpv.getPropertyNode("track-list") as? MPVNode.ArrayNode ?: return emptyList()
    return node.value.mapNotNull { item ->
        val map = (item as? MPVNode.MapNode)?.value ?: return@mapNotNull null
        val id = (map["id"] as? MPVNode.IntNode)?.value?.toInt() ?: return@mapNotNull null
        val type = (map["type"] as? MPVNode.StringNode)?.value ?: return@mapNotNull null
        val title = (map["title"] as? MPVNode.StringNode)?.value
        val lang = (map["lang"] as? MPVNode.StringNode)?.value
        val codec = (map["codec"] as? MPVNode.StringNode)?.value
        val selected = (map["selected"] as? MPVNode.BooleanNode)?.value ?: false
        val label =
            listOfNotNull(
                title?.takeIf { it.isNotBlank() },
                lang?.uppercase(),
                codec?.uppercase(),
            ).joinToString(" · ").ifEmpty { "Pista $id" }
        MpvTrack(id = id, type = type, title = label, lang = lang, selected = selected)
    }
}

/** Lee `chapter-list` como nodos libmpv y descarta entradas incompletas o con tiempo inválido. */
internal fun leerCapitulosMpv(mpv: MPV): List<MpvChapter> {
    val node = mpv.getPropertyNode("chapter-list") as? MPVNode.ArrayNode ?: return emptyList()
    val entradas =
        node.value.map { item ->
            val mapa = (item as? MPVNode.MapNode)?.value
            val tiempo =
                when (val valor = mapa?.get("time")) {
                    is MPVNode.DoubleNode -> valor.value
                    is MPVNode.IntNode -> valor.value.toDouble()
                    else -> null
                }
            val titulo = (mapa?.get("title") as? MPVNode.StringNode)?.value
            mapOf("time" to tiempo, "title" to titulo)
        }
    return MpvChapterHelper.parsearEntradas(entradas)
}

/** Devuelve el índice actual informado por libmpv, o `-1` cuando todavía no hay capítulo activo. */
internal fun leerIndiceCapituloActualMpv(mpv: MPV): Int =
    (mpv.getPropertyNode("chapter") as? MPVNode.IntNode)?.value?.toInt() ?: -1
