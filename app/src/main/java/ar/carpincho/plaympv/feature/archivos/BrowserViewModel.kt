/**
 * BrowserViewModel.kt — ViewModel central de PlayMPV Carpincho.
 *
 * Orquesta la selección de servidor/laguna, entrada manual con atajo numérico, prueba de
 * conexión en vivo, diálogo de retomar el mate, navegación de carpetas con breadcrumbs,
 * filtros rápidos por tipo y texto sin tildes, "Seguir viendo", "Al azar" y flujo
 * post-reproducción con progreso unificado y borrado HTTP DELETE.
 *
 * Uso: instanciar con `DufsApi` y `AppPreferences` desde `MainActivity`.
 */
package ar.carpincho.plaympv.feature.archivos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.carpincho.plaympv.core.discovery.ServiciosDisponibles
import ar.carpincho.plaympv.core.discovery.SubnetDetector
import ar.carpincho.plaympv.core.discovery.SuiteServiceProber
import ar.carpincho.plaympv.core.media.Breadcrumb
import ar.carpincho.plaympv.core.media.BrowserItem
import ar.carpincho.plaympv.core.media.BuiltQueue
import ar.carpincho.plaympv.core.media.CREDENCIAL_MANUAL_DEFAULT
import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.media.ExternalSubtitle
import ar.carpincho.plaympv.core.media.LastState
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaFilter
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.PlaybackProgressPolicy
import ar.carpincho.plaympv.core.media.PlaybackQueueBuilder
import ar.carpincho.plaympv.core.media.PlayerSettings
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import ar.carpincho.plaympv.core.media.VideoProgress
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import ar.carpincho.plaympv.core.network.toUserMessage
import ar.carpincho.plaympv.core.storage.AppPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

enum class ScreenMode {
    SERVER_SELECT,
    SERVER_MODE_CHOICE,
    BROWSING,
}

data class ConfirmacionBorradoArchivo(
    val url: String,
    val servidorAlias: String,
    val servidorHost: String,
    val rutaCompletaDecodificada: String,
    val tamanoFormateado: String,
    val fechaFormateada: String,
)

data class AppUiState(
    val screen: ScreenMode = ScreenMode.SERVER_SELECT,
    val servidores: List<ServidorConfig> = emptyList(),
    val ultimoServidorId: String? = null,
    val linksApiBaseDisponible: String? = null,
    val dragonApiBaseDisponible: String? = null,
    val rockolaApiBaseDisponible: String? = null,
    val serverAliasConectado: String = "",
    val conectando: Boolean = false,
    val cargandoDirectorio: Boolean = false,
    val estadoConexionTexto: String? = null,
    val errorMensaje: String? = null,
    val infoMensaje: String? = null,
    val urlBase: String = "",
    val urlActual: String = "",
    val credsActivas: Credenciales? = null,
    val breadcrumbs: List<Breadcrumb> = emptyList(),
    val items: List<BrowserItem> = emptyList(),
    val filtroQuery: String = "",
    val filtroTipo: MediaFilter = MediaFilter.ALL,
    val sortMode: SortMode = SortMode.SIZE,
    val sortDirection: SortDirection = SortDirection.DESC,
    val mostrarOcultos: Boolean = false,
    val allowDelete: Boolean = false,
    val fallosConsecutivos: Int = 0,
    val resumePromptUrl: String? = null,
    val resumePromptRelativePath: String? = null,
    val postPlaybackUrl: String? = null,
    val deleteConfirmUrl: String? = null,
    val deleteConfirmInfo: ConfirmacionBorradoArchivo? = null,
    val ultimoItemFocoUrl: String? = null,
    val prefijoSubredDetectado: String = "192.168.0.",
    val playerSettings: PlayerSettings = PlayerSettings(),
    val progresosVideos: Map<String, VideoProgress> = emptyMap(),
) {
    val itemsFiltrados: List<BrowserItem>
        get() = BrowserFilter.filtrarItems(items, filtroQuery, filtroTipo)

    val reproduciblesCount: Int
        get() = items.count { it.tipo != MediaKind.DIRECTORY }

    val continuarViendo: List<Pair<String, VideoProgress>>
        get() {
            if (urlBase.isBlank()) return emptyList()
            return progresosVideos.entries
                .asSequence()
                .filter { (url, prog) ->
                    PlaybackProgressPolicy.esReanudable(prog) &&
                        (prog.urlBase.isBlank() || UrlAuthHelper.esDescendienteOIgual(urlBase, prog.urlBase)) &&
                        UrlAuthHelper.esDescendienteOIgual(urlBase, url)
                }.sortedByDescending { it.value.updatedAtMs }
                .map { it.key to it.value }
                .toList()
        }
}

