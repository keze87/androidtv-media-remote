/**
 * CarpinchoNetwork.kt — Infraestructura compartida de red HTTP y serialización JSON.
 *
 * Centraliza un `OkHttpClient` base (reutilizando `ConnectionPool` y `Dispatcher` entre Dufs,
 * Links, Dr@gón, Rockola, carátulas y ExoPlayer), fábrica de timeouts, ejecución segura con
 * propagación de `CancellationException`, helper de descubrimiento de servicios y `Json`.
 *
 * Uso: usar `CarpinchoNetwork.clientWithTimeouts(...)`, `CarpinchoNetwork.json`, etc.
 */
package ar.carpincho.plaympv.core.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

object CarpinchoNetwork {
    const val MAX_HTTP_RETRIES = 3

    val JSON_MEDIA_TYPE: MediaType = "application/json; charset=utf-8".toMediaType()

    val json: Json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    private val cleartextGuardInterceptor =
        Interceptor { chain ->
            val request = chain.request()
            if (!validarCleartextPermitido(request.url)) {
                throw IOException(
                    "Tráfico HTTP sin cifrar bloqueado para host externo (${request.url.host}). Usá HTTPS o LAN.",
                )
            }
            chain.proceed(request)
        }

    private val ipv4FirstDns =
        object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = ordenarIpv4Primero(Dns.SYSTEM.lookup(hostname))
        }

    val sharedClient: OkHttpClient =
        OkHttpClient
            .Builder()
            .dns(ipv4FirstDns)
            .addInterceptor(cleartextGuardInterceptor)
            .build()

    /** Reordena resultados DNS poniendo IPv4 primero y preservando IPv6 como respaldo. */
    fun ordenarIpv4Primero(direcciones: List<InetAddress>): List<InetAddress> {
        val (ipv4, otras) = direcciones.partition { it is Inet4Address }
        return ipv4 + otras
    }

    fun validarCleartextPermitido(url: HttpUrl): Boolean = url.isHttps || esHostPrivadoOLocal(url.host)

    fun newHttpClientBuilder(): OkHttpClient.Builder = sharedClient.newBuilder()

    fun clientWithTimeouts(
        connectSec: Long,
        readSec: Long,
        writeSec: Long? = null,
        pingSec: Long? = null,
        followRedirects: Boolean? = null,
    ): OkHttpClient =
        newHttpClientBuilder()
            .apply {
                connectTimeout(connectSec, TimeUnit.SECONDS)
                readTimeout(readSec, TimeUnit.SECONDS)
                if (writeSec != null) writeTimeout(writeSec, TimeUnit.SECONDS)
                if (pingSec != null) pingInterval(pingSec, TimeUnit.SECONDS)
                if (followRedirects != null) {
                    followRedirects(followRedirects)
                    followSslRedirects(followRedirects)
                }
            }.build()

    inline fun <T> runCatchingCancellable(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        }

    inline fun <reified T> decodeJsonResult(
        body: String,
        tag: String = "CarpinchoNetwork",
    ): HttpResult<T> =
        try {
            HttpResult.Ok(json.decodeFromString<T>(body))
        } catch (e: SerializationException) {
            CarpinchoLog.w(tag, "JSON inválido", e)
            HttpResult.Malformed(e)
        } catch (e: IllegalArgumentException) {
            CarpinchoLog.w(tag, "Payload JSON incompatible", e)
            HttpResult.Malformed(e)
        }

    inline fun <T> descubrirPrimerServidor(
        candidatos: List<Pair<String, String>>,
        evaluar: (alias: String, baseHostUrl: String) -> T?,
    ): T? {
        for ((alias, baseHostUrl) in candidatos) {
            val resultado = evaluar(alias, baseHostUrl)
            if (resultado != null) return resultado
        }
        return null
    }

    fun classifyHttpCode(
        code: Int,
        detail: String? = null,
    ): HttpResult<Nothing> =
        when (code) {
            401, 403 -> HttpResult.Unauthorized(code, detail)
            404 -> HttpResult.NotFound(detail)
            else -> HttpResult.HttpError(code, detail)
        }

    fun classifyFailure(error: Throwable): HttpResult<Nothing> {
        if (error is CancellationException) throw error
        return when (error) {
            is SocketTimeoutException, is InterruptedIOException -> HttpResult.Timeout(error)
            is SerializationException -> HttpResult.Malformed(error)
            else -> HttpResult.Offline(error)
        }
    }

    fun isRetryable(result: HttpResult<*>): Boolean =
        when (result) {
            is HttpResult.Timeout, is HttpResult.Offline -> true
            is HttpResult.HttpError -> result.code >= 500
            else -> false
        }

    /**
     * Valida si un host pertenece a LAN privada (RFC 1918 / ULA IPv6), loopback, link-local o dominio local (`.local`/`.lan`).
     * Complementa `network_security_config.xml` donde Android no soporta rangos CIDR en XML.
     */
    fun esHostPrivadoOLocal(host: String): Boolean {
        val trimmed = host.trim().lowercase()
        val clean =
            when {
                trimmed.startsWith("[") -> trimmed.substringAfter('[').substringBefore(']')
                trimmed.count { it == ':' } >= 2 -> trimmed
                else -> trimmed.substringBefore(':')
            }
        return when {
            clean.isEmpty() -> false
            clean == "localhost" || clean == "::1" || clean.endsWith(".local") || clean.endsWith(".lan") -> true
            ':' in clean -> esIpv6PrivadaOLocal(clean)
            else -> esIpv4PrivadaOLocal(clean)
        }
    }

    private fun esIpv4PrivadaOLocal(ipv4: String): Boolean {
        val parts = ipv4.split('.')
        val octets = if (parts.size == 4) parts.mapNotNull { it.toIntOrNull() } else emptyList()
        val valid = octets.size == 4 && octets.all { it in 0..255 }
        return valid &&
            (
                octets[0] == 10 ||
                    octets[0] == 127 ||
                    (octets[0] == 192 && octets[1] == 168) ||
                    (octets[0] == 172 && octets[1] in 16..31)
            )
    }

    private fun esIpv6PrivadaOLocal(ipv6Literal: String): Boolean {
        val sinZona = ipv6Literal.substringBefore('%')
        val addr =
            try {
                InetAddress.getByName(sinZona) as? Inet6Address
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IOException) {
                null
            }
        val bytes = addr?.address
        val esUla = bytes != null && bytes.isNotEmpty() && (bytes[0].toInt() and 0xFE) == 0xFC
        return addr != null && (addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || esUla)
    }

    inline fun checkHealth(
        client: OkHttpClient,
        url: String,
        tag: String = "CarpinchoNetwork",
        validarBody: (String) -> Boolean,
    ): Boolean {
        if (!UrlAuthHelper.esUrlValida(url)) return false
        val req =
            Request
                .Builder()
                .url(url)
                .get()
                .build()
        return try {
            client.newCall(req).execute().use { resp ->
                resp.isSuccessful && validarBody(resp.body?.string().orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            CarpinchoLog.d(tag, "Health falló en $url: ${e.message}")
            false
        } catch (e: SerializationException) {
            CarpinchoLog.w(tag, "Health JSON inválido en $url", e)
            false
        } catch (e: IllegalArgumentException) {
            CarpinchoLog.w(tag, "Health payload incompatible en $url", e)
            false
        }
    }

    suspend fun <T> executeWithRetry(
        maxAttempts: Int = MAX_HTTP_RETRIES,
        delayMs: (Int) -> Long = { attempt -> 250L * attempt },
        shouldRetry: (HttpResult<*>) -> Boolean = ::isRetryable,
        block: suspend (attempt: Int) -> HttpResult<T>,
    ): HttpResult<T> {
        require(maxAttempts >= 1) { "maxAttempts debe ser >= 1" }
        var lastResult: HttpResult<T>? = null
        for (attempt in 1..maxAttempts) {
            val result =
                try {
                    block(attempt)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    classifyFailure(e)
                }
            lastResult = result
            if (result is HttpResult.Ok || !shouldRetry(result) || attempt == maxAttempts) {
                return result
            }
            val waitMs = delayMs(attempt)
            if (waitMs > 0L) delay(waitMs)
        }
        return lastResult ?: HttpResult.Offline()
    }

    suspend fun <T> executeRequest(
        client: OkHttpClient,
        request: Request,
        tag: String = "CarpinchoNetwork",
        maxAttempts: Int = 1,
        parse: (Response) -> HttpResult<T>,
    ): HttpResult<T> =
        executeWithRetry(maxAttempts = maxAttempts) { attempt ->
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        val classified = classifyHttpCode(response.code, response.message)
                        CarpinchoLog.w(tag, "HTTP ${response.code} en ${request.url} (intento $attempt)")
                        classified
                    } else {
                        parse(response)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                CarpinchoLog.w(tag, "Fallo en ${request.url} (intento $attempt): ${e.message}", e)
                classifyFailure(e)
            }
        }
}
