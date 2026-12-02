/**
 * HttpRetryPolicyTest.kt — Pruebas unitarias para `HttpResult` y `executeWithRetry`.
 *
 * Verifica la política unificada de hasta 3 reintentos ante fallos transitorios,
 * corte inmediato en errores 4xx/Malformed y propagación de `CancellationException`.
 */
package ar.carpincho.plaympv.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException

class HttpRetryPolicyTest {
    @Test
    fun `executeWithRetry reintenta hasta 3 veces ante Timeout y devuelve Ok si se recupera`() =
        runTest {
            var attempts = 0
            val result =
                CarpinchoNetwork.executeWithRetry(
                    delayMs = { 0L },
                ) {
                    attempts++
                    if (attempts < 3) {
                        HttpResult.Timeout(SocketTimeoutException("timeout"))
                    } else {
                        HttpResult.Ok("joyita")
                    }
                }

            assertEquals(3, attempts)
            assertEquals(HttpResult.Ok("joyita"), result)
        }

    @Test
    fun `executeWithRetry corta al tercer intento si sigue Offline`() =
        runTest {
            var attempts = 0
            val result =
                CarpinchoNetwork.executeWithRetry(
                    delayMs = { 0L },
                ) {
                    attempts++
                    HttpResult.Offline(IOException("sin red"))
                }

            assertEquals(CarpinchoNetwork.MAX_HTTP_RETRIES, attempts)
            assertTrue(result is HttpResult.Offline)
        }

    @Test
    fun `executeWithRetry no reintenta Unauthorized ni NotFound ni Malformed`() =
        runTest {
            listOf(
                HttpResult.Unauthorized(401),
                HttpResult.NotFound(),
                HttpResult.HttpError(400),
                HttpResult.Malformed(),
            ).forEach { expected ->
                var attempts = 0
                val actual =
                    CarpinchoNetwork.executeWithRetry(delayMs = { 0L }) {
                        attempts++
                        expected
                    }
                assertEquals("No debe reintentar $expected", 1, attempts)
                assertEquals(expected, actual)
            }
        }

    @Test(expected = CancellationException::class)
    fun `executeWithRetry propaga CancellationException sin tragarla ni reintentar`() =
        runTest {
            CarpinchoNetwork.executeWithRetry<String>(delayMs = { 0L }) {
                throw CancellationException("cancelado")
            }
        }

    @Test
    fun `toUserMessage devuelve mensajes claros en español`() {
        assertTrue(HttpResult.Unauthorized(401).toUserMessage().contains("401"))
        assertTrue(HttpResult.NotFound().toUserMessage().contains("404"))
        assertTrue(HttpResult.Timeout().toUserMessage().isNotBlank())
        assertTrue(HttpResult.Offline().toUserMessage().isNotBlank())
        assertTrue(HttpResult.Malformed().toUserMessage().isNotBlank())
        assertEquals("", HttpResult.Ok("ok").toUserMessage())
    }
}