class BrowserViewModel(
    private val dufsApi: DufsApi,
    private val prefs: AppPreferences,
    private val suiteDiscovery: SuiteServiceProber? = null,
    private val subnetProvider: () -> String = { SubnetDetector.obtenerPrefijoRed() },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onPurgarMiniaturas: ((Set<String>) -> Unit)? = null,
) : ViewModel() {
    companion object {
        const val MAX_FALLOS_CONSECUTIVOS = 3
    }

    private val _uiState =
        MutableStateFlow(
            if (prefs.estaInicializado()) {
                cargarEstadoInicialSync()
            } else {
                AppUiState()
            },
        )
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    init {
        if (!prefs.estaInicializado()) {
            viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                prefs.awaitInicializacion()
                val inicial = cargarEstadoInicialSync()
                _uiState.update { actual ->
                    if (actual.urlBase.isBlank() && actual.servidores.isEmpty()) inicial else actual
                }
            }
        }
    }

    private fun cargarEstadoInicialSync(): AppUiState {
        val orden = prefs.modoOrdenDefault()
        return AppUiState(
            servidores = prefs.cargarServidores(),
            ultimoServidorId = prefs.cargarUltimoServidorId(),
            sortMode = orden,
            sortDirection = UrlAuthHelper.obtenerDireccionOrden(orden),
            mostrarOcultos = prefs.mostrarOcultos(),
            playerSettings = prefs.cargarPlayerSettings(),
            progresosVideos = prefs.cargarTodosProgresos(),
        )
    }

    private var urlReproduciendoPendiente: String? = null
    private var rutasCrudasActuales: List<DufsPathItem> = emptyList()
    private var connectionJob: Job? = null
    private var directoryJob: Job? = null
    private var deleteJob: Job? = null

    fun subtitulosPara(item: BrowserItem): List<ExternalSubtitle> =
        BrowserDirectoryHelper.subtitulosPara(item, _uiState.value.urlActual, rutasCrudasActuales)

    fun subtitulosCarpetaActual(): List<ExternalSubtitle> =
        BrowserDirectoryHelper.subtitulosCarpetaActual(_uiState.value.urlActual, rutasCrudasActuales)

    fun construirColaPara(
        item: BrowserItem,
        forzarShuffle: Boolean = false,
    ): BuiltQueue {
        val state = _uiState.value
        val listaBase = state.itemsFiltrados.ifEmpty { state.items }
        return PlaybackQueueBuilder.construirCola(
            items = listaBase,
            itemInicial = item,
            autoplay = state.playerSettings.autoplayEnabled,
            shuffle = forzarShuffle || state.playerSettings.shuffleEnabled,
        )
    }

    fun conectarUltimoServidorSiCorresponde() {
        val state = _uiState.value
        if (state.screen != ScreenMode.SERVER_SELECT || state.conectando) return
        val objetivo =
            state.servidores.firstOrNull { it.id == state.ultimoServidorId }
                ?: state.servidores.singleOrNull()
                ?: return
        conectarServidor(objetivo)
    }

    fun conectarServidor(servidor: ServidorConfig) {
        connectionJob?.cancel()
        connectionJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        conectando = true,
                        errorMensaje = null,
                        infoMensaje = null,
                        estadoConexionTexto = "🐾 Olfateando la laguna en ${servidor.alias}...",
                    )
                }
                val resultado =
                    dufsApi.buscarUrlActiva(
                        host = servidor.host,
                        respaldo = servidor.respaldo.takeIf { it.isNotBlank() },
                        creds = servidor.credenciales(),
                        puertos = servidor.puertosDufsCandidatos(),
                    )
                if (resultado is ConnectionOutcome.Success) {
                    prefs.guardarUltimoServidorId(servidor.id)
                    _uiState.update { it.copy(ultimoServidorId = servidor.id) }
                }
                procesarResultadoConexion(
                    outcome = resultado,
                    credsIniciales = servidor.credenciales(),
                    servidorObjetivo = servidor,
                    hostManual = null,
                )
            }
    }

    fun conectarEntradaManual(entradaRaw: String) {
        val entrada = entradaRaw.trim()
        if (entrada.isEmpty()) {
            _uiState.update { it.copy(errorMensaje = "🐊 No me tiraste nada, chamigo.") }
            return
        }

        connectionJob?.cancel()
        connectionJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        conectando = true,
                        errorMensaje = null,
                        infoMensaje = null,
                        estadoConexionTexto = "🐾 Olfateando el charco manual...",
                    )
                }
                val (entradaLimpia, credsInline) = UrlAuthHelper.despojarAuthUrl(entrada)
                val creds = credsInline ?: CREDENCIAL_MANUAL_DEFAULT
                val prefijo = subnetProvider()
                val hostExpandido = SubnetDetector.expandirAtajoNumerico(entradaLimpia, prefijo)
                _uiState.update { it.copy(prefijoSubredDetectado = prefijo) }

                val resultado =
                    dufsApi.buscarUrlActiva(
                        host = hostExpandido,
                        respaldo = null,
                        creds = creds,
                    )
                procesarResultadoConexion(
                    outcome = resultado,
                    credsIniciales = creds,
                    servidorObjetivo = null,
                    hostManual = hostExpandido,
                )
            }
    }

    suspend fun probarServidor(servidor: ServidorConfig): ConnectionOutcome =
        dufsApi.buscarUrlActiva(
            host = servidor.host,
            respaldo = servidor.respaldo.takeIf { it.isNotBlank() },
            creds = servidor.credenciales(),
            puertos = servidor.puertosDufsCandidatos(),
        )

    fun refrescarSubredManual() {
        viewModelScope.launch {
            val prefijo = subnetProvider()
            _uiState.update { it.copy(prefijoSubredDetectado = prefijo) }
        }
    }

    private suspend fun procesarResultadoConexion(
        outcome: ConnectionOutcome,
        credsIniciales: Credenciales?,
        servidorObjetivo: ServidorConfig?,
        hostManual: String?,
    ) {
        when (outcome) {
            is ConnectionOutcome.Success -> {
                val urlBase = UrlAuthHelper.normalizarUrlDirectorio(outcome.urlBase)
                val credsFinales = outcome.credsDetectadas ?: credsIniciales
                val host = UrlAuthHelper.extraerHostSinPuerto(urlBase)
                val srvActual =
                    _uiState.value.servidores
                        .firstOrNull { it.id == _uiState.value.ultimoServidorId }
                val alias = srvActual?.alias?.takeIf { it.isNotBlank() } ?: host ?: "Servidor"
                val servicios =
                    suiteDiscovery?.descubrirEnHost(
                        host = host,
                        alias = alias,
                        servidor = srvActual,
                    ) ?: ServiciosDisponibles()

                if (servicios.hayAlguno) {
                    _uiState.update {
                        it.copy(
                            screen = ScreenMode.SERVER_MODE_CHOICE,
                            conectando = false,
                            estadoConexionTexto = null,
                            urlBase = urlBase,
                            urlActual = urlBase,
                            credsActivas = credsFinales,
                            linksApiBaseDisponible = servicios.linksApiBase,
                            dragonApiBaseDisponible = servicios.dragonApiBase,
                            rockolaApiBaseDisponible = servicios.rockolaApiBase,
                            serverAliasConectado = servicios.aliasSugerido ?: alias,
                        )
                    }
                } else {
                    abrirArchivosDufs(urlBase, credsFinales, alias)
                }
            }
            is ConnectionOutcome.Unauthorized -> {
                _uiState.update {
                    it.copy(
                        conectando = false,
                        estadoConexionTexto = null,
                        errorMensaje = outcome.mensaje,
                    )
                }
            }
            is ConnectionOutcome.Failed -> {
                val fallback =
                    descubrirServiciosSinDufs(
                        servidorObjetivo = servidorObjetivo,
                        hostManual = hostManual,
                    )
                if (fallback != null) {
                    val (servicios, alias) = fallback
                    if (servidorObjetivo != null) {
                        prefs.guardarUltimoServidorId(servidorObjetivo.id)
                    }
                    _uiState.update {
                        it.copy(
                            screen = ScreenMode.SERVER_MODE_CHOICE,
                            conectando = false,
                            estadoConexionTexto = null,
                            errorMensaje = null,
                            urlBase = "",
                            urlActual = "",
                            credsActivas = null,
                            ultimoServidorId = servidorObjetivo?.id ?: it.ultimoServidorId,
                            linksApiBaseDisponible = servicios.linksApiBase,
                            dragonApiBaseDisponible = null,
                            rockolaApiBaseDisponible = servicios.rockolaApiBase,
                            serverAliasConectado = servicios.aliasSugerido ?: alias,
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            conectando = false,
                            estadoConexionTexto = null,
                            errorMensaje = outcome.mensaje,
                        )
                    }
                }
            }
        }
    }

    private suspend fun descubrirServiciosSinDufs(
        servidorObjetivo: ServidorConfig?,
        hostManual: String?,
    ): Pair<ServiciosDisponibles, String>? {
        val prober = suiteDiscovery ?: return null
        val objetivos =
            listOfNotNull(
                servidorObjetivo?.host?.takeIf { it.isNotBlank() },
                servidorObjetivo?.respaldo?.takeIf { it.isNotBlank() && it != servidorObjetivo.host },
                hostManual?.takeIf { it.isNotBlank() },
            )
        for (raw in objetivos) {
            val host = UrlAuthHelper.extraerHostSinPuerto(raw) ?: raw.substringBefore(':').trim()
            if (host.isBlank()) continue
            val alias = servidorObjetivo?.alias?.takeIf { it.isNotBlank() } ?: host
            val servicios = prober.descubrirEnHost(host = host, alias = alias, servidor = servidorObjetivo)
            if (!servicios.linksApiBase.isNullOrBlank() || !servicios.rockolaApiBase.isNullOrBlank()) {
                return servicios to alias
            }
        }
        return null
    }

    fun responderRetomar(retomar: Boolean) {
        val state = _uiState.value
        val destino =
            if (retomar && !state.resumePromptUrl.isNullOrBlank()) {
                state.resumePromptUrl
            } else {
                state.urlBase
            }
        _uiState.update {
            it.copy(resumePromptUrl = null, resumePromptRelativePath = null)
        }
        lanzarCargaDirectorio(destino, forzarRecarga = false)
    }

    fun abrirItem(item: BrowserItem) {
        if (item.tipo != MediaKind.DIRECTORY) return
        _uiState.update {
            it.copy(filtroQuery = "", filtroTipo = MediaFilter.ALL, ultimoItemFocoUrl = null, infoMensaje = null)
        }
        lanzarCargaDirectorio(item.url, forzarRecarga = false)
    }

    fun navegarABreadcrumb(breadcrumb: Breadcrumb) {
        _uiState.update {
            it.copy(filtroQuery = "", filtroTipo = MediaFilter.ALL, ultimoItemFocoUrl = null, infoMensaje = null)
        }
        lanzarCargaDirectorio(breadcrumb.url, forzarRecarga = false)
    }

    fun navegarAtras(): Boolean {
        val state = _uiState.value
        if (state.screen != ScreenMode.BROWSING) return false
        if (state.filtroQuery.isNotEmpty()) {
            _uiState.update { it.copy(filtroQuery = "") }
            return true
        }
        if (state.filtroTipo != MediaFilter.ALL) {
            _uiState.update { it.copy(filtroTipo = MediaFilter.ALL) }
            return true
        }
        if (state.urlActual != state.urlBase && state.breadcrumbs.size > 1) {
            val padre = state.breadcrumbs[state.breadcrumbs.size - 2]
            _uiState.update { it.copy(infoMensaje = null) }
            lanzarCargaDirectorio(padre.url, forzarRecarga = false)
            return true
        }
        volverAServidores()
        return true
    }

    fun continuarAArchivosDufs() {
        val state = _uiState.value
        val urlBase = state.urlBase
        if (urlBase.isBlank()) return
        connectionJob?.cancel()
        connectionJob =
            viewModelScope.launch {
                abrirArchivosDufs(urlBase, state.credsActivas, state.serverAliasConectado)
            }
    }

    private suspend fun abrirArchivosDufs(
        urlBase: String,
        credsFinales: Credenciales?,
        aliasServidor: String = "",
    ) {
        val aliasFinal =
            aliasServidor.ifBlank {
                _uiState.value.serverAliasConectado.ifBlank {
                    UrlAuthHelper.extraerHostSinPuerto(urlBase) ?: "Servidor"
                }
            }
        val estadoPrevio = prefs.cargarEstado()
        if (estadoPrevio != null &&
            UrlAuthHelper.normalizarUrlDirectorio(estadoPrevio.urlBase) == urlBase &&
            UrlAuthHelper.esDescendienteOIgual(urlBase, estadoPrevio.urlActual) &&
            UrlAuthHelper.normalizarUrlDirectorio(estadoPrevio.urlActual) != urlBase
        ) {
            val destinoPrevio = UrlAuthHelper.normalizarUrlDirectorio(estadoPrevio.urlActual)
            val rel = UrlAuthHelper.obtenerRutaRelativa(urlBase, destinoPrevio)
            _uiState.update {
                it.copy(
                    screen = ScreenMode.BROWSING,
                    conectando = false,
                    estadoConexionTexto = null,
                    urlBase = urlBase,
                    urlActual = urlBase,
                    serverAliasConectado = aliasFinal,
                    credsActivas = credsFinales,
                    filtroQuery = "",
                    filtroTipo = MediaFilter.ALL,
                    resumePromptUrl = destinoPrevio,
                    resumePromptRelativePath = rel,
                    breadcrumbs = BrowserDirectoryHelper.construirBreadcrumbs(urlBase, urlBase),
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    screen = ScreenMode.BROWSING,
                    conectando = false,
                    estadoConexionTexto = null,
                    urlBase = urlBase,
                    urlActual = urlBase,
                    serverAliasConectado = aliasFinal,
                    credsActivas = credsFinales,
                    filtroQuery = "",
                    filtroTipo = MediaFilter.ALL,
                    resumePromptUrl = null,
                    resumePromptRelativePath = null,
                )
            }
            cargarDirectorio(urlBase, forzarRecarga = false)
        }
    }

    fun volverASeleccionServicio() {
        _uiState.update { st ->
            if (st.urlBase.isNotBlank()) {
                st.copy(screen = ScreenMode.SERVER_MODE_CHOICE)
            } else {
                st.copy(screen = ScreenMode.SERVER_SELECT)
            }
        }
    }

    fun volverAServidores() {
        connectionJob?.cancel()
        directoryJob?.cancel()
        dufsApi.limpiarCache()
        _uiState.update {
            it.copy(
                screen = ScreenMode.SERVER_SELECT,
                conectando = false,
                cargandoDirectorio = false,
                estadoConexionTexto = null,
                linksApiBaseDisponible = null,
                dragonApiBaseDisponible = null,
                rockolaApiBaseDisponible = null,
                serverAliasConectado = "",
                items = emptyList(),
                breadcrumbs = emptyList(),
                filtroQuery = "",
                filtroTipo = MediaFilter.ALL,
                errorMensaje = null,
                infoMensaje = null,
                fallosConsecutivos = 0,
                postPlaybackUrl = null,
                deleteConfirmUrl = null,
                deleteConfirmInfo = null,
                resumePromptUrl = null,
                resumePromptRelativePath = null,
            )
        }
    }

    fun recargarDirectorio(forzar: Boolean = true) {
        val url = _uiState.value.urlActual
        if (url.isBlank()) return
        if (forzar) {
            _uiState.update { it.copy(infoMensaje = null) }
        }
        lanzarCargaDirectorio(url, forzarRecarga = forzar)
    }

    fun alternarAutoplay() {
        val nuevo =
            _uiState.value.playerSettings.copy(
                autoplayEnabled = !_uiState.value.playerSettings.autoplayEnabled,
            )
        actualizarPlayerSettings(nuevo)
    }

    fun alternarShuffle() {
        val nuevo =
            _uiState.value.playerSettings.copy(
                shuffleEnabled = !_uiState.value.playerSettings.shuffleEnabled,
            )
        actualizarPlayerSettings(nuevo)
    }

    fun seleccionarOrden(
        modo: SortMode,
        direccion: SortDirection,
    ) {
        prefs.setModoOrdenDefault(modo)
        _uiState.update { it.copy(sortMode = modo, sortDirection = direccion) }
        recargarDirectorio(forzar = false)
    }

    fun alternarOcultos() {
        val nuevo = !_uiState.value.mostrarOcultos
        prefs.setMostrarOcultos(nuevo)
        _uiState.update { it.copy(mostrarOcultos = nuevo) }
        recargarDirectorio(forzar = false)
    }

    fun actualizarFiltro(query: String) {
        _uiState.update { it.copy(filtroQuery = query) }
    }

    fun actualizarFiltroTipo(tipo: MediaFilter) {
        _uiState.update { it.copy(filtroTipo = tipo) }
    }

    fun limpiarFiltros() {
        _uiState.update { it.copy(filtroQuery = "", filtroTipo = MediaFilter.ALL) }
    }

    fun registrarFocoItem(url: String) {
        _uiState.update { it.copy(ultimoItemFocoUrl = url) }
    }

    fun elegirArchivoAlAzar(): BrowserItem? {
        val filtrados = _uiState.value.itemsFiltrados.filter { it.tipo != MediaKind.DIRECTORY }
        val pool = filtrados.ifEmpty { _uiState.value.items.filter { it.tipo != MediaKind.DIRECTORY } }
        return if (pool.isNotEmpty()) pool.random() else null
    }

    fun registrarReproduccionIniciada(url: String) {
        urlReproduciendoPendiente = url
        prefs.guardarReproduccionPendiente(url)
        _uiState.update { it.copy(infoMensaje = null) }
    }

    fun progresoPara(url: String): VideoProgress? {
        val limpia = UrlAuthHelper.despojarAuthUrl(url).urlLimpia
        return _uiState.value.progresosVideos[limpia]
    }

    fun eliminarProgresoVideo(urlLimpia: String) {
        val limpia = UrlAuthHelper.despojarAuthUrl(urlLimpia).urlLimpia
        prefs.guardarProgresoVideo(limpia, null)
        _uiState.update { it.copy(progresosVideos = prefs.cargarTodosProgresos()) }
    }

    fun alVolverDeReproductor(
        posSeg: Long? = null,
        durSeg: Long? = null,
        errorMensaje: String? = null,
        playedUrl: String? = null,
        audioTrackKey: String? = null,
        subTrackKey: String? = null,
    ) {
        val pending = urlReproduciendoPendiente ?: prefs.cargarReproduccionPendiente()
        val url = playedUrl?.takeIf { it.isNotBlank() } ?: pending ?: return
        urlReproduciendoPendiente = null
        prefs.guardarReproduccionPendiente(null)

        if (errorMensaje.isNullOrBlank()) {
            val limpia = UrlAuthHelper.despojarAuthUrl(url).urlLimpia
            val previo = _uiState.value.progresosVideos[limpia]
            val base = _uiState.value.urlBase.ifBlank { prefs.cargarEstado()?.urlBase.orEmpty() }
            val nuevoProgreso =
                PlaybackProgressPolicy.resolverNuevoProgreso(
                    posSeg = posSeg,
                    durSeg = durSeg,
                    previo = previo,
                    nombre = UrlAuthHelper.extraerNombreArchivo(url),
                    urlBase = base,
                    ahoraMs = clockMs(),
                    audioTrackKey = audioTrackKey,
                    subTrackKey = subTrackKey,
                )
            if (nuevoProgreso != previo) {
                prefs.guardarProgresoVideo(limpia, nuevoProgreso)
                _uiState.update { it.copy(progresosVideos = prefs.cargarTodosProgresos()) }
            }
        }

        if (_uiState.value.screen == ScreenMode.SERVER_SELECT) {
            val estado = prefs.cargarEstado()
            if (estado != null && estado.urlActual.isNotBlank()) {
                val creds =
                    prefs
                        .cargarServidores()
                        .firstOrNull { servidor ->
                            val baseNorm = estado.urlBase.trimEnd('/')
                            servidor.host.trimEnd('/') == baseNorm ||
                                servidor.respaldo.trimEnd('/') == baseNorm ||
                                UrlAuthHelper.esDescendienteOIgual("http://${servidor.host}", estado.urlBase)
                        }?.credenciales()
                _uiState.update {
                    it.copy(
                        screen = ScreenMode.BROWSING,
                        urlBase = estado.urlBase,
                        credsActivas = creds,
                        ultimoItemFocoUrl = url,
                        postPlaybackUrl = if (errorMensaje.isNullOrBlank()) url else null,
                        errorMensaje = errorMensaje,
                    )
                }
                lanzarCargaDirectorio(estado.urlActual, forzarRecarga = false)
                return
            }
        }

        _uiState.update {
            if (!errorMensaje.isNullOrBlank()) {
                it.copy(postPlaybackUrl = null, errorMensaje = errorMensaje)
            } else {
                it.copy(postPlaybackUrl = url)
            }
        }
    }

    fun cerrarPostReproduccion() {
        prefs.guardarReproduccionPendiente(null)
        _uiState.update { it.copy(postPlaybackUrl = null, deleteConfirmUrl = null, deleteConfirmInfo = null) }
    }

    fun solicitarConfirmacionBorrado() {
        val state = _uiState.value
        val url = state.postPlaybackUrl ?: return
        val validacion =
            PoliticaBorradoDufs.validarParaBorrado(
                url = url,
                urlBase = state.urlBase,
                creds = state.credsActivas,
            )
        when (validacion) {
            is PoliticaBorradoDufs.Resultado.Rechazado -> {
                _uiState.update {
                    it.copy(deleteConfirmUrl = null, deleteConfirmInfo = null, errorMensaje = validacion.motivo)
                }
            }
            is PoliticaBorradoDufs.Resultado.Permitido -> {
                val itemReal =
                    PoliticaBorradoDufs.resolverArchivoEnListado(
                        urlActual = state.urlActual,
                        urlObjetivo = validacion.urlLimpia,
                        rutasCrudas = rutasCrudasActuales,
                    )
                if (itemReal == null) {
                    _uiState.update {
                        it.copy(
                            deleteConfirmUrl = null,
                            deleteConfirmInfo = null,
                            errorMensaje = "🐊 No encontré ese archivo en el listado actual; recargá antes de borrar.",
                        )
                    }
                } else {
                    val carpetaRel = UrlAuthHelper.obtenerRutaRelativa(state.urlBase, state.urlActual).trimEnd('/')
                    val rutaDecodificada =
                        if (carpetaRel.isEmpty() || carpetaRel == "/") {
                            "/${itemReal.name}"
                        } else {
                            "$carpetaRel/${itemReal.name}"
                        }
                    val host = UrlAuthHelper.extraerHostSinPuerto(state.urlBase) ?: state.urlBase
                    val info =
                        ConfirmacionBorradoArchivo(
                            url = validacion.urlLimpia,
                            servidorAlias = state.serverAliasConectado.ifBlank { host },
                            servidorHost = host,
                            rutaCompletaDecodificada = rutaDecodificada,
                            tamanoFormateado = MediaClassifier.formatearTamano(itemReal.size),
                            fechaFormateada = MediaClassifier.formatearFecha(itemReal.mtime),
                        )
                    _uiState.update { it.copy(deleteConfirmUrl = validacion.urlLimpia, deleteConfirmInfo = info) }
                }
            }
        }
    }

    fun cancelarConfirmacionBorrado() {
        _uiState.update { it.copy(deleteConfirmUrl = null, deleteConfirmInfo = null) }
    }

    fun confirmarBorrado() {
        if (deleteJob?.isActive == true) return
        val state = _uiState.value
        val url = state.deleteConfirmUrl ?: return
        val creds = state.credsActivas
        val urlBase = state.urlBase
        deleteJob =
            viewModelScope.launch {
                when (val res = dufsApi.borrarArchivo(url, creds, urlBase)) {
                    is HttpResult.Ok -> {
                        limpiarProgresoYNotificarBorrado(url, "🧉 Listo, desapareció de la laguna.")
                        cargarDirectorio(_uiState.value.urlActual, forzarRecarga = true)
                    }
                    is HttpResult.NotFound -> {
                        limpiarProgresoYNotificarBorrado(url, "🧉 El archivo ya no existía en el servidor.")
                        cargarDirectorio(_uiState.value.urlActual, forzarRecarga = true)
                    }
                    is HttpResult.Timeout, is HttpResult.Offline -> {
                        _uiState.update {
                            it.copy(
                                deleteConfirmUrl = null,
                                deleteConfirmInfo = null,
                                postPlaybackUrl = null,
                                errorMensaje = "🐊 No pude confirmar si se borró (${res.toUserMessage()}).",
                            )
                        }
                        cargarDirectorio(_uiState.value.urlActual, forzarRecarga = true, limpiarError = false)
                    }
                    else -> {
                        _uiState.update {
                            it.copy(
                                deleteConfirmUrl = null,
                                deleteConfirmInfo = null,
                                postPlaybackUrl = null,
                                errorMensaje = "🐊 No se pudo borrar: ${res.toUserMessage()}",
                            )
                        }
                    }
                }
            }
    }

    private fun limpiarProgresoYNotificarBorrado(
        url: String,
        mensaje: String,
    ) {
        val limpia = UrlAuthHelper.despojarAuthUrl(url).urlLimpia
        prefs.guardarProgresoVideo(limpia, null)
        _uiState.update {
            it.copy(
                deleteConfirmUrl = null,
                deleteConfirmInfo = null,
                postPlaybackUrl = null,
                progresosVideos = prefs.cargarTodosProgresos(),
                infoMensaje = mensaje,
                errorMensaje = null,
            )
        }
    }

    fun guardarServidor(servidor: ServidorConfig): String? {
        val hostLimpio = servidor.host.trim()
        if (hostLimpio.isEmpty()) return "Ingresá un host o IP válido."

        val finalSrv =
            if (servidor.id.isBlank()) {
                servidor.copy(id = UUID.randomUUID().toString(), host = hostLimpio)
            } else {
                servidor.copy(host = hostLimpio)
            }

        val actual = _uiState.value.servidores.toMutableList()
        val claveNueva = finalSrv.normalizedHostKey()
        if (claveNueva.isNotEmpty() &&
            actual.any { it.id != finalSrv.id && it.normalizedHostKey() == claveNueva }
        ) {
            return "Ya tenés guardado otro servidor con esa dirección."
        }

        val idx = actual.indexOfFirst { it.id == finalSrv.id }
        if (idx >= 0) {
            actual[idx] = finalSrv
        } else {
            actual.add(finalSrv)
        }
        if (!prefs.guardarServidores(actual)) {
            return "No se pudieron cifrar las credenciales en el almacén seguro del dispositivo. Intentá de nuevo."
        }
        _uiState.update { it.copy(servidores = actual) }
        return null
    }

    fun eliminarServidor(id: String) {
        val eliminado = _uiState.value.servidores.firstOrNull { it.id == id }
        val nueva = _uiState.value.servidores.filterNot { it.id == id }
        if (!prefs.guardarServidores(nueva)) {
            _uiState.update {
                it.copy(
                    errorMensaje =
                        "No se pudieron actualizar las credenciales en el almacén seguro del dispositivo. Intentá de nuevo.",
                )
            }
            return
        }
        val hostsEliminados =
            eliminado
                ?.let { srv ->
                    listOfNotNull(
                        UrlAuthHelper.extraerHostSinPuerto(srv.host),
                        srv.respaldo.takeIf { it.isNotBlank() }?.let { UrlAuthHelper.extraerHostSinPuerto(it) },
                    ).map { it.lowercase() }
                        .toSet()
                }.orEmpty()
        if (hostsEliminados.isNotEmpty()) {
            val progresos = prefs.cargarTodosProgresos()
            progresos.forEach { (url, prog) ->
                val hUrl = UrlAuthHelper.extraerHostSinPuerto(url)?.lowercase()
                val hBase = prog.urlBase.takeIf { it.isNotBlank() }?.let { UrlAuthHelper.extraerHostSinPuerto(it)?.lowercase() }
                val coincideUrl = hUrl != null && hUrl in hostsEliminados
                val coincideBase = hBase != null && hBase in hostsEliminados
                if (coincideUrl || coincideBase) {
                    prefs.guardarProgresoVideo(url, null)
                }
            }
            onPurgarMiniaturas?.invoke(hostsEliminados)
        }
        val limpiarUltimo = _uiState.value.ultimoServidorId == id
        if (limpiarUltimo) {
            prefs.guardarUltimoServidorId(null)
        }
        _uiState.update {
            it.copy(
                servidores = nueva,
                ultimoServidorId = if (limpiarUltimo) null else it.ultimoServidorId,
                progresosVideos = prefs.cargarTodosProgresos(),
            )
        }
    }

    fun limpiarInfoMensaje() {
        _uiState.update { it.copy(infoMensaje = null) }
    }

    fun actualizarPlayerSettings(settings: PlayerSettings) {
        val safe = settings.sanitized()
        prefs.guardarPlayerSettings(safe)
        _uiState.update { it.copy(playerSettings = safe) }
    }

    private fun lanzarCargaDirectorio(
        url: String,
        forzarRecarga: Boolean,
    ) {
        directoryJob?.cancel()
        directoryJob =
            viewModelScope.launch {
                cargarDirectorio(url, forzarRecarga)
            }
    }

    private suspend fun cargarDirectorio(
        url: String,
        forzarRecarga: Boolean,
        limpiarError: Boolean = true,
    ) {
        val norm = UrlAuthHelper.normalizarUrlDirectorio(url)
        val state = _uiState.value
        _uiState.update {
            it.copy(
                cargandoDirectorio = true,
                errorMensaje = if (limpiarError) null else it.errorMensaje,
            )
        }

        when (
            val resultado =
                dufsApi.obtenerDirectorioDetallado(
                    urlActual = norm,
                    modoOrden = state.sortMode,
                    orden = state.sortDirection,
                    creds = state.credsActivas,
                    forzarRecarga = forzarRecarga,
                )
        ) {
            is DirectoryResult.Unauthorized -> {
                _uiState.update {
                    it.copy(
                        cargandoDirectorio = false,
                        errorMensaje = "🔒 Sin permiso (${resultado.code}). Revisá las credenciales del servidor.",
                    )
                }
            }
            is DirectoryResult.NotFound -> {
                _uiState.update {
                    it.copy(
                        cargandoDirectorio = false,
                        errorMensaje = "🐊 La carpeta ya no existe en el servidor (404).",
                    )
                }
            }
            is DirectoryResult.Error -> {
                val (nuevosFallos, msg) =
                    BrowserDirectoryHelper.formatearErrorDirectorio(
                        resultado = resultado,
                        fallosPrevios = state.fallosConsecutivos,
                        maxFallos = MAX_FALLOS_CONSECUTIVOS,
                    )
                _uiState.update {
                    it.copy(
                        cargandoDirectorio = false,
                        fallosConsecutivos = nuevosFallos,
                        errorMensaje = msg,
                    )
                }
            }
            is DirectoryResult.Success -> {
                val resp = resultado.response
                prefs.guardarEstado(LastState(urlBase = state.urlBase, urlActual = norm))
                rutasCrudasActuales = resp.paths
                val items =
                    MediaClassifier.construirItems(
                        urlActual = norm,
                        paths = resp.paths,
                        mostrarOcultos = state.mostrarOcultos,
                    )

                _uiState.update {
                    it.copy(
                        cargandoDirectorio = false,
                        urlActual = norm,
                        breadcrumbs = BrowserDirectoryHelper.construirBreadcrumbs(state.urlBase, norm),
                        items = items,
                        allowDelete = resp.allowDelete,
                        fallosConsecutivos = 0,
                        errorMensaje = if (limpiarError) null else it.errorMensaje,
                    )
                }
            }
        }
    }
}
