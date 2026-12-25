/**
 * ServerSelectScreen.kt — Pantalla de selección de lagunas con estética Apple TV + Rockola.
 *
 * Presenta las bibliotecas Dufs configuradas en una grilla responsiva de tarjetas elevadas,
 * destaca el último servidor utilizado, ofrece un estado inicial claro cuando no hay servidores
 * guardados y permite probar conexiones antes de guardar.
 *
 * Uso: renderizada desde `MainActivity` cuando `uiState.screen == ScreenMode.SERVER_SELECT`.
 */
package ar.carpincho.plaympv.feature.archivos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.PUERTO_DUFS_DEFAULT
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.ui.theme.CarpinchoAmbientBackground
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvSurface
import ar.carpincho.plaympv.core.update.AppReleaseInfo
import ar.carpincho.plaympv.core.update.AppUpdateCheckResult
import ar.carpincho.plaympv.core.update.AppUpdateInstaller
import kotlinx.coroutines.launch

@Composable
fun ServerSelectScreen(
    uiState: AppUiState,
    onConectarServidor: (ServidorConfig) -> Unit,
    onConectarManual: (String) -> Unit,
    onRefrescarSubred: () -> Unit,
    onProbarServidor: suspend (ServidorConfig) -> ConnectionOutcome,
    onGuardarServidor: (ServidorConfig) -> String?,
    onEliminarServidor: (String) -> Unit,
    onAbrirLinks: () -> Unit,
    onAbrirDragon: () -> Unit = {},
    onAbrirRockola: () -> Unit = {},
    onSalirApp: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mostrarManualDialog by remember { mutableStateOf(false) }
    var editorServidor by remember { mutableStateOf<Pair<Boolean, ServidorConfig?>>(false to null) }
    var servidorAEliminar by remember { mutableStateOf<ServidorConfig?>(null) }
    var updateInfo by remember { mutableStateOf<AppReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateMensaje by remember { mutableStateOf<String?>(null) }
    val primerCardFocus = remember { FocusRequester() }

    val actualizacionLabel =
        when {
            isCheckingUpdate -> "Buscando..."
            updateInfo != null -> "Instalar ${updateInfo!!.tagName}"
            else -> "Actualizar"
        }

    val ejecutarActualizacion: () -> Unit = {
        if (!isCheckingUpdate) {
            val pendiente = updateInfo
            if (pendiente != null) {
                isCheckingUpdate = true
                updateMensaje = "Descargando ${pendiente.tagName}..."
                scope.launch {
                    val err = AppUpdateInstaller.downloadAndInstall(context, pendiente)
                    isCheckingUpdate = false
                    updateMensaje = err ?: "Instalador abierto para ${pendiente.tagName}"
                }
            } else {
                isCheckingUpdate = true
                updateMensaje = "Consultando GitHub Releases..."
                scope.launch {
                    when (val res = AppUpdateInstaller.checkForUpdate(context)) {
                        is AppUpdateCheckResult.Available -> {
                            updateInfo = res.info
                            updateMensaje = "¡Hay versión nueva (${res.info.tagName})! Tocá Instalar para bajarla."
                        }
                        is AppUpdateCheckResult.UpToDate -> {
                            updateMensaje = "Ya tenés la última versión (${AppUpdateInstaller.currentVersionName(context)})"
                        }
                        is AppUpdateCheckResult.Error -> {
                            updateMensaje = res.message
                        }
                    }
                    isCheckingUpdate = false
                }
            }
        }
    }

    val focusIndex =
        remember(uiState.servidores, uiState.ultimoServidorId) {
            uiState.servidores.indexOfFirst { it.id == uiState.ultimoServidorId }.takeIf { it >= 0 } ?: 0
        }

    LaunchedEffect(uiState.servidores.size, focusIndex) {
        runCatching { primerCardFocus.requestFocus() }
    }

    CarpinchoAmbientBackground {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val esPantallaAncha = maxWidth >= 700.dp

            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(
                            horizontal = if (esPantallaAncha) 40.dp else 18.dp,
                            vertical = if (esPantallaAncha) 30.dp else 18.dp,
                        ),
            ) {
                if (esPantallaAncha) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            ServerHeaderTitle(compacto = false)
                        }
                        ServerHeaderActions(
                            onAbrirManual = {
                                onRefrescarSubred()
                                mostrarManualDialog = true
                            },
                            onAbrirAgregar = { editorServidor = true to null },
                            actualizacionLabel = actualizacionLabel,
                            onBuscarActualizacion = ejecutarActualizacion,
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        ServerHeaderTitle(compacto = true)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            ServerHeaderActions(
                                onAbrirManual = {
                                    onRefrescarSubred()
                                    mostrarManualDialog = true
                                },
                                onAbrirAgregar = { editorServidor = true to null },
                                actualizacionLabel = actualizacionLabel,
                                onBuscarActualizacion = ejecutarActualizacion,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                updateMensaje?.let { msg ->
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.BgElevated, RoundedCornerShape(14.dp))
                                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = msg,
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                }

                if (uiState.conectando && uiState.estadoConexionTexto != null) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.BgElevated, RoundedCornerShape(14.dp))
                                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            color = CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = uiState.estadoConexionTexto,
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                } else if (uiState.errorMensaje != null) {
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.CoralDangerSoft, RoundedCornerShape(14.dp))
                                .border(1.dp, CarpinchoColors.CoralDanger.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = uiState.errorMensaje,
                            color = CarpinchoColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                }

                Text(
                    text = "BIBLIOTECAS DISPONIBLES",
                    color = CarpinchoColors.TextTertiary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (uiState.servidores.isEmpty()) {
                    Box(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier =
                                Modifier
                                    .width(460.dp)
                                    .background(CarpinchoColors.BgElevated, RoundedCornerShape(22.dp))
                                    .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(22.dp))
                                    .padding(26.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Todavía no hay lagunas cargadas",
                                color = CarpinchoColors.TextPrimary,
                                fontSize = 19.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Agregá tu servidor Dufs local (ej. 192.168.1.99 o mi-pc.local) o conectate directo por IP.",
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 13.sp,
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CarpinchoTvButton(
                                    onClick = { editorServidor = true to null },
                                    containerColor = CarpinchoColors.AmberMiel,
                                    contentColor = CarpinchoColors.BgCanvas,
                                    borderColor = Color.Transparent,
                                    modifier = Modifier.focusRequester(primerCardFocus),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Agregar servidor", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                }
                                CarpinchoTvButton(
                                    onClick = {
                                        onRefrescarSubred()
                                        mostrarManualDialog = true
                                    },
                                ) {
                                    Icon(Icons.Rounded.Lan, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Conectar IP", fontSize = 13.sp)
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 270.dp),
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                    ) {
                        itemsIndexed(uiState.servidores, key = { _, s -> s.id }) { idx, servidor ->
                            val esUltimoUsado = servidor.id == uiState.ultimoServidorId
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                CarpinchoTvSurface(
                                    onClick = { if (!uiState.conectando) onConectarServidor(servidor) },
                                    shapeRadius = 20,
                                    scaleOnFocus = 1.03f,
                                    borderColor =
                                        if (esUltimoUsado) {
                                            CarpinchoColors.AmberMiel.copy(
                                                alpha = 0.55f,
                                            )
                                        } else {
                                            CarpinchoColors.Hairline
                                        },
                                    focusedBorderColor = CarpinchoColors.TextPrimary,
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .then(if (idx == focusIndex) Modifier.focusRequester(primerCardFocus) else Modifier),
                                ) {
                                    Column(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(20.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .size(42.dp)
                                                        .clip(CircleShape)
                                                        .background(CarpinchoColors.MateGreenSoft),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Dns,
                                                    contentDescription = null,
                                                    tint = CarpinchoColors.MateGreen,
                                                    modifier = Modifier.size(22.dp),
                                                )
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                if (esUltimoUsado) {
                                                    Box(
                                                        modifier =
                                                            Modifier
                                                                .background(CarpinchoColors.AmberMielSoft, RoundedCornerShape(999.dp))
                                                                .border(
                                                                    1.dp,
                                                                    CarpinchoColors.AmberMiel.copy(alpha = 0.5f),
                                                                    RoundedCornerShape(999.dp),
                                                                ).padding(horizontal = 9.dp, vertical = 4.dp),
                                                    ) {
                                                        Text(
                                                            text = "Última usada",
                                                            color = CarpinchoColors.AmberMiel,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                    }
                                                }
                                                if (servidor.requiereReingresarCredenciales) {
                                                    Box(
                                                        modifier =
                                                            Modifier
                                                                .background(
                                                                    CarpinchoColors.CoralDanger.copy(alpha = 0.2f),
                                                                    RoundedCornerShape(999.dp),
                                                                ).border(
                                                                    1.dp,
                                                                    CarpinchoColors.CoralDanger.copy(alpha = 0.65f),
                                                                    RoundedCornerShape(999.dp),
                                                                ).padding(horizontal = 9.dp, vertical = 4.dp),
                                                    ) {
                                                        Text(
                                                            text = "Reingresar clave",
                                                            color = CarpinchoColors.CoralDanger,
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                        )
                                                    }
                                                }
                                                if (!servidor.usuario.isNullOrBlank()) {
                                                    Row(
                                                        modifier =
                                                            Modifier
                                                                .background(
                                                                    CarpinchoColors.BgCanvas.copy(alpha = 0.7f),
                                                                    RoundedCornerShape(999.dp),
                                                                ).border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                                                                .padding(horizontal = 10.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Lock,
                                                            contentDescription = null,
                                                            tint = CarpinchoColors.AmberMiel,
                                                            modifier = Modifier.size(12.dp),
                                                        )
                                                        Spacer(Modifier.width(5.dp))
                                                        Text(
                                                            text = servidor.usuario,
                                                            color = CarpinchoColors.TextSecondary,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Medium,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text(
                                                text = servidor.alias,
                                                color = CarpinchoColors.TextPrimary,
                                                fontSize = 20.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = servidor.host,
                                                color = CarpinchoColors.TextSecondary,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (servidor.respaldo.isNotBlank() && servidor.respaldo != servidor.host) {
                                                Text(
                                                    text = "Respaldo ${servidor.respaldo}",
                                                    color = CarpinchoColors.TextTertiary,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            } else if (servidor.puertoDufs != PUERTO_DUFS_DEFAULT) {
                                                Text(
                                                    text = "Puerto Dufs ${servidor.puertoDufs}",
                                                    color = CarpinchoColors.TextTertiary,
                                                    fontSize = 12.sp,
                                                )
                                            } else {
                                                Text(
                                                    text = "Puerto automático $PUERTO_DUFS_DEFAULT / 80",
                                                    color = CarpinchoColors.TextTertiary,
                                                    fontSize = 12.sp,
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                ) {
                                    CarpinchoTvButton(
                                        onClick = { editorServidor = true to servidor },
                                        containerColor = CarpinchoColors.BgElevated,
                                        borderColor = CarpinchoColors.Hairline,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = "Editar", modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Editar", fontSize = 12.sp)
                                    }

                                    CarpinchoTvButton(
                                        onClick = { servidorAEliminar = servidor },
                                        containerColor = CarpinchoColors.BgElevated,
                                        borderColor = CarpinchoColors.Hairline,
                                        focusedContainerColor = CarpinchoColors.CoralDanger,
                                        focusedContentColor = Color.White,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    ) {
                                        Icon(Icons.Rounded.Delete, contentDescription = "Quitar", modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Quitar", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarManualDialog) {
        ManualIpDialog(
            prefijoSubred = uiState.prefijoSubredDetectado,
            onConectar = { input ->
                mostrarManualDialog = false
                onConectarManual(input)
            },
            onCancelar = { mostrarManualDialog = false },
        )
    }

    if (editorServidor.first) {
        ServerEditorDialog(
            servidorInicial = editorServidor.second,
            onProbarConexion = onProbarServidor,
            onGuardar = { srv ->
                val error = onGuardarServidor(srv)
                if (error == null) {
                    editorServidor = false to null
                }
                error
            },
            onCancelar = { editorServidor = false to null },
        )
    }

    servidorAEliminar?.let { srv ->
        ConfirmRemoveServerDialog(
            nombreServidor = srv.alias,
            hostServidor = srv.host,
            onConfirmar = {
                servidorAEliminar = null
                onEliminarServidor(srv.id)
            },
            onCancelar = { servidorAEliminar = null },
        )
    }
}
