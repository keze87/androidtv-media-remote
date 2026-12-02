/**
 * CarpinchoApplicationProcessTest.kt — Verifica que AppContainer solo se inicializa en el proceso principal.
 */
package ar.carpincho.plaympv

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CarpinchoApplicationProcessTest {
    @Test
    fun inicializaAppContainerEnProcesoPrincipalYLoOmiteEnPlayer() {
        val app = ApplicationProvider.getApplicationContext<CarpinchoApplication>()
        assertTrue(app.estaAppContainerInicializado())
        assertTrue(CarpinchoApplication.esProcesoPrincipal(app.packageName, app.packageName))
        assertFalse(CarpinchoApplication.esProcesoPrincipal("${app.packageName}:player", app.packageName))
    }
}
