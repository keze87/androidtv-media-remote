/**
 * RockolaModels.kt — Modelos de dominio, parser de letras y helpers de URL para La Rockola del Carpincho.
 *
 * Modela la biblioteca (`/api/v1/library`), el estado sincronizado por WebSocket (`state_update`),
 * los comandos (`/api/v1/command`), el parser de letras sincronizadas `.lrc`/`.ass` (`/api/v1/lrc`)
 * y la construcción segura de URLs HTTP/WS respetando el puerto configurable (17290 por defecto).
 *
 * Uso: utilizado por `RockolaClient`, `RockolaViewModel` y `RockolaScreen`.
 */
package ar.carpincho.plaympv.feature.rockola

import ar.carpincho.plaympv.core.discovery.ServiceDiscoveryHelper
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.feature.archivos.BrowserFilter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

@Serializable
data class RockolaLibraryResponse(
    val status: String = "ok",
    val data: List<RockolaTrackItem> = emptyList(),
    @SerialName("default_sort")
    val defaultSort: String = "time",
)

@Serializable
data class RockolaTrackItem(
    val path: String = "",
    @SerialName("display_title")
    val displayTitle: String = "",
    @SerialName("display_artist")
    val displayArtist: String = "",
    val album: String = "Desconocido",
    @SerialName("duration_str")
    val durationStr: String = "0:00",
    val duration: Double? = null,
    @SerialName("mood_score")
    val moodScore: Double? = null,
    val artist: String? = null,
    val title: String? = null,
    @SerialName("track_hash")
    val trackHash: String? = null,
    val count: Int? = null,
) {
    val tituloVisible: String
        get() = displayTitle.ifBlank { title.orEmpty() }.ifBlank { path.substringAfterLast('/') }

    val artistaVisible: String
        get() = displayArtist.ifBlank { artist.orEmpty() }.ifBlank { "Artista desconocido" }
}

@Serializable
data class RockolaRemoteState(
    @SerialName("current_track")
    val currentTrack: String? = null,
    val paused: Boolean = false,
    val queue: List<String> = emptyList(),
    val history: List<String> = emptyList(),
    val favorites: List<String> = emptyList(),
    val volume: Int = 100,
    @SerialName("server_muted")
    val serverMuted: Boolean = false,
    @SerialName("dj_carpincho_enabled")
    val djCarpinchoEnabled: Boolean = false,
    @SerialName("radio_mode_enabled")
    val radioModeEnabled: Boolean = false,
    @SerialName("is_playing_radio_announcement")
    val isPlayingRadioAnnouncement: Boolean = false,
    @SerialName("is_synthesizing_radio")
    val isSynthesizingRadio: Boolean = false,
    @SerialName("dj_mode")
    val djMode: String = "shuffle",
    @SerialName("time_pos")
    val timePos: Double = 0.0,
    val duration: Double = 0.0,
    @SerialName("has_local_player")
    val hasLocalPlayer: Boolean = false,
    @SerialName("pause_after_path")
    val pauseAfterPath: String? = null,
)

@Serializable
data class RockolaCommandPayload(
    val cmd: String,
    val path: String? = null,
    val state: Boolean? = null,
    val amount: Double? = null,
    val vollevel: Double? = null,
    val mode: String? = null,
    val index: Int? = null,
)

@Serializable
data class RockolaLocalPlayerUpdatePayload(
    val type: String,
    @SerialName("time_pos")
    val timePos: Double? = null,
    val duration: Double? = null,
    val paused: Boolean? = null,
    @SerialName("song_ended")
    val songEnded: Boolean? = null,
)

enum class RockolaSortMode(
    val apiValue: String,
    val etiqueta: String,
) {
    TIME("time", "Como llegaron"),
    ARTIST("artist", "Por el que canta"),
    MOOD("mood", "Más Manija"),
    SHUFFLE("shuffle", "Mezcladito (A lo loco)"),
    ;

    companion object {
        fun fromApi(value: String): RockolaSortMode = entries.firstOrNull { it.apiValue == value } ?: TIME
    }
}

data class RockolaLyricSyllable(
    val text: String,
    val startSec: Double,
    val endSec: Double,
)

data class RockolaLrcLine(
    val startSec: Double,
    val text: String,
    val endSec: Double? = null,
    val syllables: List<RockolaLyricSyllable> = emptyList(),
)

