/**
 * DufsEdgeCasesTest.kt — Pruebas de borde para Dufs, URLs especiales, path traversal y fallos de red.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaFilter
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DufsEdgeCasesTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpDufsClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpDufsClient()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `unirUrl y extraerNombreArchivo manejan espacios tildes numeral porcentaje interrogacion y emojis`() {
        val base = "http://192.168.1.10:17298/Series/"
        val nombre = "Ñandú 🧉 #1 100%?.mkv"
        val joined = UrlAuthHelper.unirUrl(base, nombre)

        assertTrue(joined.contains("%23"))
        assertTrue(joined.contains("%25"))
        assertTrue(joined.contains("%3F"))
        assertEquals(nombre, UrlAuthHelper.extraerNombreArchivo(joined))
    }

    @Test
    fun `obtenerRutaRelativa y esDescendienteOIgual bloquean path traversal con punto punto`() {
        val base = "http://192.168.1.10:17298/media/"
        val escape = "http://192.168.1.10:17298/media/../etc/passwd"
        assertFalse(UrlAuthHelper.esDescendienteOIgual(escape, base))
    }

    @Test
    fun `construirItems y BrowserFilter soportan directorios enormes de 5000 entradas`() {
        val paths =
            (1..5_000).map { idx ->
                DufsPathItem(
                    name = "Episodio $idx 🧉.mkv",
                    pathType = "File",
                    size = idx * 1024L,
                    mtime = idx.toLong(),
                )
            }
        val items =
            MediaClassifier.construirItems(
                paths = paths,
                urlActual = "http://192.168.1.10:17298/Anime/",
                mostrarOcultos = false,
            )
        assertEquals(5_000, items.size)

        val filtrados = BrowserFilter.filtrarItems(items, "4999", MediaFilter.VIDEO)
        assertEquals(1, filtrados.size)
        assertEquals("Episodio 4999 🧉.mkv", filtrados.single().nombre)
    }

    @Test
    fun `obtenerDirectorioDetallado maneja HTML inesperado y JSON truncado como error claro`() =
        runTest {
            val url = server.url("/").toString()
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html><body>502 Bad Gateway</body></html>"))
            val htmlRes = client.obtenerDirectorioDetallado(url, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertTrue(htmlRes is DirectoryResult.Error)

            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"paths":[{"name":"a.mkv""""))
            val truncRes = client.obtenerDirectorioDetallado(url, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertTrue(truncRes is DirectoryResult.Error)
        }

    @Test
    fun `obtenerDirectorioDetallado reintenta si cae a mitad de listado y se recupera en el 3er intento`() =
        runTest {
            val url = server.url("/").toString()
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"paths":[{"name":"ok.mkv","path_type":"File"}],"allow_delete":false}"""),
            )

            val res = client.obtenerDirectorioDetallado(url, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertTrue(res is DirectoryResult.Success)
            assertEquals(
                "ok.mkv",
                (res as DirectoryResult.Success)
                    .response.paths
                    .single()
                    .name,
            )
            assertFalse(res.response.allowDelete)
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `buscarUrlActiva usa IP de respaldo cuando host principal falla`() =
        runTest {
            val urlRespaldo = server.url("/").toString()
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"paths":[],"allow_delete":false}"""))

            val outcome =
                client.buscarUrlActiva(
                    host = "http://no-existe-quincho.invalid:17298",
                    respaldo = urlRespaldo,
                    creds = Credenciales("u", "p"),
                    puertos = emptyList(),
                )
            assertTrue(outcome is ConnectionOutcome.Success)
            assertEquals(urlRespaldo.trimEnd('/') + "/", (outcome as ConnectionOutcome.Success).urlBase)
        }

    @Test
    fun `borrarArchivo devuelve Unauthorized ante 403 sin permisos`() =
        runTest {
            val url = server.url("/video.mkv").toString()
            server.enqueue(MockResponse().setResponseCode(403))
            assertTrue(client.borrarArchivo(url, null) is ar.carpincho.plaympv.core.network.HttpResult.Unauthorized)
        }

    @Test
    fun `buscarSubtitulosParaVideo prioriza coincidencia exacta sobre nombre parecido`() {
        val archivos =
            listOf(
                DufsPathItem("Frieren 01.mkv", "File"),
                DufsPathItem("Frieren 01.es.srt", "File"),
                DufsPathItem("Frieren 010.srt", "File"),
            )
        val subs =
            MediaClassifier.buscarSubtitulosParaVideo(
                nombreVideo = "Frieren 01.mkv",
                urlActual = "http://nas:17298/",
                paths = archivos,
            )
        assertEquals(2, subs.size)
        assertTrue(subs.first { it.nombre == "Frieren 01.es.srt" }.coincideNombre)
        assertFalse(subs.first { it.nombre == "Frieren 010.srt" }.coincideNombre)
        assertEquals(MediaKind.VIDEO, MediaClassifier.clasificarArchivo("Frieren 01.mkv"))
    }
}
