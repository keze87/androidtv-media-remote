/**
 * CarpinchoNavComponents.kt — Componentes compartidos de navegación y controles de vista.
 *
 * Unifica la cabecera izquierda (`[ Archivos | Links ]` + chip de servidor) y los controles
 * secundarios de orden/cola entre `BrowserScreen` y `LinksScreen` para mantener una UI
 * cohesiva sin barras saturadas.
 *
 * Uso: invocar desde `BrowserScreen` y `LinksScreen`.
 */
@file:Suppress("FunctionNaming")

package ar.carpincho.plaympv.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton

enum class AppSection {
    FILES,
    DRAGON,
    LINKS,
    ROCKOLA,
}

object CarpinchoNavHelper {
    const val SPLIT_LIST_WEIGHT = 0.57f
    const val SPLIT_HERO_WEIGHT = 0.43f
    const val MIN_WIDTH_WIDE_SCREEN_DP = 700f
    const val MIN_HEIGHT_COMPACT_DP = 480f
    const val MIN_COVER_FOGON_DP = 88f
    private const val MIN_WIDTH_FOR_PLAYBACK_TOGGLES_DP = 520f
    private const val MIN_WIDTH_ROCKOLA_SPLIT_DP = 900f
    private const val MIN_WIDTH_PLAYER_OSD_NO_SCROLL_DP = 960f
    private const val CAROUSEL_WIDTH_FRACTION = 0.80f
    private const val CAROUSEL_MIN_CARD_DP = 240f
    private const val CAROUSEL_MAX_CARD_DP = 340f

    fun descripcionServidor(serverAlias: String): String {
        val limpio = serverAlias.trim()
        return if (limpio.isEmpty()) "Cambiar servidor" else "Cambiar servidor ($limpio)"
    }

    fun etiquetaSeccion(seccion: AppSection): String =
        when (seccion) {
            AppSection.FILES -> "Archivos"
            AppSection.DRAGON -> "Dr@gón"
            AppSection.LINKS -> "Links"
            AppSection.ROCKOLA -> "Rockola"
        }

    fun mostrarControlesPlaybackEnBarra(
        maxWidthDp: Float,
        reproduciblesCount: Int,
    ): Boolean = reproduciblesCount > 1 && maxWidthDp >= MIN_WIDTH_FOR_PLAYBACK_TOGGLES_DP

    /** Activa carrusel horizontal deslizable en pantallas angostas de teléfono. */
    fun usarCarruselHorizontal(maxWidthDp: Float): Boolean = maxWidthDp < MIN_WIDTH_WIDE_SCREEN_DP

    /** Calcula el ancho de cada tarjeta del carrusel dejando asomar la siguiente. */
    fun anchoTarjetaCarruselDp(maxWidthDp: Float): Float =
        (maxWidthDp * CAROUSEL_WIDTH_FRACTION).coerceIn(CAROUSEL_MIN_CARD_DP, CAROUSEL_MAX_CARD_DP)

    /** Detecta altura reducida (ej. teléfono en horizontal) para compactar paneles. */
    fun esAlturaCompacta(maxHeightDp: Float): Boolean = maxHeightDp < MIN_HEIGHT_COMPACT_DP

    /** Evita el panel partido de Rockola cuando la carátula y los controles quedarían demasiado angostos. */
    fun usarRockolaVistaDividida(
        maxWidthDp: Float,
        maxHeightDp: Float,
    ): Boolean = maxWidthDp >= MIN_WIDTH_ROCKOLA_SPLIT_DP && !esAlturaCompacta(maxHeightDp)

    /** Habilita scroll en los controles del reproductor mientras el ancho no alcanza para toda la fila. */
    fun usarScrollControlesPlayer(maxWidthDp: Float): Boolean = maxWidthDp < MIN_WIDTH_PLAYER_OSD_NO_SCROLL_DP

