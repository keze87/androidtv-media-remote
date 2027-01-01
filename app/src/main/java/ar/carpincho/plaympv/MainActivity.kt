/**
 * MainActivity.kt — Actividad principal de El Quincho del Carpincho para Android TV y pantallas táctiles.
 *
 * Conecta la pestaña de archivos Dufs (`BrowserViewModel` + `ServerSelectScreen`/`BrowserScreen`),
 * la pestaña separada de Los Links del Carpincho (`LinksViewModel` + `LinksScreen`), los
 * reproductores locales (`MpvLauncher`) y el visor embed de YouTube con cookies (`YouTubeEmbedActivity`).
 *
 * Uso: punto de entrada declarado en `AndroidManifest.xml` (`LAUNCHER` y `LEANBACK_LAUNCHER`).
 */
package ar.carpincho.plaympv

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.session.MediaSession
import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import ar.carpincho.plaympv.core.ui.CarpinchoWindowHelper
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlayerEngine
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.feature.archivos.BrowserScreen
import ar.carpincho.plaympv.feature.archivos.BrowserViewModel
import ar.carpincho.plaympv.feature.archivos.ScreenMode
import ar.carpincho.plaympv.feature.archivos.ServerModeChoiceScreen
import ar.carpincho.plaympv.feature.archivos.ServerSelectScreen
import ar.carpincho.plaympv.feature.dragon.DragonFileItem
import ar.carpincho.plaympv.feature.dragon.DragonScreen
import ar.carpincho.plaympv.feature.dragon.DragonTorrentItem
import ar.carpincho.plaympv.feature.dragon.DragonTrackPreferenceHelper
import ar.carpincho.plaympv.feature.dragon.DragonViewModel
import ar.carpincho.plaympv.feature.links.LinkItem
import ar.carpincho.plaympv.feature.links.LinksScreen
import ar.carpincho.plaympv.feature.links.LinksViewModel
import ar.carpincho.plaympv.feature.rockola.RockolaScreen
import ar.carpincho.plaympv.feature.rockola.RockolaViewModel
import ar.carpincho.plaympv.feature.youtube.YouTubeAuthActivity
import ar.carpincho.plaympv.player.MpvLauncher
import ar.carpincho.plaympv.player.PlaybackResultContract
import ar.carpincho.plaympv.player.PlayerMediaSessionHelper
import kotlinx.coroutines.launch

internal enum class AppTab {
    DUFS,
    DRAGON,
    LINKS,
    ROCKOLA,
}

class MainActivity : ComponentActivity() {
    private lateinit var viewModelRef: BrowserViewModel
    private lateinit var dragonViewModelRef: DragonViewModel
    private lateinit var linksViewModelRef: LinksViewModel
    private lateinit var rockolaViewModelRef: RockolaViewModel
    private var reproduccionDesdeDragon = false
    private var tabActivaParaLifecycle: AppTab = AppTab.DUFS
    private var rockolaMediaSession: MediaSession? = null
    private val appContainer by lazy { (application as CarpinchoApplication).appContainer }
    private val thumbnailManager by lazy { appContainer.thumbnailManager }
    private val mediaInspector by lazy { appContainer.mediaInspector }

