/**
 * PlayerSharedLogicTest.kt — Tests unitarios para parseo de cola y manejo de teclas del reproductor.
 *
 * Cubre `PlayerQueueParser` (cola múltiple, fallback unitario y clamp de índice guardado)
 * y `PlayerKeyHandler` (teclas multimedia, D-Pad con OSD oculto/visible y bloqueo por modales).
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.player

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSharedLogicTest {
    @Test
    fun `parsearCola arma lista valida y respeta savedIndex sobre intentIndex`() {
        val res =
            PlayerQueueParser.parsearCola(
                fallbackUrl = "http://host/fallback.mkv",
                fallbackCleanUrl = "http://host/fallback.mkv",
                fallbackTitle = "Fallback",
                queuePlayUrls = listOf("http://u:p@host/1.mkv", "http://u:p@host/2.mkv", "http://u:p@host/3.mkv"),
                queueCleanUrls = listOf("http://host/1.mkv", "http://host/2.mkv"),
                queueNames = listOf("Ep 1", "Ep 2", "Ep 3"),
                savedIndex = 2,
                intentIndex = 0,
            )

        assertEquals(3, res.items.size)
        assertEquals(2, res.startIndex)
        assertEquals("http://u:p@host/3.mkv", res.items[2].cleanUrl)
        assertEquals("Ep 2", res.items[1].nombre)
    }

    @Test
    fun `parsearCola hace fallback a item unico cuando la cola esta vacia o inconsistente`() {
        val vacia =
            PlayerQueueParser.parsearCola(
                fallbackUrl = "http://u:p@host/unica.mkv",
                fallbackCleanUrl = "http://host/unica.mkv",
                fallbackTitle = "Única",
                queuePlayUrls = emptyList(),
                queueCleanUrls = emptyList(),
                queueNames = emptyList(),
                savedIndex = -1,
                intentIndex = 5,
            )
        assertEquals(1, vacia.items.size)
        assertEquals(0, vacia.startIndex)
        assertEquals("http://host/unica.mkv", vacia.items.single().cleanUrl)

        val despareja =
            PlayerQueueParser.parsearCola(
                fallbackUrl = "http://host/unica.mkv",
                fallbackCleanUrl = "http://host/unica.mkv",
                fallbackTitle = "Única",
                queuePlayUrls = listOf("a", "b"),
                queueCleanUrls = listOf("a", "b"),
                queueNames = listOf("Solo uno"),
                savedIndex = -1,
                intentIndex = 0,
            )
        assertEquals(1, despareja.items.size)
    }

    @Test
    fun `PlayerKeyHandler resuelve teclas media, D-Pad y bloqueo con modales`() {
        // Con modal abierto, no intercepta teclas
        assertNull(
            PlayerKeyHandler.resolverAccion(
                keyCode = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                osdVisible = true,
                modalAbierto = true,
                salirFocused = false,
            ),
        )

        // Teclas multimedia siempre activas sin modal
        assertEquals(
            PlayerKeyAction.TOGGLE_PAUSE,
            PlayerKeyHandler.resolverAccion(
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                osdVisible = true,
                modalAbierto = false,
                salirFocused = false,
            ),
        )
        assertEquals(
            PlayerKeyAction.SEEK_FORWARD,
            PlayerKeyHandler.resolverAccion(
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                osdVisible = false,
                modalAbierto = false,
                salirFocused = false,
            ),
        )
        assertEquals(
            PlayerKeyAction.SEEK_REWIND,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_MEDIA_REWIND, osdVisible = true, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.NEXT,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_MEDIA_NEXT, osdVisible = false, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.PREVIOUS,
            PlayerKeyHandler.resolverAccion(
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                osdVisible = false,
                modalAbierto = false,
                salirFocused = false,
            ),
        )

        // Con OSD oculto: D-Pad controla reproducción o muestra OSD
        assertEquals(
            PlayerKeyAction.TOGGLE_PAUSE,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_CENTER, osdVisible = false, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.SHOW_OSD_WITH_SEEK_FOCUS,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_LEFT, osdVisible = false, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.SHOW_OSD_WITH_SEEK_FOCUS,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_RIGHT, osdVisible = false, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.SHOW_OSD,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_UP, osdVisible = false, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.SHOW_OSD,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_DOWN, osdVisible = false, modalAbierto = false, salirFocused = false),
        )

        // Con OSD visible: D-Pad navega normal salvo DPAD_UP en botón Salir que oculta el OSD
        assertNull(
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_LEFT, osdVisible = true, modalAbierto = false, salirFocused = false),
        )
        assertNull(
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_RIGHT, osdVisible = true, modalAbierto = false, salirFocused = false),
        )
        assertEquals(
            PlayerKeyAction.HIDE_OSD,
            PlayerKeyHandler.resolverAccion(KeyEvent.KEYCODE_DPAD_UP, osdVisible = true, modalAbierto = false, salirFocused = true),
        )
    }

    @Test
    fun `MpvChapterHelper parsea capitulos validos y descarta tiempos invalidos`() {
        val capitulos =
            MpvChapterHelper.parsearEntradas(
                listOf(
                    mapOf("time" to 0.0, "title" to "  Introducción  "),
                    mapOf("time" to 75.9, "title" to "  "),
                    mapOf("title" to "Sin tiempo"),
                    mapOf("time" to -1.0, "title" to "Negativo"),
                    mapOf("time" to Double.NaN, "title" to "No finito"),
                    mapOf("time" to 125.0, "title" to "Final"),
                ),
            )

        assertEquals(3, capitulos.size)
        assertEquals(MpvChapter(index = 0, title = "Introducción", timeSeconds = 0.0), capitulos[0])
        assertEquals(MpvChapter(index = 1, title = "Capítulo 2", timeSeconds = 75.9), capitulos[1])
        assertEquals(MpvChapter(index = 5, title = "Final", timeSeconds = 125.0), capitulos[2])
    }

    @Test
    fun `MpvChapterHelper formatea tiempos cortos y con horas sin perder el cero inicial`() {
        assertEquals("0:00", MpvChapterHelper.formatearTiempo(0.0))
        assertEquals("1:05", MpvChapterHelper.formatearTiempo(65.9))
        assertEquals("1:02:03", MpvChapterHelper.formatearTiempo(3723.0))
        assertEquals("0:00", MpvChapterHelper.formatearTiempo(Double.NaN))
    }

    @Test
    fun `PlayerOsdTouchPolicy alterna OSD al tocar video salvo con modal abierto`() {
        assertTrue(PlayerOsdTouchPolicy.alTocarVideo(osdVisible = false, modalAbierto = false))
        assertFalse(PlayerOsdTouchPolicy.alTocarVideo(osdVisible = true, modalAbierto = false))
        assertFalse(PlayerOsdTouchPolicy.alTocarVideo(osdVisible = false, modalAbierto = true))
        assertTrue(PlayerOsdTouchPolicy.alTocarVideo(osdVisible = true, modalAbierto = true))
    }
}
