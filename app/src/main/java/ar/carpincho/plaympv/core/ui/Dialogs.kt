/**
 * Dialogs.kt — Componentes base y diálogos comunes (orden y borrado) para El Quincho del Carpincho.
 *
 * Provee `CarpinchoDialogFrame`, `carpinchoFieldColors`, `SortMenuDialog` y `DeleteConfirmDialog`
 * reutilizados por `ServerDialogs.kt`, `PlayerDialogs.kt`, `LinksDialogs.kt` y las pantallas.
 *
 * Uso: invocar desde `MainActivity` y las pantallas del paquete `ar.carpincho.plaympv.ui`.
 */
package ar.carpincho.plaympv.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton

@Composable
fun SortMenuDialog(
    titulo: String,
    opciones: List<Pair<String, Boolean>>,
    onSeleccionar: (Int) -> Unit,
    onCancelar: () -> Unit,
) {
    val focusActivo = remember { FocusRequester() }
    val idxActivo = remember(opciones) { opciones.indexOfFirst { it.second }.coerceAtLeast(0) }
    LaunchedEffect(Unit) {
        runCatching { focusActivo.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = titulo,
        subtitulo = "Elegí cómo ordenar la lista.",
        onDismiss = onCancelar,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            opciones.forEachIndexed { idx, (etiqueta, activo) ->
                CarpinchoTvButton(
                    onClick = { onSeleccionar(idx) },
                    containerColor = if (activo) CarpinchoColors.AmberMielSoft else CarpinchoColors.BgGrouped,
                    borderColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.Hairline,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .then(if (idx == idxActivo) Modifier.focusRequester(focusActivo) else Modifier),
                ) {
                    Text(
                        text = if (activo) "✓  $etiqueta" else etiqueta,
                        fontSize = 14.sp,
                        fontWeight = if (activo) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            CarpinchoTvButton(
                onClick = onCancelar,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Cancelar", fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun DeleteConfirmDialog(
    urlArchivo: String,
    onConfirmar: () -> Unit,
    onCancelar: () -> Unit,
    nombreVisible: String? = null,
    subtituloCustom: String? = null,
    detalles: List<Pair<String, String>> = emptyList(),
    advertenciaExtra: String? = null,
    requiereSegundoGesto: Boolean = false,
) {
    val focusSeguro = remember { FocusRequester() }
    var segundoPasoArmado by remember(urlArchivo, nombreVisible) { mutableStateOf(false) }
    val nombre =
        remember(urlArchivo, nombreVisible) {
            nombreVisible?.takeIf { it.isNotBlank() } ?: UrlAuthHelper.extraerNombreArchivo(urlArchivo)
        }

    LaunchedEffect(Unit) {
        // Foco inicial seguro en cancelar para evitar borrados accidentales
        runCatching { focusSeguro.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = "Confirmar eliminación",
        subtitulo = subtituloCustom ?: "¿Querés borrar '$nombre' definitivamente del servidor?",
        onDismiss = onCancelar,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (detalles.isNotEmpty()) {
                DeleteConfirmDetailsBox(detalles = detalles)
            }
            if (!advertenciaExtra.isNullOrBlank()) {
                Text(
                    text = advertenciaExtra,
                    color = CarpinchoColors.AmberMiel,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp,
                )
            }
            if (requiereSegundoGesto) {
                val textoPaso =
                    if (segundoPasoArmado) {
                        "Paso 2/2: volvé a tocar 'Confirmar borrado' para eliminar definitivamente."
                    } else {
                        "Paso 1/2: tocá 'Eliminar' una vez para habilitar el borrado definitivo."
                    }
                Text(
                    text = textoPaso,
                    color = if (segundoPasoArmado) CarpinchoColors.CoralDanger else CarpinchoColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (segundoPasoArmado) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            DeleteConfirmActionsRow(
                focusSeguro = focusSeguro,
                requiereSegundoGesto = requiereSegundoGesto,
                segundoPasoArmado = segundoPasoArmado,
                onCancelar = onCancelar,
                onArmar = { segundoPasoArmado = true },
                onConfirmar = onConfirmar,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DeleteConfirmDetailsBox(detalles: List<Pair<String, String>>) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(CarpinchoColors.BgGrouped, RoundedCornerShape(12.dp))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(12.dp))
                .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        detalles.forEach { (clave, valor) ->
            Text(
                text = "$clave: $valor",
                color = CarpinchoColors.TextSecondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
        }
    }
}

@Suppress("FunctionNaming")
@Composable
private fun DeleteConfirmActionsRow(
    focusSeguro: FocusRequester,
    requiereSegundoGesto: Boolean,
    segundoPasoArmado: Boolean,
    onCancelar: () -> Unit,
    onArmar: () -> Unit,
    onConfirmar: () -> Unit,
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
            onClick = {
                if (requiereSegundoGesto && !segundoPasoArmado) onArmar() else onConfirmar()
            },
            modifier = Modifier.weight(1f),
            containerColor = if (segundoPasoArmado) CarpinchoColors.CoralDanger else CarpinchoColors.CoralDangerSoft,
            contentColor = if (segundoPasoArmado) Color.White else CarpinchoColors.TextPrimary,
            borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.65f),
            focusedContainerColor = CarpinchoColors.CoralDanger,
            focusedContentColor = Color.White,
        ) {
            Text(
                text = if (requiereSegundoGesto && segundoPasoArmado) "Confirmar borrado" else "Eliminar",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
internal fun CarpinchoDialogFrame(
    titulo: String,
    subtitulo: String,
    onDismiss: () -> Unit,
    maxWidth: Dp = 520.dp,
    maxHeight: Dp = 520.dp,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .imePadding()
                    .widthIn(max = maxWidth)
                    .fillMaxWidth(0.92f)
                    .heightIn(max = maxHeight)
                    .background(CarpinchoColors.BgElevated, RoundedCornerShape(22.dp))
                    .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(22.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
        ) {
            Text(
                text = titulo,
                color = CarpinchoColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.3).sp,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitulo,
                color = CarpinchoColors.TextSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
internal fun carpinchoFieldColors() =
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = CarpinchoColors.TextPrimary,
        unfocusedTextColor = CarpinchoColors.TextPrimary,
        focusedBorderColor = CarpinchoColors.AmberMiel,
        unfocusedBorderColor = CarpinchoColors.HairlineStrong,
        focusedLabelColor = CarpinchoColors.AmberMiel,
        unfocusedLabelColor = CarpinchoColors.TextSecondary,
        cursorColor = CarpinchoColors.AmberMiel,
    )

/** Ignora el `KeyUp` huérfano que llega al soltar el long-press que abrió un modal contextual. */
@Composable
internal fun Modifier.ignoreOrphanLongPressConfirm(): Modifier {
    var vioKeyDown by remember { mutableStateOf(false) }
    return this.onPreviewKeyEvent { event ->
        val esConfirm =
            event.key == Key.DirectionCenter ||
                event.key == Key.Enter ||
                event.key == Key.NumPadEnter
        if (esConfirm) {
            if (event.type == KeyEventType.KeyDown) {
                if (event.nativeKeyEvent.repeatCount == 0) {
                    vioKeyDown = true
                } else if (!vioKeyDown) {
                    return@onPreviewKeyEvent true
                }
            } else if (event.type == KeyEventType.KeyUp && !vioKeyDown) {
                return@onPreviewKeyEvent true
            }
        }
        false
    }
}