    private val mpvActivityLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            val parsed = MainPlaybackHelper.extraerResultadoReproduccion(result.data, reproduccionDesdeDragon)
            reproduccionDesdeDragon = false
            if (parsed.desdeDragon) {
                if (::dragonViewModelRef.isInitialized) {
                    dragonViewModelRef.alVolverDeReproductor(
                        posSeg = parsed.posSeg,
                        durSeg = parsed.durSeg,
                        errorMensaje = parsed.error,
                        audioTrackKey = parsed.audioTrackKey,
                        subTrackKey = parsed.subTrackKey,
                    )
                }
            } else if (::viewModelRef.isInitialized) {
                viewModelRef.alVolverDeReproductor(
                    posSeg = parsed.posSeg,
                    durSeg = parsed.durSeg,
                    errorMensaje = parsed.error,
                    playedUrl = parsed.playedUrl,
                    audioTrackKey = parsed.audioTrackKey,
                    subTrackKey = parsed.subTrackKey,
                )
            }
        }

    private val ytActivityLauncher =
        registerForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            if (::linksViewModelRef.isInitialized) {
                val parsed = MainPlaybackHelper.extraerResultadoYouTube(result.data)
                linksViewModelRef.alVolverDeEmbed(
                    posSeg = parsed.posSeg,
                    durSeg = parsed.durSeg,
                    errorMensaje = parsed.error,
                    playedLinkId = parsed.playedLinkId,
                    completado = parsed.completado,
                )
            }
        }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            CarpinchoWindowHelper.ocultarBarrasSistema(window)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("state_reproduccion_desde_dragon", reproduccionDesdeDragon)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CarpinchoWindowHelper.configurarPantallaCompletaInmersiva(window)
        reproduccionDesdeDragon = savedInstanceState?.getBoolean("state_reproduccion_desde_dragon", false) ?: false

        val factory = appContainer.viewModelFactory()
        viewModelRef = ViewModelProvider(this, factory)[BrowserViewModel::class.java]
        dragonViewModelRef = ViewModelProvider(this, factory)[DragonViewModel::class.java]
        linksViewModelRef = ViewModelProvider(this, factory)[LinksViewModel::class.java]
        rockolaViewModelRef = ViewModelProvider(this, factory)[RockolaViewModel::class.java]

        setContent {
            CarpinchoTheme {
                val vm = viewModelRef
                val dragonVm = dragonViewModelRef
                val linksVm = linksViewModelRef
                val rockolaVm = rockolaViewModelRef
                val uiState by vm.uiState.collectAsState()
                val dragonUiState by dragonVm.uiState.collectAsState()
                val linksUiState by linksVm.uiState.collectAsState()
                val rockolaUiState by rockolaVm.uiState.collectAsState()
                val scope = rememberCoroutineScope()
                val esAndroidTv = remember { MainPlaybackHelper.esAndroidTv(this@MainActivity) }

                val modalState = rememberMainModalState()

                LaunchedEffect(modalState.tabActiva) {
                    tabActivaParaLifecycle = modalState.tabActiva
                }

                DisposableEffect(modalState.tabActiva, rockolaUiState.esLocalPlayer) {
                    val activo = modalState.tabActiva == AppTab.ROCKOLA && rockolaUiState.esLocalPlayer
                    if (activo) {
                        rockolaMediaSession =
                            PlayerMediaSessionHelper.crear(
                                context = this@MainActivity,
                                tag = "CarpinchoRockola",
                                onPlay = { rockolaVm.setPausa(false) },
                                onPause = { rockolaVm.setPausa(true) },
                                onFastForward = { rockolaVm.adelantarORetroceder(10.0) },
                                onRewind = { rockolaVm.adelantarORetroceder(-10.0) },
                                onStop = { rockolaVm.setPausa(true) },
                                onSkipToNext = { rockolaVm.siguiente() },
                                onSkipToPrevious = { rockolaVm.anterior() },
                            )
                    }
                    onDispose {
                        PlayerMediaSessionHelper.liberar(rockolaMediaSession)
                        rockolaMediaSession = null
                    }
                }

                val rockolaPosSegEntero = rockolaUiState.posicionActualSeg.toLong()
                LaunchedEffect(rockolaUiState.remoteState.paused, rockolaPosSegEntero) {
                    PlayerMediaSessionHelper.actualizarEstado(
                        session = rockolaMediaSession,
                        enPausa = rockolaUiState.remoteState.paused,
                        posSeg = rockolaPosSegEntero,
                    )
                }

                val tieneAudioRockolaActivo =
                    rockolaUiState.remoteState.currentTrack != null ||
                        rockolaUiState.remoteState.isPlayingRadioAnnouncement ||
                        rockolaUiState.remoteState.isSynthesizingRadio
                val mantenerPantallaRockola =
                    MainPlaybackHelper.debeMantenerPantallaEncendidaRockola(
                        enTabRockola = modalState.tabActiva == AppTab.ROCKOLA,
                        esLocalPlayer = rockolaUiState.esLocalPlayer,
                        paused = rockolaUiState.remoteState.paused,
                        tieneAudioActivo = tieneAudioRockolaActivo,
                    )
                DisposableEffect(mantenerPantallaRockola) {
                    CarpinchoWindowHelper.actualizarMantenerPantallaEncendida(window, mantenerPantallaRockola)
                    onDispose {
                        CarpinchoWindowHelper.actualizarMantenerPantallaEncendida(window, false)
                    }
                }

                LaunchedEffect(Unit) {
                    vm.conectarUltimoServidorSiCorresponde()
                }

                val abrirPestanaLinks: () -> Unit = {
                    if (modalState.tabActiva == AppTab.ROCKOLA) rockolaVm.desconectarLocalPlayer()
                    if (modalState.tabActiva == AppTab.DRAGON) dragonVm.pausarPolling()
                    modalState.tabActiva = AppTab.LINKS
                    val apiBase = uiState.linksApiBaseDisponible
                    val alias = uiState.serverAliasConectado
                    if (!apiBase.isNullOrBlank()) {
                        linksVm.conectarEnServidor(apiBase, alias)
                    } else {
                        linksVm.conectarAutomaticamente(uiState.servidores, uiState.ultimoServidorId)
                    }
                }

                val abrirPestanaDragon: () -> Unit = {
                    if (modalState.tabActiva == AppTab.ROCKOLA) rockolaVm.desconectarLocalPlayer()
                    modalState.tabActiva = AppTab.DRAGON
                    val apiBase = uiState.dragonApiBaseDisponible
                    val alias = uiState.serverAliasConectado
                    if (!apiBase.isNullOrBlank()) {
                        dragonVm.conectarEnServidor(apiBase, alias)
                    } else {
                        dragonVm.conectarAutomaticamente(uiState.servidores, uiState.ultimoServidorId)
                    }
                }

                val abrirPestanaRockola: () -> Unit = {
                    if (modalState.tabActiva == AppTab.DRAGON) dragonVm.pausarPolling()
                    modalState.tabActiva = AppTab.ROCKOLA
                    val apiBase = uiState.rockolaApiBaseDisponible
                    val alias = uiState.serverAliasConectado
                    if (!apiBase.isNullOrBlank()) {
                        rockolaVm.conectarEnServidor(apiBase, alias)
                    } else {
                        rockolaVm.conectarAutomaticamente(uiState.servidores, uiState.ultimoServidorId)
                    }
                }

                val lanzarIntentMedia: (Intent?, Boolean, () -> Unit, () -> Unit) -> Unit = { intent, esDragon, alIniciar, alFallar ->
                    if (intent == null) {
                        Toast
                            .makeText(
                                this@MainActivity,
                                "No encontré un reproductor externo compatible en el dispositivo.",
                                Toast.LENGTH_LONG,
                            ).show()
                    } else {
                        try {
                            reproduccionDesdeDragon = esDragon
                            intent.putExtra(PlaybackResultContract.EXTRA_ORIGIN, if (esDragon) "dragon" else "dufs")
                            alIniciar()
                            mpvActivityLauncher.launch(intent)
                        } catch (_: ActivityNotFoundException) {
                            reproduccionDesdeDragon = false
                            alFallar()
                            Toast
                                .makeText(
                                    this@MainActivity,
                                    "No se pudo abrir la aplicación de reproducción.",
                                    Toast.LENGTH_LONG,
                                ).show()
                        }
                    }
                }

                val ejecutarReproduccionDragon: (DragonTorrentItem, DragonFileItem, Long, PlayerEngine?) -> Unit = {
                    serie,
                    file,
                    startPosSeg,
                    motorOverride,
                    ->
                    if (!modalState.lanzandoReproduccion) {
                        if (uiState.urlBase.isBlank()) {
                            Toast
                                .makeText(
                                    this@MainActivity,
                                    "Conectá primero el servidor Dufs para reproducir por red.",
                                    Toast.LENGTH_LONG,
                                ).show()
                        } else {
                            modalState.lanzandoReproduccion = true
                            scope.launch {
                                try {
                                    val urlDufs =
                                        dragonVm.resolverUrlParaReproducir(
                                            dufsBaseUrl = uiState.urlBase,
                                            creds = uiState.credsActivas,
                                            file = file,
                                        ) ?: return@launch
                                    val urlResuelta = MpvLauncher.resolverUrlParaReproductor(urlDufs)
                                    val motor = motorOverride ?: uiState.playerSettings.effectiveEngine()
                                    // Sin autoplay ni shuffle: cada episodio del Dr@gón se reproduce aislado
                                    val settingsDragon =
                                        uiState.playerSettings.copy(
                                            autoplayEnabled = false,
                                            shuffleEnabled = false,
                                        )
                                    val tipoMedia = MediaClassifier.clasificarArchivo(file.filename) ?: MediaKind.VIDEO
                                    val intent =
                                        MpvLauncher.construirIntentPorMotor(
                                            context = this@MainActivity,
                                            motor = motor,
                                            urlLimpia = urlResuelta,
                                            nombreArchivo = file.filename,
                                            tipo = tipoMedia,
                                            creds = uiState.credsActivas,
                                            settings = settingsDragon,
                                            startPosSeg = startPosSeg,
                                            shuffleActivo = false,
                                            initialAudioTrackKey = DragonTrackPreferenceHelper.audioKey(serie),
                                            initialSubTrackKey = DragonTrackPreferenceHelper.subKey(serie),
                                        )
                                    lanzarIntentMedia(
                                        intent,
                                        true,
                                        { dragonVm.registrarReproduccionIniciada(serie, file) },
                                        {},
                                    )
                                } finally {
                                    modalState.lanzandoReproduccion = false
                                }
                            }
                        }
                    }
                }

                val clickEpisodioDragon: (DragonTorrentItem, DragonFileItem) -> Unit = { serie, file ->
                    if (!file.downloaded) {
                        dragonVm.iniciarDescarga(serie, file)
                    } else if (serie.historyIndex == file.index && serie.playbackTime >= 5.0) {
                        modalState.episodioParaReanudar = serie to file
                    } else {
                        ejecutarReproduccionDragon(serie, file, 0L, null)
                    }
                }

                val ejecutarReproduccion: (BrowserItem, Long, PlayerEngine?, Boolean) -> Unit = {
                    item,
                    startPosSeg,
                    motorOverride,
                    forzarShuffle,
                    ->
                    if (!modalState.lanzandoReproduccion) {
                        modalState.lanzandoReproduccion = true
                        scope.launch {
                            try {
                                val urlResuelta = MpvLauncher.resolverUrlParaReproductor(item.url)
                                val motor =
                                    MainPlaybackHelper.resolverMotorParaBrowserItem(
                                        tipo = item.tipo,
                                        settings = uiState.playerSettings,
                                        motorOverride = motorOverride,
                                    )
                                val cola = vm.construirColaPara(item, forzarShuffle = forzarShuffle)
                                val subsCarpeta = vm.subtitulosCarpetaActual()
                                val shuffleActivo = forzarShuffle || uiState.playerSettings.shuffleEnabled
                                val progPrevio = vm.progresoPara(item.url)
                                val intent =
                                    MpvLauncher.construirIntentPorMotor(
                                        context = this@MainActivity,
                                        motor = motor,
                                        urlLimpia = urlResuelta,
                                        nombreArchivo = item.nombre,
                                        tipo = item.tipo,
                                        creds = uiState.credsActivas,
                                        settings = uiState.playerSettings,
                                        subtitulosExternos = vm.subtitulosPara(item),
                                        startPosSeg = startPosSeg,
                                        cola = cola,
                                        shuffleActivo = shuffleActivo,
                                        subtitulosCarpeta = subsCarpeta,
                                        initialAudioTrackKey = progPrevio?.audioTrackKey,
                                        initialSubTrackKey = progPrevio?.subTrackKey,
                                    )
                                lanzarIntentMedia(
                                    intent,
                                    false,
                                    { vm.registrarReproduccionIniciada(item.url) },
                                    { vm.cerrarPostReproduccion() },
                                )
                            } finally {
                                modalState.lanzandoReproduccion = false
                            }
                        }
                    }
                }

                val lanzarReproduccion: (BrowserItem) -> Unit = { item ->
                    val prog =
                        if (item.tipo == MediaKind.VIDEO || item.tipo == MediaKind.AUDIO) {
                            vm.progresoPara(item.url)
                        } else {
                            null
                        }
                    if (prog != null && MainPlaybackHelper.debePedirReanudacionArchivo(prog, uiState.playerSettings)) {
                        modalState.itemParaReanudar = item to prog
                    } else {
                        ejecutarReproduccion(item, 0L, null, false)
                    }
                }

                val ejecutarReproduccionLink: (LinkItem, Long, Boolean) -> Unit = { link, startSeg, forzarShuffle ->
                    if (link.isYouTube && (!link.youtubeId.isNullOrBlank() || !link.playlistId.isNullOrBlank())) {
                        val abrirEnAppExterna =
                            MainPlaybackHelper.debeAbrirYouTubeEnAppExterna(
                                link = link,
                                settings = uiState.playerSettings,
                                esAndroidTv = esAndroidTv,
                            )
                        val lanzadoEnApp =
                            if (abrirEnAppExterna) {
                                linksVm.registrarReproduccionIniciada(link)
                                try {
                                    startActivity(MainPlaybackHelper.crearIntentYouTubeApp(link, soloPackageYouTube = true))
                                    true
                                } catch (_: ActivityNotFoundException) {
                                    try {
                                        startActivity(MainPlaybackHelper.crearIntentYouTubeApp(link, soloPackageYouTube = false))
                                        true
                                    } catch (_: ActivityNotFoundException) {
                                        false
                                    }
                                }
                            } else {
                                false
                            }
                        if (!lanzadoEnApp) {
                            val shuffleActivo = forzarShuffle || uiState.playerSettings.shuffleEnabled
                            val colaYt =
                                linksVm.construirColaYouTube(
                                    inicial = link,
                                    autoplay = uiState.playerSettings.autoplayEnabled,
                                    shuffle = shuffleActivo,
                                )
                            val intent =
                                MainPlaybackHelper.crearIntentYouTubeEmbed(
                                    context = this@MainActivity,
                                    colaYt = colaYt,
                                    startSeg = startSeg,
                                    shuffleActivo = shuffleActivo,
                                    linksApiBaseUrl = linksUiState.apiBaseUrl,
                                    usarWebMovil = uiState.playerSettings.openYouTubeInMobileWeb,
                                )
                            linksVm.registrarReproduccionIniciada(link)
                            ytActivityLauncher.launch(intent)
                        }
                    } else {
                        val tipoDirecto = MainPlaybackHelper.clasificarTipoLink(link.url)
                        val item = BrowserItem(nombre = link.tituloVisible, tipo = tipoDirecto, url = link.url)
                        val extIntent = MainPlaybackHelper.crearIntentLinkExterno(this@MainActivity, link, tipoDirecto)
                        try {
                            startActivity(extIntent)
                        } catch (_: ActivityNotFoundException) {
                            ejecutarReproduccion(item, startSeg, null, false)
                        }
                    }
                }

                val lanzarReproduccionLink: (LinkItem, Boolean) -> Unit = { link, forzarShuffle ->
                    val prog = linksVm.progresoPara(link)
                    val abrirYouTubeEnApp =
                        MainPlaybackHelper.debeAbrirYouTubeEnAppExterna(
                            link = link,
                            settings = uiState.playerSettings,
                            esAndroidTv = esAndroidTv,
                        )
                    if (prog != null &&
                        MainPlaybackHelper.debePedirReanudacionLink(
                            link = link,
                            progreso = prog,
                            forzarShuffle = forzarShuffle,
                            abrirYouTubeEnApp = abrirYouTubeEnApp,
                        )
                    ) {
                        modalState.linkParaReanudar = link to prog.currentSec.toLong()
                    } else {
                        ejecutarReproduccionLink(link, link.timestampSec, forzarShuffle)
                    }
                }

                val dufsDisponible = uiState.urlBase.isNotBlank()
                val seccionesDisponibles =
                    buildSet {
                        if (dufsDisponible) add(ar.carpincho.plaympv.core.ui.AppSection.FILES)
                        if (dufsDisponible && !uiState.dragonApiBaseDisponible.isNullOrBlank()) {
                            add(ar.carpincho.plaympv.core.ui.AppSection.DRAGON)
                        }
                        if (!uiState.linksApiBaseDisponible.isNullOrBlank()) add(ar.carpincho.plaympv.core.ui.AppSection.LINKS)
                        if (!uiState.rockolaApiBaseDisponible.isNullOrBlank()) add(ar.carpincho.plaympv.core.ui.AppSection.ROCKOLA)
                    }

                when (modalState.tabActiva) {
                    AppTab.DUFS -> {
                        when (uiState.screen) {
                            ScreenMode.SERVER_SELECT -> {
                                ServerSelectScreen(
                                    uiState = uiState,
                                    onConectarServidor = vm::conectarServidor,
                                    onConectarManual = vm::conectarEntradaManual,
                                    onRefrescarSubred = vm::refrescarSubredManual,
                                    onProbarServidor = vm::probarServidor,
                                    onGuardarServidor = vm::guardarServidor,
                                    onEliminarServidor = vm::eliminarServidor,
                                    onAbrirLinks = abrirPestanaLinks,
                                    onAbrirDragon = abrirPestanaDragon,
                                    onAbrirRockola = abrirPestanaRockola,
                                    onSalirApp = { finish() },
                                )
                            }
                            ScreenMode.SERVER_MODE_CHOICE -> {
                                ServerModeChoiceScreen(
                                    serverAlias = uiState.serverAliasConectado.ifBlank { "Servidor" },
                                    dufsDisponible = uiState.urlBase.isNotBlank(),
                                    linksDisponible = !uiState.linksApiBaseDisponible.isNullOrBlank(),
                                    dragonDisponible = !uiState.dragonApiBaseDisponible.isNullOrBlank(),
                                    rockolaDisponible = !uiState.rockolaApiBaseDisponible.isNullOrBlank(),
                                    onElegirArchivos = vm::continuarAArchivosDufs,
                                    onElegirDragon = abrirPestanaDragon,
                                    onElegirLinks = abrirPestanaLinks,
                                    onElegirRockola = abrirPestanaRockola,
                                    onVolverServidores = vm::volverAServidores,
                                )
                            }
                            ScreenMode.BROWSING -> {
                                BrowserScreen(
                                    uiState = uiState,
                                    thumbnailManager = thumbnailManager,
                                    mediaInspector = mediaInspector,
                                    onAbrirCarpeta = vm::abrirItem,
                                    onReproducirItem = lanzarReproduccion,
                                    onLongClickItem = { modalState.itemParaElegirMotor = it },
                                    onSorprendeme = {
                                        vm.elegirArchivoAlAzar()?.let { item ->
                                            ejecutarReproduccion(item, 0L, null, true)
                                        }
                                    },
                                    onSeleccionarOrden = vm::seleccionarOrden,
                                    onAlternarAutoplay = vm::alternarAutoplay,
                                    onAlternarShuffle = vm::alternarShuffle,
                                    onAlternarOcultos = vm::alternarOcultos,
                                    onLimpiarInfoMensaje = vm::limpiarInfoMensaje,
                                    onRecargar = { vm.recargarDirectorio(forzar = true) },
                                    onBreadcrumb = vm::navegarABreadcrumb,
                                    onActualizarFiltro = vm::actualizarFiltro,
                                    onActualizarFiltroTipo = vm::actualizarFiltroTipo,
                                    onLimpiarFiltros = vm::limpiarFiltros,
                                    onReanudarDesdeHistorial = { urlLimpia, prog ->
                                        val nombre = prog.nombre.ifBlank { UrlAuthHelper.extraerNombreArchivo(urlLimpia) }
                                        val tipo = MediaClassifier.clasificarArchivo(nombre) ?: MediaKind.VIDEO
                                        val item =
                                            BrowserItem(
                                                nombre = nombre,
                                                tipo = tipo,
                                                url = urlLimpia,
                                            )
                                        val start =
                                            if (uiState.playerSettings.effectiveEngine() ==
                                                PlayerEngine.EXTERNAL
                                            ) {
                                                0L
                                            } else {
                                                prog.posSeg
                                            }
                                        ejecutarReproduccion(item, start, null, false)
                                    },
                                    onEliminarProgreso = vm::eliminarProgresoVideo,
                                    onFocoItem = vm::registrarFocoItem,
                                    onActualizarPlayerSettings = vm::actualizarPlayerSettings,
                                    onAbrirDragon = abrirPestanaDragon,
                                    onAbrirLinks = abrirPestanaLinks,
                                    onAbrirRockola = abrirPestanaRockola,
                                    onVolverLagunas = vm::volverAServidores,
                                    onNavegarAtras = vm::navegarAtras,
                                    seccionesDisponibles = seccionesDisponibles,
                                )
                            }
                        }

                        DufsModalsOverlay(
                            uiState = uiState,
                            vm = vm,
                            modalState = modalState,
                            onEjecutarReproduccion = ejecutarReproduccion,
                            onSalirApp = { finish() },
                        )
                    }

                    AppTab.DRAGON -> {
                        DragonScreen(
                            uiState = dragonUiState,
                            playerSettings = uiState.playerSettings,
                            thumbnailManager = thumbnailManager,
                            urlCaratulaProvider = dragonVm::urlCaratulaPara,
                            onVolverDufs = {
                                dragonVm.pausarPolling()
                                if (uiState.screen == ScreenMode.SERVER_MODE_CHOICE) {
                                    vm.continuarAArchivosDufs()
                                }
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onAbrirLinks = abrirPestanaLinks,
                            onAbrirRockola = abrirPestanaRockola,
                            onVolverServidores = {
                                dragonVm.pausarPolling()
                                vm.volverAServidores()
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onVolverSeleccionServicio = {
                                dragonVm.pausarPolling()
                                vm.volverASeleccionServicio()
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onReintentarConexion = {
                                dragonVm.conectarAutomaticamente(
                                    servidores = uiState.servidores,
                                    ultimoServidorId = uiState.ultimoServidorId,
                                    forzar = true,
                                )
                            },
                            onRecargar = dragonVm::recargar,
                            onAbrirSerie = { serie -> dragonVm.abrirSerie(serie.md5) },
                            onVolverListaSeries = dragonVm::volverAListaSeries,
                            onEntrarSubcarpeta = dragonVm::entrarSubcarpeta,
                            onNavegarCarpeta = dragonVm::navegarACarpeta,
                            onIrAlActual = dragonVm::irAlActual,
                            onConsumirScrollTarget = dragonVm::consumirScrollTarget,
                            onAlternarSoloVideos = dragonVm::alternarSoloVideos,
                            onSeleccionarOrdenArchivos = dragonVm::seleccionarOrdenArchivos,
                            onClickEpisodio = clickEpisodioDragon,
                            onLongClickEpisodio = { serie, file ->
                                modalState.episodioParaMenuContextual = serie to file
                            },
                            onDetenerDescarga = dragonVm::detenerDescarga,
                            onActualizarFiltro = dragonVm::actualizarFiltro,
                            onActualizarCategoria = dragonVm::actualizarCategoria,
                            onAlternarCompletados = dragonVm::alternarCompletados,
                            onAlternarOcultos = dragonVm::alternarOcultos,
                            onLimpiarFiltros = dragonVm::limpiarFiltros,
                            onSeleccionarOrden = dragonVm::seleccionarOrden,
                            onFocoItem = dragonVm::registrarFoco,
                            onLimpiarInfoMensaje = dragonVm::limpiarInfoMensaje,
                            onActualizarPlayerSettings = vm::actualizarPlayerSettings,
                            onNavegarAtras = dragonVm::navegarAtras,
                            seccionesDisponibles = seccionesDisponibles,
                        )

                        dragonUiState.descargaListaParaAbrir?.let { (serieLista, fileLista) ->
                            ar.carpincho.plaympv.feature.dragon.DragonDescargaListaDialog(
                                serieTitulo = serieLista.tituloVisible,
                                nombreArchivo = fileLista.filename,
                                onAbrirAhora = {
                                    dragonVm.cerrarDialogoDescargaLista()
                                    clickEpisodioDragon(serieLista, fileLista)
                                },
                                onDespues = dragonVm::cerrarDialogoDescargaLista,
                            )
                        }

                        DragonModalsOverlay(
                            dragonVm = dragonVm,
                            modalState = modalState,
                            onEjecutarReproduccionDragon = ejecutarReproduccionDragon,
                        )
                    }

                    AppTab.LINKS -> {
                        LinksScreen(
                            uiState = linksUiState,
                            playerSettings = uiState.playerSettings,
                            thumbnailManager = thumbnailManager,
                            urlImagenProvider = linksVm::urlImagenPara,
                            onVolverDufs = {
                                if (uiState.screen == ScreenMode.SERVER_MODE_CHOICE) {
                                    vm.continuarAArchivosDufs()
                                }
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onAbrirDragon = abrirPestanaDragon,
                            onAbrirRockola = abrirPestanaRockola,
                            onVolverServidores = {
                                vm.volverAServidores()
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onVolverSeleccionServicio = {
                                vm.volverASeleccionServicio()
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onReintentarConexion = {
                                linksVm.conectarAutomaticamente(
                                    servidores = uiState.servidores,
                                    ultimoServidorId = uiState.ultimoServidorId,
                                    forzar = true,
                                )
                            },
                            onRecargar = linksVm::recargar,
                            onReproducirLink = lanzarReproduccionLink,
                            onLongClickLink = { modalState.linkParaMenuContextual = it },
                            onAbrirCookiesYouTube = {
                                startActivity(Intent(this@MainActivity, YouTubeAuthActivity::class.java))
                            },
                            onSeleccionarOrden = linksVm::seleccionarOrden,
                            onAlternarAutoplay = vm::alternarAutoplay,
                            onAlternarShuffle = vm::alternarShuffle,
                            onActualizarFiltro = linksVm::actualizarFiltro,
                            onActualizarFiltroTipo = linksVm::actualizarFiltroTipo,
                            onLimpiarFiltros = linksVm::limpiarFiltros,
                            onFocoItem = linksVm::registrarFoco,
                            onLimpiarInfoMensaje = linksVm::limpiarInfoMensaje,
                            onElegirAlAzar = {
                                linksVm.elegirAlAzar()?.let { lanzarReproduccionLink(it, true) }
                            },
                            onNavegarAtras = linksVm::navegarAtras,
                            esAndroidTv = esAndroidTv,
                            onAlternarAbrirYouTubeEnApp = {
                                vm.actualizarPlayerSettings(
                                    uiState.playerSettings.copy(
                                        openYouTubeInApp = !uiState.playerSettings.openYouTubeInApp,
                                    ),
                                )
                            },
                            seccionesDisponibles = seccionesDisponibles,
                        )

                        LinksModalsOverlay(
                            linksUiState = linksUiState,
                            linksVm = linksVm,
                            autoplayEnabled = uiState.playerSettings.autoplayEnabled,
                            shuffleEnabled = uiState.playerSettings.shuffleEnabled,
                            modalState = modalState,
                            onLanzarReproduccionLink = lanzarReproduccionLink,
                            onEjecutarReproduccionLink = ejecutarReproduccionLink,
                        )
                    }

                    AppTab.ROCKOLA -> {
                        RockolaScreen(
                            uiState = rockolaUiState,
                            thumbnailManager = thumbnailManager,
                            urlCaratulaProvider = rockolaVm::urlCaratulaPara,
                            onVolverDufs = {
                                rockolaVm.desconectarLocalPlayer()
                                if (uiState.screen == ScreenMode.SERVER_MODE_CHOICE) {
                                    vm.continuarAArchivosDufs()
                                }
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onAbrirDragon = abrirPestanaDragon,
                            onAbrirLinks = abrirPestanaLinks,
                            onVolverServidores = {
                                rockolaVm.desconectarLocalPlayer()
                                vm.volverAServidores()
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onVolverSeleccionServicio = {
                                rockolaVm.desconectarLocalPlayer()
                                vm.volverASeleccionServicio()
                                modalState.tabActiva = AppTab.DUFS
                            },
                            onReintentarConexion = {
                                rockolaVm.conectarAutomaticamente(
                                    servidores = uiState.servidores,
                                    ultimoServidorId = uiState.ultimoServidorId,
                                    forzar = true,
                                )
                            },
                            onRecargar = rockolaVm::recargar,
                            onReproducirTrack = rockolaVm::reproducirTrack,
                            onAlternarCola = rockolaVm::alternarEnCola,
                            onQuitarDeCola = rockolaVm::quitarDeCola,
                            onAlternarFavorito = rockolaVm::alternarFavorito,
                            onAlternarPausarAlTerminar = rockolaVm::alternarPausarAlTerminar,
                            onAlternarPausa = rockolaVm::alternarPausa,
                            onBuscarPosicion = rockolaVm::buscarPosicion,
                            onSiguiente = rockolaVm::siguiente,
                            onAnterior = rockolaVm::anterior,
                            onAlternarDjBara = rockolaVm::alternarDjBara,
                            onAlternarRadio = rockolaVm::alternarRadio,
                            onAlternarModoFogon = rockolaVm::alternarModoFogon,
                            onAlternarVistaCola = rockolaVm::alternarVistaCola,
                            onActualizarFiltro = rockolaVm::actualizarFiltro,
                            onAlternarSoloFavoritos = rockolaVm::alternarSoloFavoritos,
                            onLimpiarFiltros = rockolaVm::limpiarFiltros,
                            onSeleccionarOrden = rockolaVm::seleccionarOrden,
                            onFocoItem = rockolaVm::registrarFoco,
                            onLimpiarInfoMensaje = rockolaVm::limpiarInfoMensaje,
                            onReintentarWs = rockolaVm::reintentarConexionWs,
                            seccionesDisponibles = seccionesDisponibles,
                            onReclamarAudio = rockolaVm::reclamarControlAudio,
                            onManejarTeclaMedia = rockolaVm::manejarTeclaMedia,
                            onNavegarAtras = rockolaVm::navegarAtras,
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (
            tabActivaParaLifecycle == AppTab.ROCKOLA &&
            ::rockolaViewModelRef.isInitialized &&
            event.action == KeyEvent.ACTION_DOWN &&
            rockolaViewModelRef.manejarTeclaMedia(event.keyCode)
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        if (tabActivaParaLifecycle == AppTab.ROCKOLA && ::rockolaViewModelRef.isInitialized) {
            rockolaViewModelRef.uiState.value
                .takeIf { it.apiBaseUrl.isNotBlank() && !it.wsConectado }
                ?.let { rockolaViewModelRef.reintentarConexionWs() }
        }
    }

    override fun onStop() {
        super.onStop()
        if (::rockolaViewModelRef.isInitialized) rockolaViewModelRef.desconectarLocalPlayer()
        if (::dragonViewModelRef.isInitialized) dragonViewModelRef.pausarPolling()
        thumbnailManager.liberarMemoria()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        thumbnailManager.trimMemory(level)
    }
}
