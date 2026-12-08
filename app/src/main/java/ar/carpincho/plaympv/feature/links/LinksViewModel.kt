/**
 * LinksViewModel.kt — ViewModel para la pestaña separada de Los Links del Carpincho.
 *
 * Descubre el servidor de Links en el puerto 17292 usando los hosts ya guardados para Dufs,
 * gestiona filtros, ordenamiento, cola de YouTube (autoplay/shuffle), sincronización de
 * progreso contra `/api/progress` y borrado lógico contra `/api/links`.
 *
 * Uso: instanciar con `LinksApi` desde `MainActivity`.
 */
package ar.carpincho.plaympv.feature.links

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.core.network.HttpResult
import ar.carpincho.plaympv.core.network.ServiceConnectionOutcome
import ar.carpincho.plaympv.core.network.getOrNull
import ar.carpincho.plaympv.core.network.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

data class YouTubeQueue(
    val items: List<LinkItem>,
    val startIndex: Int,
)

data class LinksUiState(
    val conectando: Boolean = false,
    val cargando: Boolean = false,
    val apiBaseUrl: String = "",
    val serverAlias: String = "",
    val errorMensaje: String? = null,
    val infoMensaje: String? = null,
    val links: List<LinkItem> = emptyList(),
    val progresos: Map<String, LinkProgress> = emptyMap(),
    val filtroQuery: String = "",
    val filtroTipo: LinksFilter = LinksFilter.ALL,
    val sortMode: LinksSortMode = LinksSortMode.RECENT,
    val ultimoItemFocoKey: String? = null,
    val postPlaybackLink: LinkItem? = null,
    val postPlaybackAutoplayCountdown: Boolean = false,
    val deleteConfirmLink: LinkItem? = null,
    val deleteConfirmApiBaseUrl: String? = null,
) {
    val linksFiltrados: List<LinkItem>
        get() = YouTubeEmbedHelper.filtrarYOrdenar(links, filtroQuery, filtroTipo, sortMode)

    val ocultosCount: Int
        get() = links.count { it.isHidden }

    val reproduciblesCount: Int
        get() =
            links.count {
                val enCategoria = if (filtroTipo == LinksFilter.HIDDEN) it.isHidden else !it.isHidden
                enCategoria && it.isYouTube && (!it.youtubeId.isNullOrBlank() || !it.playlistId.isNullOrBlank())
            }
}

