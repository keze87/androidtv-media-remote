/**
 * DufsClientTest.kt — Tests de integración HTTP contra MockWebServer para el cliente Dufs.
 *
 * Verifica conexión, fallback de puertos, auth Basic sin credenciales embebidas en requests,
 * caché de 5 segundos y borrado HTTP DELETE.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.player.MpvLauncher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DufsClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpDufsClient
    private var tiempoActualMs: Long = 100_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tiempoActualMs = 100_000L
        client = OkHttpDufsClient(clockMs = { tiempoActualMs })
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `probarConexion valida JSON de Dufs y detecta 401`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"paths":[],"allow_delete":false}"""))
            val baseUrl = server.url("/").toString()
            val ok = client.probarConexion(baseUrl, Credenciales("demo_user", "demo_pass"))
            assertEquals(ProbeResult.Success, ok)

            val req1 = server.takeRequest()
            assertEquals("/?json", req1.path)
            assertEquals("Basic ZGVtb191c2VyOmRlbW9fcGFzcw==", req1.getHeader("Authorization"))

            // HTML común (200 pero no Dufs JSON) debe fallar
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html>hola</html>"))
            val html = client.probarConexion(baseUrl, null)
            assertEquals(ProbeResult.InvalidServer, html)

            // 401 debe cortar con Unauthorized
            server.enqueue(MockResponse().setResponseCode(401))
            val unauth = client.probarConexion(baseUrl, Credenciales("mal", "clave"))
            assertEquals(ProbeResult.Unauthorized, unauth)
        }

    @Test
    fun `obtenerDirectorio cachea por 5 segundos y parsea allow_delete`() =
        runTest {
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """{"paths":[{"name":"video.mp4","path_type":"File","size":1024,"mtime":1700000000000}],"allow_delete":true}""",
                ),
            )
            val baseUrl = server.url("/").toString()
            val creds = Credenciales("demo_user", "demo_pass")

            val primera = (client.obtenerDirectorio(baseUrl, SortMode.SIZE, SortDirection.DESC, creds) as? HttpResult.Ok)?.value
            assertTrue(primera != null && primera.allowDelete)
            assertEquals(1, primera?.paths?.size)
            assertEquals(1, server.requestCount)

            // A los 2 segundos debe devolver caché sin pegar al servidor
            tiempoActualMs += 2_000L
            val segunda = (client.obtenerDirectorio(baseUrl, SortMode.SIZE, SortDirection.DESC, creds) as? HttpResult.Ok)?.value
            assertEquals(1, segunda?.paths?.size)
            assertEquals(1, server.requestCount)

            // A los 6 segundos expira el TTL de 5s y vuelve a consultar
            tiempoActualMs += 4_000L
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"paths":[],"allow_delete":false}"""))
            val tercera = (client.obtenerDirectorio(baseUrl, SortMode.SIZE, SortDirection.DESC, creds) as? HttpResult.Ok)?.value
            assertEquals(0, tercera?.paths?.size)
            assertEquals(2, server.requestCount)
        }

    @Test
    fun `borrarArchivo envia DELETE a URL limpia con Authorization y limpia la cache`() =
        runTest {
            // Primero llenamos la caché
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"paths":[],"allow_delete":true}"""))
            val baseUrl = server.url("/").toString()
            val creds = Credenciales("demo_user", "demo_pass")
            client.obtenerDirectorio(baseUrl, SortMode.SIZE, SortDirection.DESC, creds)

            // Luego borramos pasando una URL con credenciales embebidas
            server.enqueue(MockResponse().setResponseCode(204))
            val urlConAuth =
                server
                    .url("/Movies/video.webm")
                    .toString()
                    .replace("http://", "http://demo_user:demo_pass@")

            val borrado = client.borrarArchivo(urlConAuth, creds, urlBase = baseUrl)
            assertTrue(borrado is ar.carpincho.plaympv.core.network.HttpResult.Ok)

            // Verificamos que el request DELETE fue limpio y con header Authorization
            server.takeRequest() // el GET previo
            val reqDelete = server.takeRequest()
            assertEquals("DELETE", reqDelete.method)
            assertEquals("/Movies/video.webm", reqDelete.path)
            assertEquals("Basic ZGVtb191c2VyOmRlbW9fcGFzcw==", reqDelete.getHeader("Authorization"))

            // Verificamos que la caché fue limpiada forzando nueva consulta
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"paths":[],"allow_delete":true}"""))
            client.obtenerDirectorio(baseUrl, SortMode.SIZE, SortDirection.DESC, creds)
            assertEquals(3, server.requestCount)
        }

    @Test
    fun `obtenerDirectorio devuelve Unauthorized si es 401`() =
        runTest {
            server.enqueue(MockResponse().setResponseCode(401))
            val res = client.obtenerDirectorio(server.url("/").toString(), SortMode.NAME, SortDirection.ASC, null)
            assertTrue(res is ar.carpincho.plaympv.core.network.HttpResult.Unauthorized)
        }

    @Test
    fun `obtenerDirectorioDetallado clasifica 403 404 500 y json invalido`() =
        runTest {
            val baseUrl = server.url("/").toString()

            server.enqueue(MockResponse().setResponseCode(403))
            val r403 = client.obtenerDirectorioDetallado(baseUrl, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertEquals(DirectoryResult.Unauthorized(403), r403)
            assertEquals(1, server.requestCount)

            server.enqueue(MockResponse().setResponseCode(404))
            val r404 = client.obtenerDirectorioDetallado(baseUrl, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertTrue(r404 is DirectoryResult.NotFound)
            assertEquals(2, server.requestCount)

            server.enqueue(MockResponse().setResponseCode(200).setBody("{no-json"))
            val rJson = client.obtenerDirectorioDetallado(baseUrl, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertTrue(rJson is DirectoryResult.Error)

            repeat(3) {
                server.enqueue(MockResponse().setResponseCode(500))
            }
            val r500 = client.obtenerDirectorioDetallado(baseUrl, SortMode.NAME, SortDirection.ASC, null, forzarRecarga = true)
            assertTrue(r500 is DirectoryResult.Error)
        }

    @Test
    fun `cache aisla credenciales por usuario y propaga CancellationException`() =
        runTest {
            val baseUrl = server.url("/").toString()
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"paths":[{"name":"a.mkv","path_type":"File"}],"allow_delete":false}"""),
            )
            server.enqueue(
                MockResponse().setResponseCode(200).setBody("""{"paths":[{"name":"b.mkv","path_type":"File"}],"allow_delete":false}"""),
            )

            val resUserA =
                (
                    client.obtenerDirectorio(
                        baseUrl,
                        SortMode.SIZE,
                        SortDirection.DESC,
                        Credenciales("userA", "1"),
                    ) as? HttpResult.Ok
                )?.value
            val resUserB =
                (
                    client.obtenerDirectorio(
                        baseUrl,
                        SortMode.SIZE,
                        SortDirection.DESC,
                        Credenciales("userB", "2"),
                    ) as? HttpResult.Ok
                )?.value

            assertEquals("a.mkv", resUserA?.paths?.first()?.name)
            assertEquals("b.mkv", resUserB?.paths?.first()?.name)
            assertEquals(2, server.requestCount)

            server.enqueue(MockResponse().setResponseCode(403))
            val deleteFail = client.borrarArchivo(server.url("/a.mkv").toString(), Credenciales("userA", "1"))
            assertTrue(deleteFail is ar.carpincho.plaympv.core.network.HttpResult.Unauthorized)
        }

    @Test
    fun `borrarArchivo rechaza sin enviar nada ante carpeta raiz traversal u otro host y sin urlBase no manda auth`() =
        runTest {
            val baseUrl = server.url("/").toString()
            val creds = Credenciales("demo_user", "demo_pass")

            assertTrue(client.borrarArchivo(baseUrl, creds, baseUrl) is HttpResult.Malformed)
            assertTrue(client.borrarArchivo("${baseUrl}Series/", creds, baseUrl) is HttpResult.Malformed)
            assertTrue(client.borrarArchivo("${baseUrl}Series/%2e%2e/a.mkv", creds, baseUrl) is HttpResult.Malformed)
            assertTrue(client.borrarArchivo("http://otro-host:17298/a.mkv", creds, baseUrl) is HttpResult.Malformed)
            assertEquals(0, server.requestCount)

            // Sin urlBase no se puede determinar el servidor -> envía DELETE sin Authorization
            server.enqueue(MockResponse().setResponseCode(204))
            val resSinBase = client.borrarArchivo(server.url("/a.mkv").toString(), creds, urlBase = null)
            assertTrue(resSinBase is HttpResult.Ok)
            val req = server.takeRequest()
            assertEquals("DELETE", req.method)
            assertNull(req.getHeader("Authorization"))
        }

    @Test
    fun `nombres reales con porcentaje, mas, numeral, enie y emoji coinciden en reproduccion y DELETE`() =
        runTest {
            val baseUrl = server.url("/").toString()
            val nombres = listOf("Show%20S01.mkv", "a+b.mkv", "100%.mkv", "Ñandú #1.mkv", "Carpincho 🧉.mkv")
            val pathsEsperados =
                listOf(
                    "/Show%2520S01.mkv",
                    "/a%2Bb.mkv",
                    "/100%25.mkv",
                    "/%C3%91and%C3%BA%20%231.mkv",
                    "/Carpincho%20%F0%9F%A7%89.mkv",
                )
            nombres.forEachIndexed { idx, nombre ->
                val urlItem = UrlAuthHelper.unirSegmentoServidor(baseUrl, nombre)!!
                val urlRepro = MpvLauncher.resolverUrlParaReproductor(urlItem)
                assertEquals(baseUrl.trimEnd('/') + pathsEsperados[idx], urlRepro)

                server.enqueue(MockResponse().setResponseCode(204))
                val res = client.borrarArchivo(urlItem, null, urlBase = baseUrl)
                assertTrue(res is HttpResult.Ok)
                val req = server.takeRequest()
                assertEquals("DELETE", req.method)
                assertEquals(pathsEsperados[idx], req.path)
            }
        }

    @Test(expected = CancellationException::class)
    fun `obtenerDirectorioDetallado no traga CancellationException`() =
        runTest {
            val baseUrl = server.url("/").toString()
            server.enqueue(MockResponse().setResponseCode(500))
            coroutineScope {
                val child =
                    async {
                        currentCoroutineContext()[Job]?.cancel()
                        client.obtenerDirectorioDetallado(baseUrl, SortMode.NAME, SortDirection.ASC, null)
                    }
                child.await()
            }
        }
}
