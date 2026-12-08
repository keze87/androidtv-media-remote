/**
 * PlayerDialogs.kt — Modales de reproducción y ajustes de reproductores para El Quincho del Carpincho.
 *
 * Agrupa reanudación de video (`ResumeVideoDialog`), retomar carpeta (`ResumeStateDialog`), lista
 * "Seguir viendo" (`ContinueWatchingDialog`), menú post-reproducción (`PostPlaybackDialog`),
 * selector de motor (`ChoosePlayerDialog`) y configuración `libmpv`/subtítulos (`PlayerSettingsDialog`).
 *
 * Uso: invocar desde `MainActivity`, `BrowserScreen` y `DragonScreen`.
 */
package ar.carpincho.plaympv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.MediaInspector
import ar.carpincho.plaympv.core.media.PlayerEngine
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.SubtitleStylePresets
import ar.carpincho.plaympv.core.media.SystemFontScanner
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.ui.CarpinchoDialogFrame
import ar.carpincho.plaympv.core.ui.ignoreOrphanLongPressConfirm
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton

@Composable
fun ResumeVideoDialog(
    nombreArchivo: String,
    posSeg: Long,
    durSeg: Long,
    onContinuar: () -> Unit,
    onDesdePrincipio: () -> Unit,
    onCancelar: () -> Unit,
) {
    val focusContinuar = remember { FocusRequester() }
    val tiempoPos = remember(posSeg) { MediaInspector.formatearDuracion(posSeg * 1000L) ?: "00:00" }
    val tiempoDur = remember(durSeg) { MediaInspector.formatearDuracion(durSeg * 1000L) ?: "--:--" }

    LaunchedEffect(Unit) {
        runCatching { focusContinuar.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = "¿Continuar reproduciendo?",
        subtitulo = "Dejaste '$nombreArchivo' en $tiempoPos de $tiempoDur.",
        onDismiss = onCancelar,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CarpinchoTvButton(
                onClick = onContinuar,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focusContinuar),
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                borderColor = Color.Transparent,
            ) {
                Text("Continuar desde $tiempoPos", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            CarpinchoTvButton(
                onClick = onDesdePrincipio,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Empezar desde el principio", fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun ResumeStateDialog(
    rutaRelativa: String,
    onRetomar: () -> Unit,
    onDesdeCero: () -> Unit,
) {
    val focusRetomar = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRetomar.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = "¿Retomamos donde quedaste?",
        subtitulo = "Tu última sesión quedó en:\n$rutaRelativa",
        onDismiss = onDesdeCero,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CarpinchoTvButton(
                onClick = onRetomar,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRetomar),
                containerColor = CarpinchoColors.MateGreenSoft,
                borderColor = CarpinchoColors.MateGreen.copy(alpha = 0.5f),
            ) {
                Text("Continuar ahí", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
            CarpinchoTvButton(
                onClick = onDesdeCero,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Ir a la raíz (Costa Principal)", fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun ContinueWatchingDialog(
    elementos: List<Pair<String, VideoProgress>>,
    onReproducir: (String, VideoProgress) -> Unit,
    onQuitar: (String) -> Unit,
    onCerrar: () -> Unit,
) {
    val focusPrimero = remember { FocusRequester() }
    LaunchedEffect(elementos.size) {
        if (elementos.isNotEmpty()) {
            runCatching { focusPrimero.requestFocus() }
        }
    }

    CarpinchoDialogFrame(
        titulo = "Seguir viendo",
        subtitulo = "Videos pendientes en este servidor.",
        onDismiss = onCerrar,
    ) {
        if (elementos.isEmpty()) {
            Text("No hay videos pendientes.", color = CarpinchoColors.TextSecondary, fontSize = 14.sp)
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(elementos, key = { it.first }) { (url, prog) ->
                    val nombre = prog.nombre.ifBlank { UrlAuthHelper.extraerNombreArchivo(url) }
                    val tPos = MediaInspector.formatearDuracion(prog.posSeg * 1000L) ?: "00:00"
                    val tDur = MediaInspector.formatearDuracion(prog.durSeg * 1000L) ?: "--:--"
                    val idxZero = elementos.firstOrNull()?.first == url

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CarpinchoTvButton(
                            onClick = { onReproducir(url, prog) },
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .then(if (idxZero) Modifier.focusRequester(focusPrimero) else Modifier),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = nombre,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$tPos / $tDur",
                                    fontSize = 11.sp,
                                    color = CarpinchoColors.TextSecondary,
                                )
                            }
                        }
                        CarpinchoTvButton(
                            onClick = { onQuitar(url) },
                            contentPadding = PaddingValues(10.dp),
                            focusedContainerColor = CarpinchoColors.CoralDanger,
                            focusedContentColor = Color.White,
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Quitar de seguir viendo", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            CarpinchoTvButton(onClick = onCerrar) {
                Text("Cerrar", fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun PostPlaybackDialog(
    urlArchivo: String,
    permiteBorrar: Boolean,
    onSeguir: () -> Unit,
    onPedirBorrado: () -> Unit,
    onSalirApp: () -> Unit,
    nombreVisible: String? = null,
) {
    val focusSeguir = remember { FocusRequester() }
    val nombre =
        remember(urlArchivo, nombreVisible) {
            nombreVisible?.takeIf { it.isNotBlank() } ?: UrlAuthHelper.extraerNombreArchivo(urlArchivo)
        }

    LaunchedEffect(Unit) {
        runCatching { focusSeguir.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = "¿Cómo seguimos?",
        subtitulo = "Terminó la reproducción de '$nombre'.",
        onDismiss = onSeguir,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CarpinchoTvButton(
                onClick = onSeguir,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focusSeguir),
                containerColor = CarpinchoColors.MateGreenSoft,
                borderColor = CarpinchoColors.MateGreen.copy(alpha = 0.5f),
            ) {
                Text("Seguir explorando", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }

            if (permiteBorrar) {
                CarpinchoTvButton(
                    onClick = onPedirBorrado,
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = CarpinchoColors.CoralDangerSoft,
                    borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.5f),
                    focusedContainerColor = CarpinchoColors.CoralDanger,
                    focusedContentColor = Color.White,
                ) {
                    Text("Eliminar archivo del servidor", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            CarpinchoTvButton(
                onClick = onSalirApp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Salir de la aplicación", fontSize = 15.sp)
            }
        }
    }
}

@Composable
fun ChoosePlayerDialog(
    nombreArchivo: String,
    onElegirMotor: (PlayerEngine) -> Unit,
    onCancelar: () -> Unit,
) {
    val primerFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { primerFocus.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = "Abrir con…",
        subtitulo = nombreArchivo,
        onDismiss = onCancelar,
    ) {
        Column(
            modifier = Modifier.ignoreOrphanLongPressConfirm(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CarpinchoTvButton(
                onClick = { onElegirMotor(PlayerEngine.LIBMPV) },
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                borderColor = Color.Transparent,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(primerFocus),
            ) {
                Text("Integrado (libmpv)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            CarpinchoTvButton(
                onClick = { onElegirMotor(PlayerEngine.EXOPLAYER) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("ExoPlayer (4K60)", fontSize = 14.sp)
            }
            CarpinchoTvButton(
                onClick = { onElegirMotor(PlayerEngine.EXTERNAL) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("App externa", fontSize = 14.sp)
            }
            CarpinchoTvButton(
                onClick = onCancelar,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancelar", fontSize = 14.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerSettingsDialog(
    settingsActual: PlayerSettings,
    onGuardar: (PlayerSettings) -> Unit,
    onCancelar: () -> Unit,
) {
    val inicial = remember(settingsActual) { settingsActual.sanitized() }
    var demuxerMiB by remember { mutableIntStateOf(inicial.demuxerMaxMiB) }
    var vo by remember { mutableStateOf(inicial.vo) }
    var profileFast by remember { mutableStateOf(inicial.profileFast) }
    var playerEngine by remember { mutableStateOf(inicial.effectiveEngine()) }
    var subFontSize by remember { mutableIntStateOf(inicial.subFontSize) }
    var subColor by remember { mutableStateOf(inicial.subColor) }
    var subFont by remember { mutableStateOf(inicial.subFont) }
    var forceNative4k by remember { mutableStateOf(inicial.forceNative4kSurface) }
    var autoplayEnabled by remember { mutableStateOf(inicial.autoplayEnabled) }
    var shuffleEnabled by remember { mutableStateOf(inicial.shuffleEnabled) }
    var openYouTubeInMobileWeb by remember { mutableStateOf(inicial.openYouTubeInMobileWeb) }
    val context = LocalContext.current
    val fuentesSistema = remember { SystemFontScanner.explorarFuentesSistema(context) }

    val chipPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)

    CarpinchoDialogFrame(
        titulo = "Ajustes de reproducción",
        subtitulo = "Elegí el motor y personalizá las opciones compatibles.",
        onDismiss = onCancelar,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                modifier =
                    Modifier
                        .heightIn(max = 310.dp)
                        .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Reproductor predeterminado", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        PlayerEngine.LIBMPV to "Integrado (libmpv)",
                        PlayerEngine.EXOPLAYER to "ExoPlayer (4K60)",
                        PlayerEngine.EXTERNAL to "App externa",
                    ).forEach { (motor, label) ->
                        val activo = playerEngine == motor
                        CarpinchoTvButton(
                            onClick = { playerEngine = motor },
                            containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                            contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                            borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                            contentPadding = chipPadding,
                        ) {
                            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                if (playerEngine == PlayerEngine.LIBMPV) {
                    Text("Buffer de red libmpv (demuxer-max-bytes)", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(80, 150, 200, 350).forEach { mib ->
                            val activo = demuxerMiB == mib
                            CarpinchoTvButton(
                                onClick = { demuxerMiB = mib },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text("${mib}M", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Text("Motor de video libmpv (HDR)", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("gpu-next" to "gpu-next (HDR)", "gpu" to "gpu (Clásico)").forEach { (valor, label) ->
                            val activo = vo == valor
                            CarpinchoTvButton(
                                onClick = { vo = valor },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Text("Perfil de calidad libmpv", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(false to "Calidad (default)", true to "Rápido (fast)").forEach { (fastVal, label) ->
                            val activo = profileFast == fastVal
                            CarpinchoTvButton(
                                onClick = { profileFast = fastVal },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Text("Resolución de salida libmpv", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(false to "Auto (1080p TV)", true to "4K Nativo (Surface)").forEach { (nativo, label) ->
                            val activo = forceNative4k == nativo
                            CarpinchoTvButton(
                                onClick = { forceNative4k = nativo },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else if (playerEngine == PlayerEngine.EXOPLAYER) {
                    Text(
                        text = "ExoPlayer usa decodificación por hardware 4K60 directa sin opciones de shaders libmpv.",
                        color = CarpinchoColors.TextTertiary,
                        fontSize = 12.sp,
                    )
                } else {
                    Text(
                        text = "Las apps externas gestionan su propio buffer, renderizado y subtítulos.",
                        color = CarpinchoColors.TextTertiary,
                        fontSize = 12.sp,
                    )
                }

                if (playerEngine != PlayerEngine.EXTERNAL) {
                    Text("Lista de reproducción (Autoplay)", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf(true to "Continuar carpeta", false to "Solo un archivo").forEach { (valor, label) ->
                            val activo = autoplayEnabled == valor
                            CarpinchoTvButton(
                                onClick = { autoplayEnabled = valor },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        CarpinchoTvButton(
                            onClick = { shuffleEnabled = !shuffleEnabled },
                            containerColor = if (shuffleEnabled) CarpinchoColors.MateGreenSoft else CarpinchoColors.BgGrouped,
                            contentColor = CarpinchoColors.TextPrimary,
                            borderColor = if (shuffleEnabled) CarpinchoColors.MateGreen else CarpinchoColors.HairlineStrong,
                            contentPadding = chipPadding,
                        ) {
                            Text(
                                if (shuffleEnabled) "Shuffle: Activado" else "Shuffle: Orden carpeta",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    Text("Subtítulos · Tamaño", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SubtitleStylePresets.sizes.forEach { opcion ->
                            val activo = subFontSize == opcion.size
                            CarpinchoTvButton(
                                onClick = { subFontSize = opcion.size },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text(opcion.etiqueta, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    Text("Subtítulos · Color", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SubtitleStylePresets.colors.forEach { opcion ->
                            val activo = subColor.equals(opcion.hex, ignoreCase = true)
                            val swatchColor = Color(android.graphics.Color.parseColor(opcion.hex))
                            CarpinchoTvButton(
                                onClick = { subColor = opcion.hex },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .size(10.dp)
                                                .background(swatchColor, CircleShape)
                                                .border(1.dp, CarpinchoColors.BgCanvas.copy(alpha = 0.6f), CircleShape),
                                    )
                                    Text(opcion.etiqueta, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    Text("Subtítulos · Fuente", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        fuentesSistema.forEach { opcion ->
                            val activo = subFont == opcion.mpvName
                            CarpinchoTvButton(
                                onClick = { subFont = opcion.mpvName },
                                containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                                contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                                borderColor = if (activo) Color.Transparent else CarpinchoColors.HairlineStrong,
                                contentPadding = chipPadding,
                            ) {
                                Text(opcion.etiqueta, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                Text("YouTube · Visor interno", color = CarpinchoColors.TextSecondary, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CarpinchoTvButton(
                        onClick = { openYouTubeInMobileWeb = !openYouTubeInMobileWeb },
                        containerColor = if (openYouTubeInMobileWeb) CarpinchoColors.AmberMiel else CarpinchoColors.BgGrouped,
                        contentColor = if (openYouTubeInMobileWeb) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                        borderColor = if (openYouTubeInMobileWeb) Color.Transparent else CarpinchoColors.HairlineStrong,
                        contentPadding = chipPadding,
                    ) {
                        Text(
                            if (openYouTubeInMobileWeb) "Web móvil (registra historial)" else "Embed clásico (IFrame)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CarpinchoTvButton(onClick = onCancelar, contentPadding = chipPadding) {
                    Text("Cancelar", fontSize = 13.sp)
                }
                Spacer(modifier = Modifier.width(10.dp))
                CarpinchoTvButton(
                    onClick = {
                        onGuardar(
                            settingsActual
                                .copy(
                                    demuxerMaxMiB = demuxerMiB,
                                    vo = vo,
                                    profileFast = profileFast,
                                    useExternalPlayer = playerEngine == PlayerEngine.EXTERNAL,
                                    subFontSize = subFontSize,
                                    subColor = subColor,
                                    subFont = subFont,
                                    forceNative4kSurface = forceNative4k,
                                    playerEngine = playerEngine,
                                    autoplayEnabled = autoplayEnabled,
                                    shuffleEnabled = shuffleEnabled,
                                    openYouTubeInMobileWeb = openYouTubeInMobileWeb,
                                ).sanitized(),
                        )
                    },
                    containerColor = CarpinchoColors.AmberMiel,
                    contentColor = CarpinchoColors.BgCanvas,
                    borderColor = Color.Transparent,
                    contentPadding = chipPadding,
                ) {
                    Text("Guardar", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
