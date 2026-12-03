/**
 * RockolaViewModel.kt — ViewModel para La Rockola del Carpincho sincronizada como `local_player`.
 *
 * Descubre y conecta al backend `:17290`, reclama el rol `local_player` por WebSocket (`/ws`),
 * reproduce en la TV (`/api/v1/stream?path=...`) mediante `RockolaPlaybackEngine`, descarga letras
 * sincronizadas (`/api/v1/lrc`) y obedece en tiempo real a pausa, DJ Bara, cola compartida y seek
 * enviados desde cualquier otro cliente.
 *
 * Uso: instanciar desde `MainActivity` con `OkHttpRockolaClient` y `ExoRockolaAudioEngine`.
 */
package ar.carpincho.plaympv.feature.rockola

import android.view.KeyEvent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.network.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class RockolaUiState(
    val conectando: Boolean = false,
    val cargando: Boolean = false,
    val apiBaseUrl: String = "",
    val serverAlias: String = "",
    val wsConectado: Boolean = false,
    val wsReconectando: Boolean = false,
    val esLocalPlayer: Boolean = false,
    val desalojadoDeAudio: Boolean = false,
    val errorMensaje: String? = null,
    val infoMensaje: String? = null,
    val tracks: List<RockolaTrackItem> = emptyList(),
    val remoteState: RockolaRemoteState = RockolaRemoteState(),
    val posicionActualSeg: Double = 0.0,
    val duracionActualSeg: Double = 0.0,
    val letrasActuales: List<RockolaLrcLine> = emptyList(),
    val filtroQuery: String = "",
    val soloFavoritos: Boolean = false,
    val mostrarCola: Boolean = false,
    val modoFogon: Boolean = true,
    val sortMode: RockolaSortMode = RockolaSortMode.TIME,
    val ultimoItemFocoKey: String? = null,
) {
    val favoritosSet: Set<String>
        get() = remoteState.favorites.toSet()

    val tracksFiltrados: List<RockolaTrackItem>
        get() =
            RockolaUrlHelper.filtrarYOrdenar(
                tracks = tracks,
                query = filtroQuery,
                soloFavoritos = soloFavoritos,
                favoritos = favoritosSet,
                orden = sortMode,
            )

    val trackActual: RockolaTrackItem?
        get() =
            remoteState.currentTrack?.let { cur ->
                if (cur.contains("radio_announcement") || cur.contains("radio_pregenerated")) {
                    RockolaTrackItem(
                        path = cur,
                        displayTitle =
                            if (remoteState.isSynthesizingRadio) {
                                "Acomodando los micrófonos..."
                            } else {
                                "Transmisión de Cabina"
                            },
                        displayArtist = "Radio del Carpincho 🎙️",
                    )
                } else {
                    tracks.firstOrNull { it.path == cur } ?: RockolaTrackItem(path = cur)
                }
            }

    val colaTracks: List<RockolaTrackItem>
        get() =
            remoteState.queue.map { qPath ->
                tracks.firstOrNull { it.path == qPath } ?: RockolaTrackItem(path = qPath)
            }

    val indiceLetraActiva: Int
        get() = RockolaLrcParser.indiceActivo(letrasActuales, posicionActualSeg)
}

