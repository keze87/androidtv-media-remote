package ar.carpincho.plaympv

import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlayerEngine
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.feature.links.LinkItem
import ar.carpincho.plaympv.feature.links.LinkProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainPlaybackHelperTest {
    @Test
    fun `debePedirReanudacionArchivo respeta motor externo y progreso reanudable`() {
        val progReanudable = VideoProgress(posSeg = 40L, durSeg = 200L)
        assertTrue(MainPlaybackHelper.debePedirReanudacionArchivo(progReanudable, PlayerSettings(playerEngine = PlayerEngine.LIBMPV)))
        assertFalse(MainPlaybackHelper.debePedirReanudacionArchivo(progReanudable, PlayerSettings(playerEngine = PlayerEngine.EXTERNAL)))
        assertFalse(MainPlaybackHelper.debePedirReanudacionArchivo(null, PlayerSettings()))
    }

    @Test
    fun `debePedirReanudacionLink solo pide para YouTube no completado y sin shuffle forzado`() {
        val ytLink = LinkItem(id = 1, url = "https://youtu.be/abc", isYouTube = true, youtubeId = "abc")
        val prog = LinkProgress(currentSec = 25.0, durationSec = 120.0, completed = false)
        assertTrue(MainPlaybackHelper.debePedirReanudacionLink(ytLink, prog, forzarShuffle = false))
        assertFalse(MainPlaybackHelper.debePedirReanudacionLink(ytLink, prog, forzarShuffle = true))
        assertFalse(MainPlaybackHelper.debePedirReanudacionLink(ytLink, prog.copy(completed = true), forzarShuffle = false))
        assertFalse(
            MainPlaybackHelper.debePedirReanudacionLink(
                ytLink.copy(isYouTube = false),
                prog,
                forzarShuffle = false,
            ),
        )
    }

    @Test
    fun `resolverMotorParaBrowserItem fuerza libmpv para imagenes salvo motor externo`() {
        assertEquals(
            PlayerEngine.LIBMPV,
            MainPlaybackHelper.resolverMotorParaBrowserItem(
                MediaKind.IMAGE,
                PlayerSettings(playerEngine = PlayerEngine.EXOPLAYER),
                null,
            ),
        )
        assertEquals(
            PlayerEngine.EXTERNAL,
            MainPlaybackHelper.resolverMotorParaBrowserItem(
                MediaKind.IMAGE,
                PlayerSettings(playerEngine = PlayerEngine.EXTERNAL),
                null,
            ),
        )
        assertEquals(
            PlayerEngine.EXOPLAYER,
            MainPlaybackHelper.resolverMotorParaBrowserItem(
                MediaKind.VIDEO,
                PlayerSettings(playerEngine = PlayerEngine.LIBMPV),
                PlayerEngine.EXOPLAYER,
            ),
        )
    }

    @Test
    fun `debeAbrirYouTubeEnAppExterna solo activa en Android comun con opcion por defecto`() {
        val ytLink = LinkItem(id = 1, url = "https://youtu.be/abc", isYouTube = true, youtubeId = "abc")
        val webLink = LinkItem(id = 2, url = "https://example.com/video.mp4", isYouTube = false)
        val settingsDefault = PlayerSettings()
        assertTrue(settingsDefault.openYouTubeInApp)
        assertTrue(settingsDefault.openYouTubeInMobileWeb)

        assertTrue(MainPlaybackHelper.debeAbrirYouTubeEnAppExterna(ytLink, settingsDefault, esAndroidTv = false))
        assertFalse(MainPlaybackHelper.debeAbrirYouTubeEnAppExterna(ytLink, settingsDefault.copy(openYouTubeInApp = false), esAndroidTv = false))
        assertFalse(MainPlaybackHelper.debeAbrirYouTubeEnAppExterna(ytLink, settingsDefault, esAndroidTv = true))
        assertFalse(MainPlaybackHelper.debeAbrirYouTubeEnAppExterna(webLink, settingsDefault, esAndroidTv = false))
    }

    @Test
    fun `debePedirReanudacionLink omite dialogo si abre en app externa de YouTube`() {
        val ytLink = LinkItem(id = 1, url = "https://youtu.be/abc", isYouTube = true, youtubeId = "abc")
        val prog = LinkProgress(currentSec = 25.0, durationSec = 120.0, completed = false)
        assertFalse(
            MainPlaybackHelper.debePedirReanudacionLink(
                link = ytLink,
                progreso = prog,
                forzarShuffle = false,
                abrirYouTubeEnApp = true,
            ),
        )
    }

    @Test
    fun `urlParaAppYouTube usa url del link o reconstruye desde id`() {
        val conUrl = LinkItem(id = 1, url = "https://youtu.be/abc", isYouTube = true, youtubeId = "abc")
        val sinUrlVideo = LinkItem(id = 2, url = "", isYouTube = true, youtubeId = "xyz")
        val sinUrlPlaylist = LinkItem(id = 3, url = " ", isYouTube = true, playlistId = "PL123")
        assertEquals("https://youtu.be/abc", MainPlaybackHelper.urlParaAppYouTube(conUrl))
        assertEquals("https://www.youtube.com/watch?v=xyz", MainPlaybackHelper.urlParaAppYouTube(sinUrlVideo))
        assertEquals("https://www.youtube.com/playlist?list=PL123", MainPlaybackHelper.urlParaAppYouTube(sinUrlPlaylist))
    }

    @Test
    fun `debeMantenerPantallaEncendidaRockola solo activa con Rockola local reproduciendo`() {
        assertTrue(
            MainPlaybackHelper.debeMantenerPantallaEncendidaRockola(
                enTabRockola = true,
                esLocalPlayer = true,
                paused = false,
                tieneAudioActivo = true,
            ),
        )
        assertFalse(
            MainPlaybackHelper.debeMantenerPantallaEncendidaRockola(
                enTabRockola = true,
                esLocalPlayer = true,
                paused = true,
                tieneAudioActivo = true,
            ),
        )
        assertFalse(
            MainPlaybackHelper.debeMantenerPantallaEncendidaRockola(
                enTabRockola = true,
                esLocalPlayer = false,
                paused = false,
                tieneAudioActivo = true,
            ),
        )
        assertFalse(
            MainPlaybackHelper.debeMantenerPantallaEncendidaRockola(
                enTabRockola = false,
                esLocalPlayer = true,
                paused = false,
                tieneAudioActivo = true,
            ),
        )
        assertFalse(
            MainPlaybackHelper.debeMantenerPantallaEncendidaRockola(
                enTabRockola = true,
                esLocalPlayer = true,
                paused = false,
                tieneAudioActivo = false,
            ),
        )
    }
}
