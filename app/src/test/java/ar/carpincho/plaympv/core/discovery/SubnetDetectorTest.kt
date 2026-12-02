/**
 * SubnetDetectorTest.kt — Tests para detección de subred IPv4 y expansión de atajos numéricos.
 *
 * Valida la lógica de `99` -> `192.168.1.99` igual que `obtener_prefijo_red()` en `mpv.py`.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubnetDetectorTest {
    @Test
    fun `extraerPrefijoDeIp obtiene los primeros tres octetos y descarta loopback o invalidas`() {
        assertEquals("192.168.0.", SubnetDetector.extraerPrefijoDeIp("192.168.0.24"))
        assertEquals("10.151.45.", SubnetDetector.extraerPrefijoDeIp(" 10.151.45.105 "))
        assertNull(SubnetDetector.extraerPrefijoDeIp("127.0.0.1"))
        assertNull(SubnetDetector.extraerPrefijoDeIp("0.0.0.0"))
        assertNull(SubnetDetector.extraerPrefijoDeIp("999.168.0.1"))
        assertNull(SubnetDetector.extraerPrefijoDeIp("no-es-ip"))
        assertNull(SubnetDetector.extraerPrefijoDeIp(""))
    }

    @Test
    fun `expandirAtajoNumerico convierte un octeto valido usando el prefijo detectado`() {
        assertEquals("192.168.1.99", SubnetDetector.expandirAtajoNumerico("99", "192.168.1."))
        assertEquals("10.0.0.72", SubnetDetector.expandirAtajoNumerico("72", "10.0.0."))
        // Fuera de rango (0 o 255) o direcciones completas no se alteran
        assertEquals("0", SubnetDetector.expandirAtajoNumerico("0", "192.168.0."))
        assertEquals("255", SubnetDetector.expandirAtajoNumerico("255", "192.168.0."))
        assertEquals("192.168.1.50:17298", SubnetDetector.expandirAtajoNumerico("192.168.1.50:17298", "192.168.0."))
    }
}
