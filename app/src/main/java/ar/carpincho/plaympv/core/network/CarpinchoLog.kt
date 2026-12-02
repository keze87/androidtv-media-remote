/**
 * CarpinchoLog.kt — Logging estructurado mínimo con redacción automática de secretos.
 *
 * Oculta credenciales `user:pass@` embebidas en URLs y tokens `Basic`/`Bearer` de headers
 * `Authorization` antes de enviar cualquier traza a Logcat. En tests JVM donde `android.util.Log`
 * no está disponible, cae en silencio o usa el `sink` inyectado.
 *
 * Uso: `CarpinchoLog.d("DufsClient", "Conectando a $url")` o `CarpinchoLog.w(...)`.
 */
package ar.carpincho.plaympv.core.network

import android.util.Log

object CarpinchoLog {
    private val urlCredsRegex = Regex("(https?://)([^/@\\s:]+):([^/@\\s]+)@")
    private val authHeaderRegex = Regex("(?i)(Basic|Bearer)\\s+[A-Za-z0-9._~+/=-]+")

    internal var sink: (level: Char, tag: String, message: String, error: Throwable?) -> Unit =
        { level, tag, message, error ->
            try {
                when (level) {
                    'D' -> Log.d(tag, message)
                    'W' -> if (error != null) Log.w(tag, message, error) else Log.w(tag, message)
                    else -> if (error != null) Log.e(tag, message, error) else Log.e(tag, message)
                }
            } catch (_: Throwable) {
                // En tests unitarios JVM `android.util.Log` no tiene implementación.
            }
        }

    fun redact(texto: String): String =
        texto
            .replace(urlCredsRegex, "$1***:***@")
            .replace(authHeaderRegex) { match ->
                val scheme = match.groupValues[1]
                "$scheme ***"
            }

    fun d(
        tag: String,
        message: String,
    ) {
        sink('D', tag, redact(message), null)
    }

    fun w(
        tag: String,
        message: String,
        error: Throwable? = null,
    ) {
        sink('W', tag, redact(message), error)
    }

    fun e(
        tag: String,
        message: String,
        error: Throwable? = null,
    ) {
        sink('E', tag, redact(message), error)
    }
}
