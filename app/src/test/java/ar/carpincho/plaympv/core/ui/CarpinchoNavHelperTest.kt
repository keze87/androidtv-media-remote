/**
 * CarpinchoNavHelperTest.kt — Tests unitarios para metadatos de navegación y proporciones de ventana.
 *
 * Uso: ejecutar con `./gradlew testDebugUnitTest --tests "ar.carpincho.plaympv.core.ui.CarpinchoNavHelperTest"`.
 */
package ar.carpincho.plaympv.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CarpinchoNavHelperTest {
    @Test
    fun `descripcionServidor usa alias cuando existe o fallback generico`() {
        assertEquals("Cambiar servidor (Quincho TV)", CarpinchoNavHelper.descripcionServidor("Quincho TV"))
        assertEquals("Cambiar servidor", CarpinchoNavHelper.descripcionServidor("   "))
    }

    @Test
    fun `etiquetaSeccion devuelve nombres legibles para accesibilidad`() {
        assertEquals("Archivos", CarpinchoNavHelper.etiquetaSeccion(AppSection.FILES))
        assertEquals("Dr@gón", CarpinchoNavHelper.etiquetaSeccion(AppSection.DRAGON))
        assertEquals("Links", CarpinchoNavHelper.etiquetaSeccion(AppSection.LINKS))
        assertEquals("Rockola", CarpinchoNavHelper.etiquetaSeccion(AppSection.ROCKOLA))
    }

    @Test
    fun `mostrarControlesPlaybackEnBarra oculta toggles secundarios solo en ventanas muy angostas`() {
        assertTrue(CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(maxWidthDp = 1280f, reproduciblesCount = 5))
        assertFalse(CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(maxWidthDp = 420f, reproduciblesCount = 5))
        assertFalse(CarpinchoNavHelper.mostrarControlesPlaybackEnBarra(maxWidthDp = 1280f, reproduciblesCount = 1))
    }

    @Test
    fun `proporciones split-view son consistentes entre secciones`() {
        assertEquals(0.57f, CarpinchoNavHelper.SPLIT_LIST_WEIGHT, 0.001f)
        assertEquals(0.43f, CarpinchoNavHelper.SPLIT_HERO_WEIGHT, 0.001f)
    }

    @Test
    fun `usarCarruselHorizontal activa carrusel solo en pantallas angostas de telefono`() {
        assertTrue(CarpinchoNavHelper.usarCarruselHorizontal(maxWidthDp = 390f))
        assertTrue(CarpinchoNavHelper.usarCarruselHorizontal(maxWidthDp = 699f))
        assertFalse(CarpinchoNavHelper.usarCarruselHorizontal(maxWidthDp = 700f))
        assertFalse(CarpinchoNavHelper.usarCarruselHorizontal(maxWidthDp = 1280f))
    }

    @Test
    fun `anchoTarjetaCarruselDp deja asomar la tarjeta siguiente dentro de limites`() {
        assertEquals(240f, CarpinchoNavHelper.anchoTarjetaCarruselDp(maxWidthDp = 260f), 0.01f)
        assertEquals(312f, CarpinchoNavHelper.anchoTarjetaCarruselDp(maxWidthDp = 390f), 0.01f)
        assertEquals(340f, CarpinchoNavHelper.anchoTarjetaCarruselDp(maxWidthDp = 600f), 0.01f)
    }

    @Test
    fun `esAlturaCompacta detecta telefono en horizontal`() {
        assertTrue(CarpinchoNavHelper.esAlturaCompacta(maxHeightDp = 390f))
        assertFalse(CarpinchoNavHelper.esAlturaCompacta(maxHeightDp = 480f))
        assertFalse(CarpinchoNavHelper.esAlturaCompacta(maxHeightDp = 840f))
    }

    @Test
    fun `indiceVisibleDominante avanza cuando pasa la mitad de la tarjeta`() {
        assertEquals(0, CarpinchoNavHelper.indiceVisibleDominante(0, 50, 300, 10))
        assertEquals(1, CarpinchoNavHelper.indiceVisibleDominante(0, 160, 300, 10))
        assertEquals(9, CarpinchoNavHelper.indiceVisibleDominante(9, 200, 300, 10))
        assertEquals(-1, CarpinchoNavHelper.indiceVisibleDominante(0, 0, 300, 0))
    }

    @Test
    fun `columnasModoServicio usa 1 columna en pantallas angostas y grilla en anchas`() {
        assertEquals(1, CarpinchoNavHelper.columnasModoServicio(maxWidthDp = 390f, totalOpciones = 4))
        assertEquals(1, CarpinchoNavHelper.columnasModoServicio(maxWidthDp = 699f, totalOpciones = 3))
        assertEquals(2, CarpinchoNavHelper.columnasModoServicio(maxWidthDp = 700f, totalOpciones = 4))
        assertEquals(3, CarpinchoNavHelper.columnasModoServicio(maxWidthDp = 1280f, totalOpciones = 3))
    }

    @Test
    fun `usarFogonHorizontal activa fila compacta solo en altura reducida sin letras`() {
        assertTrue(CarpinchoNavHelper.usarFogonHorizontal(maxHeightDp = 390f, hayLetras = false))
        assertFalse(CarpinchoNavHelper.usarFogonHorizontal(maxHeightDp = 390f, hayLetras = true))
        assertFalse(CarpinchoNavHelper.usarFogonHorizontal(maxHeightDp = 720f, hayLetras = false))
    }

    @Test
    fun `tamanoCaratulaFogonDp agranda caratula en TV y adapta a altura compacta`() {
        assertEquals(280f, CarpinchoNavHelper.tamanoCaratulaFogonDp(esPantallaAncha = true, esAlturaCompacta = false, hayLetras = false), 0.01f)
        assertEquals(248f, CarpinchoNavHelper.tamanoCaratulaFogonDp(esPantallaAncha = true, esAlturaCompacta = false, hayLetras = true), 0.01f)
        assertEquals(220f, CarpinchoNavHelper.tamanoCaratulaFogonDp(esPantallaAncha = false, esAlturaCompacta = false, hayLetras = false), 0.01f)
        assertEquals(148f, CarpinchoNavHelper.tamanoCaratulaFogonDp(esPantallaAncha = true, esAlturaCompacta = true, hayLetras = false), 0.01f)
        assertEquals(116f, CarpinchoNavHelper.tamanoCaratulaFogonDp(esPantallaAncha = true, esAlturaCompacta = true, hayLetras = true), 0.01f)
    }

    @Test
    fun `permiteScrollInternoFogon evita verticalScroll anidado fuera de split con letras`() {
        assertTrue(CarpinchoNavHelper.permiteScrollInternoFogon(esPantallaAncha = true, hayLetras = true))
        assertFalse(CarpinchoNavHelper.permiteScrollInternoFogon(esPantallaAncha = true, hayLetras = false))
        assertFalse(CarpinchoNavHelper.permiteScrollInternoFogon(esPantallaAncha = false, hayLetras = true))
        assertFalse(CarpinchoNavHelper.permiteScrollInternoFogon(esPantallaAncha = false, hayLetras = false))
    }

    @Test
    fun `usarRockolaVistaDividida exige ancho y altura suficientes para evitar panel apretado`() {
        assertFalse(CarpinchoNavHelper.usarRockolaVistaDividida(maxWidthDp = 820f, maxHeightDp = 720f))
        assertFalse(CarpinchoNavHelper.usarRockolaVistaDividida(maxWidthDp = 1280f, maxHeightDp = 420f))
        assertTrue(CarpinchoNavHelper.usarRockolaVistaDividida(maxWidthDp = 900f, maxHeightDp = 480f))
        assertTrue(CarpinchoNavHelper.usarRockolaVistaDividida(maxWidthDp = 1280f, maxHeightDp = 720f))
    }

    @Test
    fun `tamanoCaratulaFogonAdaptativoDp achica caratula en TV 1080p cuando aparece chip de radio o falta altura`() {
        val sinLetrasSinChip =
            CarpinchoNavHelper.tamanoCaratulaFogonAdaptativoDp(
                esPantallaAncha = true,
                esAlturaCompacta = false,
                hayLetras = false,
                maxHeightDp = 486f,
                hayChipEstado = false,
            )
        assertTrue("Sin letras en 486dp debe achicarse bajo 280dp para no cortar botones", sinLetrasSinChip < 280f)
        assertTrue("Debe dejar al menos 232dp para controles", 486f - sinLetrasSinChip >= 232f)

        val conLetrasYChip =
            CarpinchoNavHelper.tamanoCaratulaFogonAdaptativoDp(
                esPantallaAncha = true,
                esAlturaCompacta = false,
                hayLetras = true,
                maxHeightDp = 486f,
                hayChipEstado = true,
            )
        assertTrue("Con chip En vivo · Radio en 486dp debe achicarse bajo 248dp", conLetrasYChip < 248f)
        assertTrue("Debe dejar al menos 264dp para chip + controles", 486f - conLetrasYChip >= 264f)

        val pantallaGrande =
            CarpinchoNavHelper.tamanoCaratulaFogonAdaptativoDp(
                esPantallaAncha = true,
                esAlturaCompacta = false,
                hayLetras = false,
                maxHeightDp = 720f,
                hayChipEstado = true,
            )
        assertEquals(280f, pantallaGrande, 0.01f)

        val fuenteGrande =
            CarpinchoNavHelper.tamanoCaratulaFogonAdaptativoDp(
                esPantallaAncha = true,
                esAlturaCompacta = false,
                hayLetras = true,
                maxHeightDp = 486f,
                hayChipEstado = true,
                fontScale = 1.4f,
            )
        assertTrue("Con fontScale 1.4f debe reducir aun mas la caratula", fuenteGrande < conLetrasYChip)
        assertTrue("Nunca baja del minimo legible", fuenteGrande >= CarpinchoNavHelper.MIN_COVER_FOGON_DP)
    }

    @Test
    fun `seccionesDisponibles oculta servicios ausentes y mantiene la seccion activa`() {
        assertEquals(
            listOf(AppSection.FILES, AppSection.ROCKOLA),
            CarpinchoNavHelper.seccionesDisponibles(
                seccionActiva = AppSection.FILES,
                seccionesHabilitadas = setOf(AppSection.FILES, AppSection.ROCKOLA),
            ),
        )
        assertEquals(
            listOf(AppSection.FILES, AppSection.LINKS),
            CarpinchoNavHelper.seccionesDisponibles(
                seccionActiva = AppSection.LINKS,
                seccionesHabilitadas = setOf(AppSection.FILES),
            ),
        )
        assertEquals(
            AppSection.entries,
            CarpinchoNavHelper.seccionesDisponibles(
                seccionActiva = AppSection.FILES,
                seccionesHabilitadas = AppSection.entries.toSet(),
            ),
        )
    }

    @Test
    fun `debeSeleccionarAntesDeReproducir selecciona primero en split solo para archivos no enfocados`() {
        assertTrue(
            CarpinchoNavHelper.debeSeleccionarAntesDeReproducir(
                esPantallaAncha = true,
                esCarpeta = false,
                itemUrl = "http://host/b.mkv",
                itemEnfocadoUrl = "http://host/a.mkv",
            ),
        )
        assertFalse(
            CarpinchoNavHelper.debeSeleccionarAntesDeReproducir(
                esPantallaAncha = true,
                esCarpeta = false,
                itemUrl = "http://host/a.mkv",
                itemEnfocadoUrl = "http://host/a.mkv",
            ),
        )
        assertFalse(
            CarpinchoNavHelper.debeSeleccionarAntesDeReproducir(
                esPantallaAncha = true,
                esCarpeta = true,
                itemUrl = "http://host/carpeta/",
                itemEnfocadoUrl = "http://host/a.mkv",
            ),
        )
        assertFalse(
            CarpinchoNavHelper.debeSeleccionarAntesDeReproducir(
                esPantallaAncha = false,
                esCarpeta = false,
                itemUrl = "http://host/b.mkv",
                itemEnfocadoUrl = "http://host/a.mkv",
            ),
        )
    }

    @Test
    fun `usarScrollControlesPlayer evita que la fila OSD se corte en anchos intermedios`() {
        assertTrue(CarpinchoNavHelper.usarScrollControlesPlayer(maxWidthDp = 700f))
        assertTrue(CarpinchoNavHelper.usarScrollControlesPlayer(maxWidthDp = 959f))
        assertFalse(CarpinchoNavHelper.usarScrollControlesPlayer(maxWidthDp = 960f))
        assertFalse(CarpinchoNavHelper.usarScrollControlesPlayer(maxWidthDp = 1280f))
    }

}
