/**
 * DufsClient.kt — Cliente HTTP para servidores Dufs con caché, reintentos y Basic Auth.
 *
 * Implementa el sondeo `?json`, la búsqueda secuencial de puertos (17298, 80), la caché en
 * memoria acotada de 5 segundos por directorio/usuario, clasificación explícita de errores
 * HTTP y borrado HTTP DELETE con limpieza de URL.
 *
 * Uso: inyectar `DufsApi` (por defecto `OkHttpDufsClient()`) en el ViewModel.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.DufsResponse
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.network.CarpinchoLog
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.network.toUserMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class ProbeResult {
    Success,
    Unauthorized,
    Forbidden,
    InvalidServer,
    Unreachable,
}

sealed interface ConnectionOutcome {
    data class Success(
        val urlBase: String,
        val credsDetectadas: Credenciales?,
    ) : ConnectionOutcome

    data class Unauthorized(
        val mensaje: String,
    ) : ConnectionOutcome

    data class Failed(
        val mensaje: String,
    ) : ConnectionOutcome
}

sealed interface DirectoryResult {
    data class Success(
        val response: DufsResponse,
    ) : DirectoryResult

    data class Unauthorized(
        val code: Int,
    ) : DirectoryResult

    data class NotFound(
        val url: String,
    ) : DirectoryResult

    data class Error(
        val mensaje: String,
    ) : DirectoryResult
}

interface DufsApi {
    suspend fun probarConexion(
        url: String,
        creds: Credenciales?,
    ): ProbeResult

    suspend fun buscarUrlActiva(
        host: String,
        respaldo: String? = null,
        creds: Credenciales? = null,
        puertos: List<String> = listOf("17298", "80"),
    ): ConnectionOutcome

    suspend fun obtenerDirectorioDetallado(
        urlActual: String,
        modoOrden: SortMode,
        orden: SortDirection,
        creds: Credenciales?,
        forzarRecarga: Boolean = false,
    ): DirectoryResult

    suspend fun obtenerDirectorio(
        urlActual: String,
        modoOrden: SortMode,
        orden: SortDirection,
        creds: Credenciales?,
        forzarRecarga: Boolean = false,
    ): HttpResult<DufsResponse>

    suspend fun borrarArchivo(
        url: String,
        creds: Credenciales?,
        urlBase: String? = null,
    ): HttpResult<Unit>

    fun limpiarCache()
}

class OkHttpDufsClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) : DufsApi {
    private data class CacheEntry(
        val timestampMs: Long,
        val data: DufsResponse,
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val json = CarpinchoNetwork.json

    companion object {
        private const val TTL_CACHE_MS = 5_000L
        private const val MAX_CACHE_ENTRIES = 50
        private const val RETRY_DELAY_MS = 250L

        fun defaultHttpClient(): OkHttpClient =
            CarpinchoNetwork.clientWithTimeouts(
                connectSec = 2,
                readSec = 5,
                writeSec = 5,
            )
    }

    override suspend fun probarConexion(
        url: String,
        creds: Credenciales?,
    ): ProbeResult =
        withContext(Dispatchers.IO) {
            val (urlLimpia, credsUrl) = UrlAuthHelper.despojarAuthUrl(url)
            val credsEfectivas = creds ?: credsUrl
            if (!UrlAuthHelper.esUrlValida(urlLimpia)) return@withContext ProbeResult.InvalidServer
            val testUrl = urlLimpia + if ("?" in urlLimpia) "&json" else "?json"

            var ultimoResultado = ProbeResult.Unreachable
            repeat(3) { intento ->
                val reqBuilder =
                    try {
                        Request.Builder().url(testUrl).get()
                    } catch (_: IllegalArgumentException) {
                        return@withContext ProbeResult.InvalidServer
                    }
                credsEfectivas?.let {
                    reqBuilder.header("Authorization", UrlAuthHelper.construirAuthHeader(it.usuario, it.password))
                }
                try {
                    httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                        when (resp.code) {
                            401 -> return@withContext ProbeResult.Unauthorized
                            403 -> return@withContext ProbeResult.Forbidden
                            404, 405 -> {
                                CarpinchoLog.w("DufsClient", "Probe HTTP ${resp.code} en $testUrl")
                                return@withContext ProbeResult.InvalidServer
                            }
                            200 -> {
                                val body = resp.body?.string().orEmpty()
                                return@withContext parsearProbeDufs(body)
                            }
                            in 500..599 -> {
                                CarpinchoLog.w("DufsClient", "Probe HTTP ${resp.code} en $testUrl")
                                ultimoResultado = ProbeResult.InvalidServer
                            }
                            else -> {
                                CarpinchoLog.w("DufsClient", "Probe HTTP ${resp.code} en $testUrl")
                                return@withContext ProbeResult.InvalidServer
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    CarpinchoLog.w("DufsClient", "Probe falló en $testUrl: ${e.javaClass.simpleName}: ${e.message}")
                    ultimoResultado = ProbeResult.Unreachable
                }
                if (intento < 2) delay(RETRY_DELAY_MS)
            }
            ultimoResultado
        }

    override suspend fun buscarUrlActiva(
        host: String,
        respaldo: String?,
        creds: Credenciales?,
        puertos: List<String>,
    ): ConnectionOutcome {
        val credsHost = UrlAuthHelper.despojarAuthUrl(host).credenciales
        val credsRespaldo = respaldo?.let { UrlAuthHelper.despojarAuthUrl(it).credenciales }
        val credsEfectivas = creds ?: credsHost ?: credsRespaldo
        val candidatos = UrlAuthHelper.construirCandidatosConexion(host, respaldo, puertos)
        CarpinchoLog.d("DufsClient", "Probando candidatos Dufs: ${candidatos.joinToString()}")

        if (candidatos.isEmpty()) {
            return ConnectionOutcome.Failed("🐊 La dirección '$host' no es válida. Revisá el host o puerto.")
        }

        var vioInvalidServer = false
        for (candidato in candidatos) {
            when (probarConexion(candidato, credsEfectivas)) {
                ProbeResult.Success -> {
                    val limpia = UrlAuthHelper.despojarAuthUrl(candidato).urlLimpia
                    return ConnectionOutcome.Success(limpia, credsEfectivas)
                }
                ProbeResult.Unauthorized -> {
                    return ConnectionOutcome.Unauthorized(
                        "🔒 La tranquera está cerrada (401). Revisá usuario y contraseña.",
                    )
                }
                ProbeResult.Forbidden -> {
                    return ConnectionOutcome.Unauthorized(
                        "🚫 Acceso denegado (403). Tu usuario no tiene permiso en esta carpeta.",
                    )
                }
                ProbeResult.InvalidServer -> vioInvalidServer = true
                ProbeResult.Unreachable -> Unit
            }
        }

        val hostDisplay = UrlAuthHelper.despojarAuthUrl(host).urlLimpia.ifBlank { host }
        val mensaje =
            if (vioInvalidServer) {
                "🐊 Respondieron en $hostDisplay, pero no parece un servidor Dufs."
            } else {
                "🐊 No pude conectar con $hostDisplay (puertos ${puertos.joinToString(", ")})."
            }
        return ConnectionOutcome.Failed(mensaje)
    }

    override suspend fun obtenerDirectorioDetallado(
        urlActual: String,
        modoOrden: SortMode,
        orden: SortDirection,
        creds: Credenciales?,
        forzarRecarga: Boolean,
    ): DirectoryResult =
        when (val httpResult = obtenerDirectorio(urlActual, modoOrden, orden, creds, forzarRecarga)) {
            is HttpResult.Ok -> DirectoryResult.Success(httpResult.value)
            is HttpResult.Unauthorized -> DirectoryResult.Unauthorized(httpResult.code)
            is HttpResult.NotFound -> DirectoryResult.NotFound(urlActual)
            is HttpResult.HttpError ->
                if (httpResult.code == 405) {
                    DirectoryResult.Error("🐊 El servidor rechazó la consulta (405).")
                } else {
                    DirectoryResult.Error("🐊 ${httpResult.toUserMessage()}")
                }
            else -> DirectoryResult.Error("🐊 ${httpResult.toUserMessage()}")
        }

    override suspend fun obtenerDirectorio(
        urlActual: String,
        modoOrden: SortMode,
        orden: SortDirection,
        creds: Credenciales?,
        forzarRecarga: Boolean,
    ): HttpResult<DufsResponse> =
        withContext(Dispatchers.IO) {
            val apiUrl = UrlAuthHelper.construirDufsApiUrl(urlActual, modoOrden, orden)
            val (urlLimpia, credsUrl) = UrlAuthHelper.despojarAuthUrl(apiUrl)
            if (!UrlAuthHelper.esUrlValida(urlLimpia)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("La dirección de la carpeta no es válida"))
            }
            val credsEfectivas = creds ?: credsUrl
            val cacheKey = "${credsEfectivas?.usuario.orEmpty()}|$urlLimpia"
            val ahora = clockMs()

            if (!forzarRecarga) {
                cache[cacheKey]?.let { entry ->
                    if (ahora - entry.timestampMs < TTL_CACHE_MS) {
                        return@withContext HttpResult.Ok(entry.data)
                    } else {
                        cache.remove(cacheKey)
                    }
                }
            }

            val reqBuilder =
                try {
                    Request.Builder().url(urlLimpia).get()
                } catch (e: IllegalArgumentException) {
                    return@withContext HttpResult.Malformed(e)
                }
            credsEfectivas?.let {
                reqBuilder.header("Authorization", UrlAuthHelper.construirAuthHeader(it.usuario, it.password))
            }

            CarpinchoNetwork.executeRequest(
                client = httpClient,
                request = reqBuilder.build(),
                tag = "DufsClient",
                maxAttempts = CarpinchoNetwork.MAX_HTTP_RETRIES,
            ) { resp ->
                val parsed =
                    CarpinchoNetwork.decodeJsonResult<DufsResponse>(
                        resp.body?.string().orEmpty(),
                        tag = "DufsClient",
                    )
                if (parsed is HttpResult.Ok) {
                    guardarEnCache(cacheKey, parsed.value)
                }
                parsed
            }
        }

    override suspend fun borrarArchivo(
        url: String,
        creds: Credenciales?,
        urlBase: String?,
    ): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val validacion = PoliticaBorradoDufs.validarParaBorrado(url = url, urlBase = urlBase, creds = creds)
            if (validacion is PoliticaBorradoDufs.Resultado.Rechazado) {
                return@withContext HttpResult.Malformed(IllegalArgumentException(validacion.motivo))
            }
            val permitido = validacion as PoliticaBorradoDufs.Resultado.Permitido
            val reqBuilder =
                try {
                    Request.Builder().url(permitido.urlLimpia).delete()
                } catch (e: IllegalArgumentException) {
                    return@withContext HttpResult.Malformed(e)
                }
            permitido.credencialesAutorizadas?.let {
                reqBuilder.header("Authorization", UrlAuthHelper.construirAuthHeader(it.usuario, it.password))
            }
            CarpinchoNetwork.executeRequest(
                client = httpClient,
                request = reqBuilder.build(),
                tag = "DufsClient",
            ) { resp ->
                if (resp.code in listOf(200, 202, 204)) {
                    limpiarCache()
                    HttpResult.Ok(Unit)
                } else {
                    CarpinchoNetwork.classifyHttpCode(resp.code, resp.message)
                }
            }
        }

    override fun limpiarCache() {
        cache.clear()
    }

    private fun parsearProbeDufs(body: String): ProbeResult {
        return try {
            val elem = json.parseToJsonElement(body)
            val obj = elem as? JsonObject ?: return ProbeResult.InvalidServer
            if ("paths" !in obj) return ProbeResult.InvalidServer
            json.decodeFromString<DufsResponse>(body)
            ProbeResult.Success
        } catch (_: kotlinx.serialization.SerializationException) {
            ProbeResult.InvalidServer
        } catch (_: IllegalArgumentException) {
            ProbeResult.InvalidServer
        }
    }

    private fun guardarEnCache(
        key: String,
        data: DufsResponse,
    ) {
        val ahora = clockMs()
        if (cache.size >= MAX_CACHE_ENTRIES) {
            cache.entries.removeIf { ahora - it.value.timestampMs >= TTL_CACHE_MS }
            while (cache.size >= MAX_CACHE_ENTRIES) {
                val masVieja = cache.entries.minByOrNull { it.value.timestampMs }?.key ?: break
                cache.remove(masVieja)
            }
        }
        cache[key] = CacheEntry(ahora, data)
    }
}
