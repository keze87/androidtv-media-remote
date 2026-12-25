/**
 * ServerModeChoiceScreen.kt — Encabezados y pantalla de elección de módulo Carpincho.
 */
package ar.carpincho.plaympv.feature.archivos

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.R
import ar.carpincho.plaympv.core.ui.CarpinchoNavHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoAmbientBackground
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton

@Composable
internal fun ServerHeaderTitle(compacto: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(CarpinchoColors.AmberMielSoft)
                        .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.5f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = CarpinchoColors.AmberMiel,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = "El Quincho del Carpincho",
                color = CarpinchoColors.TextPrimary,
                fontSize = if (compacto) 22.sp else 28.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = (-0.5).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = "Elegí tu biblioteca local para empezar a ver",
            color = CarpinchoColors.TextSecondary,
            fontSize = if (compacto) 13.sp else 15.sp,
        )
    }
}

@Composable
internal fun ServerHeaderActions(
    onAbrirManual: () -> Unit,
    onAbrirAgregar: () -> Unit,
    actualizacionLabel: String = "Actualizar",
    onBuscarActualizacion: (() -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier
                .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CarpinchoTvButton(
            onClick = onAbrirManual,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.Lan, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Conectar IP", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        }
        CarpinchoTvButton(
            onClick = onAbrirAgregar,
            containerColor = Color.Transparent,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Agregar", fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
        }
        if (onBuscarActualizacion != null) {
            CarpinchoTvButton(
                onClick = onBuscarActualizacion,
                containerColor = Color.Transparent,
                borderColor = Color.Transparent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(actualizacionLabel, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
fun ServerModeChoiceScreen(
    serverAlias: String,
    dufsDisponible: Boolean = true,
    linksDisponible: Boolean,
    dragonDisponible: Boolean,
    rockolaDisponible: Boolean = false,
    onElegirArchivos: () -> Unit,
    onElegirDragon: () -> Unit,
    onElegirLinks: () -> Unit,
    onElegirRockola: () -> Unit = {},
    onVolverServidores: () -> Unit,
) {
    BackHandler { onVolverServidores() }
    val primerFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { primerFocus.requestFocus() }
    }

    CarpinchoAmbientBackground {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            val anchoDp = maxWidth.value
            val esPantallaAncha = maxWidth >= 700.dp
            val esAlturaCompacta = CarpinchoNavHelper.esAlturaCompacta(maxHeight.value)
            val esCompacto = !esPantallaAncha || esAlturaCompacta

            Column(
                modifier =
                    Modifier
                        .widthIn(max = 1040.dp)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = if (esPantallaAncha) 36.dp else 18.dp,
                            vertical = if (esAlturaCompacta) 14.dp else 24.dp,
                        ),
                verticalArrangement = Arrangement.spacedBy(if (esCompacto) 12.dp else 20.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text =
                            if (dufsDisponible) {
                                "SERVIDOR CONECTADO · ${serverAlias.uppercase()}"
                            } else {
                                "SIN DUFS · ${serverAlias.uppercase()}"
                            },
                        color = CarpinchoColors.AmberMiel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.6.sp,
                    )
                    Text(
                        text = "¿Qué querés ver o escuchar?",
                        color = CarpinchoColors.TextPrimary,
                        fontSize = if (esCompacto) 22.sp else 30.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.6).sp,
                    )
                }

                data class ChoiceSpec(
                    val drawableRes: Int,
                    val badge: String,
                    val titulo: String,
                    val subtitulo: String,
                    val icono: ImageVector,
                    val onClick: () -> Unit,
                )

                val opciones =
                    buildList {
                        if (linksDisponible) {
                            add(
                                ChoiceSpec(
                                    R.drawable.card_carpincho_links,
                                    "YOUTUBE & ENLACES",
                                    "Los Links del Carpincho",
                                    "Videos de YouTube, playlists y enlaces guardados.",
                                    Icons.Rounded.Link,
                                    onElegirLinks,
                                ),
                            )
                        }
                        if (dufsDisponible) {
                            add(
                                ChoiceSpec(
                                    R.drawable.card_carpincho_archivos,
                                    "DUFS",
                                    "Archivos",
                                    "Carpetas, series, películas e imágenes del equipo.",
                                    Icons.Rounded.FolderOpen,
                                    onElegirArchivos,
                                ),
                            )
                        }
                        if (dufsDisponible && dragonDisponible) {
                            add(
                                ChoiceSpec(
                                    R.drawable.card_carpincho_dragon,
                                    "SERIES & ANIME",
                                    "Las Series del Dr@gón",
                                    "Catálogo con portadas, descargas y reproducción por Dufs.",
                                    Icons.Rounded.Movie,
                                    onElegirDragon,
                                ),
                            )
                        }
                        if (rockolaDisponible) {
                            add(
                                ChoiceSpec(
                                    R.drawable.card_carpincho_rockola,
                                    "MÚSICA",
                                    "La Rockola del Carpincho",
                                    "Streaming en la TV con carátulas, letras y control compartido.",
                                    Icons.Rounded.MusicNote,
                                    onElegirRockola,
                                ),
                            )
                        }
                    }

                val columnas = CarpinchoNavHelper.columnasModoServicio(anchoDp, opciones.size)
                val filas = opciones.chunked(columnas.coerceAtLeast(1))
                val cardAlto =
                    when {
                        !esPantallaAncha -> 136.dp
                        esAlturaCompacta -> 148.dp
                        opciones.size == 4 -> 190.dp
                        else -> 250.dp
                    }
                Column(verticalArrangement = Arrangement.spacedBy(if (esCompacto) 12.dp else 16.dp)) {
                    var asignoFoco = false
                    filas.forEach { fila ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(if (esCompacto) 12.dp else 18.dp),
                        ) {
                            fila.forEach { op ->
                                val usarFoco = !asignoFoco
                                asignoFoco = true
                                CarpinchoChoiceCard(
                                    drawableRes = op.drawableRes,
                                    badge = op.badge,
                                    titulo = op.titulo,
                                    subtitulo = op.subtitulo,
                                    icono = op.icono,
                                    onClick = op.onClick,
                                    cardHeight = cardAlto,
                                    compacto = esCompacto,
                                    modifier =
                                        Modifier
                                            .weight(1f)
                                            .then(if (usarFoco) Modifier.focusRequester(primerFocus) else Modifier),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Start,
                ) {
                    CarpinchoTvButton(
                        onClick = onVolverServidores,
                        containerColor = Color.Transparent,
                        borderColor = CarpinchoColors.Hairline,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Cambiar de servidor", fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CarpinchoChoiceCard(
    drawableRes: Int,
    badge: String,
    titulo: String,
    subtitulo: String,
    icono: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardHeight: androidx.compose.ui.unit.Dp = 250.dp,
    compacto: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(targetValue = if (focused) 1.03f else 1f, label = "choiceScale")
    val shape = RoundedCornerShape(22.dp)

    Box(
        modifier =
            modifier
                .scale(scale)
                .height(cardHeight)
                .clip(shape)
                .background(CarpinchoColors.BgElevated, shape)
                .border(
                    width = if (focused) 2.5.dp else 1.dp,
                    color = if (focused) CarpinchoColors.AmberMiel else CarpinchoColors.HairlineStrong,
                    shape = shape,
                ).onFocusChanged { focused = it.isFocused }
                .focusable()
                .clickable(onClick = onClick),
    ) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = titulo,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Degradado cálido para asegurar contraste impecable del texto sobre la ilustración
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to Color(0xEA120E0B),
                            0.52f to Color(0xB8120E0B),
                            1.0f to Color(0x14120E0B),
                        ),
                    ).background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.55f to Color(0x40120E0B),
                            1.0f to Color(0xE6120E0B),
                        ),
                    ),
        )

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(if (compacto) 14.dp else 22.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier =
                    Modifier
                        .background(
                            if (focused) CarpinchoColors.AmberMiel else Color(0xCC1F1813),
                            CircleShape,
                        ).border(
                            1.dp,
                            if (focused) Color.Transparent else CarpinchoColors.HairlineStrong,
                            CircleShape,
                        ).padding(horizontal = 12.dp, vertical = 5.dp),
            ) {
                Icon(
                    imageVector = icono,
                    contentDescription = null,
                    tint = if (focused) CarpinchoColors.BgCanvas else CarpinchoColors.AmberMiel,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = badge,
                    color = if (focused) CarpinchoColors.BgCanvas else CarpinchoColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(if (compacto) 0.78f else 0.68f),
                verticalArrangement = Arrangement.spacedBy(if (compacto) 4.dp else 6.dp),
            ) {
                Text(
                    text = titulo,
                    color = CarpinchoColors.TextPrimary,
                    fontSize = if (compacto) 17.sp else 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.3).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitulo,
                    color = CarpinchoColors.TextSecondary,
                    fontSize = if (compacto) 12.sp else 13.sp,
                    lineHeight = if (compacto) 16.sp else 18.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (focused) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Entrar →",
                        color = CarpinchoColors.AmberMiel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