object RockolaLrcParser {
    private val REGEX_LRC_TIME = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]")
    private val REGEX_ASS_TAG = Regex("\\{[^}]*\\}")
    private val REGEX_ASS_TOKEN = Regex("(\\{[^}]*\\})|([^{]+)")
    private val REGEX_ASS_KARAOKE = Regex("\\\\k[fo]?(\\d+)", RegexOption.IGNORE_CASE)

    fun parsear(contenido: String): List<RockolaLrcLine> {
        if (contenido.isBlank()) return emptyList()
        val lineas =
            contenido
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
        val esAss = lineas.any { it.startsWith("[Script Info]", ignoreCase = true) || it.startsWith("Dialogue:") }
        return if (esAss) parsearAss(lineas) else parsearLrc(lineas)
    }

    private fun parsearLrc(lineas: List<String>): List<RockolaLrcLine> {
        val resultado = mutableListOf<RockolaLrcLine>()
        for (linea in lineas) {
            val matches = REGEX_LRC_TIME.findAll(linea).toList()
            if (matches.isEmpty()) continue
            val textoLimpio = REGEX_LRC_TIME.replace(linea, "").trim()
            if (textoLimpio.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toIntOrNull() ?: continue
                val seg = m.groupValues[2].toIntOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val frac =
                    when (fracRaw.length) {
                        0 -> 0.0
                        1 -> (fracRaw.toIntOrNull() ?: 0) / 10.0
                        2 -> (fracRaw.toIntOrNull() ?: 0) / 100.0
                        else -> (fracRaw.take(3).toIntOrNull() ?: 0) / 1000.0
                    }
                resultado += RockolaLrcLine(startSec = min * 60.0 + seg + frac, text = textoLimpio)
            }
        }
        return resultado.sortedBy { it.startSec }
    }

    private fun parsearAss(lineas: List<String>): List<RockolaLrcLine> {
        val resultado = mutableListOf<RockolaLrcLine>()
        for (linea in lineas) {
            if (!linea.startsWith("Dialogue:")) continue
            // Formato ASS estándar: Dialogue: Layer,Start,End,Style,Name,MarginL,MarginR,MarginV,Effect,Text
            val cuerpo = linea.removePrefix("Dialogue:").trim()
            val campos = cuerpo.split(",", limit = 10)
            if (campos.size < 10) continue
            val inicio = parsearTiempoAss(campos[1].trim()) ?: continue
            val fin = parsearTiempoAss(campos[2].trim()) ?: (inicio + 4.0)
            val rawText = campos[9]
            val texto =
                REGEX_ASS_TAG
                    .replace(rawText, "")
                    .replace("\\N", " ")
                    .replace("\\n", " ")
                    .replace("\\h", " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
            if (texto.isNotEmpty()) {
                val syllables = parsearSilabasAss(rawText, inicio, fin)
                resultado +=
                    RockolaLrcLine(
                        startSec = inicio,
                        text = texto,
                        endSec = fin,
                        syllables = syllables,
                    )
            }
        }
        return resultado.sortedBy { it.startSec }
    }

    private fun roundCenti(value: Double): Double = kotlin.math.round(value * 100.0) / 100.0

    private fun adjuntarEspacioSilaba(
        syllables: MutableList<RockolaLyricSyllable>,
        cleanChunk: String,
        currentTime: Double,
        pendingDuration: Double?,
    ): Pair<Double, Double?> {
        if (syllables.isEmpty()) {
            val nuevoTiempo = if (pendingDuration != null) roundCenti(currentTime + pendingDuration) else currentTime
            return nuevoTiempo to null
        }
        val lastIdx = syllables.lastIndex
        val prev = syllables[lastIdx]
        val newEnd = roundCenti(prev.endSec + (pendingDuration ?: 0.0))
        syllables[lastIdx] = prev.copy(text = prev.text + cleanChunk, endSec = newEnd)
        val nuevoTiempo = if (pendingDuration != null) newEnd else currentTime
        return nuevoTiempo to if (pendingDuration != null) null else pendingDuration
    }

    private fun parsearSilabasAss(
        rawText: String,
        startSec: Double,
        endSec: Double,
    ): List<RockolaLyricSyllable> {
        var currentTime = startSec
        var pendingDuration: Double? = null
        var hasKaraokeTag = false
        val syllables = mutableListOf<RockolaLyricSyllable>()

        for (match in REGEX_ASS_TOKEN.findAll(rawText)) {
            val tagBlock = match.groups[1]?.value
            if (tagBlock != null) {
                val kMatch = REGEX_ASS_KARAOKE.find(tagBlock) ?: continue
                hasKaraokeTag = true
                pendingDuration = (kMatch.groupValues[1].toIntOrNull() ?: 0) / 100.0
                continue
            }
            val cleanChunk =
                (match.groups[2]?.value ?: continue)
                    .replace("\\N", " ")
                    .replace("\\n", " ")
                    .replace("\\h", " ")
            if (cleanChunk.isEmpty()) continue

            if (cleanChunk.isBlank()) {
                val (nextTime, nextPending) = adjuntarEspacioSilaba(syllables, cleanChunk, currentTime, pendingDuration)
                currentTime = nextTime
                pendingDuration = nextPending
                continue
            }

            val sylStart = roundCenti(currentTime)
            val sylDur = pendingDuration ?: (endSec - currentTime).coerceAtLeast(0.0)
            val sylEnd = roundCenti(sylStart + sylDur)
            syllables += RockolaLyricSyllable(text = cleanChunk, startSec = sylStart, endSec = sylEnd)
            currentTime = sylEnd
            pendingDuration = null
        }
        return if (hasKaraokeTag) syllables else emptyList()
    }

    private fun parsearTiempoAss(raw: String): Double? {
        val partes = raw.split(":")
        if (partes.size != 3) return null
        val h = partes[0].toIntOrNull() ?: return null
        val m = partes[1].toIntOrNull() ?: return null
        val s = partes[2].replace(',', '.').toDoubleOrNull() ?: return null
        return h * 3600.0 + m * 60.0 + s
    }

    fun indiceActivo(
        lineas: List<RockolaLrcLine>,
        posSeg: Double,
    ): Int {
        if (lineas.isEmpty()) return -1
        var activo = -1
        for (i in lineas.indices) {
            if (lineas[i].startSec <= posSeg + 0.15) {
                activo = i
            } else {
                break
            }
        }
        return activo
    }
}

