/**
 * DragonDialogs.kt — Diálogos de confirmación y menú contextual para Las Series del Dr@gón.
 *
 * Separa los diálogos de descarga terminada y menú contextual de episodio fuera de
 * `MainActivity` y `DragonScreen` para mantener cada pantalla enfocada en su layout.
 *
 * Uso: invocar `DragonDescargaListaDialog(...)` y `DragonEpisodeContextDialog(...)`.
 */
package ar.carpincho.plaympv.feature.dragon

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.ui.ignoreOrphanLongPressConfirm
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton

@Composable
fun DragonDescargaListaDialog(
    serieTitulo: String,
    nombreArchivo: String,
    onAbrirAhora: () -> Unit,
    onDespues: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDespues,
        containerColor = CarpinchoColors.BgElevated,
        titleContentColor = CarpinchoColors.TextPrimary,
        textContentColor = CarpinchoColors.TextSecondary,
        title = {
            Text(
                text = "Descarga terminada",
                fontWeight = FontWeight.SemiBold,
            )
        },
        text = {
            Text(
                text = "Ya se descargó \"$nombreArchivo\" de $serieTitulo. ¿Querés abrirlo ahora?",
            )
        },
        confirmButton = {
            CarpinchoTvButton(
                onClick = onAbrirAhora,
                containerColor = CarpinchoColors.AmberMielSoft,
                borderColor = CarpinchoColors.AmberMiel.copy(alpha = 0.65f),
            ) {
                Text(
                    text = "Abrir ahora",
                    color = CarpinchoColors.AmberMiel,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            CarpinchoTvButton(onClick = onDespues) {
                Text("Después")
            }
        },
    )
}

@Composable
fun DragonEpisodeContextDialog(
    file: DragonFileItem,
    esActual: Boolean,
    onElegirReproductor: () -> Unit,
    onDescargar: () -> Unit,
    onMarcarActual: () -> Unit,
    onCancelar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onCancelar,
        containerColor = CarpinchoColors.BgElevated,
        titleContentColor = CarpinchoColors.TextPrimary,
        textContentColor = CarpinchoColors.TextSecondary,
        title = {
            Text(
                text = file.filename,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.ignoreOrphanLongPressConfirm(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (file.downloaded) {
                    CarpinchoTvButton(
                        onClick = onElegirReproductor,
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
                        Text(
                            "Elegir reproductor...",
                            color = CarpinchoColors.AmberMiel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                } else {
                    CarpinchoTvButton(
                        onClick = onDescargar,
                        containerColor = CarpinchoColors.AmberMielSoft,
                        borderColor = CarpinchoColors.AmberMiel.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            Icons.Rounded.Download,
                            contentDescription = null,
                            tint = CarpinchoColors.AmberMiel,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Descargar episodio",
                            color = CarpinchoColors.AmberMiel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                CarpinchoTvButton(
                    onClick = onMarcarActual,
                    containerColor = CarpinchoColors.BgGrouped,
                    borderColor = CarpinchoColors.HairlineStrong,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = CarpinchoColors.TextPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text =
                            if (esActual) {
                                "Ya marcado como actual (#${file.index})"
                            } else {
                                "Marcar como actual / visto (#${file.index})"
                            },
                        color = CarpinchoColors.TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            CarpinchoTvButton(onClick = onCancelar) {
                Text("Cerrar", fontSize = 13.sp)
            }
        },
    )
}
