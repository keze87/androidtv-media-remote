/**
 * CarpinchoLogTest.kt — Pruebas unitarias para el logger estructurado y redacción de secretos.
 *
 * Verifica que las credenciales embebidas en URLs (`user:pass@`) y headers `Authorization`
 * nunca lleguen sin redactar a los logs.
 */
package ar.carpincho.plaympv.core.network

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CarpinchoLogTest {
    private val capturedLogs = mutableListOf<String>()
    private lateinit var previousSink: (Char, String, String, Throwable?) -> Unit

    @Before
    fun setUp() {
        previousSink = CarpinchoLog.sink
        CarpinchoLog.sink = { level, tag, message, _ ->
            capturedLogs += "$level/$tag: $message"
        }
    }

    @After
    fun tearDown() {
        CarpinchoLog.sink = previousSink
    }

    @Test
    fun `redact oculta credenciales user pass embebidas en URLs`() {
        val raw = "Conectando a http://demo_user:supersecreto123@192.168.1.50:5000/video.mkv"
        val sanitized = CarpinchoLog.redact(raw)

        assertFalse(sanitized.contains("supersecreto123"))
        assertFalse(sanitized.contains("demo_user:"))
        assertTrue(sanitized.contains("http://***:***@192.168.1.50:5000/video.mkv"))
    }

    @Test
    fun `redact oculta tokens Basic y Bearer en headers`() {
        val raw = "Authorization: Basic a2V6ZTpzZWNyZXQ= | Authorization: Bearer tok_12345"
        val sanitized = CarpinchoLog.redact(raw)

        assertFalse(sanitized.contains("a2V6ZTpzZWNyZXQ="))
        assertFalse(sanitized.contains("tok_12345"))
        assertTrue(sanitized.contains("Basic ***"))
        assertTrue(sanitized.contains("Bearer ***"))
    }

    @Test
    fun `d y w envian mensajes redactados al sink configurado`() {
        CarpinchoLog.d("DufsClient", "GET https://admin:clave@nas.local/pelis")
        CarpinchoLog.w("LinksClient", "Authorization: Bearer abcdef")

        assertEquals(2, capturedLogs.size)
        assertTrue(capturedLogs[0].contains("https://***:***@nas.local/pelis"))
        assertFalse(capturedLogs[0].contains("clave"))
        assertTrue(capturedLogs[1].contains("Authorization: Bearer ***"))
        assertFalse(capturedLogs[1].contains("abcdef"))
    }
}
