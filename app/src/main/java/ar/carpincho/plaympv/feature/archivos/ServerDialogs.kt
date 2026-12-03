/**
 * ServerDialogs.kt — Modales de configuración y conexión de servidores para El Quincho del Carpincho.
 *
 * Incluye entrada manual por IP (`ManualIpDialog`), alta/edición con puertos configurables y prueba
 * de conexión (`ServerEditorDialog`), y confirmación para quitar servidores (`ConfirmRemoveServerDialog`).
 *
 * Uso: invocar desde `ServerSelectScreen`.
 */
package ar.carpincho.plaympv.feature.archivos

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.media.PUERTO_DUFS_DEFAULT
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.ui.CarpinchoDialogFrame
import ar.carpincho.plaympv.core.ui.carpinchoFieldColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import kotlinx.coroutines.launch

@Composable
fun ManualIpDialog(
    prefijoSubred: String,
    onConectar: (String) -> Unit,
    onCancelar: () -> Unit,
) {
    var entrada by remember { mutableStateOf("") }
    val keyboardController = LocalSoftwareKeyboardController.current

    CarpinchoDialogFrame(
        titulo = "Conectar por IP",
        subtitulo =
            "Ingresá IP, IP:PUERTO, user:pass@IP:PUERTO o solo el último octeto " +
                "(ej: 99 → ${prefijoSubred}99).",
        onDismiss = onCancelar,
    ) {
        OutlinedTextField(
            value = entrada,
            onValueChange = { entrada = it },
            singleLine = true,
            label = { Text("Dirección del servidor") },
            placeholder = { Text("99 o 192.168.1.99:17298") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions =
                KeyboardActions(
                    onDone = {
                        keyboardController?.hide()
                        onConectar(entrada)
                    },
                ),
            shape = RoundedCornerShape(12.dp),
            colors = carpinchoFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            CarpinchoTvButton(onClick = onCancelar) {
                Text("Cancelar", fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.width(10.dp))
            CarpinchoTvButton(
                onClick = { onConectar(entrada) },
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                borderColor = Color.Transparent,
            ) {
                Text("Conectar", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun ServerEditorDialog(
    servidorInicial: ServidorConfig?,
    onProbarConexion: suspend (ServidorConfig) -> ConnectionOutcome,
    onGuardar: (ServidorConfig) -> String?,
    onCancelar: () -> Unit,
) {
    var alias by remember { mutableStateOf(servidorInicial?.alias ?: "") }
    var host by remember { mutableStateOf(servidorInicial?.host ?: "") }
    var respaldo by remember { mutableStateOf(servidorInicial?.respaldo ?: "") }
    var puertoDufsTxt by remember {
        mutableStateOf(servidorInicial?.puertoDufs?.takeIf { it != PUERTO_DUFS_DEFAULT }?.toString() ?: "")
    }
    var puertoLinksTxt by remember {
        mutableStateOf(servidorInicial?.puertoLinks?.takeIf { it != 17292 }?.toString() ?: "")
    }
    var puertoDragonTxt by remember {
        mutableStateOf(servidorInicial?.puertoDragon?.takeIf { it != 17296 }?.toString() ?: "")
    }
    var puertoRockolaTxt by remember {
        mutableStateOf(servidorInicial?.puertoRockola?.takeIf { it != 17290 }?.toString() ?: "")
    }
    var usuario by remember { mutableStateOf(servidorInicial?.usuario ?: "") }
    var password by remember { mutableStateOf(servidorInicial?.password ?: "") }
    var errorValidacion by remember { mutableStateOf<String?>(null) }
    var probando by remember { mutableStateOf(false) }
    var resultadoPrueba by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusHost = remember { FocusRequester() }
    val focusRespaldo = remember { FocusRequester() }
    val focusPuertoDufs = remember { FocusRequester() }
    val focusPuertoLinks = remember { FocusRequester() }
    val focusPuertoDragon = remember { FocusRequester() }
    val focusPuertoRockola = remember { FocusRequester() }
    val focusUsuario = remember { FocusRequester() }
    val focusPassword = remember { FocusRequester() }
    val focusGuardar = remember { FocusRequester() }

    fun construirConfig(): ServidorConfig =
        ServidorConfig(
            id = servidorInicial?.id ?: "",
            alias = alias.trim().ifBlank { host.trim() },
            host = host.trim(),
            respaldo = respaldo.trim(),
            usuario = usuario.trim().takeIf { it.isNotEmpty() },
            password = password.takeIf { usuario.isNotBlank() },
            puertoDufs = puertoDufsTxt.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: PUERTO_DUFS_DEFAULT,
            puertoLinks = puertoLinksTxt.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 17292,
            puertoDragon = puertoDragonTxt.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 17296,
            puertoRockola = puertoRockolaTxt.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 17290,
        )

    CarpinchoDialogFrame(
        titulo = if (servidorInicial == null) "Agregar servidor" else "Editar servidor",
        subtitulo = "Configurá el host Dufs y credenciales opcionales.",
        onDismiss = onCancelar,
        maxWidth = 920.dp,
        maxHeight = 560.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val campoNombre: @Composable () -> Unit = {
                OutlinedTextField(
                    value = alias,
                    onValueChange = { alias = it },
                    singleLine = true,
                    label = { Text("Nombre") },
                    placeholder = { Text("Ej: PC Living") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusHost.requestFocus() }),
                    shape = RoundedCornerShape(12.dp),
                    colors = carpinchoFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val campoHost: @Composable () -> Unit = {
                OutlinedTextField(
                    value = host,
                    onValueChange = {
                        host = it
                        errorValidacion = null
                        resultadoPrueba = null
                    },
                    singleLine = true,
                    label = { Text("Host o IP (ej: media.local o 192.168.1.99)") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { focusRespaldo.requestFocus() }),
                    shape = RoundedCornerShape(12.dp),
                    colors = carpinchoFieldColors(),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusHost),
                )
            }
            val campoRespaldo: @Composable () -> Unit = {
                OutlinedTextField(
                    value = respaldo,
                    onValueChange = {
                        respaldo = it
                        resultadoPrueba = null
                    },
                    singleLine = true,
                    label = { Text("IP de respaldo (opcional)") },
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType = KeyboardType.Decimal,
                            imeAction = ImeAction.Next,
                        ),
                    keyboardActions = KeyboardActions(onNext = { focusPuertoDufs.requestFocus() }),
                    shape = RoundedCornerShape(12.dp),
                    colors = carpinchoFieldColors(),
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRespaldo),
                )
            }
            val filaPuertos: @Composable () -> Unit = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = puertoDufsTxt,
                            onValueChange = {
                                puertoDufsTxt = it.filter(Char::isDigit).take(5)
                                resultadoPrueba = null
                            },
                            singleLine = true,
                            label = { Text("Dufs ($PUERTO_DUFS_DEFAULT)") },
                            placeholder = { Text("$PUERTO_DUFS_DEFAULT") },
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next,
                                ),
                            keyboardActions = KeyboardActions(onNext = { focusPuertoLinks.requestFocus() }),
                            shape = RoundedCornerShape(12.dp),
                            colors = carpinchoFieldColors(),
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .focusRequester(focusPuertoDufs),
                        )
                        OutlinedTextField(
                            value = puertoLinksTxt,
                            onValueChange = { puertoLinksTxt = it.filter(Char::isDigit).take(5) },
                            singleLine = true,
                            label = { Text("Links (17292)") },
                            placeholder = { Text("17292") },
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next,
                                ),
                            keyboardActions = KeyboardActions(onNext = { focusPuertoDragon.requestFocus() }),
                            shape = RoundedCornerShape(12.dp),
                            colors = carpinchoFieldColors(),
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .focusRequester(focusPuertoLinks),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = puertoDragonTxt,
                            onValueChange = { puertoDragonTxt = it.filter(Char::isDigit).take(5) },
                            singleLine = true,
                            label = { Text("Dr@gón (17296)") },
                            placeholder = { Text("17296") },
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next,
                                ),
                            keyboardActions = KeyboardActions(onNext = { focusPuertoRockola.requestFocus() }),
                            shape = RoundedCornerShape(12.dp),
                            colors = carpinchoFieldColors(),
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .focusRequester(focusPuertoDragon),
                        )
                        OutlinedTextField(
                            value = puertoRockolaTxt,
                            onValueChange = { puertoRockolaTxt = it.filter(Char::isDigit).take(5) },
                            singleLine = true,
                            label = { Text("Rockola (17290)") },
                            placeholder = { Text("17290") },
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next,
                                ),
                            keyboardActions = KeyboardActions(onNext = { focusUsuario.requestFocus() }),
                            shape = RoundedCornerShape(12.dp),
                            colors = carpinchoFieldColors(),
                            modifier =
                                Modifier
                                    .weight(1f)
                                    .focusRequester(focusPuertoRockola),
                        )
                    }
                }
            }
            val filaCreds: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = usuario,
                        onValueChange = {
                            usuario = it
                            resultadoPrueba = null
                        },
                        singleLine = true,
                        label = { Text("Usuario (opcional)") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { focusPassword.requestFocus() }),
                        shape = RoundedCornerShape(12.dp),
                        colors = carpinchoFieldColors(),
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusRequester(focusUsuario),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            resultadoPrueba = null
                        },
                        singleLine = true,
                        label = { Text("Contraseña") },
                        keyboardOptions =
                            KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                            ),
                        keyboardActions =
                            KeyboardActions(
                                onDone = {
                                    keyboardController?.hide()
                                    focusGuardar.requestFocus()
                                },
                            ),
                        shape = RoundedCornerShape(12.dp),
                        colors = carpinchoFieldColors(),
                        modifier =
                            Modifier
                                .weight(1f)
                                .focusRequester(focusPassword),
                    )
                }
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= 600.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            campoNombre()
                            campoHost()
                            campoRespaldo()
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            filaPuertos()
                            filaCreds()
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        campoNombre()
                        campoHost()
                        campoRespaldo()
                        filaPuertos()
                        filaCreds()
                    }
                }
            }

            errorValidacion?.let { err ->
                Text(err, color = CarpinchoColors.CoralDanger, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            resultadoPrueba?.let { (ok, msg) ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(
                                if (ok) CarpinchoColors.MateGreenSoft else CarpinchoColors.CoralDangerSoft,
                                RoundedCornerShape(10.dp),
                            ).border(
                                1.dp,
                                if (ok) CarpinchoColors.MateGreen.copy(alpha = 0.6f) else CarpinchoColors.CoralDanger.copy(alpha = 0.6f),
                                RoundedCornerShape(10.dp),
                            ).padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(msg, color = CarpinchoColors.TextPrimary, fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CarpinchoTvButton(
                    onClick = {
                        if (host.isBlank()) {
                            errorValidacion = "Ingresá un host o IP para probar."
                        } else if (!probando) {
                            probando = true
                            resultadoPrueba = null
                            val cfg = construirConfig()
                            scope.launch {
                                val res = onProbarConexion(cfg)
                                resultadoPrueba =
                                    when (res) {
                                        is ConnectionOutcome.Success -> true to "🧉 Conexión OK en ${res.urlBase}"
                                        is ConnectionOutcome.Unauthorized -> false to res.mensaje
                                        is ConnectionOutcome.Failed -> false to res.mensaje
                                    }
                                probando = false
                            }
                        }
                    },
                ) {
                    if (probando) {
                        CircularProgressIndicator(
                            color = CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(if (probando) "Probando..." else "Probar", fontSize = 13.sp)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CarpinchoTvButton(onClick = onCancelar) {
                        Text("Cancelar", fontSize = 14.sp)
                    }
                    CarpinchoTvButton(
                        onClick = {
                            if (host.isBlank()) {
                                errorValidacion = "Ingresá un host o IP válido."
                            } else {
                                val err = onGuardar(construirConfig())
                                if (err != null) errorValidacion = err
                            }
                        },
                        modifier = Modifier.focusRequester(focusGuardar),
                        containerColor = CarpinchoColors.AmberMiel,
                        contentColor = CarpinchoColors.BgCanvas,
                        borderColor = Color.Transparent,
                    ) {
                        Text("Guardar", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
fun ConfirmRemoveServerDialog(
    nombreServidor: String,
    hostServidor: String = "",
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit,
) {
    val focusSeguro = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusSeguro.requestFocus() }
    }

    val detalleHost = hostServidor.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
    CarpinchoDialogFrame(
        titulo = "Quitar biblioteca",
        subtitulo =
            "¿Querés quitar '$nombreServidor'$detalleHost de la lista? " +
                "También se borrarán las credenciales guardadas de este servidor.",
        onDismiss = onCancelar,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CarpinchoTvButton(
                onClick = onCancelar,
                modifier =
                    Modifier
                        .weight(1f)
                        .focusRequester(focusSeguro),
            ) {
                Text("Conservar", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            CarpinchoTvButton(
                onClick = onConfirmar,
                modifier = Modifier.weight(1f),
                containerColor = CarpinchoColors.CoralDangerSoft,
                borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.5f),
                focusedContainerColor = CarpinchoColors.CoralDanger,
                focusedContentColor = Color.White,
            ) {
                Text("Quitar", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