    /** Devuelve el índice dominante del carrusel según el desplazamiento actual. */
    fun indiceVisibleDominante(
        firstVisibleIndex: Int,
        firstVisibleOffsetPx: Int,
        itemWidthPx: Int,
        totalItems: Int,
    ): Int {
        if (totalItems <= 0) return -1
        if (itemWidthPx <= 0) return firstVisibleIndex.coerceIn(0, totalItems - 1)
        val shifted =
            if (firstVisibleOffsetPx > itemWidthPx / 2) {
                firstVisibleIndex + 1
            } else {
                firstVisibleIndex
            }
        return shifted.coerceIn(0, totalItems - 1)
    }

    /** Define columnas en la pantalla de elección de módulo: 1 en teléfono vertical, grilla en pantallas anchas. */
    fun columnasModoServicio(
        maxWidthDp: Float,
        totalOpciones: Int,
    ): Int =
        when {
            maxWidthDp < MIN_WIDTH_WIDE_SCREEN_DP -> 1
            totalOpciones == 4 -> 2
            else -> totalOpciones.coerceAtLeast(1)
        }

    /** En Fogón con altura reducida (teléfono horizontal) y sin letras, usa fila compacta lado a lado. */
    fun usarFogonHorizontal(
        maxHeightDp: Float,
        hayLetras: Boolean,
    ): Boolean = esAlturaCompacta(maxHeightDp) && !hayLetras

    /** Calcula el tamaño de carátula en Modo Fogón según el espacio y presencia de letras. */
    fun tamanoCaratulaFogonDp(
        esPantallaAncha: Boolean,
        esAlturaCompacta: Boolean,
        hayLetras: Boolean,
    ): Float =
        when {
            esAlturaCompacta && hayLetras -> 116f
            esAlturaCompacta -> 148f
            esPantallaAncha && hayLetras -> 248f
            esPantallaAncha -> 280f
            else -> 220f
        }

    /**
     * Calcula el tamaño máximo seguro de carátula en Modo Fogón según el alto disponible,
     * el chip de estado ("En vivo · Radio" / "DJ Bara") y la escala tipográfica para evitar
     * que los controles inferiores queden recortados.
     */
    fun tamanoCaratulaFogonAdaptativoDp(
        esPantallaAncha: Boolean,
        esAlturaCompacta: Boolean,
        hayLetras: Boolean,
        maxHeightDp: Float,
        hayChipEstado: Boolean,
        fontScale: Float = 1f,
    ): Float {
        val baseMax = tamanoCaratulaFogonDp(esPantallaAncha, esAlturaCompacta, hayLetras)
        val escalaFuente = fontScale.coerceIn(1f, 2f)
        val alturaTexto = (if (esAlturaCompacta || !esPantallaAncha) 54f else 58f) * escalaFuente
        val alturaChip = if (hayChipEstado) (22f * escalaFuente + 10f) else 0f
        val alturaSeekbar = 34f + 16f * escalaFuente
        val alturaBotonesYEspacios = if (esAlturaCompacta) 114f else 124f
        val alturaPreviewLetrasCompacto = if (!esPantallaAncha && hayLetras) 130f else 0f
        val reservado = alturaTexto + alturaChip + alturaSeekbar + alturaBotonesYEspacios + alturaPreviewLetrasCompacto
        val disponible = (maxHeightDp - reservado).coerceAtLeast(MIN_COVER_FOGON_DP)
        return minOf(baseMax, disponible)
    }

    /** Solo habilita scroll interno en la columna Fogón cuando vive en split acotado (sin scroll padre). */
    fun permiteScrollInternoFogon(
        esPantallaAncha: Boolean,
        hayLetras: Boolean,
    ): Boolean = esPantallaAncha && hayLetras

    /** Filtra los accesos directos de la barra según los servicios disponibles y conserva la sección activa. */
    fun seccionesDisponibles(
        seccionActiva: AppSection,
        seccionesHabilitadas: Set<AppSection>,
    ): List<AppSection> = AppSection.entries.filter { it == seccionActiva || it in seccionesHabilitadas }

