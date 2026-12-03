/**
 * RockolaClient.kt — Cliente HTTP y WebSocket `local_player` para La Rockola del Carpincho.
 *
 * Descubre el servidor en el puerto configurable (`17290` por defecto) vía `/api/v1/health` y
 * `/api/v1/system/capabilities`, carga biblioteca (`/api/v1/library`), letras (`/api/v1/lrc`),
 * envía comandos (`/api/v1/command`) y gestiona el WebSocket `/ws` reclamando el rol
 * `local_player` para sincronizar pausa, cola compartida, DJ Bara, seek y volumen.
 *
 * Uso: inyectar `RockolaApi` (por defecto `OkHttpRockolaClient()`) en `RockolaViewModel` y `BrowserViewModel`.
 */
package ar.carpincho.plaympv.feature.rockola

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.CarpinchoLog
import ar.carpincho.plaympv.core.network.CarpinchoNetwork
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

interface RockolaWsSession {
    fun enviarUpdate(
        timePos: Double? = null,
        duration: Double? = null,
        paused: Boolean? = null,
        songEnded: Boolean? = null,
    )

    fun enviarClaim() {}

    fun liberar()
}

interface RockolaWsListener {
    fun onConectado()

    fun onClaimResultado(ok: Boolean)

    fun onStateUpdate(state: RockolaRemoteState)

    fun onRemoteSeek(
        mode: String,
        amount: Double,
    )

    fun onEvicted(reason: String)

    fun onDesconectado(motivo: String?)
}

interface RockolaApi {
    suspend fun buscarServidorActivo(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int = 17290,
    ): ServiceConnectionOutcome

    suspend fun obtenerBiblioteca(apiBaseUrl: String): HttpResult<RockolaLibraryResponse>

    suspend fun obtenerLetra(
        apiBaseUrl: String,
        trackPath: String,
    ): HttpResult<String?>

    suspend fun enviarComando(
        apiBaseUrl: String,
        payload: RockolaCommandPayload,
    ): HttpResult<Unit>

    fun conectarLocalPlayerWs(
        apiBaseUrl: String,
        listener: RockolaWsListener,
        reclamarAlAbrir: Boolean = true,
    ): RockolaWsSession
}

