/**
 * CarpinchoTheme.kt — Sistema de diseño de El Quincho del Carpincho (Apple TV + La Rockola).
 *
 * Usa los tokens cálidos de La Rockola del Carpincho (espresso `#120E0B`, crema `#F5EFE6`,
 * ámbar miel `#D49642`, marrón carpincho `#A87C56`, verde mate `#6A905C`) combinados con
 * foco limpio estilo Apple TV (pill buttons, hairlines sutiles y fondo ambiental dinámico).
 *
 * Uso: envolver la app con `CarpinchoTheme { ... }` y usar `CarpinchoAmbientBackground`,
 * `CarpinchoTvSurface` y `CarpinchoTvButton`.
 */
package ar.carpincho.plaympv.core.ui.theme

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Surface
import ar.carpincho.plaympv.R
import ar.carpincho.plaympv.core.media.SeekBarHelper
import androidx.compose.material3.LocalContentColor as M3LocalContentColor
import androidx.tv.material3.LocalContentColor as TvLocalContentColor

object CarpinchoColors {
    // Superficies espresso/cacao de La Rockola del Carpincho
    val BgCanvas = Color(0xFF120E0B)
    val BgElevated = Color(0xFF1C1612)
    val BgGrouped = Color(0xFF211A15)
    val BgFocusedRow = Color(0xFF2C231C)
    val GlassBg = Color(0xD918120E)

    // Hairlines cálidos
    val Hairline = Color(0x18FFEBD0)
    val HairlineStrong = Color(0x2EFFEBD0)

    // Acentos de marca
    val AmberMiel = Color(0xFFD49642)
    val AmberMielSoft = Color(0x29D49642)
    val CarpinchoBrown = Color(0xFFA87C56)
    val MateGreen = Color(0xFF6A905C)
    val MateGreenSoft = Color(0x296A905C)
    val CoralDanger = Color(0xFFD9655B)
    val CoralDangerSoft = Color(0x33D9655B)

    // Acentos discretos por tipo multimedia
    val AudioSlate = Color(0xFF7FA6C9)
    val AudioSlateSoft = Color(0x267FA6C9)
    val ImageRose = Color(0xFFC98A9E)
    val ImageRoseSoft = Color(0x26C98A9E)

    // Texto
    val TextPrimary = Color(0xFFF5EFE6)
    val TextSecondary = Color(0xFFA89A8B)
    val TextTertiary = Color(0xFF75685B)

    // Foco tvOS
    val FocusGlow = Color(0xB3F5EFE6)
}

private val CarpinchoColorScheme =
    darkColorScheme(
        primary = CarpinchoColors.AmberMiel,
        onPrimary = CarpinchoColors.BgCanvas,
        secondary = CarpinchoColors.MateGreen,
        onSecondary = CarpinchoColors.BgCanvas,
        background = CarpinchoColors.BgCanvas,
        onBackground = CarpinchoColors.TextPrimary,
        surface = CarpinchoColors.BgElevated,
        onSurface = CarpinchoColors.TextPrimary,
        surfaceVariant = CarpinchoColors.BgGrouped,
        onSurfaceVariant = CarpinchoColors.TextSecondary,
        error = CarpinchoColors.CoralDanger,
        onError = Color.White,
    )