    /**
     * En vista dividida (`esPantallaAncha`), el primer toque en un archivo no seleccionado solo lo
     * selecciona para mostrar su miniatura/metadata en el panel lateral; el segundo toque (o OK
     * en TV, donde el D-Pad ya enfocó el ítem) lo reproduce. Las carpetas se abren directo.
     */
    fun debeSeleccionarAntesDeReproducir(
        esPantallaAncha: Boolean,
        esCarpeta: Boolean,
        itemUrl: String,
        itemEnfocadoUrl: String?,
    ): Boolean = esPantallaAncha && !esCarpeta && itemUrl != itemEnfocadoUrl
}

/** Barra superior unificada con switcher de secciones a la izquierda y cápsula de acciones a la derecha. */
@Composable
fun CarpinchoTopBar(
    esPantallaAncha: Boolean,
    seccionActiva: AppSection,
    serverAlias: String,
    onSeleccionarArchivos: () -> Unit,
    onSeleccionarDragon: () -> Unit,
    onSeleccionarLinks: () -> Unit,
    onSeleccionarRockola: () -> Unit,
    onVolverServidores: () -> Unit,
    modifier: Modifier = Modifier,
    seccionesDisponibles: Set<AppSection> = AppSection.entries.toSet(),
    actionsCapsule: @Composable () -> Unit,
) {
    if (esPantallaAncha) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CarpinchoModeSwitcherHeader(
                seccionActiva = seccionActiva,
                serverAlias = serverAlias,
                onSeleccionarArchivos = onSeleccionarArchivos,
                onSeleccionarDragon = onSeleccionarDragon,
                onSeleccionarLinks = onSeleccionarLinks,
                onSeleccionarRockola = onSeleccionarRockola,
                onVolverServidores = onVolverServidores,
                seccionesDisponibles = seccionesDisponibles,
            )
            Spacer(Modifier.weight(1f))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                actionsCapsule()
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CarpinchoModeSwitcherHeader(
                seccionActiva = seccionActiva,
                serverAlias = serverAlias,
                onSeleccionarArchivos = onSeleccionarArchivos,
                onSeleccionarDragon = onSeleccionarDragon,
                onSeleccionarLinks = onSeleccionarLinks,
                onSeleccionarRockola = onSeleccionarRockola,
                onVolverServidores = onVolverServidores,
                seccionesDisponibles = seccionesDisponibles,
            )
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
            ) {
                actionsCapsule()
            }
        }
    }
}

/** Contenedor glass uniforme para el panel derecho (Hero / Now Playing) de todas las secciones. */
@Composable
inline fun CarpinchoHeroCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .clip(RoundedCornerShape(20.dp))
                .background(CarpinchoColors.BgElevated.copy(alpha = 0.56f))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(20.dp))
                .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** Cabecera izquierda compartida con switcher de íconos `[ Servidor | Archivos | Dr@gón | Links | Rockola ]`. */
