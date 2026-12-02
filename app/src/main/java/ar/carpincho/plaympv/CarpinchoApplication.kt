/**
 * CarpinchoApplication.kt — Punto de entrada de la aplicación.
 *
 * Inicializa `AppContainer` y dispara la precarga asíncrona de `DataStore` en `Dispatchers.IO`
 * únicamente en el proceso principal (`packageName`), evitando tocar DataStore o Android Keystore
 * desde el proceso aislado `:player`.
 */
package ar.carpincho.plaympv

import android.app.Application
import android.os.Build
import ar.carpincho.plaympv.core.AppContainer
import java.io.File
import java.io.IOException

class CarpinchoApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        if (esProcesoPrincipal(obtenerNombreProcesoActual(), packageName)) {
            appContainer = AppContainer(applicationContext)
            // Fuerza la hidratación temprana en Dispatchers.IO sin bloquear el hilo principal
            appContainer.prefsRepo
        }
    }

    fun estaAppContainerInicializado(): Boolean = ::appContainer.isInitialized

    private fun obtenerNombreProcesoActual(): String? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName()
        } else {
            try {
                File("/proc/self/cmdline").readText().trim('\u0000', ' ', '\n', '\r')
            } catch (_: IOException) {
                null
            }
        }

    companion object {
        fun esProcesoPrincipal(
            processName: String?,
            packageName: String,
        ): Boolean = !processName.isNullOrBlank() && processName == packageName
    }
}
