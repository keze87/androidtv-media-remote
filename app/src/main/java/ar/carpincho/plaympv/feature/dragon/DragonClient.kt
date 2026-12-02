/**
 * DragonClient.kt — Cliente HTTP y resolvedor de rutas Dufs para Las Series del Dr@gón.
 *
 * Descubre el servicio en el puerto configurado (17296 por defecto) usando `/api/health`,
 * consulta `/api/torrents` y `/api/status`, inicia/detiene descargas, sincroniza historial
 * en `/api/history/set` y resuelve archivos locales `abs_path` hacia su URL exacta en Dufs.
 *
 * Uso: inyectar `DragonApi` (por defecto `OkHttpDragonClient()`) en `DragonViewModel` y `BrowserViewModel`.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.ConcurrentHashMap

interface DragonApi {
    suspend fun buscarServidorActivo(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int = 17296,
    ): ServiceConnectionOutcome

    suspend fun obtenerTorrents(apiBaseUrl: String): HttpResult<List<DragonTorrentItem>>

    suspend fun obtenerEstado(apiBaseUrl: String): HttpResult<DragonDownloadStatus>

    suspend fun iniciarDescarga(
        apiBaseUrl: String,
        torrentPath: String,
        fileIndex: Int,
    ): HttpResult<Unit>

    suspend fun detenerDescarga(apiBaseUrl: String): HttpResult<Unit>

    suspend fun guardarHistorial(
        apiBaseUrl: String,
        payload: DragonHistoryPayload,
    ): HttpResult<Unit>

    suspend fun resolverUrlDufs(
        dufsBaseUrl: String,
        creds: Credenciales?,
        absPath: String,
        torrentRelPath: String? = null,
    ): HttpResult<String>

    fun urlCaratula(
        apiBaseUrl: String,
        coverUrl: String?,
    ): String?
}

class OkHttpDragonClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : DragonApi {
    private val json = CarpinchoNetwork.json

    // Caché en memoria del prefijo raíz detectado para cada base Dufs
    private val prefijoCachePorDufsBase = ConcurrentHashMap<String, String>()

    companion object {
        fun defaultHttpClient(): OkHttpClient =
            CarpinchoNetwork.clientWithTimeouts(
                connectSec = 2,
                readSec = 8,
                writeSec = 5,
            )
    }

    override suspend fun buscarServidorActivo(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int,
    ): ServiceConnectionOutcome =
        withContext(Dispatchers.IO) {
            val candidatos = DragonUrlHelper.construirCandidatosDragon(servidores, ultimoServidorId, puertoDefault)
            if (candidatos.isEmpty()) {
                return@withContext ServiceConnectionOutcome.Failed(
                    "🐉 No hay servidores guardados para buscar Las Series del Dr@gón.",
                )
            }

            CarpinchoNetwork.descubrirPrimerServidor(candidatos) { alias, baseHostUrl ->
                val apiBase = "${baseHostUrl.trimEnd('/')}/api"
                if (esServidorDragonValido("$apiBase/health")) {
                    ServiceConnectionOutcome.Success(apiBase, alias)
                } else {
                    null
                }
            } ?: ServiceConnectionOutcome.Failed(
                "🐉 No encontré Las Series del Dr@gón activo en los servidores configurados.",
            )
        }

    override suspend fun obtenerTorrents(apiBaseUrl: String): HttpResult<List<DragonTorrentItem>> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/torrents"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .get()
                    .build()
            CarpinchoNetwork.executeRequest(
                client = httpClient,
                request = req,
                tag = "DragonClient",
                maxAttempts = CarpinchoNetwork.MAX_HTTP_RETRIES,
            ) { resp ->
                CarpinchoNetwork.decodeJsonResult(resp.body?.string().orEmpty(), tag = "DragonClient")
            }
        }

    override suspend fun obtenerEstado(apiBaseUrl: String): HttpResult<DragonDownloadStatus> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/status"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .get()
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "DragonClient") { resp ->
                CarpinchoNetwork.decodeJsonResult(resp.body?.string().orEmpty(), tag = "DragonClient")
            }
        }

    override suspend fun iniciarDescarga(
        apiBaseUrl: String,
        torrentPath: String,
        fileIndex: Int,
    ): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/download"
            if (!UrlAuthHelper.esUrlValida(url) || torrentPath.isBlank()) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("Parámetros inválidos"))
            }
            val payload = DragonDownloadRequestPayload(torrentPath = torrentPath, fileIndex = fileIndex)
            val req =
                Request
                    .Builder()
                    .url(url)
                    .post(json.encodeToString(payload).toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "DragonClient") {
                HttpResult.Ok(Unit)
            }
        }

    override suspend fun detenerDescarga(apiBaseUrl: String): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/action"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .post("""{"action":"stop"}""".toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "DragonClient") {
                HttpResult.Ok(Unit)
            }
        }

    override suspend fun guardarHistorial(
        apiBaseUrl: String,
        payload: DragonHistoryPayload,
    ): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/history/set"
            if (!UrlAuthHelper.esUrlValida(url) || payload.md5.isBlank()) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("Parámetros inválidos"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .post(json.encodeToString(payload).toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "DragonClient") {
                HttpResult.Ok(Unit)
            }
        }

    override suspend fun resolverUrlDufs(
        dufsBaseUrl: String,
        creds: Credenciales?,
        absPath: String,
        torrentRelPath: String?,
    ): HttpResult<String> =
        withContext(Dispatchers.IO) {
            val candidatos = DragonUrlHelper.generarCandidatosDufs(dufsBaseUrl, absPath, torrentRelPath)
            if (candidatos.isEmpty()) {
                return@withContext HttpResult.NotFound("Sin candidatos Dufs para $absPath")
            }

            val claveBase = dufsBaseUrl.trimEnd('/')
            val prefijoCacheado = prefijoCachePorDufsBase[claveBase]
            val ordenados =
                if (prefijoCacheado != null) {
                    candidatos.sortedByDescending { it.prefixKey == prefijoCacheado }
                } else {
                    candidatos
                }

            val authHeader = creds?.let { UrlAuthHelper.construirAuthHeader(it.usuario, it.password) }
            var ultimoError: HttpResult<String> = HttpResult.NotFound("No encontrado en Dufs")
            for (cand in ordenados) {
                when (val headRes = headDufs(cand.url, authHeader)) {
                    is HttpResult.Ok -> {
                        prefijoCachePorDufsBase[claveBase] = cand.prefixKey
                        return@withContext headRes
                    }
                    is HttpResult.NotFound -> Unit
                    else -> ultimoError = headRes
                }
            }
            ultimoError
        }

    override fun urlCaratula(
        apiBaseUrl: String,
        coverUrl: String?,
    ): String? {
        val raw = coverUrl?.trim()?.takeIf { it.isNotBlank() } ?: return null
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw
        val origin = apiBaseUrl.trimEnd('/').removeSuffix("/api")
        val path = if (raw.startsWith('/')) raw else "/$raw"
        return "$origin$path"
    }

    private suspend fun headDufs(
        url: String,
        authHeader: String?,
    ): HttpResult<String> {
        val builder = Request.Builder().url(url).head()
        if (authHeader != null) {
            builder.header("Authorization", authHeader)
        }
        return CarpinchoNetwork.executeRequest(httpClient, builder.build(), tag = "DragonClient") { resp ->
            if (resp.code == 200 || resp.code == 206) {
                HttpResult.Ok(url)
            } else {
                CarpinchoNetwork.classifyHttpCode(resp.code, resp.message)
            }
        }
    }

    private fun esServidorDragonValido(healthUrl: String): Boolean =
        CarpinchoNetwork.checkHealth(httpClient, healthUrl, tag = "DragonClient") { body ->
            val health = json.decodeFromString<DragonHealthResponse>(body)
            health.status.equals("ok", ignoreCase = true) &&
                health.service.equals("dragon", ignoreCase = true)
        }
}
