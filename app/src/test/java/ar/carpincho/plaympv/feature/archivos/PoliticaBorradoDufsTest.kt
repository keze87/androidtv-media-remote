/**
 * PoliticaBorradoDufsTest.kt — Tests unitarios para las guardas de borrado Dufs.
 *
 * Verifica rechazo de carpetas, raíz, segmentos `.`/`..` (incluso percent-encoded),
 * URLs fuera de `urlBase`, desajuste de host/puerto, aislamiento de `Authorization`
 * y resolución estricta de ítem `File` en el listado actual.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.DufsPathItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PoliticaBorradoDufsTest {
    private val base = "http://192.168.1.99:17298/"
    private val creds = Credenciales("demo_user", "demo_pass")

    @Test
    fun `rechaza url vacia, raiz o terminada en barra`() {
        assertTrue(PoliticaBorradoDufs.validarUrl("", base) is PoliticaBorradoDufs.Resultado.Rechazado)
        assertTrue(PoliticaBorradoDufs.validarUrl("http://192.168.1.99:17298", base) is PoliticaBorradoDufs.Resultado.Rechazado)
        assertTrue(PoliticaBorradoDufs.validarUrl("http://192.168.1.99:17298/", base) is PoliticaBorradoDufs.Resultado.Rechazado)
        assertTrue(PoliticaBorradoDufs.validarUrl("http://192.168.1.99:17298/Series/", base) is PoliticaBorradoDufs.Resultado.Rechazado)
    }

    @Test
    fun `rechaza segmentos punto y doble punto crudos o codificados`() {
        val invalidas =
            listOf(
                "http://192.168.1.99:17298/.",
                "http://192.168.1.99:17298/..",
                "http://192.168.1.99:17298/Series/../secreto.mkv",
                "http://192.168.1.99:17298/Series/./peli.mkv",
                "http://192.168.1.99:17298/Series/%2e/peli.mkv",
                "http://192.168.1.99:17298/Series/%2E%2E/peli.mkv",
                "http://192.168.1.99:17298/Series/.%2e/peli.mkv",
                "http://192.168.1.99:17298/Series/%2e./peli.mkv",
                "http://192.168.1.99:17298/Series/%252e%252e/peli.mkv",
            )
        invalidas.forEach { url ->
            val res = PoliticaBorradoDufs.validarUrl(url, base)
            assertTrue("Debió rechazar $url", res is PoliticaBorradoDufs.Resultado.Rechazado)
        }
    }

    @Test
    fun `rechaza url fuera de urlBase o con host o puerto distinto`() {
        val subBase = "http://192.168.1.99:17298/media/"
        assertTrue(
            PoliticaBorradoDufs.validarUrl("http://192.168.1.99:17298/otro.mkv", subBase)
                is PoliticaBorradoDufs.Resultado.Rechazado,
        )
        assertTrue(
            PoliticaBorradoDufs.validarUrl("http://192.168.1.100:17298/media/a.mkv", subBase)
                is PoliticaBorradoDufs.Resultado.Rechazado,
        )
        assertTrue(
            PoliticaBorradoDufs.validarUrl("http://192.168.1.99:8888/media/a.mkv", subBase)
                is PoliticaBorradoDufs.Resultado.Rechazado,
        )
        assertTrue(
            PoliticaBorradoDufs.validarUrl("https://192.168.1.99:17298/media/a.mkv", subBase)
                is PoliticaBorradoDufs.Resultado.Rechazado,
        )
    }

    @Test
    fun `acepta archivo valido descendiente de urlBase y entrega credenciales solo si coincide servidor`() {
        val ok =
            PoliticaBorradoDufs.validarParaBorrado(
                url = "http://192.168.1.99:17298/Series/ep01.mkv",
                urlBase = base,
                creds = creds,
            )
        assertTrue(ok is PoliticaBorradoDufs.Resultado.Permitido)
        ok as PoliticaBorradoDufs.Resultado.Permitido
        assertEquals("http://192.168.1.99:17298/Series/ep01.mkv", ok.urlLimpia)
        assertEquals(creds, ok.credencialesAutorizadas)
    }

    @Test
    fun `si no se conoce urlBase no envia credenciales aunque se pasen`() {
        val res =
            PoliticaBorradoDufs.validarParaBorrado(
                url = "http://192.168.1.99:17298/ep01.mkv",
                urlBase = null,
                creds = creds,
            )
        assertTrue(res is PoliticaBorradoDufs.Resultado.Permitido)
        res as PoliticaBorradoDufs.Resultado.Permitido
        assertNull(res.credencialesAutorizadas)
    }

    @Test
    fun `resolverArchivoEnListado exige pathType File y nombre exacto`() {
        val rutas =
            listOf(
                DufsPathItem(name = "Series", pathType = "Dir", size = 0, mtime = 10L),
                DufsPathItem(name = "ep01.mkv", pathType = "File", size = 1024L, mtime = 20L),
            )
        val dir =
            PoliticaBorradoDufs.resolverArchivoEnListado(
                "http://192.168.1.99:17298/",
                "http://192.168.1.99:17298/Series",
                rutas,
            )
        assertNull(dir)

        val inexistente =
            PoliticaBorradoDufs.resolverArchivoEnListado(
                "http://192.168.1.99:17298/",
                "http://192.168.1.99:17298/ep02.mkv",
                rutas,
            )
        assertNull(inexistente)

        val archivo =
            PoliticaBorradoDufs.resolverArchivoEnListado(
                "http://192.168.1.99:17298/",
                "http://192.168.1.99:17298/ep01.mkv",
                rutas,
            )
        assertEquals("ep01.mkv", archivo?.name)
        assertEquals("File", archivo?.pathType)
    }
}
