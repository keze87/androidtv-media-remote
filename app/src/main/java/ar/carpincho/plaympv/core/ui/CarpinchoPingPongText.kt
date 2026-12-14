/**
 * CarpinchoPingPongText.kt — Texto de una línea con marquesina ida y vuelta estilo radio clásica.
 *
 * Cuando el texto entra en el ancho disponible, se muestra estático (centrado o alineado al
 * inicio). Si desborda, hace una pausa inicial, se desliza suavemente hacia la izquierda hasta
 * revelar el final, vuelve a pausar y regresa al inicio en un ciclo continuo de ida y vuelta.
 *
 * Uso: emplear en títulos largos de La Rockola (`RockolaFogonView`, `RockolaNowPlayingPanel`).
 */
@file:Suppress("FunctionNaming", "MatchingDeclarationName")

package ar.carpincho.plaympv.core.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

/** Cálculos puros para la marquesina de ida y vuelta, testeables en JVM sin Compose UI. */
object PingPongMarqueeMath {
    const val MIN_OVERFLOW_PX = 2
    const val DEFAULT_SPEED_DP_PER_SEC = 36f
    const val START_PAUSE_MS = 1400L
    const val END_PAUSE_MS = 1200L
    const val MIN_SCROLL_DURATION_MS = 500

    /** Devuelve cuántos píxeles sobran más allá del ancho del contenedor (0 si entra). */
    fun calcularDesbordePx(
        anchoContenidoPx: Int,
        anchoContenedorPx: Int,
    ): Int {
        if (anchoContenidoPx <= 0 || anchoContenedorPx <= 0) return 0
        val diff = anchoContenidoPx - anchoContenedorPx
        return if (diff > MIN_OVERFLOW_PX) diff else 0
    }

    /** Indica si corresponde activar el desplazamiento ida y vuelta. */
    fun debeAnimar(
        anchoContenidoPx: Int,
        anchoContenedorPx: Int,
    ): Boolean = calcularDesbordePx(anchoContenidoPx, anchoContenedorPx) > 0

    /** Calcula la duración de un tramo de ida o vuelta a velocidad constante con piso mínimo. */
    fun calcularDuracionScrollMs(
        desbordePx: Int,
        velocidadPxPorSeg: Float,
    ): Int {
        if (desbordePx <= 0 || velocidadPxPorSeg <= 0f) return 0
        return ((desbordePx / velocidadPxPorSeg) * 1000f)
            .roundToInt()
            .coerceAtLeast(MIN_SCROLL_DURATION_MS)
    }

    /** Posición horizontal en píxeles: centrado/inicio si entra, o vaivén acotado si desborda. */
    fun calcularOffsetX(
        anchoContenidoPx: Int,
        anchoContenedorPx: Int,
        desplazamientoPx: Float,
        centrarSiEntra: Boolean = true,
    ): Int {
        val desborde = calcularDesbordePx(anchoContenidoPx, anchoContenedorPx)
        if (desborde <= 0) {
            return if (centrarSiEntra) (anchoContenedorPx - anchoContenidoPx) / 2 else 0
        }
        return -desplazamientoPx.coerceIn(0f, desborde.toFloat()).roundToInt()
    }
}

/**
 * Título de una sola línea que permanece quieto cuando entra y se desliza ida y vuelta como
 * display de radio vieja cuando excede el ancho disponible.
 */
@Composable
fun CarpinchoPingPongText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    fontWeight: FontWeight,
    modifier: Modifier = Modifier,
    centrarSiEntra: Boolean = true,
    speedDpPerSec: Float = PingPongMarqueeMath.DEFAULT_SPEED_DP_PER_SEC,
) {
    val density = LocalDensity.current
    val speedPxPerSec = with(density) { speedDpPerSec.dp.toPx() }
    var anchoContenedorPx by remember { mutableIntStateOf(0) }
    var anchoContenidoPx by remember { mutableIntStateOf(0) }
    val desbordePx = PingPongMarqueeMath.calcularDesbordePx(anchoContenidoPx, anchoContenedorPx)
    val animOffset = remember { Animatable(0f) }

    LaunchedEffect(text, desbordePx, speedPxPerSec) {
        animOffset.snapTo(0f)
        if (desbordePx <= 0 || speedPxPerSec <= 0f) return@LaunchedEffect
        val duracionMs = PingPongMarqueeMath.calcularDuracionScrollMs(desbordePx, speedPxPerSec)
        while (isActive) {
            delay(PingPongMarqueeMath.START_PAUSE_MS)
            animOffset.animateTo(
                targetValue = desbordePx.toFloat(),
                animationSpec = tween(durationMillis = duracionMs, easing = LinearEasing),
            )
            delay(PingPongMarqueeMath.END_PAUSE_MS)
            animOffset.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = duracionMs, easing = LinearEasing),
            )
        }
    }

    Layout(
        modifier =
            modifier
                .fillMaxWidth()
                .clipToBounds()
                .onSizeChanged { anchoContenedorPx = it.width },
        content = {
            Text(
                text = text,
                color = color,
                fontSize = fontSize,
                fontWeight = fontWeight,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
                modifier = Modifier.onSizeChanged { anchoContenidoPx = it.width },
            )
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity)
        val placeable = measurables.first().measure(loose)
        val containerWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else placeable.width
        layout(containerWidth, placeable.height) {
            val x =
                PingPongMarqueeMath.calcularOffsetX(
                    anchoContenidoPx = placeable.width,
                    anchoContenedorPx = containerWidth,
                    desplazamientoPx = animOffset.value,
                    centrarSiEntra = centrarSiEntra,
                )
            placeable.placeRelative(x, 0)
        }
    }
}
