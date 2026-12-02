/**
 * DragonModelsTest.kt — Tests unitarios para modelos Dragon, puertos configurables y resolución de rutas Dufs.
 *
 * Verifica deserialización JSON de `/api/torrents` y `/api/status`, generación de candidatos
 * configurables para puertos Links/Dragon, encoding seguro de segmentos y recorte de prefijos Dufs,
 * y ordenamiento/filtrado de series y episodios.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.feature.links.YouTubeEmbedHelper
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DragonModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    @Test
    fun `deserializa torrents y status reales del backend Dragon`() {
        val torrentsRaw =
            """
            [
              {
                "md5": "abc123",
                "title": "Frieren",
                "original_title": "Sousou no Frieren",
                "torrent_path": "/torrents/frieren.torrent",
                "num_files": 2,
                "total_size": 2500000000,
                "cover_url": "/api/covers/abc123.jpg",
                "category": "Anime",
                "file_sort": "index_asc",
                "history_index": 2,
                "last_filename": "[Subs] Frieren - 02.mkv",
                "playback_time": 125.5,
                "playback_pct": 10.2,
                "duration": 1440.0,
                "files": [
                  {
                    "index": 1,
                    "path": "Frieren/[Subs] Frieren - 01.mkv",
                    "abs_path": "/home/user/Videos/Series/Frieren/[Subs] Frieren - 01.mkv",
                    "filename": "[Subs] Frieren - 01.mkv",
                    "size": 1200000000,
                    "downloaded": true,
                    "has_aria2": false,
                    "needs_remux": false
                  },
                  {
                    "index": 2,
                    "path": "Frieren/[Subs] Frieren - 02.mkv",
                    "abs_path": "/home/user/Videos/Series/Frieren/[Subs] Frieren - 02.mkv",
                    "filename": "[Subs] Frieren - 02.mkv",
                    "size": 1300000000,
                    "downloaded": false,
                    "has_aria2": true,
                    "needs_remux": true
                  }
                ]
              }
            ]
            """.trimIndent()

        val lista = json.decodeFromString<List<DragonTorrentItem>>(torrentsRaw)
        assertEquals(1, lista.size)
        val serie = lista.first()
        assertEquals("Frieren", serie.tituloVisible)
        assertEquals(1, serie.descargadosCount)
        assertEquals(2, serie.historyIndex)
        assertTrue(serie.files[0].downloaded)
        assertFalse(serie.files[1].downloaded)
        assertTrue(serie.files[1].hasAria2)
        assertTrue(serie.files[1].needsRemux)

        val statusRaw =
            """
            {
              "state": "downloading",
              "title": "Frieren",
              "filename": "Ep 02.mkv",
              "md5": "abc123",
              "downloaded_bytes": 52428800,
              "total_bytes": 104857600,
              "progress_pct": 50.0,
              "download_rate": 2621440.0,
              "upload_rate": 10240.0,
              "num_peers": 8,
              "file_ready": true
            }
            """.trimIndent()

        val status = json.decodeFromString<DragonDownloadStatus>(statusRaw)
        assertEquals("downloading", status.state)
        assertEquals(50.0, status.progressPct, 0.01)
        assertEquals(8, status.numPeers)
        assertTrue(status.fileReady)
        assertEquals("2.5 MB/s", DragonUrlHelper.formatearVelocidad(status.downloadRate))
    }

    @Test
    fun `construirCandidatos usa puertos configurables y respeta 17292 y 17296 por defecto`() {
        val srvDefault = ServidorConfig("s1", "Default", "media.local:17298", "192.168.1.99")
        val srvCustom =
            ServidorConfig(
                id = "s2",
                alias = "Custom",
                host = "nas.local:9000",
                respaldo = "10.0.0.5",
                puertoLinks = 8099,
                puertoDragon = 8123,
            )

        assertEquals(17292, srvDefault.puertoLinks)
        assertEquals(17296, srvDefault.puertoDragon)

        val linksCandidatos =
            YouTubeEmbedHelper.construirCandidatosLinks(
                servidores = listOf(srvDefault, srvCustom),
                ultimoServidorId = "s2",
            )
        assertEquals(
            listOf(
                "Custom" to "http://nas.local:8099/",
                "Custom" to "http://10.0.0.5:8099/",
                "Default" to "http://media.local:17292/",
                "Default" to "http://192.168.1.99:17292/",
            ),
            linksCandidatos,
        )

        val dragonCandidatos =
            DragonUrlHelper.construirCandidatosDragon(
                servidores = listOf(srvDefault, srvCustom),
                ultimoServidorId = "s2",
            )
        assertEquals(
            listOf(
                "Custom" to "http://nas.local:8123/",
                "Custom" to "http://10.0.0.5:8123/",
                "Default" to "http://media.local:17296/",
                "Default" to "http://192.168.1.99:17296/",
            ),
            dragonCandidatos,
        )
    }

    @Test
    fun `generarCandidatosDufs codifica caracteres especiales y recorta prefijos progresivamente`() {
        val candidatos =
            DragonUrlHelper.generarCandidatosDufs(
                dufsBaseUrl = "http://192.168.1.10:17298/",
                absPath = "/home/user/Videos/Dr@gón/[SubsPlease] Ep 01 [1080p].mkv",
                torrentRelPath = "Dr@gón/[SubsPlease] Ep 01 [1080p].mkv",
            )

        assertTrue(candidatos.isNotEmpty())
        assertEquals("", candidatos[0].prefixKey)
        assertEquals(
            "http://192.168.1.10:17298/home/user/Videos/Dr@g%C3%B3n/%5BSubsPlease%5D%20Ep%2001%20%5B1080p%5D.mkv",
            candidatos[0].url,
        )
        // Recorte /home/user (cuando Dufs sirve ~/)
        val recorteHomeUser = candidatos.first { it.prefixKey == "/home/user" }
        assertEquals(
            "http://192.168.1.10:17298/Videos/Dr@g%C3%B3n/%5BSubsPlease%5D%20Ep%2001%20%5B1080p%5D.mkv",
            recorteHomeUser.url,
        )
        // Recorte /home/user/Videos (cuando Dufs sirve ~/Videos)
        val recorteVideos = candidatos.first { it.prefixKey == "/home/user/Videos" }
        assertEquals(
            "http://192.168.1.10:17298/Dr@g%C3%B3n/%5BSubsPlease%5D%20Ep%2001%20%5B1080p%5D.mkv",
            recorteVideos.url,
        )
        // UrlAuthHelper debe inyectar credenciales incluso si llegan corchetes sin encodear
        val conCreds =
            UrlAuthHelper.construirUrlConAuth(
                "http://media.local:17298/home/user/Fast%20[2001-2023]/Tokyo%20[2006].mkv",
                "demo_user",
                "secret",
            )
        assertTrue(conCreds.startsWith("http://demo_user:secret@media.local:17298/"))
    }

    @Test
    fun `obtenerContenidoCarpeta arma subcarpetas y detecta siguiente episodio`() {
        val serie =
            DragonTorrentItem(
                md5 = "s1",
                title = "Coleccion",
                originalTitle = "Coleccion",
                historyIndex = 1,
                files =
                    listOf(
                        DragonFileItem(index = 1, path = "Coleccion/Temp 1/Ep 1.mkv", filename = "Ep 1.mkv"),
                        DragonFileItem(index = 2, path = "Coleccion/Temp 1/Ep 2.mkv", filename = "Ep 2.mkv"),
                        DragonFileItem(index = 3, path = "Coleccion/Temp 2/Ep 10.mkv", filename = "Ep 10.mkv"),
                        DragonFileItem(index = 4, path = "Coleccion/Extra.txt", filename = "Extra.txt"),
                    ),
            )
        val raiz = DragonUrlHelper.obtenerContenidoCarpeta(serie, emptyList(), soloVideos = false)
        assertEquals(listOf("Temp 1", "Temp 2"), raiz.subfolders.map { it.name })
        assertTrue(raiz.subfolders[0].hasActiveHistory)
        assertFalse(raiz.subfolders[1].hasActiveHistory)
        assertEquals(listOf("Extra.txt"), raiz.files.map { it.filename })

        val raizSoloVideo = DragonUrlHelper.obtenerContenidoCarpeta(serie, emptyList(), soloVideos = true)
        assertTrue(raizSoloVideo.files.isEmpty())

        val temp1 = DragonUrlHelper.obtenerContenidoCarpeta(serie, listOf("Temp 1"), soloVideos = false)
        assertTrue(temp1.subfolders.isEmpty())
        assertEquals(listOf("Ep 1.mkv", "Ep 2.mkv"), temp1.files.map { it.filename })
        assertEquals(2, DragonUrlHelper.siguienteEpisodio(serie)?.index)
    }

    @Test
    fun `ordenarEpisodios y filtrarYOrdenarSeries aplican filtros sin tildes y orden correcto`() {
        val files =
            listOf(
                DragonFileItem(index = 2, filename = "B.mkv"),
                DragonFileItem(index = 1, filename = "A.mkv"),
                DragonFileItem(index = 3, filename = "C.mkv"),
            )
        assertEquals(listOf(1, 2, 3), DragonUrlHelper.ordenarEpisodios(files, "index_asc").map { it.index })
        assertEquals(listOf(3, 2, 1), DragonUrlHelper.ordenarEpisodios(files, "index_desc").map { it.index })
        assertEquals(listOf("C.mkv", "B.mkv", "A.mkv"), DragonUrlHelper.ordenarEpisodios(files, "name_desc").map { it.filename })

        val s1 = DragonTorrentItem(md5 = "1", title = "Dragón Ball", category = "Anime", totalSize = 100L, updatedAt = 10.0)
        val s2 = DragonTorrentItem(md5 = "2", title = "Andor", category = "Series", totalSize = 500L, updatedAt = 50.0)
        val res =
            DragonUrlHelper.filtrarYOrdenarSeries(
                series = listOf(s1, s2),
                query = "dragon",
                categoria = null,
                orden = DragonSortMode.TITLE,
            )
        assertEquals(listOf("1"), res.map { it.md5 })
    }
}
