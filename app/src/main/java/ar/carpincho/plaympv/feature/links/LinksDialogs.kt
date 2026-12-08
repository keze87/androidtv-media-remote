/**
 * LinksDialogs.kt — Modales de Los Links del Carpincho para El Quincho del Carpincho.
 *
 * Incluye cuenta regresiva/autoplay post-reproducción (`LinksPostPlaybackDialog`), menú contextual
 * por long-press (`LinkContextMenuDialog`) y editor de timestamp (`SetLinkPositionDialog`).
 *
 * Uso: invocar desde `MainActivity`.
 */
package ar.carpincho.plaympv.feature.links

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.ui.CarpinchoDialogFrame
import ar.carpincho.plaympv.core.ui.carpinchoFieldColors
import ar.carpincho.plaympv.core.ui.ignoreOrphanLongPressConfirm
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun LinksPostPlaybackDialog(
    linkActual: LinkItem,
    siguienteLink: LinkItem?,
    autoplayCountdownActivo: Boolean,
    onReproducirSiguiente: (LinkItem) -> Unit,
    onCerrarYBorrar: () -> Unit,
    onCancelar: () -> Unit,
) {
    val focusPrincipal = remember { FocusRequester() }
    var segundosRestantes by remember(linkActual.id, siguienteLink?.id, autoplayCountdownActivo) {
        mutableIntStateOf(if (autoplayCountdownActivo && siguienteLink != null) 5 else 0)
    }

    LaunchedEffect(Unit) {
        runCatching { focusPrincipal.requestFocus() }
    }

    LaunchedEffect(autoplayCountdownActivo, linkActual.id, siguienteLink?.id) {
        if (autoplayCountdownActivo && siguienteLink != null) {
            for (s in 5 downTo 1) {
                segundosRestantes = s
                delay(1000L)
            }
            onReproducirSiguiente(siguienteLink)
        }
    }

    CarpinchoDialogFrame(
        titulo = "Terminó la reproducción",
        subtitulo = linkActual.tituloVisible,
        onDismiss = onCancelar,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (siguienteLink != null) {
                Column(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(CarpinchoColors.BgGrouped, RoundedCornerShape(14.dp))
                            .border(1.dp, CarpinchoColors.HairlineStrong, RoundedCornerShape(14.dp))
                            .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text =
                            if (autoplayCountdownActivo && segundosRestantes > 0) {
                                "SIGUIENTE VIDEO EN ${segundosRestantes}s"
                            } else {
                                "SIGUIENTE VIDEO"
                            },
                        color = CarpinchoColors.AmberMiel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    )
                    if (autoplayCountdownActivo && segundosRestantes > 0) {
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(CarpinchoColors.BgElevated),
                        ) {
                            Box(
                                modifier =
                                    Modifier
                                        .fillMaxWidth(segundosRestantes / 5f)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(CarpinchoColors.AmberMiel),
                            )
                        }
                    }
                    Text(
                        text = siguienteLink.tituloVisible,
                        color = CarpinchoColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    siguienteLink.author?.takeIf { it.isNotBlank() }?.let { canal ->
                        Text(
                            text = canal,
                            color = CarpinchoColors.TextSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                CarpinchoTvButton(
                    onClick = { onReproducirSiguiente(siguienteLink) },
                    containerColor = CarpinchoColors.AmberMiel,
                    contentColor = CarpinchoColors.BgCanvas,
                    borderColor = Color.Transparent,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusPrincipal),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Reproducir ahora", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            CarpinchoTvButton(
                onClick = onCerrarYBorrar,
                containerColor = CarpinchoColors.CoralDangerSoft,
                borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.45f),
                focusedContainerColor = CarpinchoColors.CoralDanger,
                focusedContentColor = Color.White,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Cerrar y borrar link", fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }

            CarpinchoTvButton(
                onClick = onCancelar,
                modifier =
                    if (siguienteLink == null) {
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusPrincipal)
                    } else {
                        Modifier.fillMaxWidth()
                    },
            ) {
                Text("Cancelar", fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun LinkContextMenuDialog(
    link: LinkItem,
    estaVisto: Boolean,
    onDefinirPosicion: () -> Unit,
    onAlternarVisto: () -> Unit,
    onAlternarOculto: () -> Unit,
    onActualizarDatos: () -> Unit,
    onEliminar: () -> Unit,
    onCancelar: () -> Unit,
) {
    val primerFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { primerFocus.requestFocus() }
    }

    CarpinchoDialogFrame(
        titulo = "Opciones del enlace",
        subtitulo = link.tituloVisible,
        onDismiss = onCancelar,
    ) {
        Column(
            modifier = Modifier.ignoreOrphanLongPressConfirm(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CarpinchoTvButton(
                onClick = onDefinirPosicion,
                containerColor = CarpinchoColors.AmberMiel,
                contentColor = CarpinchoColors.BgCanvas,
                borderColor = Color.Transparent,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(primerFocus),
            ) {
                Text("Definir posición", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            CarpinchoTvButton(
                onClick = onAlternarVisto,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (estaVisto) "Desmarcar como visto" else "Marcar como visto",
                    fontSize = 14.sp,
                )
            }
            CarpinchoTvButton(
                onClick = onAlternarOculto,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (link.isHidden) "Sacar de ocultos" else "Añadir a ocultos",
                    fontSize = 14.sp,
                )
            }
            CarpinchoTvButton(
                onClick = onActualizarDatos,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Actualizar datos", fontSize = 14.sp)
            }
            CarpinchoTvButton(
                onClick = onEliminar,
                containerColor = CarpinchoColors.CoralDangerSoft,
                borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.5f),
                focusedContainerColor = CarpinchoColors.CoralDanger,
                focusedContentColor = Color.White,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Eliminar", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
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

@Composable
fun SetLinkPositionDialog(
    link: LinkItem,
    posInicialSeg: Long,
    duracionSeg: Long,
    onGuardar: (Long) -> Unit,
    onCancelar: () -> Unit,
) {
    val textoInicial =
        remember(posInicialSeg) {
            val m = posInicialSeg / 60L
            val s = posInicialSeg % 60L
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    var entrada by remember { mutableStateOf(textoInicial) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val keyboardController = LocalSoftwareKeyboardController.current

    fun parsearSegundos(raw: String): Long? {
        val limpio = raw.trim()
        if (limpio.isEmpty()) return null
        if (':' !in limpio) {
            return limpio.toLongOrNull()?.takeIf { it >= 0L }
        }
        val partes = limpio.split(':').map { it.trim().toLongOrNull() ?: return null }
        return when (partes.size) {
            2 -> (partes[0] * 60L) + partes[1]
            3 -> (partes[0] * 3600L) + (partes[1] * 60L) + partes[2]
            else -> null
        }?.takeIf { it >= 0L }
    }

    CarpinchoDialogFrame(
        titulo = "Definir posición",
        subtitulo = "Ingresá mm:ss, hh:mm:ss o segundos para ${link.tituloVisible}.",
        onDismiss = onCancelar,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = entrada,
                onValueChange = {
                    entrada = it
                    errorMsg = null
                },
                singleLine = true,
                label = { Text("Posición (ej: 05:30 o 330)") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            keyboardController?.hide()
                            val seg = parsearSegundos(entrada)
                            if (seg == null) {
                                errorMsg = "Formato inválido. Usá mm:ss o segundos."
                            } else {
                                onGuardar(seg)
                            }
                        },
                    ),
                shape = RoundedCornerShape(12.dp),
                colors = carpinchoFieldColors(),
                modifier = Modifier.fillMaxWidth(),
            )

            if (duracionSeg > 0L) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val atajos =
                        listOf(
                            "0%" to 0L,
                            "25%" to (duracionSeg / 4L),
                            "50%" to (duracionSeg / 2L),
                            "75%" to (duracionSeg * 3L / 4L),
                        )
                    atajos.forEach { (lbl, seg) ->
                        CarpinchoTvButton(
                            onClick = { onGuardar(seg) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(lbl, fontSize = 12.sp)
                        }
                    }
                }
            }

            errorMsg?.let { err ->
                Text(err, color = CarpinchoColors.CoralDanger, fontSize = 12.sp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                CarpinchoTvButton(onClick = onCancelar) {
                    Text("Cancelar", fontSize = 14.sp)
                }
                Spacer(Modifier.width(10.dp))
                CarpinchoTvButton(
                    onClick = {
                        val seg = parsearSegundos(entrada)
                        if (seg == null) {
                            errorMsg = "Formato inválido. Usá mm:ss o segundos."
                        } else {
                            onGuardar(seg)
                        }
                    },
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
