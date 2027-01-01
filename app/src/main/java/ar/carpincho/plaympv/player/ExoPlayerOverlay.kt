/**
 * ExoPlayerOverlay.kt — OSD, selector de pistas y helpers de stats/MIME para `ExoPlayerActivity`.
 */
package ar.carpincho.plaympv.player

import androidx.annotation.OptIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import ar.carpincho.plaympv.core.media.ExoStatsFormatter
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import java.util.Locale

internal data class ExoTrackOption(
    val group: Tracks.Group,
    val trackIndex: Int,
    val etiqueta: String,
    val seleccionada: Boolean,
)

@OptIn(UnstableApi::class)
internal object ExoPlayerUtils {
    fun inferirMimeSubtitulo(nombre: String): String {
        val lower = nombre.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            lower.endsWith(".ass") || lower.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    fun extraerPistas(
        tracks: Tracks,
        tipo: Int,
    ): List<ExoTrackOption> {
        val lista = mutableListOf<ExoTrackOption>()
        var contador = 1
        tracks.groups.filter { it.type == tipo }.forEach { group ->
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                val label = format.label ?: format.language ?: "Pista ${contador++}"
                val lang = format.language?.let { " [$it]" }.orEmpty()
                val texto = if (lang.isNotEmpty() && label.contains(lang)) label else "$label$lang"
                lista +=
                    ExoTrackOption(
                        group = group,
                        trackIndex = i,
                        etiqueta = texto,
                        seleccionada = group.isTrackSelected(i),
                    )
            }
        }
        return lista
    }

    fun construirStatsExo(player: ExoPlayer): List<String> {
        val vf = player.videoFormat
        val af = player.audioFormat
        val vc = player.videoDecoderCounters
        val res = if (vf != null && vf.width > 0 && vf.height > 0) "${vf.width}x${vf.height}" else "-"
        val fps = if (vf != null && vf.frameRate > 0f) String.format(Locale.US, "%.2f fps", vf.frameRate) else "-"
        val vCodec = vf?.sampleMimeType?.removePrefix("video/") ?: "-"
        val color = vf?.colorInfo?.let { ExoStatsFormatter.etiquetaColorTransfer(it.colorTransfer) } ?: "Auto"
        val vBitrate = ExoStatsFormatter.formatearBitrate(vf?.bitrate ?: -1)
        val dropped = vc?.droppedBufferCount ?: 0
        val rendered = vc?.renderedOutputBufferCount ?: 0
        val aCodec = af?.sampleMimeType?.removePrefix("audio/") ?: "-"
        val aCh = if (af != null && af.channelCount > 0) "${af.channelCount}ch" else "-"
        val aHz = if (af != null && af.sampleRate > 0) "${af.sampleRate}Hz" else "-"
        val buf =
            "${player.bufferedPercentage}% (${
                ExoStatsFormatter.formatearBufferAdelante(
                    player.bufferedPosition,
                    player.currentPosition,
                )
            })"
        return listOf(
            "Video: $vCodec · $res · $fps",
            "Color: $color · Bitrate: $vBitrate",
            "Frames: $rendered ok · $dropped drop",
            "Audio: $aCodec · $aCh · $aHz",
            "Buffer: $buf",
        )
    }
}

@Composable
internal fun ExoOsdOverlay(
    titulo: String,
    posSeg: Long,
    durSeg: Long,
    pausado: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    mostrarShuffle: Boolean,
    shuffleActivo: Boolean,
    zoomActivo: Boolean,
    mostrarStats: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onTogglePause: () -> Unit,
    onSeek: (Int) -> Unit,
    onSeekAbsolute: (Long) -> Unit,
    onToggleResize: () -> Unit,
    onToggleStats: () -> Unit,
    onAbrirAudio: () -> Unit,
    onAbrirSubtitulos: () -> Unit,
    onSalir: () -> Unit,
    onSalirFocusChanged: (Boolean) -> Unit,
    focusSeekOnShow: Boolean = false,
    onSeekFocusHandled: () -> Unit = {},
) {
    PlayerOsdScaffold(
        titulo = titulo,
        esImagen = false,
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
    ) { _, osdIconPad ->
        CarpinchoTvButton(
            onClick = onToggleResize,
            containerColor = if (zoomActivo) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
            borderColor = if (zoomActivo) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
            contentPadding = osdIconPad,
        ) {
            Icon(Icons.Rounded.AspectRatio, contentDescription = "Ajuste de pantalla", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(
            onClick = onToggleStats,
            containerColor = if (mostrarStats) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
            borderColor = if (mostrarStats) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
            contentPadding = osdIconPad,
        ) {
            Icon(Icons.Rounded.Info, contentDescription = "Stats", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(onClick = onAbrirAudio, contentPadding = osdIconPad) {
            Icon(Icons.Rounded.Audiotrack, contentDescription = "Audio", modifier = Modifier.size(20.dp))
        }
        CarpinchoTvButton(onClick = onAbrirSubtitulos, contentPadding = osdIconPad) {
            Icon(Icons.Rounded.Subtitles, contentDescription = "Subtítulos", modifier = Modifier.size(20.dp))
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
internal fun ExoTrackSelectionOverlay(
    player: ExoPlayer,
    tipo: Int,
    onAplicado: () -> Unit,
    onDismiss: () -> Unit,
) {
    val opciones = ExoPlayerUtils.extraerPistas(player.currentTracks, tipo)
    PlayerTrackSelectorDialog(
        titulo = if (tipo == C.TRACK_TYPE_AUDIO) "Pistas de audio" else "Subtítulos",
        opciones =
            opciones.mapIndexed { idx, opt ->
                PlayerTrackDialogItem(
                    id = "${idx}_${opt.etiqueta}",
                    label = opt.etiqueta,
                    selected = opt.seleccionada,
                    payload = opt,
                )
            },
        permitirDesactivar = tipo == C.TRACK_TYPE_TEXT,
        textoDesactivar = "Desactivar subtítulos",
        onSeleccionar = { opcion ->
            val builder = player.trackSelectionParameters.buildUpon()
            if (opcion == null) {
                builder.setTrackTypeDisabled(tipo, true)
            } else {
                builder.setTrackTypeDisabled(tipo, false)
                builder.setOverrideForType(
                    TrackSelectionOverride(opcion.group.mediaTrackGroup, opcion.trackIndex),
                )
            }
            player.trackSelectionParameters = builder.build()
            onAplicado()
        },
        onDismiss = onDismiss,
        mostrarBotonCerrar = true,
        usarAcentoAmberSeleccion = true,
        dialogWidthDp = 440,
        listHeightDp = 260,
    )
}
