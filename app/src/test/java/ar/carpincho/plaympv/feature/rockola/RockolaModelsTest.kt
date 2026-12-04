/**
 * RockolaModelsTest.kt — Tests unitarios para La Rockola del Carpincho.
 *
 * Verifica deserialización de `/api/v1/library` y `state_update` WebSocket, armado de URLs
 * `/stream`, `/cover`, `/lrc` y `/ws`, puerto configurable (`17290` default y custom),
 * parser de letras `.lrc`/`.ass` y filtros/ordenamiento sin tildes.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.feature.rockola

import ar.carpincho.plaympv.core.media.ServidorConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RockolaModelsTest {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

    @Test
    fun `deserializa library y state_update de Rockola`() {
        val libRaw =
            """
            {
              "status": "ok",
              "default_sort": "time",
              "data": [
                {
                  "path": "/home/user/Music/Soda Stereo - De Musica Ligera.flac",
                  "display_title": "De Música Ligera",
                  "display_artist": "Soda Stereo",
                  "album": "Canción Animal",
                  "duration_str": "3:32",
                  "duration": 212.5,
                  "count": 14
                }
              ]
            }
            """.trimIndent()

        val lib = json.decodeFromString<RockolaLibraryResponse>(libRaw)
        assertEquals("ok", lib.status)
        assertEquals(1, lib.data.size)
        assertEquals("De Música Ligera", lib.data.first().tituloVisible)
        assertEquals("Soda Stereo", lib.data.first().artistaVisible)
        assertEquals(14, lib.data.first().count)

        val wsRaw =
            """
            {
              "type": "state_update",
              "current_track": "/home/user/Music/Soda Stereo - De Musica Ligera.flac",
              "paused": true,
              "queue": ["/home/user/Music/Otra.mp3"],
              "favorites": ["/home/user/Music/Soda Stereo - De Musica Ligera.flac"],
              "volume": 80,
              "server_muted": false,
              "dj_carpincho_enabled": true,
              "dj_mode": "favorites",
              "time_pos": 45.2,
              "duration": 212.5,
              "has_local_player": true
            }
            """.trimIndent()

        val remote = json.decodeFromString<RockolaRemoteState>(wsRaw)
        assertTrue(remote.paused)
        assertTrue(remote.djCarpinchoEnabled)
        assertTrue(remote.hasLocalPlayer)
        assertEquals(80, remote.volume)
        assertEquals(listOf("/home/user/Music/Otra.mp3"), remote.queue)
    }

    @Test
    fun `construirCandidatosRockola respeta 17290 default y puertos custom y construye urls`() {
        val s1 = ServidorConfig("1", "MediaPC", "media.local:17298", "192.168.1.99")
        val s2 = ServidorConfig("2", "Custom", "nas.local:17298", puertoRockola = 2729)
        assertEquals(17290, s1.puertoRockola)

        val candidatos = RockolaUrlHelper.construirCandidatosRockola(listOf(s1, s2), ultimoServidorId = "2")
        assertEquals(
            listOf(
                "Custom" to "http://nas.local:2729/",
                "MediaPC" to "http://media.local:17290/",
                "MediaPC" to "http://192.168.1.99:17290/",
            ),
            candidatos,
        )

        val apiBase = "http://media.local:17290/api/v1"
        val path = "/home/user/Music/Café Tacvba & Co.mp3"
        assertEquals(
            "http://media.local:17290/api/v1/stream?path=%2Fhome%2Fuser%2FMusic%2FCaf%C3%A9%20Tacvba%20%26%20Co.mp3",
            RockolaUrlHelper.construirUrlStream(apiBase, path),
        )
        assertEquals(
            "http://media.local:17290/api/v1/cover?path=%2Fhome%2Fuser%2FMusic%2FCaf%C3%A9%20Tacvba%20%26%20Co.mp3&size=512",
            RockolaUrlHelper.construirUrlCover(apiBase, path, 512),
        )
        assertEquals("ws://media.local:17290/ws", RockolaUrlHelper.construirUrlWs(apiBase))
    }

    @Test
    fun `RockolaLrcParser parsea lrc y ass y calcula indice activo`() {
        val lrc =
            """
            [ti:Test]
            [00:10.50]Primera línea
            [01:02.00][00:25.00]Estribillo
            """.trimIndent()
        val parsedLrc = RockolaLrcParser.parsear(lrc)
        assertEquals(3, parsedLrc.size)
        assertEquals(10.5, parsedLrc[0].startSec, 0.01)
        assertEquals("Primera línea", parsedLrc[0].text)
        assertEquals(25.0, parsedLrc[1].startSec, 0.01)
        assertEquals("Estribillo", parsedLrc[1].text)
        assertEquals(0, RockolaLrcParser.indiceActivo(parsedLrc, 12.0))
        assertEquals(1, RockolaLrcParser.indiceActivo(parsedLrc, 26.0))

        val ass =
            """
            [Script Info]
            Title: Karaoke
            [Events]
            Dialogue: 0,0:00:05.20,0:00:09.00,Default,,0,0,0,,{\k40}Hola {\k50}Carpincho
            """.trimIndent()
        val parsedAss = RockolaLrcParser.parsear(ass)
        assertEquals(1, parsedAss.size)
        assertEquals(5.2, parsedAss.first().startSec, 0.01)
        assertEquals("Hola Carpincho", parsedAss.first().text)
    }

    @Test
    fun `filtrarYOrdenar soporta busqueda sin tildes favoritos y los 4 sorts de la Rockola`() {
        val tracks =
            listOf(
                RockolaTrackItem(path = "/a.mp3", displayTitle = "Canción Única", displayArtist = "Banda B", moodScore = 0.2),
                RockolaTrackItem(path = "/b.mp3", displayTitle = "Alba", displayArtist = "Artista A", moodScore = 0.9),
            )
        val soloFav =
            RockolaUrlHelper.filtrarYOrdenar(
                tracks = tracks,
                query = "cancion",
                soloFavoritos = true,
                favoritos = setOf("/a.mp3"),
                orden = RockolaSortMode.ARTIST,
            )
        assertEquals(listOf("/a.mp3"), soloFav.map { it.path })

        val porMood =
            RockolaUrlHelper.filtrarYOrdenar(
                tracks = tracks,
                query = "",
                soloFavoritos = false,
                favoritos = emptySet(),
                orden = RockolaSortMode.MOOD,
            )
        assertEquals(listOf("/b.mp3", "/a.mp3"), porMood.map { it.path })
        assertEquals(RockolaSortMode.SHUFFLE, RockolaSortMode.fromApi("shuffle"))
        assertEquals(RockolaSortMode.TIME, RockolaSortMode.fromApi("desconocido"))
    }

    @Test
    fun `RockolaLocalPlayerUpdatePayload siempre serializa el campo type para el backend`() {
        val raw =
            ar.carpincho.plaympv.core.network.CarpinchoNetwork.json.encodeToString(
                RockolaLocalPlayerUpdatePayload.serializer(),
                RockolaLocalPlayerUpdatePayload(
                    type = "local_player_update",
                    timePos = 12.5,
                    duration = 229.0,
                    paused = false,
                    songEnded = true,
                ),
            )
        val obj = json.parseToJsonElement(raw).jsonObject
        assertEquals("local_player_update", obj["type"]?.toString()?.trim('"'))
        assertEquals("true", obj["song_ended"]?.toString())
        assertEquals("12.5", obj["time_pos"]?.toString())
    }

    @Test
    fun `merge conserva campos omitidos en diffs parciales de state_update y limpia cuando llegan null`() {
        val inicial =
            json.decodeFromString<RockolaRemoteState>(
                """
                {
                  "type": "state_update",
                  "current_track": "/music/tema.flac",
                  "paused": true,
                  "dj_carpincho_enabled": true,
                  "radio_mode_enabled": true,
                  "pause_after_path": "/music/tema.flac",
                  "favorites": ["/music/tema.flac"],
                  "time_pos": 15.0,
                  "duration": 200.0
                }
                """.trimIndent(),
            )

        val trasClaim =
            RockolaStateMerger.merge(
                previo = inicial,
                obj = json.parseToJsonElement("""{"type":"state_update","has_local_player":true}""").jsonObject,
            )
        assertEquals("/music/tema.flac", trasClaim.currentTrack)
        assertTrue(trasClaim.paused)
        assertTrue(trasClaim.djCarpinchoEnabled)
        assertTrue(trasClaim.radioModeEnabled)
        assertEquals("/music/tema.flac", trasClaim.pauseAfterPath)
        assertEquals(listOf("/music/tema.flac"), trasClaim.favorites)
        assertTrue(trasClaim.hasLocalPlayer)

        val trasSeek =
            RockolaStateMerger.merge(
                previo = trasClaim,
                obj = json.parseToJsonElement("""{"type":"state_update","time_pos":42.5}""").jsonObject,
            )
        assertEquals("/music/tema.flac", trasSeek.currentTrack)
        assertTrue(trasSeek.paused)
        assertEquals(42.5, trasSeek.timePos, 0.01)

        val trasStop =
            RockolaStateMerger.merge(
                previo = trasSeek,
                obj = json.parseToJsonElement("""{"type":"state_update","current_track":null,"paused":false}""").jsonObject,
            )
        assertNull(trasStop.currentTrack)
        assertEquals(false, trasStop.paused)
    }

    @Test
    fun `parsea silabas karaoke ass con kf ko k y preserva lineas ass planas`() {
        val assRaw =
            """
            [Script Info]
            Title: Karaoke Test
            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:10.00,0:00:14.00,Default,,0,0,0,,{\kf50}Ca{\ko30}min{\k40}o {\kf80}al {\K100}sol
            Dialogue: 0,0:00:15.00,0:00:18.00,Default,,0,0,0,,{\i1}Linea plana sin karaoke{\i0}
            """.trimIndent()

        val lineas = RockolaLrcParser.parsear(assRaw)
        assertEquals(2, lineas.size)

        val karaoke = lineas[0]
        assertEquals("Camino al sol", karaoke.text)
        assertEquals(10.0, karaoke.startSec, 0.01)
        assertEquals(14.0, karaoke.endSec ?: 0.0, 0.01)
        assertEquals(5, karaoke.syllables.size)
        assertEquals("Ca", karaoke.syllables[0].text)
        assertEquals(10.0, karaoke.syllables[0].startSec, 0.01)
        assertEquals(10.5, karaoke.syllables[0].endSec, 0.01)
        assertEquals("min", karaoke.syllables[1].text)
        assertEquals(10.5, karaoke.syllables[1].startSec, 0.01)
        assertEquals(10.8, karaoke.syllables[1].endSec, 0.01)
        assertEquals("o ", karaoke.syllables[2].text)
        assertEquals(10.8, karaoke.syllables[2].startSec, 0.01)
        assertEquals(11.2, karaoke.syllables[2].endSec, 0.01)
        assertEquals("sol", karaoke.syllables[4].text)
        assertEquals(12.0, karaoke.syllables[4].startSec, 0.01)
        assertEquals(13.0, karaoke.syllables[4].endSec, 0.01)

        val plana = lineas[1]
        assertEquals("Linea plana sin karaoke", plana.text)
        assertTrue(plana.syllables.isEmpty())
    }

    @Test
    fun `RockolaBackPolicy muestra barra arriba al apretar atras en Fogon y vuelve a Fogon desde Biblioteca o Cola`() {
        assertEquals(
            RockolaBackAction.CLOSE_SEARCH,
            RockolaBackPolicy.resolverAtras(
                mostrarBuscador = true,
                filtroQuery = "",
                modoFogon = false,
                mostrarCola = false,
                barraSuperiorVisible = true,
            ),
        )
        assertEquals(
            RockolaBackAction.RETURN_TO_FOGON,
            RockolaBackPolicy.resolverAtras(
                mostrarBuscador = false,
                filtroQuery = "",
                modoFogon = false,
                mostrarCola = false,
                barraSuperiorVisible = true,
            ),
        )
        assertEquals(
            RockolaBackAction.RETURN_TO_FOGON,
            RockolaBackPolicy.resolverAtras(
                mostrarBuscador = false,
                filtroQuery = "",
                modoFogon = true,
                mostrarCola = true,
                barraSuperiorVisible = true,
            ),
        )
        assertEquals(
            RockolaBackAction.SHOW_TOP_BAR,
            RockolaBackPolicy.resolverAtras(
                mostrarBuscador = false,
                filtroQuery = "",
                modoFogon = true,
                mostrarCola = false,
                barraSuperiorVisible = false,
            ),
        )
        assertEquals(
            RockolaBackAction.EXIT_ROCKOLA,
            RockolaBackPolicy.resolverAtras(
                mostrarBuscador = false,
                filtroQuery = "",
                modoFogon = true,
                mostrarCola = false,
                barraSuperiorVisible = true,
            ),
        )
    }

    @Test
    fun `debeOcultarBarraPorPerdidaFoco oculta barra en Fogon solo cuando ya tuvo foco y lo pierde`() {
        assertFalse(
            RockolaBackPolicy.debeOcultarBarraPorPerdidaFoco(
                enFogon = true,
                barraSuperiorVisible = true,
                barraTuvoFoco = false,
                barraTieneFoco = false,
            ),
        )
        assertFalse(
            RockolaBackPolicy.debeOcultarBarraPorPerdidaFoco(
                enFogon = true,
                barraSuperiorVisible = true,
                barraTuvoFoco = true,
                barraTieneFoco = true,
            ),
        )
        assertTrue(
            RockolaBackPolicy.debeOcultarBarraPorPerdidaFoco(
                enFogon = true,
                barraSuperiorVisible = true,
                barraTuvoFoco = true,
                barraTieneFoco = false,
            ),
        )
        assertFalse(
            RockolaBackPolicy.debeOcultarBarraPorPerdidaFoco(
                enFogon = false,
                barraSuperiorVisible = true,
                barraTuvoFoco = true,
                barraTieneFoco = false,
            ),
        )
    }
}