class OkHttpRockolaClient(
    private val httpClient: OkHttpClient = defaultHttpClient(),
) : RockolaApi {
    private val json = CarpinchoNetwork.json

    companion object {
        fun defaultHttpClient(): OkHttpClient =
            CarpinchoNetwork.clientWithTimeouts(
                connectSec = 3,
                readSec = 15,
                writeSec = 5,
                pingSec = 20,
            )
    }

    override suspend fun buscarServidorActivo(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int,
    ): ServiceConnectionOutcome =
        withContext(Dispatchers.IO) {
            val candidatos = RockolaUrlHelper.construirCandidatosRockola(servidores, ultimoServidorId, puertoDefault)
            if (candidatos.isEmpty()) {
                return@withContext ServiceConnectionOutcome.Failed(
                    "🧉 No hay servidores Dufs guardados para buscar La Rockola.",
                )
            }
            CarpinchoNetwork.descubrirPrimerServidor(candidatos) { alias, baseHostUrl ->
                val apiBase = "${baseHostUrl.trimEnd('/')}/api/v1"
                if (esServidorRockolaValido(apiBase)) {
                    ServiceConnectionOutcome.Success(apiBase, alias)
                } else {
                    null
                }
            } ?: ServiceConnectionOutcome.Failed(
                "🎵 No encontré La Rockola del Carpincho activa en tus servidores guardados.",
            )
        }

    private fun esServidorRockolaValido(apiBase: String): Boolean {
        val healthOk =
            CarpinchoNetwork.checkHealth(httpClient, "$apiBase/health", tag = "RockolaClient") { body ->
                val obj = json.parseToJsonElement(body).jsonObject
                obj["status"]?.jsonPrimitive?.content == "ok"
            }
        if (!healthOk) return false

        // Confirmamos capabilities propias de Rockola para no confundir con otro servicio en el puerto
        return CarpinchoNetwork.checkHealth(httpClient, "$apiBase/system/capabilities", tag = "RockolaClient") { body ->
            val obj = json.parseToJsonElement(body).jsonObject
            "has_mpv" in obj && "has_edge_tts" in obj
        }
    }

    override suspend fun obtenerBiblioteca(apiBaseUrl: String): HttpResult<RockolaLibraryResponse> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/library"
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
                tag = "RockolaClient",
                maxAttempts = CarpinchoNetwork.MAX_HTTP_RETRIES,
            ) { resp ->
                CarpinchoNetwork.decodeJsonResult(resp.body?.string().orEmpty(), tag = "RockolaClient")
            }
        }

    override suspend fun obtenerLetra(
        apiBaseUrl: String,
        trackPath: String,
    ): HttpResult<String?> =
        withContext(Dispatchers.IO) {
            val url = RockolaUrlHelper.construirUrlLrc(apiBaseUrl, trackPath)
            if (url.isBlank() || !UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL de letra inválida"))
            }
            val req =
                Request
                    .Builder()
                    .url(url)
                    .get()
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "RockolaClient") { resp ->
                HttpResult.Ok(resp.body?.string()?.takeIf { it.isNotBlank() })
            }
        }

    override suspend fun enviarComando(
        apiBaseUrl: String,
        payload: RockolaCommandPayload,
    ): HttpResult<Unit> =
        withContext(Dispatchers.IO) {
            val url = "${apiBaseUrl.trimEnd('/')}/command"
            if (!UrlAuthHelper.esUrlValida(url)) {
                return@withContext HttpResult.Malformed(IllegalArgumentException("URL de comando inválida"))
            }
            val bodyStr = json.encodeToString(payload)
            val req =
                Request
                    .Builder()
                    .url(url)
                    .post(bodyStr.toRequestBody(CarpinchoNetwork.JSON_MEDIA_TYPE))
                    .build()
            CarpinchoNetwork.executeRequest(httpClient, req, tag = "RockolaClient") {
                HttpResult.Ok(Unit)
            }
        }

    override fun conectarLocalPlayerWs(
        apiBaseUrl: String,
        listener: RockolaWsListener,
        reclamarAlAbrir: Boolean,
    ): RockolaWsSession {
        val wsUrl = RockolaUrlHelper.construirUrlWs(apiBaseUrl)
        var cerrandoManual = false
        var estadoRemoto = RockolaRemoteState()
        val req = Request.Builder().url(wsUrl).build()
        val ws =
            httpClient.newWebSocket(
                req,
                object : WebSocketListener() {
                    override fun onOpen(
                        webSocket: WebSocket,
                        response: Response,
                    ) {
                        if (reclamarAlAbrir) {
                            webSocket.send("""{"type":"local_player_claim"}""")
                        }
                        listener.onConectado()
                    }

                    override fun onMessage(
                        webSocket: WebSocket,
                        text: String,
                    ) {
                        runCatching {
                            val obj = json.parseToJsonElement(text).jsonObject
                            when (obj["type"]?.jsonPrimitive?.content) {
                                "local_player_claim_result" -> {
                                    val ok = obj["ok"]?.jsonPrimitive?.booleanOrNull == true
                                    listener.onClaimResultado(ok)
                                }
                                "state_update" -> {
                                    estadoRemoto = RockolaStateMerger.merge(estadoRemoto, obj)
                                    listener.onStateUpdate(estadoRemoto)
                                }
                                "local_player_seek" -> {
                                    val mode = obj["mode"]?.jsonPrimitive?.content ?: "absolute"
                                    val amount = obj["amount"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                                    listener.onRemoteSeek(mode, amount)
                                }
                                "local_player_evicted" -> {
                                    val reason = obj["reason"]?.jsonPrimitive?.content ?: "replaced"
                                    listener.onEvicted(reason)
                                }
                            }
                        }.onFailure { err ->
                            CarpinchoLog.w("RockolaClient", "Frame WS inválido ignorado", err)
                        }
                    }

                    override fun onClosing(
                        webSocket: WebSocket,
                        code: Int,
                        reason: String,
                    ) {
                        webSocket.close(1000, null)
                    }

                    override fun onClosed(
                        webSocket: WebSocket,
                        code: Int,
                        reason: String,
                    ) {
                        if (!cerrandoManual) {
                            listener.onDesconectado(reason.takeIf { it.isNotBlank() })
                        }
                    }

                    override fun onFailure(
                        webSocket: WebSocket,
                        t: Throwable,
                        response: Response?,
                    ) {
                        if (!cerrandoManual) {
                            listener.onDesconectado(t.message)
                        }
                    }
                },
            )

        return object : RockolaWsSession {
            override fun enviarUpdate(
                timePos: Double?,
                duration: Double?,
                paused: Boolean?,
                songEnded: Boolean?,
            ) {
                val msg =
                    json.encodeToString(
                        RockolaLocalPlayerUpdatePayload(
                            type = "local_player_update",
                            timePos = timePos,
                            duration = duration,
                            paused = paused,
                            songEnded = songEnded,
                        ),
                    )
                ws.send(msg)
            }

            override fun enviarClaim() {
                ws.send("""{"type":"local_player_claim"}""")
            }

            override fun liberar() {
                cerrandoManual = true
                runCatching {
                    ws.send("""{"type":"local_player_release"}""")
                    ws.close(1000, "local_player_release")
                }
            }
        }
    }
}
