/**
 * UrlAuthHelperTest.kt — Tests unitarios para el manejo de URLs, Basic Auth y ordenamiento.
 *
 * Replíca los casos clave de `Tests/test_mpv.py` para garantizar paridad 1:1 con el script
 * Python del Carpincho.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.network

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlAuthHelperTest {
    @Test
    fun `construirAuthHeader arma el token Basic Auth igual que Python`() {
        val header = UrlAuthHelper.construirAuthHeader("demo_user", "demo_pass")
        assertEquals("Basic ZGVtb191c2VyOmRlbW9fcGFzcw==", header)
    }

    @Test
    fun `construirUrlConAuth embebe credenciales para reproductor externo`() {
        val urlSimple = "http://192.168.1.99:17298/video.mp4"
        assertEquals(
            "http://demo_user:demo_pass@192.168.1.99:17298/video.mp4",
            UrlAuthHelper.construirUrlConAuth(urlSimple, "demo_user", "demo_pass"),
        )

        // Con caracteres especiales escapados en usuario y clave
        val urlEspecial =
            UrlAuthHelper.construirUrlConAuth(
                "http://localhost/test",
                "usuario@test",
                "p@ss word",
            )
        assertTrue(urlEspecial.contains("usuario%40test:p%40ss%20word@localhost"))

        // Con IPv6 conserva corchetes
        val urlIpv6 = UrlAuthHelper.construirUrlConAuth("http://[::1]:17298/video.mkv", "demo_user", "demo_pass")
        assertEquals("http://demo_user:demo_pass@[::1]:17298/video.mkv", urlIpv6)
    }

    @Test
    fun `despojarAuthUrl separa credenciales embebidas en distintos formatos`() {
        // URL completa con auth
        val res1 = UrlAuthHelper.despojarAuthUrl("http://demo_user:demo_pass@192.168.1.72:17298/Movies/ytdl/video.webm")
        assertEquals("http://192.168.1.72:17298/Movies/ytdl/video.webm", res1.urlLimpia)
        assertEquals(Credenciales("demo_user", "demo_pass"), res1.credenciales)

        // URL sin credenciales
        val urlSimple = "http://192.168.1.72:17298/Movies/ytdl/video.webm"
        val res2 = UrlAuthHelper.despojarAuthUrl(urlSimple)
        assertEquals(urlSimple, res2.urlLimpia)
        assertNull(res2.credenciales)

        // Host sin esquema
        val res3 = UrlAuthHelper.despojarAuthUrl("demo_user:demo_pass@192.168.1.72:17298")
        assertEquals("192.168.1.72:17298", res3.urlLimpia)
        assertEquals(Credenciales("demo_user", "demo_pass"), res3.credenciales)

        // IPv6 con auth
        val res4 = UrlAuthHelper.despojarAuthUrl("http://demo_user:demo_pass@[::1]:17298/test")
        assertEquals("http://[::1]:17298/test", res4.urlLimpia)
        assertEquals(Credenciales("demo_user", "demo_pass"), res4.credenciales)

        // Caracteres escapados
        val res5 = UrlAuthHelper.despojarAuthUrl("http://user%40test:p%40ss@localhost:17298/file")
        assertEquals("http://localhost:17298/file", res5.urlLimpia)
        assertEquals(Credenciales("user@test", "p@ss"), res5.credenciales)

        // Cadena vacía
        val res6 = UrlAuthHelper.despojarAuthUrl("")
        assertEquals("", res6.urlLimpia)
        assertNull(res6.credenciales)
    }

    @Test
    fun `normalizarUrlDirectorio agrega esquema y barra final si faltan`() {
        assertEquals("http://192.168.1.99:17298/", UrlAuthHelper.normalizarUrlDirectorio("192.168.1.99:17298"))
        assertEquals("http://media.local/", UrlAuthHelper.normalizarUrlDirectorio("http://media.local"))
        assertEquals("http://media.local/musica/", UrlAuthHelper.normalizarUrlDirectorio("http://media.local/musica/"))
        assertEquals("", UrlAuthHelper.normalizarUrlDirectorio(""))
    }

    @Test
    fun `unirUrl une segmentos sin romper barras ni codificacion`() {
        val base = "http://192.168.1.99:17298/musica/"
        assertEquals("http://192.168.1.99:17298/musica/rock/", UrlAuthHelper.unirUrl(base, "rock/"))
        assertEquals("http://192.168.1.99:17298/musica/rock/", UrlAuthHelper.unirUrl(base, "/rock/"))
        assertEquals(
            "http://media.local:17298/canci%C3%B3n%201.mp3",
            UrlAuthHelper.unirUrl("http://media.local:17298", "canción 1.mp3"),
        )
    }

    @Test
    fun `extraerNombreArchivo decodifica nombres de archivo y carpeta`() {
        assertEquals("tema.mp3", UrlAuthHelper.extraerNombreArchivo("http://host:17298/musica/tema.mp3"))
        assertEquals(
            "canción 1.flac",
            UrlAuthHelper.extraerNombreArchivo("http://host:17298/musica/canci%C3%B3n%201.flac"),
        )
        assertEquals("carpeta", UrlAuthHelper.extraerNombreArchivo("http://host:17298/carpeta/"))
        assertEquals("", UrlAuthHelper.extraerNombreArchivo("http://host:17298/"))
    }

    @Test
    fun `obtenerRutaRelativa calcula la ruta canonica desde la raiz`() {
        val base = "http://192.168.1.99:17298/"
        assertEquals("/", UrlAuthHelper.obtenerRutaRelativa(base, base))
        assertEquals("/musica/rock", UrlAuthHelper.obtenerRutaRelativa(base, "http://192.168.1.99:17298/musica/rock/"))
    }

    @Test
    fun `construirDufsApiUrl y ciclo de orden coinciden con el script`() {
        assertEquals(
            "http://192.168.1.99:17298/anime/?json&sort=size&order=desc",
            UrlAuthHelper.construirDufsApiUrl("http://192.168.1.99:17298/anime", SortMode.SIZE, SortDirection.DESC),
        )
        assertEquals(SortMode.MTIME, UrlAuthHelper.alternarModoOrden(SortMode.NAME))
        assertEquals(SortMode.SIZE, UrlAuthHelper.alternarModoOrden(SortMode.MTIME))
        assertEquals(SortMode.NAME, UrlAuthHelper.alternarModoOrden(SortMode.SIZE))
        assertEquals(SortDirection.ASC, UrlAuthHelper.obtenerDireccionOrden(SortMode.NAME))
        assertEquals(SortDirection.DESC, UrlAuthHelper.obtenerDireccionOrden(SortMode.SIZE))
        assertEquals(SortDirection.DESC, UrlAuthHelper.obtenerDireccionOrden(SortMode.MTIME))
        assertEquals(SortDirection.ASC, UrlAuthHelper.obtenerDireccionOrden(SortMode.SIZE, SortDirection.ASC))
    }

    @Test
    fun `reemplazarHostPorIp sustituye host mDNS manteniendo puerto ruta y credenciales`() {
        assertEquals(
            "http://192.168.1.99:17298/home/user/Videos/test.mkv",
            UrlAuthHelper.reemplazarHostPorIp(
                "http://media.local:17298/home/user/Videos/test.mkv",
                "192.168.1.99",
            ),
        )
        assertEquals(
            "http://demo_user:demo_pass@192.168.1.99:17298/video.mp4",
            UrlAuthHelper.reemplazarHostPorIp(
                "http://demo_user:demo_pass@media.local:17298/video.mp4",
                "192.168.1.99",
            ),
        )
    }

    @Test
    fun `maneja urls malformadas ipv6 y parametros de query previos sin romperse`() {
        org.junit.Assert.assertFalse(UrlAuthHelper.esUrlValida(""))
        org.junit.Assert.assertFalse(UrlAuthHelper.esUrlValida("http://exa mple.com"))
        assertTrue(UrlAuthHelper.esUrlValida("http://[::1]:17298/"))

        assertEquals(
            "http://[::1]:17298/",
            UrlAuthHelper.normalizarUrlDirectorio("http://[::1]:17298?sort=name"),
        )
        assertEquals(
            "http://[::1]/",
            UrlAuthHelper.normalizarUrlDirectorio("::1"),
        )
        assertEquals(
            "http://192.168.1.99:17298/anime/?json&sort=name&order=asc",
            UrlAuthHelper.construirDufsApiUrl("http://192.168.1.99:17298/anime?foo=1", SortMode.NAME, SortDirection.ASC),
        )
    }

    @Test
    fun `esDescendienteOIgual y obtenerRutaRelativa respetan limites estrictos de ruta`() {
        val base = "http://192.168.1.99:17298/media/"
        assertTrue(UrlAuthHelper.esDescendienteOIgual(base, "http://192.168.1.99:17298/media"))
        assertTrue(UrlAuthHelper.esDescendienteOIgual(base, "http://192.168.1.99:17298/media/cine/"))
        org.junit.Assert.assertFalse(UrlAuthHelper.esDescendienteOIgual(base, "http://192.168.1.99:17298/media2/"))
        org.junit.Assert.assertFalse(UrlAuthHelper.esDescendienteOIgual(base, "http://192.168.1.99:8080/media/"))
        assertEquals("/", UrlAuthHelper.obtenerRutaRelativa(base, "http://192.168.1.99:17298/media2/"))
        assertEquals("/cine", UrlAuthHelper.obtenerRutaRelativa(base, "http://192.168.1.99:17298/media/cine/"))
    }

    @Test
    fun `construirCandidatosConexion soporta ipv6 respaldo y puertos`() {
        val candidatos =
            UrlAuthHelper.construirCandidatosConexion(
                host = "user:pass@::1",
                respaldo = "other:secret@192.168.1.99:8080",
                puertos = listOf("17298", "80"),
            )
        assertEquals(
            listOf(
                "http://[::1]:17298/",
                "http://[::1]:80/",
                "http://192.168.1.99:8080/",
            ),
            candidatos,
        )
    }

    @Test
    fun `unirSegmentoServidor codifica siempre nombres reales del servidor y rechaza invalidos`() {
        val base = "http://192.168.1.99:17298/"
        assertEquals(
            "http://192.168.1.99:17298/Show%2520S01.mkv",
            UrlAuthHelper.unirSegmentoServidor(base, "Show%20S01.mkv"),
        )
        assertEquals(
            "http://192.168.1.99:17298/a%2Bb.mkv",
            UrlAuthHelper.unirSegmentoServidor(base, "a+b.mkv"),
        )
        assertEquals(
            "http://192.168.1.99:17298/100%25.mkv",
            UrlAuthHelper.unirSegmentoServidor(base, "100%.mkv"),
        )
        assertEquals(
            "http://192.168.1.99:17298/%C3%91and%C3%BA%20%231.mkv",
            UrlAuthHelper.unirSegmentoServidor(base, "Ñandú #1.mkv"),
        )
        assertEquals(
            "http://192.168.1.99:17298/Carpincho%20%F0%9F%A7%89.mkv",
            UrlAuthHelper.unirSegmentoServidor(base, "Carpincho 🧉.mkv"),
        )
        assertNull(UrlAuthHelper.unirSegmentoServidor(base, "."))
        assertNull(UrlAuthHelper.unirSegmentoServidor(base, ".."))
        assertNull(UrlAuthHelper.unirSegmentoServidor(base, "sub/peli.mkv"))
        assertNull(UrlAuthHelper.unirSegmentoServidor(base, "sub\\peli.mkv"))
        assertEquals(
            "http://192.168.1.99:17298/Show%20S01.mkv",
            UrlAuthHelper.unirUrlYaCodificado(base, "Show%20S01.mkv"),
        )
    }
}