object RockolaUrlHelper {
    fun construirCandidatosRockola(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int = 17290,
    ): List<Pair<String, String>> =
        ServiceDiscoveryHelper.construirCandidatos(
            servidores = servidores,
            ultimoServidorId = ultimoServidorId,
            puertoDefault = 17290,
            puertoSolicitado = puertoDefault,
            puertoDeServidor = { it.puertoRockola },
        )

    fun construirUrlStream(
        apiBaseUrl: String,
        trackPath: String,
    ): String {
        val base = "${apiBaseUrl.trimEnd('/')}/stream".toHttpUrlOrNull() ?: return ""
        return base
            .newBuilder()
            .addQueryParameter("path", trackPath)
            .build()
            .toString()
    }

    fun construirUrlCover(
        apiBaseUrl: String,
        trackPath: String,
        size: Int = 512,
    ): String {
        val base = "${apiBaseUrl.trimEnd('/')}/cover".toHttpUrlOrNull() ?: return ""
        return base
            .newBuilder()
            .addQueryParameter("path", trackPath)
            .addQueryParameter("size", size.toString())
            .build()
            .toString()
    }

    fun construirUrlLrc(
        apiBaseUrl: String,
        trackPath: String,
    ): String {
        val base = "${apiBaseUrl.trimEnd('/')}/lrc".toHttpUrlOrNull() ?: return ""
        return base
            .newBuilder()
            .addQueryParameter("path", trackPath)
            .build()
            .toString()
    }

    fun construirUrlWs(apiBaseUrl: String): String {
        val parsed = apiBaseUrl.trim().toHttpUrlOrNull() ?: return ""
        val scheme = if (parsed.scheme == "https") "wss" else "ws"
        val portPart =
            if ((parsed.scheme == "http" && parsed.port != 80) ||
                (parsed.scheme == "https" && parsed.port != 443)
            ) {
                ":${parsed.port}"
            } else {
                ""
            }
        return "$scheme://${parsed.host}$portPart/ws"
    }

    fun filtrarYOrdenar(
        tracks: List<RockolaTrackItem>,
        query: String,
        soloFavoritos: Boolean,
        favoritos: Set<String>,
        orden: RockolaSortMode,
    ): List<RockolaTrackItem> {
        val porFav =
            if (soloFavoritos) {
                tracks.filter { it.path in favoritos }
            } else {
                tracks
            }
        val qNorm = BrowserFilter.normalizarTextoBusqueda(query)
        val filtrados =
            if (qNorm.isEmpty()) {
                porFav
            } else {
                porFav.filter { t ->
                    BrowserFilter.normalizarTextoBusqueda(t.tituloVisible).contains(qNorm) ||
                        BrowserFilter.normalizarTextoBusqueda(t.artistaVisible).contains(qNorm) ||
                        BrowserFilter.normalizarTextoBusqueda(t.album).contains(qNorm)
                }
            }
        return when (orden) {
            RockolaSortMode.TIME -> filtrados
            RockolaSortMode.ARTIST ->
                filtrados.sortedWith(
                    compareBy<RockolaTrackItem> { it.artistaVisible.lowercase(Locale.ROOT) }
                        .thenBy { it.tituloVisible.lowercase(Locale.ROOT) },
                )
            RockolaSortMode.MOOD ->
                filtrados.sortedWith(
                    compareByDescending<RockolaTrackItem> { it.moodScore ?: Double.NEGATIVE_INFINITY }
                        .thenBy { it.tituloVisible.lowercase(Locale.ROOT) },
                )
            RockolaSortMode.SHUFFLE -> filtrados.shuffled()
        }
    }
}