@OptIn(ExperimentalTextApi::class)
val FredokaFontFamily: FontFamily =
    FontFamily(
        Font(
            resId = R.font.fredoka,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(FontVariation.weight(400)),
        ),
        Font(
            resId = R.font.fredoka,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(FontVariation.weight(500)),
        ),
        Font(
            resId = R.font.fredoka,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        ),
        Font(
            resId = R.font.fredoka,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
        Font(
            resId = R.font.fredoka,
            weight = FontWeight.Black,
            variationSettings = FontVariation.Settings(FontVariation.weight(700)),
        ),
    )

private val CarpinchoTypography: Typography =
    Typography().let { base ->
        Typography(
            displayLarge = base.displayLarge.copy(fontFamily = FredokaFontFamily),
            displayMedium = base.displayMedium.copy(fontFamily = FredokaFontFamily),
            displaySmall = base.displaySmall.copy(fontFamily = FredokaFontFamily),
            headlineLarge = base.headlineLarge.copy(fontFamily = FredokaFontFamily),
            headlineMedium = base.headlineMedium.copy(fontFamily = FredokaFontFamily),
            headlineSmall = base.headlineSmall.copy(fontFamily = FredokaFontFamily),
            titleLarge = base.titleLarge.copy(fontFamily = FredokaFontFamily),
            titleMedium = base.titleMedium.copy(fontFamily = FredokaFontFamily),
            titleSmall = base.titleSmall.copy(fontFamily = FredokaFontFamily),
            bodyLarge = base.bodyLarge.copy(fontFamily = FredokaFontFamily),
            bodyMedium = base.bodyMedium.copy(fontFamily = FredokaFontFamily),
            bodySmall = base.bodySmall.copy(fontFamily = FredokaFontFamily),
            labelLarge = base.labelLarge.copy(fontFamily = FredokaFontFamily),
            labelMedium = base.labelMedium.copy(fontFamily = FredokaFontFamily),
            labelSmall = base.labelSmall.copy(fontFamily = FredokaFontFamily),
        )
    }

@Composable
fun CarpinchoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CarpinchoColorScheme,
        typography = CarpinchoTypography,
    ) {
        ProvideTextStyle(
            value = LocalTextStyle.current.copy(fontFamily = FredokaFontFamily),
            content = content,
        )
    }
}

/**
 * Fondo cinematográfico estilo Apple TV con brillo cálido espresso y mezcla sutil del artwork.
 */
@Composable
fun CarpinchoAmbientBackground(
    modifier: Modifier = Modifier,
    ambientBitmap: Bitmap? = null,
    ambientIntenso: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(CarpinchoColors.BgCanvas),
    ) {
        // Resplandor ambiental difuminado con RenderEffect en Android 12+ (sin blur pesado en <31 para cuidar 32-bit)
        Crossfade(
            targetState = ambientBitmap,
            animationSpec = tween(durationMillis = 450),
            label = "ambientBackdrop",
        ) { bmp ->
            if (bmp != null) {
                val imgModifier =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier
                            .fillMaxSize()
                            .blur(
                                if (ambientIntenso) 44.dp else 26.dp,
                                edgeTreatment = BlurredEdgeTreatment.Unbounded,
                            ).alpha(if (ambientIntenso) 0.46f else 0.24f)
                    } else {
                        Modifier
                            .fillMaxSize()
                            .alpha(if (ambientIntenso) 0.28f else 0.14f)
                    }
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = imgModifier,
                )
            }
        }

        // Gradiente cálido espresso que unifica y garantiza legibilidad total
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors =
                                if (ambientIntenso && ambientBitmap != null) {
                                    listOf(
                                        Color(0x7818120E),
                                        Color(0xC8120E0B),
                                        Color(0xEE120E0B),
                                    )
                                } else {
                                    listOf(
                                        Color(0xB8211812),
                                        Color(0xEA140F0C),
                                        CarpinchoColors.BgCanvas,
                                    )
                                },
                        ),
                    ),
        )

        Box(
            modifier = Modifier.fillMaxSize().displayCutoutPadding(),
            content = content,
        )
    }
}

fun Modifier.verticalFadingEdge(listState: LazyListState): Modifier =
    this
        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        .drawWithContent {
            drawContent()
            val topFadePx = 22.dp.toPx()
            val bottomFadePx = 28.dp.toPx()
            if (listState.canScrollBackward) {
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black),
                            startY = 0f,
                            endY = topFadePx,
                        ),
                    blendMode = BlendMode.DstIn,
                )
            }
            if (listState.canScrollForward) {
                drawRect(
                    brush =
                        Brush.verticalGradient(
                            colors = listOf(Color.Black, Color.Transparent),
                            startY = size.height - bottomFadePx,
                            endY = size.height,
                        ),
                    blendMode = BlendMode.DstIn,
                )
            }
        }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CarpinchoTvSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    containerColor: Color = CarpinchoColors.BgElevated,
    focusedContainerColor: Color = CarpinchoColors.BgFocusedRow,
    borderColor: Color = CarpinchoColors.Hairline,
    focusedBorderColor: Color = CarpinchoColors.AmberMiel,
    scaleOnFocus: Float = 1.02f,
    shapeRadius: Int = 16,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(shapeRadius.dp)
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier =
            modifier.pointerInput(onClick, onLongClick) {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = onLongClick?.let { lp -> { lp() } },
                )
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                contentColor = CarpinchoColors.TextPrimary,
                focusedContainerColor = focusedContainerColor,
                focusedContentColor = CarpinchoColors.TextPrimary,
                pressedContainerColor = CarpinchoColors.AmberMielSoft,
                pressedContentColor = CarpinchoColors.TextPrimary,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, borderColor), shape = shape),
                focusedBorder = Border(BorderStroke(1.75.dp, focusedBorderColor), shape = shape),
                pressedBorder = Border(BorderStroke(1.75.dp, CarpinchoColors.AmberMiel), shape = shape),
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = scaleOnFocus),
    ) {
        CompositionLocalProvider(M3LocalContentColor provides TvLocalContentColor.current) {
            content()
        }
    }
}

