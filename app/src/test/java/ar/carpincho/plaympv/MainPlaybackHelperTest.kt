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
}