class LinksViewModel(
    private val linksApi: LinksApi,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LinksUiState())
    val uiState: StateFlow<LinksUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var deleteJob: Job? = null
    private var refreshJob: Job? = null
    private var linkReproduciendoPendiente: LinkItem? = null

    fun conectarAutomaticamente(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        forzar: Boolean = false,
    ) {
        val state = _uiState.value
        if (!forzar && state.apiBaseUrl.isNotBlank() && state.links.isNotEmpty()) return
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                _uiState.update {
                    it.copy(conectando = true, errorMensaje = null, infoMensaje = null)
                }
                when (val res = linksApi.buscarServidorActivo(servidores, ultimoServidorId)) {
                    is ServiceConnectionOutcome.Success -> {
                        _uiState.update {
                            it.copy(
                                conectando = false,
                                apiBaseUrl = res.apiBaseUrl,
                                serverAlias = res.serverAlias,
                            )
                        }
                        cargarDatos(res.apiBaseUrl)
                    }
                    is ServiceConnectionOutcome.Failed -> {
                        _uiState.update {
                            it.copy(
                                conectando = false,
                                apiBaseUrl = "",
                                errorMensaje = res.mensaje,
                            )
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
        if (state.apiBaseUrl == apiBaseUrl && state.links.isNotEmpty()) return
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

    private suspend fun cargarDatos(
        apiBaseUrl: String,
        limpiarError: Boolean = true,
    ) = coroutineScope {
        _uiState.update {
            it.copy(
                cargando = true,
                errorMensaje = if (limpiarError) null else it.errorMensaje,
            )
        }
        val linksDef = async { linksApi.obtenerLinks(apiBaseUrl) }
        val progDef = async { linksApi.obtenerProgresos(apiBaseUrl) }

        val linksRes = linksDef.await()
        val progresos = (progDef.await() as? HttpResult.Ok)?.value.orEmpty()

        when (linksRes) {
            is HttpResult.Ok -> {
                _uiState.update {
                    it.copy(
                        cargando = false,
                        links = linksRes.value,
                        progresos = progresos,
                        errorMensaje = if (limpiarError) null else it.errorMensaje,
                    )
                }
            }
            else -> {
                _uiState.update {
                    it.copy(
                        cargando = false,
                        errorMensaje = if (limpiarError) "🐊 ${linksRes.toUserMessage()}" else it.errorMensaje,
                    )
                }
            }
        }
    }

    fun actualizarFiltro(query: String) {
        _uiState.update { it.copy(filtroQuery = query) }
    }

    fun actualizarFiltroTipo(tipo: LinksFilter) {
        _uiState.update { it.copy(filtroTipo = tipo) }
    }

    fun limpiarFiltros() {
        _uiState.update { it.copy(filtroQuery = "", filtroTipo = LinksFilter.ALL) }
    }

    fun seleccionarOrden(modo: LinksSortMode) {
        _uiState.update { it.copy(sortMode = modo) }
    }

    fun registrarFoco(itemKey: String) {
        _uiState.update { it.copy(ultimoItemFocoKey = itemKey) }
    }

    fun limpiarInfoMensaje() {
        _uiState.update { it.copy(infoMensaje = null) }
    }

    fun navegarAtras(): Boolean {
        val state = _uiState.value
        if (state.filtroQuery.isNotEmpty()) {
            _uiState.update { it.copy(filtroQuery = "") }
            return true
        }
        if (state.filtroTipo != LinksFilter.ALL) {
            _uiState.update { it.copy(filtroTipo = LinksFilter.ALL) }
            return true
        }
        return false
    }

    private fun LinksUiState.poolVisibleActual(): List<LinkItem> =
        linksFiltrados.ifEmpty {
            links.filter { if (filtroTipo == LinksFilter.HIDDEN) it.isHidden else !it.isHidden }
        }

    fun elegirAlAzar(): LinkItem? {
        val pool = _uiState.value.poolVisibleActual()
        val yt = pool.filter { it.isYouTube && (!it.youtubeId.isNullOrBlank() || !it.playlistId.isNullOrBlank()) }
        val candidatos = yt.ifEmpty { pool }
        return if (candidatos.isNotEmpty()) candidatos.random() else null
    }

    fun construirColaYouTube(
        inicial: LinkItem,
        autoplay: Boolean,
        shuffle: Boolean,
        random: Random = Random.Default,
    ): YouTubeQueue {
        if (!autoplay) {
            return YouTubeQueue(items = listOf(inicial), startIndex = 0)
        }
        val pool =
            _uiState.value
                .poolVisibleActual()
                .filter { it.isYouTube && (!it.youtubeId.isNullOrBlank() || !it.playlistId.isNullOrBlank()) }
                .toMutableList()
        if (pool.none { it.id == inicial.id }) {
            pool.add(0, inicial)
        }
        if (!shuffle) {
            val idx = pool.indexOfFirst { it.id == inicial.id }.coerceAtLeast(0)
            return YouTubeQueue(items = pool, startIndex = idx)
        }
        val restantes = pool.filterNot { it.id == inicial.id }.toMutableList()
        restantes.shuffle(random)
        return YouTubeQueue(items = listOf(inicial) + restantes, startIndex = 0)
    }

    fun siguienteLinkPara(
        actual: LinkItem,
        shuffle: Boolean,
    ): LinkItem? {
        val todos =
            _uiState.value
                .poolVisibleActual()
                .filter { it.isYouTube && (!it.youtubeId.isNullOrBlank() || !it.playlistId.isNullOrBlank()) }
        val pool = todos.filterNot { it.id == actual.id }
        if (pool.isEmpty()) return null
        if (shuffle) return pool.random()
        val idx = todos.indexOfFirst { it.id == actual.id }
        return if (idx in todos.indices && idx + 1 < todos.size) todos[idx + 1] else pool.firstOrNull()
    }

    fun progresoPara(item: LinkItem): LinkProgress? = _uiState.value.progresos[YouTubeEmbedHelper.itemKeyPara(item)]

    fun urlImagenPara(item: LinkItem): String? {
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return item.thumbnailUrl
        return if (item.hasImage) linksApi.urlImagen(apiBase, item.id) else item.thumbnailUrl
    }

    fun registrarReproduccionIniciada(link: LinkItem) {
        linkReproduciendoPendiente = link
        _uiState.update { it.copy(infoMensaje = null) }
    }

    fun alVolverDeEmbed(
        posSeg: Long? = null,
        durSeg: Long? = null,
        errorMensaje: String? = null,
        playedLinkId: Int? = null,
        completado: Boolean = false,
    ) {
        val state = _uiState.value
        val linkReal =
            if (playedLinkId != null) {
                state.links.firstOrNull { it.id == playedLinkId }
            } else {
                null
            } ?: linkReproduciendoPendiente
        linkReproduciendoPendiente = null

        if (!errorMensaje.isNullOrBlank()) {
            _uiState.update {
                it.copy(postPlaybackLink = null, postPlaybackAutoplayCountdown = false, errorMensaje = errorMensaje)
            }
            return
        }

        if (linkReal == null) return
        val key = YouTubeEmbedHelper.itemKeyPara(linkReal)

        if (posSeg != null && durSeg != null && durSeg > 0L && posSeg >= 0L) {
            val curr = posSeg.coerceAtMost(durSeg).toDouble()
            val dur = durSeg.toDouble()
            val pct = ((curr / dur) * 100.0).roundToInt().coerceIn(0, 100)
            val isCompleted = completado || (dur - curr <= 15.0) || pct >= 95
            val nuevoProg =
                LinkProgress(
                    currentSec = curr,
                    maxWatchedSec = maxOf(curr, state.progresos[key]?.maxWatchedSec ?: 0.0),
                    durationSec = dur,
                    percent = pct,
                    completed = isCompleted,
                )
            _uiState.update {
                it.copy(
                    progresos = it.progresos + (key to nuevoProg),
                    ultimoItemFocoKey = key,
                )
            }
            val apiBase = state.apiBaseUrl
            if (apiBase.isNotBlank()) {
                viewModelScope.launch {
                    linksApi.guardarProgreso(
                        apiBaseUrl = apiBase,
                        itemKey = key,
                        currentSec = curr,
                        durationSec = dur,
                        forceCompleted = isCompleted,
                    )
                    val actualizados = (linksApi.obtenerProgresos(apiBase) as? HttpResult.Ok)?.value.orEmpty()
                    if (actualizados.isNotEmpty()) {
                        _uiState.update { it.copy(progresos = actualizados) }
                    }
                }
            }
        } else if (state.apiBaseUrl.isNotBlank()) {
            val apiBase = state.apiBaseUrl
            viewModelScope.launch {
                val actualizados = (linksApi.obtenerProgresos(apiBase) as? HttpResult.Ok)?.value.orEmpty()
                if (actualizados.isNotEmpty()) {
                    _uiState.update { it.copy(progresos = actualizados) }
                }
            }
        }

        _uiState.update {
            it.copy(postPlaybackLink = linkReal, postPlaybackAutoplayCountdown = completado)
        }
    }

    fun cerrarPostReproduccion() {
        _uiState.update {
            it.copy(
                postPlaybackLink = null,
                postPlaybackAutoplayCountdown = false,
                deleteConfirmLink = null,
                deleteConfirmApiBaseUrl = null,
            )
        }
    }

    fun solicitarConfirmacionBorrado() {
        val state = _uiState.value
        val link = state.postPlaybackLink ?: return
        _uiState.update {
            it.copy(
                deleteConfirmLink = link,
                deleteConfirmApiBaseUrl = state.apiBaseUrl,
                postPlaybackAutoplayCountdown = false,
            )
        }
    }

    fun solicitarBorradoDirecto(link: LinkItem) {
        _uiState.update {
            it.copy(
                deleteConfirmLink = link,
                deleteConfirmApiBaseUrl = it.apiBaseUrl,
            )
        }
    }

    fun definirPosicion(
        link: LinkItem,
        posSeg: Long,
    ) {
        val key = YouTubeEmbedHelper.itemKeyPara(link)
        val prev = _uiState.value.progresos[key]
        val pos = posSeg.coerceAtLeast(0L).toDouble()
        val dur = maxOf(prev?.durationSec ?: 0.0, pos, 60.0)
        val pct = ((pos / dur) * 100.0).roundToInt().coerceIn(0, 100)
        val completado = pct >= 95
        val nuevoProg =
            LinkProgress(
                currentSec = pos,
                maxWatchedSec = maxOf(pos, prev?.maxWatchedSec ?: 0.0),
                durationSec = dur,
                percent = pct,
                completed = completado,
            )
        _uiState.update {
            it.copy(
                progresos = it.progresos + (key to nuevoProg),
                infoMensaje = "⏱ Posición guardada",
            )
        }
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isNotBlank()) {
            viewModelScope.launch {
                linksApi.guardarProgreso(
                    apiBaseUrl = apiBase,
                    itemKey = key,
                    currentSec = pos,
                    durationSec = dur,
                    forceCompleted = completado,
                    reset = pos == 0.0,
                )
            }
        }
    }

    fun marcarComoVisto(
        link: LinkItem,
        visto: Boolean,
    ) {
        val key = YouTubeEmbedHelper.itemKeyPara(link)
        val prev = _uiState.value.progresos[key]
        val dur = maxOf(prev?.durationSec ?: 0.0, link.timestampSec.toDouble(), 60.0)
        val nuevoProg =
            if (visto) {
                LinkProgress(
                    currentSec = dur,
                    maxWatchedSec = maxOf(dur, prev?.maxWatchedSec ?: 0.0),
                    durationSec = dur,
                    percent = 100,
                    completed = true,
                )
            } else {
                LinkProgress(
                    currentSec = 0.0,
                    maxWatchedSec = 0.0,
                    durationSec = dur,
                    percent = 0,
                    completed = false,
                )
            }
        _uiState.update {
            it.copy(
                progresos = it.progresos + (key to nuevoProg),
                infoMensaje = if (visto) "✅ Marcado como visto" else "🔄 Marcado como no visto",
            )
        }
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isNotBlank()) {
            viewModelScope.launch {
                linksApi.guardarProgreso(
                    apiBaseUrl = apiBase,
                    itemKey = key,
                    currentSec = nuevoProg.currentSec,
                    durationSec = dur,
                    forceCompleted = visto,
                    reset = !visto,
                )
            }
        }
    }

    fun actualizarDatosLink(link: LinkItem) {
        if (refreshJob?.isActive == true) return
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        refreshJob =
            viewModelScope.launch {
                _uiState.update { it.copy(infoMensaje = "🐾 Actualizando datos de ${link.tituloVisible}...") }
                val res = linksApi.refrescarLink(apiBase, link.id)
                val actualizado = res.getOrNull()
                if (actualizado != null) {
                    _uiState.update { state ->
                        state.copy(
                            links = state.links.map { if (it.id == actualizado.id) actualizado else it },
                            infoMensaje = "🧉 Datos actualizados",
                        )
                    }
                } else {
                    val msg = if (res is HttpResult.Ok) "🐊 No pude actualizar los datos de ese enlace." else "🐊 ${res.toUserMessage()}"
                    _uiState.update { it.copy(infoMensaje = msg) }
                }
            }
    }

    fun alternarOculto(link: LinkItem) {
        val nuevoOculto = !link.isHidden
        _uiState.update { state ->
            state.copy(
                links = state.links.map { if (it.id == link.id) it.copy(isHidden = nuevoOculto) else it },
                infoMensaje = if (nuevoOculto) "🙈 Agregado a ocultos" else "👀 Sacado de ocultos",
            )
        }
        val apiBase = _uiState.value.apiBaseUrl
        if (apiBase.isBlank()) return
        viewModelScope.launch {
            val res = linksApi.actualizarOculto(apiBase, link.id, nuevoOculto)
            val actualizado = res.getOrNull()
            if (actualizado != null) {
                _uiState.update { state ->
                    state.copy(
                        links = state.links.map { if (it.id == actualizado.id) actualizado else it },
                    )
                }
            } else if (res !is HttpResult.Ok) {
                _uiState.update { state ->
                    state.copy(
                        links = state.links.map { if (it.id == link.id) link else it },
                        infoMensaje = "🐊 No pude actualizar oculto: ${res.toUserMessage()}",
                    )
                }
            }
        }
    }

    fun cancelarConfirmacionBorrado() {
        _uiState.update { it.copy(deleteConfirmLink = null, deleteConfirmApiBaseUrl = null) }
    }

    fun confirmarBorrado() {
        val state = _uiState.value
        val apiBase = state.deleteConfirmApiBaseUrl?.takeIf { it.isNotBlank() } ?: state.apiBaseUrl
        val link =
            state.deleteConfirmLink
                ?.takeIf { deleteJob?.isActive != true && apiBase.isNotBlank() }
                ?: return
        deleteJob =
            viewModelScope.launch {
                val res = linksApi.borrarLink(apiBase, link.id)
                if (res is HttpResult.Ok) {
                    _uiState.update { actual ->
                        actual.copy(
                            links = actual.links.filterNot { it.id == link.id },
                            deleteConfirmLink = null,
                            deleteConfirmApiBaseUrl = null,
                            postPlaybackLink = null,
                            infoMensaje = "🧉 Enlace quitado de Los Links del Carpincho.",
                        )
                    }
                } else {
                    val msg =
                        if (res is HttpResult.Timeout || res is HttpResult.Offline) {
                            "🐊 No pude confirmar si se borró el enlace (${res.toUserMessage()})."
                        } else {
                            "🐊 No pude borrar el enlace: ${res.toUserMessage()}"
                        }
                    _uiState.update {
                        it.copy(
                            deleteConfirmLink = null,
                            deleteConfirmApiBaseUrl = null,
                            postPlaybackLink = null,
                            errorMensaje = msg,
                        )
                    }
                    cargarDatos(apiBase, limpiarError = false)
                }
            }
    }
}
