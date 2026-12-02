/**
 * MediaClassifierTest.kt — Tests para clasificación multimedia, filtrado y formateo de datos.
 *
 * Verifica que las extensiones de video, audio e imagen, el filtrado de ocultos y el ordenamiento
 * de carpetas coincidan exactamente con `mpv.py`.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest`.
 */
package ar.carpincho.plaympv.core.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaClassifierTest {
    @Test
    fun `clasificarExtension reconoce todas las extensiones multimedia y descarta el resto`() {
        val videos = listOf("mp4", "mkv", "avi", "mov", "flv", "wmv", "webm", "ts", "m4v", "mpg", "mpeg", "vob", "ogv")
        videos.forEach { ext ->
            assertEquals("Fallo video .$ext", MediaKind.VIDEO, MediaClassifier.clasificarArchivo("pelicula.$ext"))
        }

        val audios = listOf("mp3", "aac", "m4a", "ogg", "opus", "flac", "wav", "alac", "wma", "ape", "wv", "tta")
        audios.forEach { ext ->
            assertEquals("Fallo audio .$ext", MediaKind.AUDIO, MediaClassifier.clasificarArchivo("tema.$ext"))
        }

        val imagenes = listOf("jpg", "jpeg", "png", "bmp", "gif")
        imagenes.forEach { ext ->
            assertEquals("Fallo imagen .$ext", MediaKind.IMAGE, MediaClassifier.clasificarArchivo("foto.$ext"))
        }

        assertEquals(MediaKind.VIDEO, MediaClassifier.clasificarArchivo("CAPITULO.MKV"))
        assertNull(MediaClassifier.clasificarArchivo("notas.txt"))
        assertNull(MediaClassifier.clasificarArchivo("subtitulos.srt"))
        assertNull(MediaClassifier.clasificarArchivo("sin_extension"))
    }

    @Test
    fun `formatearTamano convierte bytes a unidades legibles`() {
        assertEquals("-", MediaClassifier.formatearTamano(null))
        assertEquals("512.00 B", MediaClassifier.formatearTamano(512L))
        assertEquals("1.50 KB", MediaClassifier.formatearTamano(1536L))
        assertEquals("10.00 MB", MediaClassifier.formatearTamano(10L * 1024L * 1024L))
        assertEquals("2.00 GB", MediaClassifier.formatearTamano(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun `formatearFecha maneja nulos y timestamps validos`() {
        assertEquals("-", MediaClassifier.formatearFecha(null))
        val fecha = MediaClassifier.formatearFecha(1700000000000L)
        // Verificamos formato AAAA-MM-DD HH:MM independientemente de la zona horaria del runner
        assertEquals(16, fecha.length)
        assertEquals('-', fecha[4])
        assertEquals('-', fecha[7])
        assertEquals(' ', fecha[10])
        assertEquals(':', fecha[13])
    }

    @Test
    fun `construirItems separa carpetas ordenadas alfabeticamente y filtra ocultos y no multimedia`() {
        val paths =
            listOf(
                DufsPathItem(name = "Zelda", pathType = "Dir", size = 3, mtime = 1000L),
                DufsPathItem(name = "anime", pathType = "SymlinkDir", size = 12, mtime = 2000L),
                DufsPathItem(name = ".oculto", pathType = "Dir", size = 1, mtime = 3000L),
                DufsPathItem(name = "readme.md", pathType = "File", size = 100L, mtime = 4000L),
                DufsPathItem(name = ".secreto.mp4", pathType = "File", size = 5000L, mtime = 5000L),
                DufsPathItem(name = "capitulo 01.mkv", pathType = "File", size = 1048576L, mtime = 6000L),
                DufsPathItem(name = "cumbia.mp3", pathType = "File", size = 2048L, mtime = 7000L),
            )

        val visibles =
            MediaClassifier.construirItems(
                urlActual = "http://192.168.1.99:17298/",
                paths = paths,
                mostrarOcultos = false,
            )

        assertEquals(4, visibles.size)
        // Carpetas primero, ordenadas por nombre case-insensitive
        assertEquals("anime", visibles[0].nombre)
        assertEquals(MediaKind.DIRECTORY, visibles[0].tipo)
        assertEquals("Zelda", visibles[1].nombre)
        assertEquals(MediaKind.DIRECTORY, visibles[1].tipo)
        // Archivos multimedia después (readme.md y .secreto.mp4 filtrados)
        assertEquals("capitulo 01.mkv", visibles[2].nombre)
        assertEquals(MediaKind.VIDEO, visibles[2].tipo)
        assertEquals("http://192.168.1.99:17298/capitulo%2001.mkv", visibles[2].url)
        assertEquals("cumbia.mp3", visibles[3].nombre)
        assertEquals(MediaKind.AUDIO, visibles[3].tipo)

        val conOcultos =
            MediaClassifier.construirItems(
                urlActual = "http://192.168.1.99:17298/",
                paths = paths,
                mostrarOcultos = true,
            )
        assertEquals(6, conOcultos.size)
        assertEquals(".oculto", conOcultos[0].nombre)
    }

    @Test
    fun `esSubtituloExterno y buscarSubtitulosParaVideo detectan srt lrc ass vtt`() {
        val exts = listOf("srt", "lrc", "ass", "ssa", "vtt", "sub", "smi")
        exts.forEach { ext ->
            org.junit.Assert.assertTrue("Fallo .$ext", MediaClassifier.esSubtituloExterno("video.$ext"))
        }
        org.junit.Assert.assertFalse(MediaClassifier.esSubtituloExterno("video.mkv"))

        val paths =
            listOf(
                DufsPathItem("ep01.mkv", "File", 1000L, 100L),
                DufsPathItem("ep01.es.srt", "File", 200L, 100L),
                DufsPathItem("ep01.ass", "File", 300L, 100L),
                DufsPathItem("letra.lrc", "File", 100L, 100L),
                DufsPathItem("otro.vtt", "File", 150L, 100L),
            )
        val subs =
            MediaClassifier.buscarSubtitulosParaVideo(
                nombreVideo = "ep01.mkv",
                urlActual = "http://192.168.1.99:17298/Anime/",
                paths = paths,
            )
        assertEquals(4, subs.size)
        // Los que coinciden con el nombre base van primero y marcados para auto-carga
        assertEquals("ep01.es.srt", subs[0].nombre)
        assertEquals(true, subs[0].coincideNombre)
        assertEquals("ep01.ass", subs[1].nombre)
        assertEquals(true, subs[1].coincideNombre)
        assertEquals(false, subs[2].coincideNombre)
    }

    @Test
    fun `clasifica formatos nuevos rechaza dotfiles puros metadatos negativos y evita falsos positivos en subtitulos`() {
        assertEquals(MediaKind.VIDEO, MediaClassifier.clasificarArchivo("pelicula.m2ts"))
        assertEquals(MediaKind.AUDIO, MediaClassifier.clasificarArchivo("pista.mka"))
        assertEquals(MediaKind.IMAGE, MediaClassifier.clasificarArchivo("portada.webp"))
        assertEquals(MediaKind.IMAGE, MediaClassifier.clasificarArchivo("foto.HEIC"))
        org.junit.Assert.assertFalse(MediaClassifier.esSubtituloExterno("sub.ttml"))

        assertNull(MediaClassifier.clasificarArchivo(".mp4"))
        assertEquals(MediaKind.VIDEO, MediaClassifier.clasificarArchivo(".secreto.mp4"))

        assertEquals("-", MediaClassifier.formatearTamano(-10L))
        assertEquals("-", MediaClassifier.formatearFecha(-1L))
        assertEquals("-", MediaClassifier.formatearFecha(0L))

        val paths =
            listOf(
                DufsPathItem("ep01.mkv", "File", 1000L, 100L),
                DufsPathItem("ep010.srt", "File", 200L, 100L),
                DufsPathItem("ep01_lat.srt", "File", 200L, 100L),
                DufsPathItem("ep01-spa.vtt", "File", 200L, 100L),
            )
        val subs = MediaClassifier.buscarSubtitulosParaVideo("ep01.mkv", "http://host:17298/", paths)
        assertEquals(true, subs.first { it.nombre == "ep01_lat.srt" }.coincideNombre)
        assertEquals(true, subs.first { it.nombre == "ep01-spa.vtt" }.coincideNombre)
        assertEquals(false, subs.first { it.nombre == "ep010.srt" }.coincideNombre)
    }
}
