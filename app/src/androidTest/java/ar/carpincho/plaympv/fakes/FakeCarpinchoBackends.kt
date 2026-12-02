/**
 * FakeCarpinchoBackends.kt — Servidores fake reutilizables sobre `MockWebServer` para pruebas E2E.
 *
 * Emula Dufs (listado JSON, Basic Auth, DELETE, streaming con `Range` usando fixtures reales),
 * Dr@gón, Los Links del Carpincho y La Rockola (HTTP + WebSocket con script de eventos).
 */
package ar.carpincho.plaympv.fakes

import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer

class FakeDufsServer(
    private val expectedUser: String? = null,
    private val expectedPass: String? = null,
) {
    val server = MockWebServer()
    val deletedPaths = mutableListOf<String>()
    val recordedRequests = mutableListOf<Pair<String, String>>()
    var timeoutNextDelete = false
    var listRequestsCount = 0

    private val rootFiles =
        mutableListOf(
            """{"name":"Series","path_type":"Dir","size":0,"mtime":1700000000}""",
            """{"name":"sample.mp3","path_type":"File","size":17000,"mtime":1700000010}""",
        )

    private val seriesFiles =
        mutableListOf(
            """{"name":"sample.mp4","path_type":"File","size":146000,"mtime":1700000020}""",
            """{"name":"sample.srt","path_type":"File","size":64,"mtime":1700000025}""",
        )

    fun start(): String {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (!expectedUser.isNullOrBlank()) {
                        val expectedAuth =
                            "Basic " +
                                Base64.encodeToString(
                                    "$expectedUser:$expectedPass".toByteArray(),
                                    Base64.NO_WRAP,
                                )
                        if (request.getHeader("Authorization") != expectedAuth) {
                            return MockResponse().setResponseCode(401)
                        }
                    }

                    val path = request.requestUrl?.encodedPath ?: "/"
                    val isJson = request.requestUrl?.queryParameter("json") != null
                    recordedRequests += (request.method.orEmpty() to path)

                    if (request.method == "DELETE") {
                        if (timeoutNextDelete) {
                            timeoutNextDelete = false
                            return MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                        }
                        deletedPaths += path
                        seriesFiles.removeAll { it.contains(path.substringAfterLast('/')) }
                        rootFiles.removeAll { it.contains(path.substringAfterLast('/')) }
                        return MockResponse().setResponseCode(204)
                    }

                    if (isJson || path == "/" || path == "/Series/") {
                        listRequestsCount++
                        val list = if (path.startsWith("/Series")) seriesFiles else rootFiles
                        val body = """{"paths":[${list.joinToString(",")}],"allow_delete":true}"""
                        return MockResponse().setResponseCode(200).setBody(body)
                    }

                    val assetName =
                        when {
                            path.endsWith("sample.mp4") -> "fixtures/sample.mp4"
                            path.endsWith("sample.mp3") -> "fixtures/sample.mp3"
                            path.endsWith("sample.srt") -> "fixtures/sample.srt"
                            else -> null
                        } ?: return MockResponse().setResponseCode(404)

                    val bytes =
                        InstrumentationRegistry
                            .getInstrumentation()
                            .context.assets
                            .open(assetName)
                            .use { it.readBytes() }
                    val rangeHeader = request.getHeader("Range")
                    return if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                        val parts = rangeHeader.removePrefix("bytes=").split("-")
                        val start = parts[0].toIntOrNull() ?: 0
                        val end = parts.getOrNull(1)?.toIntOrNull() ?: (bytes.size - 1)
                        val slice = bytes.copyOfRange(start, (end + 1).coerceAtMost(bytes.size))
                        MockResponse()
                            .setResponseCode(206)
                            .addHeader("Content-Range", "bytes $start-${start + slice.size - 1}/${bytes.size}")
                            .addHeader("Accept-Ranges", "bytes")
                            .setBody(Buffer().write(slice))
                    } else {
                        MockResponse()
                            .setResponseCode(200)
                            .addHeader("Accept-Ranges", "bytes")
                            .setBody(Buffer().write(bytes))
                    }
                }
            }
        server.start()
        return server.url("/").toString().trimEnd('/')
    }

    fun shutdown() {
        server.shutdown()
    }
}