@Composable
fun CarpinchoModeSwitcherHeader(
    seccionActiva: AppSection,
    serverAlias: String,
    onSeleccionarArchivos: () -> Unit,
    onSeleccionarDragon: () -> Unit,
    onSeleccionarLinks: () -> Unit,
    onVolverServidores: () -> Unit,
    modifier: Modifier = Modifier,
    onSeleccionarRockola: () -> Unit = {},
    seccionesDisponibles: Set<AppSection> = AppSection.entries.toSet(),
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier
                    .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                    .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                    .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CarpinchoTvButton(
                onClick = onVolverServidores,
                containerColor = CarpinchoColors.BgElevated.copy(alpha = 0.72f),
                contentColor = CarpinchoColors.TextSecondary,
                borderColor = CarpinchoColors.Hairline,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
            ) {
                Icon(
                    Icons.Rounded.Dns,
                    contentDescription = CarpinchoNavHelper.descripcionServidor(serverAlias),
                    modifier = Modifier.size(15.dp),
                )
            }

            val botonesPorSeccion =
                mapOf(
                    AppSection.FILES to (Icons.Rounded.Folder to onSeleccionarArchivos),
                    AppSection.DRAGON to (Icons.Rounded.Movie to onSeleccionarDragon),
                    AppSection.LINKS to (Icons.Rounded.Link to onSeleccionarLinks),
                    AppSection.ROCKOLA to (Icons.Rounded.MusicNote to onSeleccionarRockola),
                )
            CarpinchoNavHelper.seccionesDisponibles(seccionActiva, seccionesDisponibles).forEach { sec ->
                val (icon, onClick) = botonesPorSeccion.getValue(sec)
                val activo = seccionActiva == sec
                CarpinchoTvButton(
                    onClick = onClick,
                    containerColor = if (activo) CarpinchoColors.AmberMiel else Color.Transparent,
                    contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextSecondary,
                    borderColor = Color.Transparent,
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 7.dp),
                ) {
                    Icon(
                        icon,
                        contentDescription = CarpinchoNavHelper.etiquetaSeccion(sec),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

/** Controles compactos de orden y archivos ocultos para el panel desplegable de búsqueda/filtros. */
@Composable
fun CarpinchoViewControlsBar(
    etiquetaOrden: String,
    onAlternarOrden: () -> Unit,
    modifier: Modifier = Modifier,
    mostrarToggleOcultos: Boolean = false,
    ocultosActivos: Boolean = false,
    onAlternarOcultos: (() -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .background(CarpinchoColors.GlassBg, RoundedCornerShape(999.dp))
                .border(1.dp, CarpinchoColors.Hairline, RoundedCornerShape(999.dp))
                .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CarpinchoTvButton(
            onClick = onAlternarOrden,
            containerColor = Color.Transparent,
            contentColor = CarpinchoColors.TextSecondary,
            borderColor = Color.Transparent,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
        ) {
            Icon(Icons.AutoMirrored.Rounded.Sort, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(etiquetaOrden, fontSize = 12.sp, maxLines = 1)
        }

        if (mostrarToggleOcultos && onAlternarOcultos != null) {
            CarpinchoTvButton(
                onClick = onAlternarOcultos,
                containerColor = if (ocultosActivos) CarpinchoColors.MateGreenSoft else Color.Transparent,
                contentColor = if (ocultosActivos) CarpinchoColors.TextPrimary else CarpinchoColors.TextSecondary,
                borderColor = if (ocultosActivos) CarpinchoColors.MateGreen.copy(alpha = 0.55f) else Color.Transparent,
                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Icon(
                    if (ocultosActivos) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                    contentDescription = "Ocultos",
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

/** Chip informativo reutilizable (metadatos, categorías, cola, progreso). */
@Composable
fun CarpinchoBadgeChip(
    texto: String,
    modifier: Modifier = Modifier,
    destacado: Boolean = false,
    usarVerdeMate: Boolean = false,
) {
    val bg =
        when {
            !destacado -> CarpinchoColors.BgGrouped
            usarVerdeMate -> CarpinchoColors.MateGreenSoft
            else -> CarpinchoColors.AmberMielSoft
        }
    val border =
        when {
            !destacado -> CarpinchoColors.Hairline
            usarVerdeMate -> CarpinchoColors.MateGreen.copy(alpha = 0.45f)
            else -> CarpinchoColors.AmberMiel.copy(alpha = 0.45f)
        }
    val fg =
        when {
            !destacado -> CarpinchoColors.TextSecondary
            usarVerdeMate -> CarpinchoColors.MateGreen
            else -> CarpinchoColors.AmberMiel
        }
    Box(
        modifier =
            modifier
                .background(bg, RoundedCornerShape(8.dp))
                .border(1.dp, border, RoundedCornerShape(8.dp))
                .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = texto,
            color = fg,
            fontSize = 11.sp,
            fontWeight = if (destacado) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Chip seleccionable compartido para categorías o filtros rápidos. */
@Composable
fun CarpinchoFilterChip(
    texto: String,
    activo: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    CarpinchoTvButton(
        onClick = onClick,
        containerColor = if (activo) CarpinchoColors.AmberMiel else CarpinchoColors.BgElevated,
        contentColor = if (activo) CarpinchoColors.BgCanvas else CarpinchoColors.TextSecondary,
        borderColor = if (activo) Color.Transparent else CarpinchoColors.Hairline,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
        modifier = modifier,
    ) {
        Text(
            text = texto,
            fontSize = 12.sp,
            fontWeight = if (activo) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** Campo de búsqueda unificado con botón rápido para limpiar texto. */
@Composable
fun CarpinchoSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(placeholder, fontSize = 13.sp) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                CarpinchoTvButton(
                    onClick = { onQueryChange("") },
                    contentPadding = PaddingValues(6.dp),
                ) {
                    Icon(Icons.Rounded.Clear, contentDescription = "Limpiar", modifier = Modifier.size(14.dp))
                }
            }
        },
        shape = RoundedCornerShape(14.dp),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedTextColor = CarpinchoColors.TextPrimary,
                unfocusedTextColor = CarpinchoColors.TextPrimary,
                focusedBorderColor = CarpinchoColors.AmberMiel,
                unfocusedBorderColor = CarpinchoColors.HairlineStrong,
                focusedContainerColor = CarpinchoColors.BgElevated,
                unfocusedContainerColor = CarpinchoColors.BgElevated,
            ),
        modifier = modifier.focusRequester(focusRequester),
    )
}

/** Banner uniforme para mensajes de error o confirmaciones temporales. */
@Composable
fun CarpinchoStatusBanner(
    texto: String,
    esError: Boolean,
    modifier: Modifier = Modifier,
    accionTexto: String? = null,
    onAccion: (() -> Unit)? = null,
) {
    val bg = if (esError) CarpinchoColors.CoralDangerSoft else CarpinchoColors.MateGreenSoft
    val border = if (esError) CarpinchoColors.CoralDanger.copy(alpha = 0.7f) else CarpinchoColors.MateGreen.copy(alpha = 0.7f)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(bg, RoundedCornerShape(12.dp))
                .border(1.dp, border, RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = texto,
            color = CarpinchoColors.TextPrimary,
            fontSize = 13.sp,
            modifier = Modifier.weight(1f),
        )
        if (!accionTexto.isNullOrBlank() && onAccion != null) {
            Spacer(Modifier.width(10.dp))
            CarpinchoTvButton(
                onClick = onAccion,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(accionTexto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Carrusel horizontal deslizable con snap para recorrer tarjetas del catálogo en teléfono. */
@Composable
fun <T> CarpinchoCatalogCarousel(
    items: List<T>,
    key: (T) -> Any,
    initialIndex: Int,
    cardWidthDp: Float,
    onActiveItemChanged: (T) -> Unit,
    modifier: Modifier = Modifier,
    itemContent: @Composable (item: T, isDominant: Boolean) -> Unit,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(initialIndex, items.size) {
        if (items.isNotEmpty() && initialIndex in items.indices) {
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == initialIndex }
            if (!visible) {
                listState.scrollToItem(initialIndex)
            }
        }
    }

    val dominantIndex by
        remember(items.size) {
            derivedStateOf {
                val anchoItemPx = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0
                CarpinchoNavHelper.indiceVisibleDominante(
                    firstVisibleIndex = listState.firstVisibleItemIndex,
                    firstVisibleOffsetPx = listState.firstVisibleItemScrollOffset,
                    itemWidthPx = anchoItemPx,
                    totalItems = items.size,
                )
            }
        }

    LaunchedEffect(dominantIndex, items) {
        if (dominantIndex in items.indices) {
            onActiveItemChanged(items[dominantIndex])
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LazyRow(
            state = listState,
            flingBehavior = rememberSnapFlingBehavior(lazyListState = listState),
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
        ) {
            itemsIndexed(items, key = { _, item -> key(item) }) { idx, item ->
                Box(
                    modifier =
                        Modifier
                            .width(cardWidthDp.dp)
                            .fillMaxHeight(),
                ) {
                    itemContent(item, idx == dominantIndex)
                }
            }
        }

        if (items.isNotEmpty() && dominantIndex in items.indices) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CarpinchoBadgeChip(
                    texto = "${dominantIndex + 1} / ${items.size} · Deslizá para recorrer",
                    destacado = true,
                )
            }
        }
    }
}