class RockolaViewModel(
    private val rockolaApi: RockolaApi,
    private val audioEngine: RockolaPlaybackEngine? = null,
) : ViewModel() {
    private val _uiState = MutableStateFlow(RockolaUiState())
    val uiState: StateFlow<RockolaUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var tickerJob: Job? = null
    private var reconnectJob: Job? = null
    private var reconnectAttempts = 0
    private var cerrandoWsManualmente = false
    private var lrcJob: Job? = null
    private var wsSession: RockolaWsSession? = null
    private var wsSessionGen: Long = 0L
    private var trackCargadoPath: String? = null
    private var ultimoPausedEnviado: Boolean? = null
    private var ultimoSeekLocalAtMs: Long = 0L

    private sealed interface RockolaWsEvent {
        val sessionGen: Long
        val apiBaseUrl: String

        data class Conectado(
            override val sessionGen: Long,
            override val apiBaseUrl: String,
        ) : RockolaWsEvent

        data class ClaimResultado(
            override val sessionGen: Long,
            override val apiBaseUrl: String,
            val ok: Boolean,
        ) : RockolaWsEvent

        data class StateUpdate(
            override val sessionGen: Long,
            override val apiBaseUrl: String,
            val state: RockolaRemoteState,
        ) : RockolaWsEvent

        data class RemoteSeek(
            override val sessionGen: Long,
            override val apiBaseUrl: String,
            val mode: String,
            val amount: Double,
        ) : RockolaWsEvent

        data class Evicted(
            override val sessionGen: Long,
            override val apiBaseUrl: String,
        ) : RockolaWsEvent

        data class Desconectado(
            override val sessionGen: Long,
            override val apiBaseUrl: String,
        ) : RockolaWsEvent
    }

    private val wsEvents = Channel<RockolaWsEvent>(Channel.UNLIMITED)

    init {
        viewModelScope.launch {
            for (evento in wsEvents) {
                if (evento.sessionGen != wsSessionGen) continue
                procesarEventoWs(evento)
            }
        }
        audioEngine?.onTrackEnded = {
            viewModelScope.launch {
                wsSession?.enviarUpdate(songEnded = true)
            }
        }
        audioEngine?.onError = { msg ->
            _uiState.update { it.copy(errorMensaje = "🎵 Error en audio TV: $msg") }
        }
    }

    fun conectarAutomaticamente(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        forzar: Boolean = false,
    ) {
        val state = _uiState.value
        if (!forzar && state.apiBaseUrl.isNotBlank() && state.tracks.isNotEmpty() && state.wsConectado) {
            return
        }
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _uiState.update { it.copy(conectando = true, errorMensaje = null, infoMensaje = null) }
                when (val res = rockolaApi.buscarServidorActivo(servidores, ultimoServidorId)) {
                    is ServiceConnectionOutcome.Success -> {
                        _uiState.update {
                            it.copy(conectando = false, apiBaseUrl = res.apiBaseUrl, serverAlias = res.serverAlias)
                        }
                        cargarYSincronizar(res.apiBaseUrl)
                    }
                    is ServiceConnectionOutcome.Failed -> {
                        _uiState.update {
                            it.copy(conectando = false, apiBaseUrl = "", errorMensaje = res.mensaje)
                        }
                    }
                }
            }
    }

    fun conectarEnServidor(
        apiBaseUrl: String,
        serverAlias: String,
    ) {
        val state = _uiState.value
        if (state.apiBaseUrl == apiBaseUrl && state.tracks.isNotEmpty() && state.wsConectado) return
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        conectando = false,
                        apiBaseUrl = apiBaseUrl,
                        serverAlias = serverAlias,
                        errorMensaje = null,
                        infoMensaje = null,
                    )
                }
                cargarYSincronizar(apiBaseUrl)
            }
    }

    fun recargar() {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                cargarBiblioteca(apiBase)
                if (!_uiState.value.wsConectado) {
                    conectarWs(apiBase)
                }
            }
    }

    private suspend fun cargarYSincronizar(apiBaseUrl: String) {
        cargarBiblioteca(apiBaseUrl)
        conectarWs(apiBaseUrl)
    }

    private suspend fun cargarBiblioteca(apiBaseUrl: String) {
        _uiState.update { it.copy(cargando = true, errorMensaje = null) }
        when (val res = rockolaApi.obtenerBiblioteca(apiBaseUrl)) {
            is HttpResult.Ok -> {
                _uiState.update {
                    it.copy(cargando = false, tracks = res.value.data, errorMensaje = null)
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        cargando = false,
                        errorMensaje = "🎵 ${res.toUserMessage()}",
                    )
                }
            }
        }
    }

    private fun conectarWs(
        apiBaseUrl: String,
        reclamar: Boolean = !_uiState.value.desalojadoDeAudio,
    ) {
        reconnectJob?.cancel()
        reconnectJob = null
        tickerJob?.cancel()
        cerrandoWsManualmente = true
        val gen = ++wsSessionGen
        wsSession?.liberar()
        wsSession = null
        cerrandoWsManualmente = false
        trackCargadoPath = null
        ultimoPausedEnviado = null

        wsSession =
            rockolaApi.conectarLocalPlayerWs(
                apiBaseUrl = apiBaseUrl,
                reclamarAlAbrir = reclamar,
                listener =
                    object : RockolaWsListener {
                        override fun onConectado() {
                            wsEvents.trySend(RockolaWsEvent.Conectado(gen, apiBaseUrl))
                        }

                        override fun onClaimResultado(ok: Boolean) {
                            wsEvents.trySend(RockolaWsEvent.ClaimResultado(gen, apiBaseUrl, ok))
                        }

                        override fun onStateUpdate(state: RockolaRemoteState) {
                            wsEvents.trySend(RockolaWsEvent.StateUpdate(gen, apiBaseUrl, state))
                        }

                        override fun onRemoteSeek(
                            mode: String,
                            amount: Double,
                        ) {
                            wsEvents.trySend(RockolaWsEvent.RemoteSeek(gen, apiBaseUrl, mode, amount))
                        }

                        override fun onEvicted(reason: String) {
                            wsEvents.trySend(RockolaWsEvent.Evicted(gen, apiBaseUrl))
                        }

                        override fun onDesconectado(motivo: String?) {
                            wsEvents.trySend(RockolaWsEvent.Desconectado(gen, apiBaseUrl))
                        }
                    },
            )
    }

    private fun procesarEventoWs(evento: RockolaWsEvent) {
        when (evento) {
            is RockolaWsEvent.Conectado -> {
                reconnectAttempts = 0
                reconnectJob?.cancel()
                reconnectJob = null
                _uiState.update { it.copy(wsConectado = true, wsReconectando = false) }
            }
            is RockolaWsEvent.ClaimResultado -> {
                if (evento.ok) {
                    _uiState.update {
                        it.copy(
                            esLocalPlayer = true,
                            desalojadoDeAudio = false,
                            infoMensaje = null,
                        )
                    }
                    iniciarTickerPosicion()
                    val st = _uiState.value.remoteState
                    st.currentTrack?.let { cur ->
                        sincronizarReproductorLocal(evento.apiBaseUrl, cur, st)
                    }
                }
            }
            is RockolaWsEvent.StateUpdate -> procesarStateUpdate(evento.apiBaseUrl, evento.state)
            is RockolaWsEvent.RemoteSeek -> {
                if (!_uiState.value.esLocalPlayer) return
                if (System.currentTimeMillis() - ultimoSeekLocalAtMs < 600L) return
                if (evento.mode.equals("relative", ignoreCase = true)) {
                    audioEngine?.seekBySec(evento.amount)
                } else {
                    audioEngine?.seekToSec(evento.amount)
                    _uiState.update { it.copy(posicionActualSeg = evento.amount.coerceAtLeast(0.0)) }
                }
            }
            is RockolaWsEvent.Evicted -> {
                audioEngine?.detener()
                tickerJob?.cancel()
                _uiState.update {
                    it.copy(
                        esLocalPlayer = false,
                        desalojadoDeAudio = true,
                        infoMensaje = null,
                    )
                }
            }
            is RockolaWsEvent.Desconectado -> {
                tickerJob?.cancel()
                _uiState.update { it.copy(wsConectado = false, wsReconectando = false, esLocalPlayer = false) }
                if (!cerrandoWsManualmente && _uiState.value.apiBaseUrl == evento.apiBaseUrl) {
                    programarReconexionWs(evento.apiBaseUrl)
                }
            }
        }
    }

    private fun procesarStateUpdate(
        apiBaseUrl: String,
        state: RockolaRemoteState,
    ) {
        val previo = _uiState.value.remoteState
        _uiState.update {
            it.copy(
                remoteState = state,
                duracionActualSeg = if (state.duration > 0.0) state.duration else it.duracionActualSeg,
            )
        }
        if (!_uiState.value.esLocalPlayer) {
            _uiState.update { it.copy(posicionActualSeg = state.timePos) }
            val nuevoTrackVisor = state.currentTrack
            if (nuevoTrackVisor != null && nuevoTrackVisor != trackCargadoPath) {
                trackCargadoPath = nuevoTrackVisor
                cargarLetrasTrack(apiBaseUrl, nuevoTrackVisor)
            } else if (nuevoTrackVisor == null && trackCargadoPath != null) {
                trackCargadoPath = null
                _uiState.update {
                    it.copy(letrasActuales = emptyList(), posicionActualSeg = 0.0, duracionActualSeg = 0.0)
                }
            }
            return
        }
        val nuevoTrack = state.currentTrack
        when {
            nuevoTrack != null && nuevoTrack != trackCargadoPath ->
                sincronizarReproductorLocal(apiBaseUrl, nuevoTrack, state)
            nuevoTrack == null -> {
                trackCargadoPath = null
                audioEngine?.detener()
                _uiState.update { it.copy(letrasActuales = emptyList(), posicionActualSeg = 0.0, duracionActualSeg = 0.0) }
            }
            else -> {
                if (previo.paused != state.paused) {
                    ultimoPausedEnviado = state.paused
                }
                audioEngine?.setPaused(state.paused)
                if (previo.volume != state.volume || previo.serverMuted != state.serverMuted) {
                    audioEngine?.setVolume(state.volume, state.serverMuted)
                }
            }
        }
    }

    fun reintentarConexionWs() {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        reconnectAttempts = 0
        conectarWs(apiBase, reclamar = !_uiState.value.desalojadoDeAudio)
    }

    fun reclamarControlAudio() {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        _uiState.update { it.copy(desalojadoDeAudio = false, infoMensaje = null) }
        val sesion = wsSession
        if (_uiState.value.wsConectado && sesion != null) {
            sesion.enviarClaim()
        } else {
            reconnectAttempts = 0
            conectarWs(apiBase, reclamar = true)
        }
    }

    private fun programarReconexionWs(apiBaseUrl: String) {
        if (reconnectJob?.isActive == true) return
        val attempt = reconnectAttempts++
        val delayMs = (1_000L shl attempt.coerceAtMost(5)).coerceAtMost(30_000L)
        _uiState.update { it.copy(wsReconectando = true) }
        reconnectJob =
            viewModelScope.launch {
                delay(delayMs)
                if (isActive && _uiState.value.apiBaseUrl == apiBaseUrl && !_uiState.value.wsConectado) {
                    conectarWs(apiBaseUrl)
                }
            }
    }

    private fun sincronizarReproductorLocal(
        apiBaseUrl: String,
        trackPath: String,
        state: RockolaRemoteState,
    ) {
        trackCargadoPath = trackPath
        ultimoPausedEnviado = state.paused
        val streamUrl = RockolaUrlHelper.construirUrlStream(apiBaseUrl, trackPath)
        if (streamUrl.isNotBlank()) {
            audioEngine?.setVolume(state.volume, state.serverMuted)
            audioEngine?.cargarYReproducir(
                streamUrl = streamUrl,
                startPaused = state.paused,
                startPosSeg = if (state.timePos > 1.5) state.timePos else 0.0,
            )
        }
        cargarLetrasTrack(apiBaseUrl, trackPath)
    }

    private fun cargarLetrasTrack(
        apiBaseUrl: String,
        trackPath: String,
    ) {
        lrcJob?.cancel()
        _uiState.update { it.copy(letrasActuales = emptyList(), posicionActualSeg = 0.0) }
        lrcJob =
            viewModelScope.launch {
                val res = rockolaApi.obtenerLetra(apiBaseUrl, trackPath)
                val texto = (res as? HttpResult.Ok)?.value
                val lineas = texto?.let { RockolaLrcParser.parsear(it) }.orEmpty()
                if (trackCargadoPath == trackPath) {
                    _uiState.update { it.copy(letrasActuales = lineas) }
                }
            }
    }

    private fun iniciarTickerPosicion() {
        tickerJob?.cancel()
        tickerJob =
            viewModelScope.launch {
                var ciclos = 0
                while (isActive && _uiState.value.esLocalPlayer) {
                    delay(100L)
                    val engine = audioEngine ?: continue
                    if (trackCargadoPath == null) continue
                    val pos = engine.posicionSeg()
                    val dur = engine.duracionSeg()
                    val paused = _uiState.value.remoteState.paused
                    val enVentanaSeek = System.currentTimeMillis() - ultimoSeekLocalAtMs < 500L
                    _uiState.update {
                        it.copy(
                            posicionActualSeg = if (enVentanaSeek) it.posicionActualSeg else pos,
                            duracionActualSeg = if (dur > 0.0) dur else it.duracionActualSeg,
                        )
                    }
                    ciclos++
                    if (ciclos % 20 == 0 || ultimoPausedEnviado != paused) {
                        ultimoPausedEnviado = paused
                        wsSession?.enviarUpdate(
                            timePos = pos,
                            duration = if (dur > 0.0) dur else null,
                            paused = paused,
                        )
                    }
                }
            }
    }

    fun urlCaratulaPara(trackPath: String?): String? {
        val apiBase = _uiState.value.apiBaseUrl
        val path = trackPath?.takeIf { it.isNotBlank() } ?: return null
        if (apiBase.isBlank()) return null
        return RockolaUrlHelper.construirUrlCover(apiBase, path, size = 512)
    }

    fun reproducirTrack(track: RockolaTrackItem) {
        enviarCmd(RockolaCommandPayload(cmd = "play", path = track.path))
    }

    fun alternarPausa() {
        val pausedActual = _uiState.value.remoteState.paused
        setPausa(!pausedActual)
    }

    fun setPausa(paused: Boolean) {
        ultimoPausedEnviado = paused
        _uiState.update { it.copy(remoteState = it.remoteState.copy(paused = paused)) }
        if (_uiState.value.esLocalPlayer) {
            audioEngine?.setPaused(paused)
        }
        enviarCmd(RockolaCommandPayload(cmd = "pause", state = paused))
    }

    fun buscarPosicion(posSec: Double) {
        val dur = _uiState.value.duracionActualSeg
        val clamped = if (dur > 0.0) posSec.coerceIn(0.0, dur) else posSec.coerceAtLeast(0.0)
        _uiState.update { it.copy(posicionActualSeg = clamped) }
        if (_uiState.value.esLocalPlayer) {
            ultimoSeekLocalAtMs = System.currentTimeMillis()
            audioEngine?.seekToSec(clamped)
        }
        enviarCmd(RockolaCommandPayload(cmd = "seek_absolute", amount = clamped))
    }

    fun adelantarORetroceder(deltaSec: Double) {
        val dur = _uiState.value.duracionActualSeg
        val nueva =
            (_uiState.value.posicionActualSeg + deltaSec).let {
                if (dur > 0.0) it.coerceIn(0.0, dur) else it.coerceAtLeast(0.0)
            }
        _uiState.update { it.copy(posicionActualSeg = nueva) }
        if (_uiState.value.esLocalPlayer) {
            ultimoSeekLocalAtMs = System.currentTimeMillis()
            audioEngine?.seekBySec(deltaSec)
        }
        enviarCmd(RockolaCommandPayload(cmd = "seek", amount = deltaSec))
    }

    fun manejarTeclaMedia(keyCode: Int): Boolean =
        when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                alternarPausa()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                setPausa(false)
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                setPausa(true)
                true
            }
            KeyEvent.KEYCODE_MEDIA_NEXT -> {
                siguiente()
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                anterior()
                true
            }
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                adelantarORetroceder(10.0)
                true
            }
            KeyEvent.KEYCODE_MEDIA_REWIND -> {
                adelantarORetroceder(-10.0)
                true
            }
            else -> false
        }

    fun siguiente() {
        enviarCmd(RockolaCommandPayload(cmd = "skip"))
    }

    fun anterior() {
        enviarCmd(RockolaCommandPayload(cmd = "prev"))
    }

    fun alternarEnCola(track: RockolaTrackItem) {
        val enCola = track.path in _uiState.value.remoteState.queue
        enviarCmd(RockolaCommandPayload(cmd = "toggle_queue", path = track.path))
        _uiState.update {
            it.copy(
                infoMensaje =
                    if (enCola) {
                        "➖ Sacado de la cola: ${track.tituloVisible}"
                    } else {
                        "➕ Agregado a la cola: ${track.tituloVisible}"
                    },
            )
        }
    }

    fun quitarDeCola(index: Int) {
        val path =
            _uiState.value.remoteState.queue
                .getOrNull(index)
        enviarCmd(RockolaCommandPayload(cmd = "remove_queue_item", index = index, path = path))
    }

    fun alternarFavorito(track: RockolaTrackItem) {
        enviarCmd(RockolaCommandPayload(cmd = "toggle_favorite", path = track.path))
    }

    fun alternarPausarAlTerminar(track: RockolaTrackItem) {
        val yaActivo = _uiState.value.remoteState.pauseAfterPath == track.path
        val pathEnviar = if (yaActivo) "" else track.path
        enviarCmd(RockolaCommandPayload(cmd = "pause_after", path = pathEnviar))
        _uiState.update {
            it.copy(
                infoMensaje =
                    if (yaActivo) {
                        "▶️ Pausa al terminar desactivada"
                    } else {
                        "⏸️ Se va a pausar cuando termine: ${track.tituloVisible}"
                    },
            )
        }
    }

    fun alternarRadio() {
        val nuevoEstado = !_uiState.value.remoteState.radioModeEnabled
        enviarCmd(RockolaCommandPayload(cmd = "toggle_radio_mode", state = nuevoEstado))
    }

    fun alternarDjBara() {
        val activo = _uiState.value.remoteState.djCarpinchoEnabled
        enviarCmd(RockolaCommandPayload(cmd = "toggle_dj_carpincho", state = !activo))
    }

    fun reproducirAlAzar() {
        val lista = _uiState.value.tracksFiltrados.ifEmpty { _uiState.value.tracks }
        val elegido = lista.randomOrNull() ?: return
        reproducirTrack(elegido)
    }

    private fun enviarCmd(payload: RockolaCommandPayload) {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        viewModelScope.launch {
            val res = rockolaApi.enviarComando(apiBase, payload)
            if (res !is HttpResult.Ok) {
                _uiState.update { it.copy(errorMensaje = res.toUserMessage()) }
            }
        }
    }

    fun actualizarFiltro(query: String) {
        _uiState.update { it.copy(filtroQuery = query) }
    }

    fun alternarSoloFavoritos() {
        _uiState.update { it.copy(soloFavoritos = !it.soloFavoritos) }
    }

    fun alternarVistaCola() {
        _uiState.update {
            val nuevaCola = !it.mostrarCola
            it.copy(
                mostrarCola = nuevaCola,
                modoFogon = if (nuevaCola) false else it.modoFogon,
            )
        }
    }

    fun alternarModoFogon() {
        _uiState.update {
            val nuevoFogon = !it.modoFogon
            it.copy(
                modoFogon = nuevoFogon,
                mostrarCola = if (nuevoFogon) false else it.mostrarCola,
            )
        }
    }

    fun setModoFogon(activo: Boolean) {
        _uiState.update {
            it.copy(
                modoFogon = activo,
                mostrarCola = if (activo) false else it.mostrarCola,
            )
        }
    }

    fun limpiarFiltros() {
        _uiState.update { it.copy(filtroQuery = "", soloFavoritos = false) }
    }

    fun seleccionarOrden(modo: RockolaSortMode) {
        _uiState.update { it.copy(sortMode = modo) }
    }

    fun registrarFoco(key: String) {
        _uiState.update { it.copy(ultimoItemFocoKey = key) }
    }

    fun limpiarInfoMensaje() {
        _uiState.update { it.copy(infoMensaje = null) }
    }

    fun navegarAtras(): Boolean {
        val st = _uiState.value
        if (st.mostrarCola) {
            _uiState.update { it.copy(mostrarCola = false) }
            return true
        }
        if (st.filtroQuery.isNotEmpty() || st.soloFavoritos) {
            limpiarFiltros()
            return true
        }
        return false
    }

    fun desconectarLocalPlayer() {
        wsSessionGen++
        reconnectJob?.cancel()
        reconnectJob = null
        reconnectAttempts = 0
        cerrandoWsManualmente = true
        tickerJob?.cancel()
        lrcJob?.cancel()
        trackCargadoPath = null
        audioEngine?.detener()
        wsSession?.liberar()
        wsSession = null
        cerrandoWsManualmente = false
        _uiState.update { it.copy(wsConectado = false, wsReconectando = false, esLocalPlayer = false) }
    }

    override fun onCleared() {
        desconectarLocalPlayer()
        audioEngine?.liberar()
        super.onCleared()
    }
}
