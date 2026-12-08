/**
 * YouTubeEmbedOverlay.kt — Overlays Compose (error, badge de zoom y cursor D-Pad) de `YouTubeEmbedActivity`.
 */
package ar.carpincho.plaympv.feature.youtube

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.webkit.WebView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton
import java.util.Locale
import kotlin.math.roundToInt

@Composable
internal fun YouTubeErrorOverlay(
    mensaje: String,
    externalUrl: String,
    onAntesDeMostrar: () -> Unit,
    onIniciarSesion: () -> Unit,
    onAbrirExterno: (String) -> Unit,
    onCerrar: () -> Unit,
) {
    val focusIniciar = remember { FocusRequester() }
    LaunchedEffect(mensaje) {
        onAntesDeMostrar()
        runCatching { focusIniciar.requestFocus() }
    }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color(0xB8000000)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier =
                Modifier
                    .widthIn(max = 460.dp)
                    .background(CarpinchoColors.BgElevated, RoundedCornerShape(22.dp))
                    .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.6f), RoundedCornerShape(22.dp))
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "No se pudo reproducir el embed",
                color = CarpinchoColors.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = mensaje,
                color = CarpinchoColors.TextSecondary,
                fontSize = 13.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CarpinchoTvButton(
                    onClick = onIniciarSesion,
                    containerColor = CarpinchoColors.AmberMiel,
                    contentColor = CarpinchoColors.BgCanvas,
                    borderColor = Color.Transparent,
                    modifier = Modifier.focusRequester(focusIniciar),
                ) {
                    Text("Iniciar sesión YT", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
                if (externalUrl.isNotBlank()) {
                    CarpinchoTvButton(onClick = { onAbrirExterno(externalUrl) }) {
                        Text("Abrir externo", fontSize = 13.sp)
                    }
                }
                CarpinchoTvButton(onClick = onCerrar) {
                    Text("Cerrar", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
internal fun YouTubeZoomBadge(
    videoScale: Float,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .padding(top = 18.dp)
                .background(CarpinchoColors.BgElevated.copy(alpha = 0.88f), CircleShape)
                .border(1.dp, CarpinchoColors.AmberMiel.copy(alpha = 0.55f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = "Zoom ${String.format(Locale.US, "%.2fx", videoScale)}",
            color = CarpinchoColors.AmberMiel,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun YouTubeCursorOverlay(
    cursorX: Float,
    cursorY: Float,
) {
    val cursorSizeDp = 24.dp
    val halfCursorPx = with(LocalDensity.current) { (cursorSizeDp / 2).toPx() }
    Box(
        modifier =
            Modifier
                .offset {
                    IntOffset(
                        (cursorX - halfCursorPx).roundToInt(),
                        (cursorY - halfCursorPx).roundToInt(),
                    )
                }.size(cursorSizeDp)
                .background(CarpinchoColors.AmberMiel.copy(alpha = 0.28f), CircleShape)
                .border(2.dp, CarpinchoColors.AmberMiel, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(7.dp)
                    .background(Color.White, CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.7f), CircleShape),
        )
    }
}

internal object YouTubeCursorMouse {
    fun despacharTouch(
        webView: WebView,
        downTime: Long,
        action: Int,
        x: Float,
        y: Float,
    ) {
        val ev =
            crearEvento(
                downTime = downTime,
                eventTime = SystemClock.uptimeMillis(),
                action = action,
                x = x,
                y = y,
                buttonState = 0,
                toolType = MotionEvent.TOOL_TYPE_FINGER,
                source = InputDevice.SOURCE_TOUCHSCREEN,
            )
        webView.dispatchTouchEvent(ev)
        ev.recycle()
    }

    fun despacharHoverExit(
        webView: WebView,
        x: Float,
        y: Float,
    ) {
        val now = SystemClock.uptimeMillis()
        val ev =
            crearEvento(
                downTime = now,
                eventTime = now,
                action = MotionEvent.ACTION_HOVER_EXIT,
                x = x,
                y = y,
                buttonState = 0,
                toolType = MotionEvent.TOOL_TYPE_MOUSE,
                source = InputDevice.SOURCE_MOUSE,
            )
        webView.dispatchGenericMotionEvent(ev)
        ev.recycle()
    }

    fun despacharHover(
        webView: WebView,
        x: Float,
        y: Float,
    ) {
        val now = SystemClock.uptimeMillis()
        val ev =
            crearEvento(
                downTime = now,
                eventTime = now,
                action = MotionEvent.ACTION_HOVER_MOVE,
                x = x,
                y = y,
                buttonState = 0,
                toolType = MotionEvent.TOOL_TYPE_MOUSE,
                source = InputDevice.SOURCE_MOUSE,
            )
        webView.dispatchGenericMotionEvent(ev)
        ev.recycle()
    }

    private fun crearEvento(
        downTime: Long,
        eventTime: Long,
        action: Int,
        x: Float,
        y: Float,
        buttonState: Int,
        toolType: Int,
        source: Int,
    ): MotionEvent {
        val props =
            arrayOf(
                MotionEvent.PointerProperties().apply {
                    id = 0
                    this.toolType = toolType
                },
            )
        val coords =
            arrayOf(
                MotionEvent.PointerCoords().apply {
                    this.x = x
                    this.y = y
                    val estaPresionado =
                        action != MotionEvent.ACTION_UP &&
                            action != MotionEvent.ACTION_CANCEL &&
                            action != MotionEvent.ACTION_HOVER_MOVE
                    pressure = if (estaPresionado) 1f else 0f
                    size = 1f
                },
            )
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            1,
            props,
            coords,
            0,
            buttonState,
            1f,
            1f,
            0,
            0,
            source,
            0,
        )
    }
}
