/**
 * CarpinchoNetworkTest.kt — Tests unitarios para helpers compartidos de `CarpinchoNetwork`.
 *
 * Verifica la creación parametrizada de `OkHttpClient`, `runCatchingCancellable` propagando
 * `CancellationException` y `descubrirPrimerServidor`.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.network

import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.InetAddress

class CarpinchoNetworkTest {
    @Test
    fun `clientWithTimeouts aplica timeouts y ping configurados`() {
        val c =
            CarpinchoNetwork.clientWithTimeouts(
                connectSec = 4,
                readSec = 12,
                writeSec = 7,
                pingSec = 15,
                followRedirects = true,
            )
        assertEquals(4_000, c.connectTimeoutMillis)
        assertEquals(12_000, c.readTimeoutMillis)
        assertEquals(7_000, c.writeTimeoutMillis)
        assertEquals(15_000, c.pingIntervalMillis)
        assertTrue(c.followRedirects)
    }

    @Test
    fun `runCatchingCancellable captura errores comunes y relanza CancellationException`() {
        val ok = CarpinchoNetwork.runCatchingCancellable { 42 }
        assertEquals(42, ok.getOrNull())

        val err = CarpinchoNetwork.runCatchingCancellable { error("falló") }
        assertTrue(err.isFailure)

        var relanzo = false
        try {
            CarpinchoNetwork.runCatchingCancellable { throw CancellationException("cancelado") }
        } catch (_: CancellationException) {
            relanzo = true
        }
        assertTrue(relanzo)
    }

    @Test
    fun `descubrirPrimerServidor devuelve el primer candidato valido y corta evaluacion`() {
        val candidatos =
            listOf(
                "Uno" to "http://uno:17296/",
                "Dos" to "http://dos:17296/",
                "Tres" to "http://tres:17296/",
            )
        val evaluados = mutableListOf<String>()
        val elegido =
            CarpinchoNetwork.descubrirPrimerServidor(candidatos) { alias, base ->
                evaluados += alias
                if (alias == "Dos") "$alias->$base" else null
            }
        assertEquals("Dos->http://dos:17296/", elegido)
        assertEquals(listOf("Uno", "Dos"), evaluados)

        val ninguno = CarpinchoNetwork.descubrirPrimerServidor(candidatos) { _, _ -> null }
        assertNull(ninguno)
    }

    @Test
    fun `esHostPrivadoOLocal distingue IPs LAN y dominios locales de hosts publicos`() {
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("192.168.1.99:17298"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("10.0.0.5"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("172.16.4.2"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("quincho.local"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("localhost"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("::1"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("[::1]"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("[::1]:17298"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("fd12:3456:789a::1"))
        assertTrue(CarpinchoNetwork.esHostPrivadoOLocal("[fe80::1]:8080"))
        assertFalse(CarpinchoNetwork.esHostPrivadoOLocal("youtube.com"))
        assertFalse(CarpinchoNetwork.esHostPrivadoOLocal("8.8.8.8"))
        assertFalse(CarpinchoNetwork.esHostPrivadoOLocal("2001:4860:4860::8888"))
        assertFalse(CarpinchoNetwork.esHostPrivadoOLocal("[2606:4700:4700::1111]:80"))
    }

    @Test
    fun `validarCleartextPermitido y sharedClient bloquean HTTP externo y permiten LAN o HTTPS`() {
        assertTrue(CarpinchoNetwork.validarCleartextPermitido("https://example.com/api".toHttpUrl()))
        assertTrue(CarpinchoNetwork.validarCleartextPermitido("http://192.168.1.99:17298/".toHttpUrl()))
        assertTrue(CarpinchoNetwork.validarCleartextPermitido("http://quincho.local:17296/state".toHttpUrl()))
        assertTrue(CarpinchoNetwork.validarCleartextPermitido("http://[::1]:8080/api".toHttpUrl()))
        assertFalse(CarpinchoNetwork.validarCleartextPermitido("http://example.com/api".toHttpUrl()))
        assertFalse(CarpinchoNetwork.validarCleartextPermitido("http://8.8.8.8/".toHttpUrl()))
        assertFalse(CarpinchoNetwork.validarCleartextPermitido("http://[2001:4860:4860::8888]/api".toHttpUrl()))

        val client = CarpinchoNetwork.clientWithTimeouts(connectSec = 1, readSec = 1)
        val req = Request.Builder().url("http://example.com/secreto").build()
        var bloqueo = false
        try {
            client.newCall(req).execute().close()
        } catch (e: IOException) {
            bloqueo = e.message?.contains("bloqueado", ignoreCase = true) == true
        }
        assertTrue("El interceptor de red debe bloquear HTTP cleartext hacia hosts públicos", bloqueo)
    }

    @Test
    fun `ordenarIpv4Primero prioriza direcciones IPv4 y preserva orden relativo`() {
        val v6a = InetAddress.getByName("fd7d:511c:c125:10::1")
        val v4a = InetAddress.getByName("192.168.1.99")
        val v6b = InetAddress.getByName("fe80::1")
        val v4b = InetAddress.getByName("192.168.0.99")

        val ordenadas = CarpinchoNetwork.ordenarIpv4Primero(listOf(v6a, v4a, v6b, v4b))
        assertEquals(listOf(v4a, v4b, v6a, v6b), ordenadas)
    }
}
