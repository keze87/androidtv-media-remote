/**
 * DragonViewModel.kt — ViewModel para la pestaña Las Series del Dr@gón.
 *
 * Descubre y consulta `/api/torrents` y `/api/status`, gestiona filtros por categoría y
 * búsqueda sin tildes, ordenamiento, inicio/detención de descargas con polling en vivo,
 * resolución de archivos a URLs de Dufs y guardado de historial en `/api/history/set`.
 *
 * Uso: instanciar con `DragonApi` desde `MainActivity`.
 */
package ar.carpincho.plaympv.feature.dragon

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.network.getOrNull
import ar.carpincho.plaympv.core.network.toUserMessage
import ar.carpincho.plaympv.feature.archivos.BrowserFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

data class DragonUiState(
    val conectando: Boolean = false,
    val cargando: Boolean = false,
    val apiBaseUrl: String = "",
    val serverAlias: String = "",
    val errorMensaje: String? = null,
    val infoMensaje: String? = null,
    val series: List<DragonTorrentItem> = emptyList(),
    val serieSeleccionadaMd5: String? = null,
    val currentFolderPath: List<String> = emptyList(),
    val soloVideos: Boolean = false,
    val fileSortOverride: String? = null,
    val scrollTargetFileIndex: Int? = null,
    val filtroQuery: String = "",
    val filtroCategoria: String? = null,
    val mostrarCompletados: Boolean = false,
    val mostrarOcultos: Boolean = false,
    val sortMode: DragonSortMode = DragonSortMode.RECENT,
    val downloadStatus: DragonDownloadStatus? = null,
    val descargaListaParaAbrir: Pair<DragonTorrentItem, DragonFileItem>? = null,
    val ultimoItemFocoKey: String? = null,
    val resolviendoUrl: Boolean = false,
) {
    val categoriasDisponibles: List<String>
        get() =
            series
                .mapNotNull {
                    it.category?.takeIf { c ->
                        c.isNotBlank() &&
                            !c.equals("completed", ignoreCase = true) &&
                            !c.equals("hidden", ignoreCase = true)
                    }
                }.distinctBy { it.lowercase() }
                .sorted()

    val completadosCount: Int
        get() = series.count { it.category.equals("completed", ignoreCase = true) }

    val ocultosCount: Int
        get() = series.count { it.category.equals("hidden", ignoreCase = true) }

    val seriesFiltradas: List<DragonTorrentItem>
        get() =
            DragonUrlHelper.filtrarYOrdenarSeries(
                series = series,
                query = filtroQuery,
                categoria = filtroCategoria,
                orden = sortMode,
                mostrarCompletados = mostrarCompletados,
                mostrarOcultos = mostrarOcultos,
            )

    val serieActual: DragonTorrentItem?
        get() = serieSeleccionadaMd5?.let { md5 -> series.firstOrNull { it.md5 == md5 } }

    val siguienteEpisodioActual: DragonFileItem?
        get() = serieActual?.let { DragonUrlHelper.siguienteEpisodio(it) }

    val ultimoVistoActual: DragonFileItem?
        get() =
            serieActual?.let { s ->
                s.historyIndex?.let { idx -> s.files.firstOrNull { it.index == idx } }
            }

    val fileSortActivo: String
        get() = fileSortOverride ?: serieActual?.fileSort ?: "index_asc"

    val folderContents: DragonFolderContents
        get() {
            val serie = serieActual ?: return DragonFolderContents(emptyList(), emptyList())
            val qNorm = BrowserFilter.normalizarTextoBusqueda(filtroQuery)
            if (qNorm.isNotEmpty()) {
                val filtrados =
                    serie.files.filter { f ->
                        val pasaVideo = !soloVideos || MediaClassifier.clasificarArchivo(f.filename) == MediaKind.VIDEO
                        pasaVideo &&
                            (
                                BrowserFilter.normalizarTextoBusqueda(f.filename).contains(qNorm) ||
                                    BrowserFilter.normalizarTextoBusqueda(f.path).contains(qNorm)
                            )
                    }
                return DragonFolderContents(subfolders = emptyList(), files = filtrados)
            }
            return DragonUrlHelper.obtenerContenidoCarpeta(serie, currentFolderPath, soloVideos)
        }

    val episodiosOrdenados: List<DragonFileItem>
        get() = DragonUrlHelper.ordenarEpisodios(folderContents.files, fileSortActivo)
}