/**
 * Botón estilo pill tvOS: translúcido en reposo y crema cálido (o acento) al recibir foco.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun CarpinchoTvButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = CarpinchoColors.BgGrouped,
    focusedContainerColor: Color = CarpinchoColors.TextPrimary,
    focusedContentColor: Color = CarpinchoColors.BgCanvas,
    contentColor: Color = CarpinchoColors.TextPrimary,
    borderColor: Color = CarpinchoColors.HairlineStrong,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Surface(
        onClick = onClick,
        modifier =
            modifier.pointerInput(onClick) {
                detectTapGestures(onTap = { onClick() })
            },
        shape = ClickableSurfaceDefaults.shape(shape = shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = containerColor,
                contentColor = contentColor,
                focusedContainerColor = focusedContainerColor,
                focusedContentColor = focusedContentColor,
                pressedContainerColor = CarpinchoColors.AmberMiel,
                pressedContentColor = CarpinchoColors.BgCanvas,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(1.dp, borderColor), shape = shape),
                focusedBorder = Border(BorderStroke(1.5.dp, focusedContainerColor), shape = shape),
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        CompositionLocalProvider(M3LocalContentColor provides TvLocalContentColor.current) {
            Row(
                modifier = Modifier.padding(contentPadding),
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/**
 * Barra de progreso enfocable para Android TV (D-Pad Izquierda/Derecha para saltar rápido).
 */
@Composable
fun CarpinchoSeekBar(
    posSeg: Long,
    durSeg: Long,
    onSeekToSeg: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    var anchoPx by remember { mutableIntStateOf(0) }
    val progreso = if (durSeg > 0L) (posSeg.toFloat() / durSeg.toFloat()).coerceIn(0f, 1f) else 0f
    val density = LocalDensity.current
    val thumbSizePx = with(density) { 14.dp.toPx() }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(22.dp)
                .onSizeChanged { anchoPx = it.width }
                .onFocusChanged { focused = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        val step = SeekBarHelper.calcularPasoSeekSeg(durSeg, event.nativeKeyEvent.repeatCount)
                        when (event.key) {
                            Key.DirectionLeft -> {
                                onSeekToSeg(SeekBarHelper.calcularPosicionDestinoSeg(posSeg, durSeg, -step))
                                true
                            }
                            Key.DirectionRight -> {
                                onSeekToSeg(SeekBarHelper.calcularPosicionDestinoSeg(posSeg, durSeg, step))
                                true
                            }
                            else -> false
                        }
                    } else {
                        false
                    }
                }.pointerInput(durSeg) {
                    detectTapGestures { offset ->
                        if (durSeg > 0L && size.width > 0) {
                            val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                            onSeekToSeg((durSeg * frac).toLong())
                        }
                    }
                },
        contentAlignment = Alignment.CenterStart,
    ) {
        val barHeight = if (focused) 8.dp else 5.dp
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(barHeight)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (focused) CarpinchoColors.HairlineStrong else CarpinchoColors.Hairline)
                    .then(
                        if (focused) {
                            Modifier.border(1.dp, CarpinchoColors.TextPrimary.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                        } else {
                            Modifier
                        },
                    ),
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth(progreso)
                        .height(barHeight)
                        .background(CarpinchoColors.AmberMiel),
            )
        }

        if (focused && anchoPx > 0) {
            val offsetX = ((anchoPx - thumbSizePx) * progreso).toInt().coerceAtLeast(0)
            Box(
                modifier =
                    Modifier
                        .offset { IntOffset(offsetX, 0) }
                        .size(14.dp)
                        .background(CarpinchoColors.TextPrimary, CircleShape)
                        .border(2.dp, CarpinchoColors.AmberMiel, CircleShape),
            )
        }
    }
}
