/**
 * LinksClient.kt — Cliente HTTP para el backend de Los Links del Carpincho (`Links/main.py`).
 *
 * Descubre el servicio en el puerto 17292 usando los hosts ya guardados para Dufs,
 * consulta `/api/links` y `/api/progress` (con fallback `/url/api`), sincroniza progreso
 * y ejecuta borrado lógico (`DELETE /api/links?id=...`).
 *
 * Uso: inyectar `LinksApi` (por defecto `OkHttpLinksClient()`) en `LinksViewModel`.
 */
package ar.carpincho.plaympv.feature.links

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.network.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

interface LinksApi {
    suspend fun buscarServidorActivo(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puerto: Int = 17292,
    ): ServiceConnectionOutcome

    suspend fun obtenerLinks(apiBaseUrl: String): HttpResult<List<LinkItem>>

    suspend fun obtenerProgresos(apiBaseUrl: String): HttpResult<Map<String, LinkProgress>>

    suspend fun guardarProgreso(
        apiBaseUrl: String,
        itemKey: String,
        currentSec: Double,
        durationSec: Double,
        forceCompleted: Boolean,
        reset: Boolean = false,
    ): HttpResult<Unit>

    suspend fun borrarLink(
        apiBaseUrl: String,
        id: Int,
    ): HttpResult<Unit>

    suspend fun refrescarLink(
        apiBaseUrl: String,
        id: Int,
    ): HttpResult<LinkItem?> = HttpResult.Ok(null)

    suspend fun actualizarOculto(
        apiBaseUrl: String,
        id: Int,
        oculto: Boolean,
    ): HttpResult<LinkItem?> = HttpResult.Ok(null)

    fun urlImagen(
        apiBaseUrl: String,
        linkId: Int,
    ): String
}

class OkHttpLinksClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : LinksApi {
    private val json = CarpinchoNetwork.json

    companion object {
        fun defaultHttpClient(): OkHttpClient =
            CarpinchoNetwork.clientWithTimeouts(
                connectSec = 2,
                readSec = 6,
                writeSec = 5,
            )
    }

    override suspend fun buscarServidorActivo(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puerto: Int,
    ): ServiceConnectionOutcome =
        withContext(Dispatchers.IO) {
            val candidatos = YouTubeEmbedHelper.construirCandidatosLinks(servidores, ultimoServidorId, puerto)
            if (candidatos.isEmpty()) {
                return@withContext ServiceConnectionOutcome.Failed(
                    "🐊 No hay servidores Dufs guardados para buscar Links en el puerto $puerto.",
                )
            }

            CarpinchoNetwork.descubrirPrimerServidor(candidatos) { alias, baseHostUrl ->
                listOf("api", "url/api").firstNotNullOfOrNull { prefix ->
                    val apiBase = "${baseHostUrl.trimEnd('/')}/$prefix"
                    if (esServidorLinksValido("$apiBase/health")) {
                        ServiceConnectionOutcome.Success(apiBase, alias)
                    } else {
                        null
                    }
                }
            } ?: ServiceConnectionOutcome.Failed(
                "🐊 No encontré Los Links del Carpincho activo en el puerto $puerto de tus servidores guardados.",
            )
        }

    override suspend fun obtenerLinks(apiBaseUrl: String): HttpResult<List<LinkItem>> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/links"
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
                tag = "LinksClient",
                maxAttempts = CarpinchoNetwork.MAX_HTTP_RETRIES,
            ) { resp ->
                CarpinchoNetwork.decodeJsonResult(resp.body?.string().orEmpty(), tag = "LinksClient")
            }
        }

    override suspend fun obtenerProgresos(apiBaseUrl: String): HttpResult<Map<String, LinkProgress>> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/progress"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .get()
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "LinksClient") { resp ->
                CarpinchoNetwork.decodeJsonResult(resp.body?.string().orEmpty(), tag = "LinksClient")
            }
        }

    override suspend fun guardarProgreso(
        apiBaseUrl: String,
        itemKey: String,
        currentSec: Double,
        durationSec: Double,
        forceCompleted: Boolean,
        reset: Boolean,
    ): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/progress"
            if (!UrlAuthHelper.esUrlValida(url) || itemKey.isBlank()) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("Parámetros inválidos"))
            }
            val payload =
                SaveLinkProgressPayload(
                    itemKey = itemKey,
                    currentTime = currentSec,
                    duration = durationSec,
                    forceCompleted = forceCompleted,
                    reset = reset,
                )
            val req =
                Request
                    .Builder()
                    .url(url)
                    .post(json.encodeToString(payload).toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "LinksClient") {
                HttpResult.Ok(Unit)
            }
        }

    override suspend fun borrarLink(
        apiBaseUrl: String,
        id: Int,
    ): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/links?id=$id"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .delete()
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "LinksClient") {
                HttpResult.Ok(Unit)
            }
        }

    @Serializable
    private data class RefreshLinkResponse(
        val success: Boolean = false,
        val link: LinkItem? = null,
    )

    override suspend fun refrescarLink(
        apiBaseUrl: String,
        id: Int,
    ): HttpResult<LinkItem?> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/links/$id/refresh"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .post("{}".toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "LinksClient") { resp ->
                CarpinchoNetwork
                    .decodeJsonResult<RefreshLinkResponse>(resp.body?.string().orEmpty(), tag = "LinksClient")
                    .map { it.link }
            }
        }

    @Serializable
    private data class UpdateHiddenRequest(
        @SerialName("is_hidden")
        val isHidden: Boolean,
    )

    override suspend fun actualizarOculto(
        apiBaseUrl: String,
        id: Int,
        oculto: Boolean,
    ): HttpResult<LinkItem?> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/links/$id"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL inválida"))
            }
            val bodyJson = json.encodeToString(UpdateHiddenRequest.serializer(), UpdateHiddenRequest(oculto))
            val req =
                Request
                    .Builder()
                    .url(url)
                    .patch(bodyJson.toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "LinksClient") { resp ->
                CarpinchoNetwork
                    .decodeJsonResult<RefreshLinkResponse>(resp.body?.string().orEmpty(), tag = "LinksClient")
                    .map { it.link }
            }
        }

    override fun urlImagen(
        apiBaseUrl: String,
        linkId: Int,
    ): String = "${apiBaseUrl.trimEnd('/')}/links/$linkId/image"

    private fun esServidorLinksValido(healthUrl: String): Boolean =
        CarpinchoNetwork.checkHealth(httpClient, healthUrl, tag = "LinksClient") { body ->
            val health = json.decodeFromString<LinksHealthResponse>(body)
            health.status.equals("ok", ignoreCase = true) &&
                health.service.equals("links", ignoreCase = true)
        }
}