object RockolaStateMerger {
    private fun JsonObject.str(
        key: String,
        fallback: String?,
    ): String? {
        val el = this[key] ?: return fallback
        return if (el is JsonNull) null else (el as? JsonPrimitive)?.contentOrNull
    }

    private fun JsonObject.bool(
        key: String,
        fallback: Boolean,
    ): Boolean {
        if (key !in this) return fallback
        return (this[key] as? JsonPrimitive)?.booleanOrNull ?: fallback
    }

    private fun JsonObject.intVal(
        key: String,
        fallback: Int,
    ): Int {
        if (key !in this) return fallback
        return (this[key] as? JsonPrimitive)?.intOrNull ?: fallback
    }

    private fun JsonObject.doubleVal(
        key: String,
        fallback: Double,
    ): Double {
        if (key !in this) return fallback
        return (this[key] as? JsonPrimitive)?.doubleOrNull ?: fallback
    }

    private fun JsonObject.strList(
        key: String,
        fallback: List<String>,
    ): List<String> {
        val arr = this[key] as? JsonArray ?: return fallback
        return arr.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    }

    /** Aplica un diff parcial `state_update` preservando las claves omitidas por el backend. */
    fun merge(
        previo: RockolaRemoteState,
        obj: JsonObject,
    ): RockolaRemoteState =
        previo.copy(
            currentTrack = obj.str("current_track", previo.currentTrack),
            paused = obj.bool("paused", previo.paused),
            queue = obj.strList("queue", previo.queue),
            history = obj.strList("history", previo.history),
            favorites = obj.strList("favorites", previo.favorites),
            volume = obj.intVal("volume", previo.volume),
            serverMuted = obj.bool("server_muted", previo.serverMuted),
            djCarpinchoEnabled = obj.bool("dj_carpincho_enabled", previo.djCarpinchoEnabled),
            radioModeEnabled = obj.bool("radio_mode_enabled", previo.radioModeEnabled),
            isPlayingRadioAnnouncement = obj.bool("is_playing_radio_announcement", previo.isPlayingRadioAnnouncement),
            isSynthesizingRadio = obj.bool("is_synthesizing_radio", previo.isSynthesizingRadio),
            djMode = obj.str("dj_mode", previo.djMode) ?: previo.djMode,
            timePos = obj.doubleVal("time_pos", previo.timePos),
            duration = obj.doubleVal("duration", previo.duration),
            hasLocalPlayer = obj.bool("has_local_player", previo.hasLocalPlayer),
            pauseAfterPath = obj.str("pause_after_path", previo.pauseAfterPath),
        )
}

enum class RockolaBackAction {
    CLOSE_SEARCH,
    RETURN_TO_FOGON,
    SHOW_TOP_BAR,
    EXIT_ROCKOLA,
}

/** Política del botón Atrás en La Rockola: Fogón oculta barra por defecto y Atrás la revela. */
object RockolaBackPolicy {
    fun resolverAtras(
        mostrarBuscador: Boolean,
        filtroQuery: String,
        modoFogon: Boolean,
        mostrarCola: Boolean,
        barraSuperiorVisible: Boolean,
    ): RockolaBackAction =
        when {
            mostrarBuscador && filtroQuery.isEmpty() -> RockolaBackAction.CLOSE_SEARCH
            !modoFogon || mostrarCola -> RockolaBackAction.RETURN_TO_FOGON
            !barraSuperiorVisible -> RockolaBackAction.SHOW_TOP_BAR
            else -> RockolaBackAction.EXIT_ROCKOLA
        }

    fun debeOcultarBarraPorPerdidaFoco(
        enFogon: Boolean,
        barraSuperiorVisible: Boolean,
        barraTuvoFoco: Boolean,
        barraTieneFoco: Boolean,
    ): Boolean = enFogon && barraSuperiorVisible && barraTuvoFoco && !barraTieneFoco
}
