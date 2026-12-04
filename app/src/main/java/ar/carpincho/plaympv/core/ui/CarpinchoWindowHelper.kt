/**
 * CarpinchoWindowHelper.kt — Utilidades de ventana para pantalla completa inmersiva.
 *
 * Centraliza el modo edge-to-edge con barras del sistema ocultas y soporte para cutout
 * en teléfonos, compartido entre `MainActivity` y los reproductores.
 *
 * Uso: llamar a `configurarPantallaCompletaInmersiva(window)` en `onCreate` y a
 * `ocultarBarrasSistema(window)` en `onWindowFocusChanged`.
 */
package ar.carpincho.plaympv.core.ui

import android.os.Build
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

object CarpinchoWindowHelper {
    /** Habilita edge-to-edge inmersivo usando toda la pantalla y el área del cutout. */
    fun configurarPantallaCompletaInmersiva(window: Window) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        }
        ocultarBarrasSistema(window)
    }

    /** Oculta barra de estado y navegación con swipe transitorio para recuperarlas. */
    fun ocultarBarrasSistema(window: Window) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Activa o limpia `FLAG_KEEP_SCREEN_ON` para evitar que el salvapantallas corte la Rockola. */
    fun actualizarMantenerPantallaEncendida(
        window: Window,
        mantenerEncendida: Boolean,
    ) {
        if (mantenerEncendida) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