class FakeSuiteServer {
    val server = MockWebServer()
    val commandsReceived = mutableListOf<String>()
    val deletedLinkIds = mutableListOf<String>()
    var wsClaimReceived = false

    private var downloadState = "idle"
    private val links =
        mutableListOf(
            """{"id":1,"url":"https://youtu.be/dQw4w9WgXcQ","title":"Carpincho Acoustic","is_youtube":1,"youtube_id":"dQw4w9WgXcQ","is_playlist":0,"is_short":0,"has_image":0}""",
        )

    fun setLinksJson(items: List<String>) {
        links.clear()
        links.addAll(items)
    }

    fun start(): String {
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.requestUrl?.encodedPath ?: "/"
                    return when {
                        path == "/api/health" ->
                            MockResponse()
                                .setResponseCode(200)
                                .setBody("""{"status":"ok","service":"links"}""")
                        path == "/api/torrents" ->
                            MockResponse().setResponseCode(200).setBody(
                                """[{"md5":"m1","title":"Frieren","original_title":"Sousou no Frieren","files":[{"index":1,"filename":"ep01.mkv","downloaded":false}]}]""",
                            )
                        path == "/api/status" ->
                            MockResponse().setResponseCode(200).setBody(
                                """{"state":"$downloadState","title":"Frieren","filename":"ep01.mkv","progress_pct":50.0,"file_ready":false}""",
                            )
                        path == "/api/download" -> {
                            downloadState = "downloading"
                            MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                        }
                        path == "/api/action" -> {
                            downloadState = "idle"
                            MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                        }
                        path == "/api/links" && request.method == "GET" ->
                            MockResponse().setResponseCode(200).setBody("[${links.joinToString(",")}]")
                        path == "/api/links" && request.method == "DELETE" -> {
                            val idParam = request.requestUrl?.queryParameter("id")
                            if (idParam != null) {
                                deletedLinkIds += idParam
                                links.removeAll { it.contains(""""id":$idParam,""") || it.contains(""""id":$idParam}""") }
                            } else {
                                links.clear()
                            }
                            MockResponse().setResponseCode(200).setBody("""{"success":true}""")
                        }
                        path == "/api/progress" && request.method == "GET" ->
                            MockResponse().setResponseCode(200).setBody("""{}""")
                        path == "/api/progress" && request.method == "POST" ->
                            MockResponse().setResponseCode(200).setBody("""{"success":true}""")
                        path == "/api/v1/health" ->
                            MockResponse().setResponseCode(200).setBody("""{"status":"ok"}""")
                        path == "/api/v1/system/capabilities" ->
                            MockResponse().setResponseCode(200).setBody("""{"has_mpv":true,"has_edge_tts":true}""")
                        path == "/api/v1/library" ->
                            MockResponse().setResponseCode(200).setBody(
                                """{"status":"ok","data":[{"path":"/m/tema.mp3","display_title":"Matecito Lo-Fi","display_artist":"Carpincho"}]}""",
                            )
                        path == "/api/v1/command" -> {
                            commandsReceived += request.body.readUtf8()
                            MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                        }
                        path == "/api/v1/ws" ->
                            MockResponse().withWebSocketUpgrade(
                                object : WebSocketListener() {
                                    override fun onOpen(
                                        webSocket: WebSocket,
                                        response: Response,
                                    ) {
                                        webSocket.send("""{"type":"state_update","paused":false,"volume":80}""")
                                    }

                                    override fun onMessage(
                                        webSocket: WebSocket,
                                        text: String,
                                    ) {
                                        if (text.contains("claim_local_player")) {
                                            wsClaimReceived = true
                                            webSocket.send("""{"type":"claim_result","ok":true}""")
                                        }
                                    }
                                },
                            )
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }
        server.start()
        return server.url("/").toString().trimEnd('/')
    }

    fun shutdown() {
        server.shutdown()
    }
}