class DragonViewModel(
    private val dragonApi: DragonApi,
) : ViewModel() {
    private val _uiState = MutableStateFlow(DragonUiState())
    val uiState: StateFlow<DragonUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var pollJob: Job? = null
    private var downloadMutationJob: Job? = null
    private var reproduccionPendiente: Pair<DragonTorrentItem, DragonFileItem>? = null
    private var descargaActivaObjetivo: Pair<String, Int>? = null

    fun conectarAutomaticamente(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        forzar: Boolean = false,
    ) {
        val state = _uiState.value
        if (!forzar && state.apiBaseUrl.isNotBlank() && state.series.isNotEmpty()) return
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _uiState.update { it.copy(conectando = true, errorMensaje = null, infoMensaje = null) }
                when (val res = dragonApi.buscarServidorActivo(servidores, ultimoServidorId)) {
                    is ServiceConnectionOutcome.Success -> {
                        _uiState.update {
                            it.copy(conectando = false, apiBaseUrl = res.apiBaseUrl, serverAlias = res.serverAlias)
                        }
                        cargarDatos(res.apiBaseUrl)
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
        if (state.apiBaseUrl == apiBaseUrl && state.series.isNotEmpty()) return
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
                cargarDatos(apiBaseUrl)
            }
    }

    fun recargar() {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _uiState.update { it.copy(infoMensaje = null) }
                cargarDatos(apiBase)
            }
    }

    private suspend fun cargarDatos(apiBaseUrl: String) =
        coroutineScope {
            _uiState.update { it.copy(cargando = true, errorMensaje = null) }
            val torrentsDef = async { dragonApi.obtenerTorrents(apiBaseUrl) }
            val statusDef = async { dragonApi.obtenerEstado(apiBaseUrl) }

            val torrentsRes = torrentsDef.await()
            val status = statusDef.await().getOrNull()

            when (torrentsRes) {
                is HttpResult.Ok -> {
                    val lista = torrentsRes.value
                    _uiState.update {
                        it.copy(
                            cargando = false,
                            series = lista,
                            downloadStatus = status,
                            errorMensaje = null,
                        )
                    }
                    if (status?.state == "downloading") {
                        iniciarPollingEstado(apiBaseUrl)
                    }
                }
                else -> {
                    _uiState.update {
                        it.copy(
                            cargando = false,
                            errorMensaje = "🐉 ${torrentsRes.toUserMessage()}",
                        )
                    }
                }
            }
        }

    fun abrirSerie(md5: String) {
        _uiState.update {
            it.copy(
                serieSeleccionadaMd5 = md5,
                currentFolderPath = emptyList(),
                filtroQuery = "",
                soloVideos = false,
                fileSortOverride = null,
                scrollTargetFileIndex = null,
                ultimoItemFocoKey = null,
                infoMensaje = null,
            )
        }
    }

    fun volverAListaSeries() {
        _uiState.update {
            it.copy(
                serieSeleccionadaMd5 = null,
                currentFolderPath = emptyList(),
                filtroQuery = "",
                soloVideos = false,
                fileSortOverride = null,
                scrollTargetFileIndex = null,
                ultimoItemFocoKey = null,
            )
        }
    }

    fun entrarSubcarpeta(nombre: String) {
        _uiState.update {
            it.copy(
                currentFolderPath = it.currentFolderPath + nombre,
                scrollTargetFileIndex = null,
                ultimoItemFocoKey = null,
            )
        }
    }

    fun navegarACarpeta(indice: Int) {
        _uiState.update {
            val nuevaRuta = if (indice < 0) emptyList() else it.currentFolderPath.take(indice + 1)
            it.copy(
                currentFolderPath = nuevaRuta,
                scrollTargetFileIndex = null,
                ultimoItemFocoKey = null,
            )
        }
    }

    fun alternarSoloVideos() {
        _uiState.update { it.copy(soloVideos = !it.soloVideos) }
    }

    fun seleccionarOrdenArchivos(apiKey: String) {
        _uiState.update { it.copy(fileSortOverride = apiKey) }
    }

    fun irAlActual() {
        val state = _uiState.value
        val serie = state.serieActual ?: return
        val target = state.siguienteEpisodioActual ?: state.ultimoVistoActual ?: serie.files.firstOrNull() ?: return
        val ruta = DragonUrlHelper.rutaCarpetaParaArchivo(serie, target)
        _uiState.update {
            it.copy(
                filtroQuery = "",
                soloVideos = false,
                currentFolderPath = ruta,
                scrollTargetFileIndex = target.index,
                ultimoItemFocoKey = "ep_${target.index}",
            )
        }
    }

    fun consumirScrollTarget() {
        _uiState.update { it.copy(scrollTargetFileIndex = null) }
    }

    fun marcarComoActual(
        serie: DragonTorrentItem,
        file: DragonFileItem,
    ) {
        _uiState.update { state ->
            state.copy(
                series =
                    state.series.map { s ->
                        if (s.md5 == serie.md5) {
                            s.copy(
                                historyIndex = file.index,
                                lastFilename = file.filename,
                                playbackTime = 0.0,
                                playbackPct = 0.0,
                            )
                        } else {
                            s
                        }
                    },
                infoMensaje = "📌 Marcado como actual: #${file.index} (${file.filename})",
            )
        }
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isNotBlank()) {
            viewModelScope.launch {
                dragonApi.guardarHistorial(
                    apiBaseUrl = apiBase,
                    payload =
                        DragonHistoryPayload(
                            md5 = serie.md5,
                            fileIndex = file.index,
                            filename = file.filename,
                            audioIdx = serie.audioIdx,
                            subIdx = serie.subIdx,
                            playbackTime = 0.0,
                            playbackPct = 0.0,
                            duration = 0.0,
                        ),
                )
            }
        }
    }

    fun actualizarFiltro(query: String) {
        _uiState.update { it.copy(filtroQuery = query) }
    }

    fun actualizarCategoria(categoria: String?) {
        _uiState.update { it.copy(filtroCategoria = categoria) }
    }

    fun alternarCompletados() {
        _uiState.update { it.copy(mostrarCompletados = !it.mostrarCompletados, filtroCategoria = null) }
    }

    fun alternarOcultos() {
        _uiState.update { it.copy(mostrarOcultos = !it.mostrarOcultos, filtroCategoria = null) }
    }

    fun limpiarFiltros() {
        _uiState.update { it.copy(filtroQuery = "", filtroCategoria = null, soloVideos = false) }
    }

    fun seleccionarOrden(modo: DragonSortMode) {
        _uiState.update { it.copy(sortMode = modo) }
    }

    fun registrarFoco(key: String) {
        _uiState.update { it.copy(ultimoItemFocoKey = key) }
    }

    fun limpiarInfoMensaje() {
        _uiState.update { it.copy(infoMensaje = null) }
    }

    fun navegarAtras(): Boolean {
        val state = _uiState.value
        if (state.serieSeleccionadaMd5 != null) {
            if (state.filtroQuery.isNotEmpty() || state.soloVideos) {
                _uiState.update { it.copy(filtroQuery = "", soloVideos = false) }
                return true
            }
            if (state.currentFolderPath.isNotEmpty()) {
                _uiState.update {
                    it.copy(
                        currentFolderPath = it.currentFolderPath.dropLast(1),
                        ultimoItemFocoKey = null,
                    )
                }
                return true
            }
            volverAListaSeries()
            return true
        }
        if (state.filtroQuery.isNotEmpty() || state.filtroCategoria != null) {
            _uiState.update { it.copy(filtroQuery = "", filtroCategoria = null) }
            return true
        }
        return false
    }

    fun urlCaratulaPara(serie: DragonTorrentItem): String? {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return null
        return dragonApi.urlCaratula(apiBase, serie.coverUrl)
    }

    fun iniciarDescarga(
        serie: DragonTorrentItem,
        file: DragonFileItem,
    ) {
        if (downloadMutationJob?.isActive == true) return
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank() || serie.torrentPath.isBlank()) return
        descargaActivaObjetivo = serie.md5 to file.index
        downloadMutationJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(
                        descargaListaParaAbrir = null,
                        infoMensaje = "⬇️ Arrancando descarga de ${file.filename}...",
                    )
                }
                val res = dragonApi.iniciarDescarga(apiBase, serie.torrentPath, file.index)
                if (res is HttpResult.Ok) {
                    dragonApi.obtenerEstado(apiBase).getOrNull()?.let { st ->
                        _uiState.update { it.copy(downloadStatus = st) }
                    }
                    iniciarPollingEstado(apiBase)
                } else {
                    descargaActivaObjetivo = null
                    _uiState.update {
                        it.copy(errorMensaje = "🐊 No pude iniciar la descarga: ${res.toUserMessage()}")
                    }
                }
            }
    }

    fun detenerDescarga() {
        if (downloadMutationJob?.isActive == true) return
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        descargaActivaObjetivo = null
        downloadMutationJob =
            viewModelScope.launch {
                val res = dragonApi.detenerDescarga(apiBase)
                pollJob?.cancel()
                val st = dragonApi.obtenerEstado(apiBase).getOrNull()
                _uiState.update {
                    it.copy(
                        downloadStatus = st,
                        infoMensaje = if (res is HttpResult.Ok) "⏹ Descarga frenada" else it.infoMensaje,
                        errorMensaje = if (res is HttpResult.Ok) it.errorMensaje else "🐊 ${res.toUserMessage()}",
                    )
                }
                cargarDatos(apiBase)
            }
    }

    fun cerrarDialogoDescargaLista() {
        _uiState.update { it.copy(descargaListaParaAbrir = null) }
    }

    private fun iniciarPollingEstado(apiBaseUrl: String) {
        pollJob?.cancel()
        pollJob =
            viewModelScope.launch {
                var estabaDescargando = true
                while (isActive && estabaDescargando) {
                    delay(1000L)
                    val st = dragonApi.obtenerEstado(apiBaseUrl).getOrNull() ?: continue
                    val previo = _uiState.value.downloadStatus
                    val listoAntes = previo?.fileReady == true
                    _uiState.update { it.copy(downloadStatus = st) }
                    if (st.state != "downloading" || (!listoAntes && st.fileReady)) {
                        val listaRes = dragonApi.obtenerTorrents(apiBaseUrl)
                        if (listaRes is ar.carpincho.plaympv.core.network.HttpResult.Ok) {
                            val lista = listaRes.value
                            var parListo: Pair<DragonTorrentItem, DragonFileItem>? = null
                            if (st.state != "downloading" && st.state != "error") {
                                val objetivo = descargaActivaObjetivo
                                val prevMd5 = previo?.md5
                                val prevFilename = previo?.filename
                                val serieMatch =
                                    when {
                                        objetivo != null -> lista.firstOrNull { it.md5 == objetivo.first }
                                        !prevMd5.isNullOrBlank() -> lista.firstOrNull { it.md5 == prevMd5 }
                                        else -> null
                                    }
                                val fileMatch =
                                    if (serieMatch != null) {
                                        when {
                                            objetivo != null -> serieMatch.files.firstOrNull { it.index == objetivo.second }
                                            !prevFilename.isNullOrBlank() -> serieMatch.files.firstOrNull { it.filename == prevFilename }
                                            else -> null
                                        }
                                    } else {
                                        null
                                    }
                                if (serieMatch != null && fileMatch != null && fileMatch.downloaded) {
                                    parListo = serieMatch to fileMatch
                                }
                                descargaActivaObjetivo = null
                            }
                            _uiState.update {
                                it.copy(
                                    series = lista,
                                    descargaListaParaAbrir = parListo ?: it.descargaListaParaAbrir,
                                )
                            }
                        }
                        if (st.state != "downloading") {
                            estabaDescargando = false
                        }
                    }
                }
            }
    }

    suspend fun resolverUrlParaReproducir(
        dufsBaseUrl: String,
        creds: Credenciales?,
        file: DragonFileItem,
    ): String? {
        if (dufsBaseUrl.isBlank()) return null
        _uiState.update { it.copy(resolviendoUrl = true, errorMensaje = null) }
        val res =
            dragonApi.resolverUrlDufs(
                dufsBaseUrl = dufsBaseUrl,
                creds = creds,
                absPath = file.absPath,
                torrentRelPath = file.path,
            )
        _uiState.update { it.copy(resolviendoUrl = false) }
        return when (res) {
            is HttpResult.Ok -> res.value
            is HttpResult.NotFound -> {
                _uiState.update {
                    it.copy(
                        errorMensaje = "🐊 No encontré '${file.filename}' dentro de la raíz servida por Dufs (${file.absPath}).",
                    )
                }
                null
            }
            else -> {
                _uiState.update { it.copy(errorMensaje = res.toUserMessage()) }
                null
            }
        }
    }

    fun registrarReproduccionIniciada(
        serie: DragonTorrentItem,
        file: DragonFileItem,
    ) {
        reproduccionPendiente = serie to file
        _uiState.update { it.copy(errorMensaje = null, infoMensaje = null) }
    }

    fun alVolverDeReproductor(
        posSeg: Long? = null,
        durSeg: Long? = null,
        errorMensaje: String? = null,
        audioTrackKey: String? = null,
        subTrackKey: String? = null,
    ) {
        val pendiente = reproduccionPendiente
        reproduccionPendiente = null

        if (!errorMensaje.isNullOrBlank()) {
            _uiState.update { it.copy(errorMensaje = errorMensaje) }
            return
        }

        val (serie, file) = pendiente ?: return
        val serieActual = _uiState.value.series.firstOrNull { it.md5 == serie.md5 } ?: serie
        val pistas =
            DragonTrackPreferenceHelper.aplicarResultado(
                audioActual = serieActual.audioIdx,
                subActual = serieActual.subIdx,
                audioKey = audioTrackKey,
                subKey = subTrackKey,
            )
        val hayProgresoValido = posSeg != null && durSeg != null && durSeg > 0L && posSeg >= 0L
        val cambioPistas = pistas.audioIdx != serieActual.audioIdx || pistas.subIdx != serieActual.subIdx
        if (!hayProgresoValido && !cambioPistas) return

        val pos = if (hayProgresoValido) posSeg!!.coerceAtMost(durSeg!!).toDouble() else serieActual.playbackTime
        val dur = if (hayProgresoValido) durSeg!!.toDouble() else serieActual.duration
        val pct =
            if (hayProgresoValido) {
                ((pos / dur) * 100.0).coerceIn(0.0, 100.0)
            } else {
                serieActual.playbackPct
            }
        val pctRound = pct.roundToInt()

        _uiState.update { state ->
            state.copy(
                series =
                    state.series.map { s ->
                        if (s.md5 == serie.md5) {
                            s.copy(
                                audioIdx = pistas.audioIdx,
                                subIdx = pistas.subIdx,
                                historyIndex = if (hayProgresoValido) file.index else s.historyIndex,
                                lastFilename = if (hayProgresoValido) file.filename else s.lastFilename,
                                playbackTime = pos,
                                playbackPct = pct,
                                duration = dur,
                            )
                        } else {
                            s
                        }
                    },
                infoMensaje =
                    if (hayProgresoValido) {
                        "🧉 Progreso guardado ($pctRound%)"
                    } else {
                        "🎧 Pistas guardadas para la serie"
                    },
            )
        }

        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isNotBlank()) {
            viewModelScope.launch {
                dragonApi.guardarHistorial(
                    apiBaseUrl = apiBase,
                    payload =
                        DragonHistoryPayload(
                            md5 = serie.md5,
                            fileIndex = if (hayProgresoValido) file.index else serieActual.historyIndex,
                            filename = if (hayProgresoValido) file.filename else serieActual.lastFilename,
                            audioIdx = pistas.audioIdx,
                            subIdx = pistas.subIdx,
                            playbackTime = pos,
                            playbackPct = pct,
                            duration = dur,
                        ),
                )
            }
        }
    }

    fun pausarPolling() {
        pollJob?.cancel()
        pollJob = null
    }

    override fun onCleared() {
        pollJob?.cancel()
        loadJob?.cancel()
        super.onCleared()
    }
}
