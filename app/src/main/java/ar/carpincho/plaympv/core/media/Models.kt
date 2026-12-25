/**
 * Models.kt — Modelos de dominio y DTOs JSON para PlayMPV Carpincho.
 *
 * Define servidores predefinidos, credenciales Basic Auth, la respuesta JSON de Dufs,
 * modos de ordenamiento y los ítems navegables/reproducibles en pantalla.
 *
 * Uso: importado por la capa de datos, dominio y UI de `ar.carpincho.plaympv`.
 */
package ar.carpincho.plaympv.core.media

import ar.carpincho.plaympv.core.network.UrlAuthHelper
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

const val PUERTO_DUFS_DEFAULT = 17298

data class Credenciales(
    val usuario: String,
    val password: String,
)

@Serializable
data class ServidorConfig(
    val id: String,
    val alias: String,
    val host: String,
    val respaldo: String = "",
    val usuario: String? = null,
    val password: String? = null,
    val puertoLinks: Int = 17292,
    val puertoDragon: Int = 17296,
    val puertoRockola: Int = 17290,
    val puertoDufs: Int = PUERTO_DUFS_DEFAULT,
    @kotlinx.serialization.Transient
    val requiereReingresarCredenciales: Boolean = false,
) {
    fun credenciales(): Credenciales? {
        val u = usuario?.takeIf { it.isNotBlank() } ?: return null
        val p = password ?: ""
        return Credenciales(u, p)
    }

    /** Puertos candidatos para Dufs cuando el host no incluye un puerto explícito. */
    fun puertosDufsCandidatos(): List<String> =
        if (puertoDufs == PUERTO_DUFS_DEFAULT) {
            listOf(PUERTO_DUFS_DEFAULT.toString(), "80")
        } else {
            listOf(puertoDufs.toString())
        }

    /** Clave normalizada para detectar servidores duplicados sin importar esquema, barra o credenciales. */
    fun normalizedHostKey(): String {
        val raw = host.trim()
        if (raw.isEmpty()) return ""
        val sinAuth = UrlAuthHelper.despojarAuthUrl(raw).urlLimpia
        val conEsquema = if ("://" in sinAuth) sinAuth else "http://$sinAuth"
        return conEsquema
            .substringBefore('#')
            .substringBefore('?')
            .trimEnd('/')
            .lowercase(Locale.ROOT)
    }
}

val SERVIDORES_DEFAULT: List<ServidorConfig> = emptyList()

val CREDENCIAL_MANUAL_DEFAULT: Credenciales? = null

enum class MediaFilter(
    val etiqueta: String,
) {
    ALL("Todo"),
    VIDEO("Videos"),
    AUDIO("Audio"),
    IMAGE("Imágenes"),
    DIRECTORY("Carpetas"),
}

enum class SortMode(
    val apiValue: String,
    val etiqueta: String,
) {
    NAME("name", "Nombre"),
    MTIME("mtime", "Fecha"),
    SIZE("size", "Tamaño"),
}

enum class SortDirection(
    val apiValue: String,
) {
    ASC("asc"),
    DESC("desc"),
}

@Serializable
data class DufsPathItem(
    val name: String,
    @SerialName("path_type")
    val pathType: String,
    val size: Long? = null,
    val mtime: Long? = null,
)

@Serializable
data class DufsResponse(
    val paths: List<DufsPathItem> = emptyList(),
    @SerialName("allow_delete")
    val allowDelete: Boolean = false,
)

enum class MediaKind {
    DIRECTORY,
    VIDEO,
    AUDIO,
    IMAGE,
}

@Serializable
data class BrowserItem(
    val nombre: String,
    val tipo: MediaKind,
    val url: String,
    val tamanoBytes: Long? = null,
    val tamanoFormateado: String = "-",
    val fechaFormateada: String = "-",
    val mtimeMs: Long? = null,
)

@Serializable
data class LastState(
    val urlBase: String,
    val urlActual: String,
)

data class Breadcrumb(
    val etiqueta: String,
    val url: String,
)

@Serializable
enum class PlayerEngine {
    LIBMPV,
    EXOPLAYER,
    EXTERNAL,
}

@Serializable
data class PlayerSettings(
    val demuxerMaxMiB: Int = 200,
    val vo: String = "gpu-next",
    val profileFast: Boolean = false,
    val useExternalPlayer: Boolean = false,
    val subFontSize: Int = 55,
    val subColor: String = "#FFFFFFFF",
    val subFont: String = "sans-serif",
    val forceNative4kSurface: Boolean = false,
    val playerEngine: PlayerEngine = PlayerEngine.LIBMPV,
    val autoplayEnabled: Boolean = false,
    val shuffleEnabled: Boolean = false,
    val openYouTubeInApp: Boolean = true,
    val openYouTubeInMobileWeb: Boolean = true,
) {
    fun effectiveEngine(): PlayerEngine = if (useExternalPlayer) PlayerEngine.EXTERNAL else playerEngine

    /** Normaliza y acota valores fuera de rango antes de persistir o pasarlos a los reproductores. */
    fun sanitized(): PlayerSettings {
        val motor = effectiveEngine()
        val demuxerSeguro = if (demuxerMaxMiB <= 0) 200 else demuxerMaxMiB.coerceIn(40, 512)
        val voSeguro = if (vo in setOf("gpu-next", "gpu")) vo else "gpu-next"
        return copy(
            demuxerMaxMiB = demuxerSeguro,
            vo = voSeguro,
            useExternalPlayer = motor == PlayerEngine.EXTERNAL,
            subFontSize = SubtitleStylePresets.clampFontSize(subFontSize),
            subColor = SubtitleStylePresets.normalizarColor(subColor),
            subFont = subFont.trim().ifBlank { "sans-serif" },
            playerEngine = motor,
        )
    }
}

data class SubSizeOption(
    val etiqueta: String,
    val size: Int,
)

data class SubColorOption(
    val etiqueta: String,
    val hex: String,
)

data class SubFontOption(
    val etiqueta: String,
    val mpvName: String,
)

object SubtitleStylePresets {
    val sizes =
        listOf(
            SubSizeOption("Chico", 38),
            SubSizeOption("Mediano", 46),
            SubSizeOption("Normal", 55),
            SubSizeOption("Grande", 68),
            SubSizeOption("Gigante", 82),
        )

    val colors =
        listOf(
            SubColorOption("Blanco", "#FFFFFFFF"),
            SubColorOption("Amarillo", "#FFFFD54F"),
            SubColorOption("Cian", "#FF80DEEA"),
            SubColorOption("Verde", "#FFA5D6A7"),
            SubColorOption("Naranja", "#FFFFAB91"),
        )

    fun clampFontSize(size: Int): Int = size.coerceIn(20, 120)

    fun normalizarColor(hex: String): String {
        val limpio = hex.trim().uppercase()
        return if (limpio.matches(Regex("^#[0-9A-F]{8}$")) || limpio.matches(Regex("^#[0-9A-F]{6}$"))) {
            limpio
        } else {
            "#FFFFFFFF"
        }
    }

    fun resolverTamanoSurfaceNativo(
        habilitado: Boolean,
        physicalWidth: Int,
        physicalHeight: Int,
    ): Pair<Int, Int>? {
        if (!habilitado) return null
        return if (physicalWidth > 1920 && physicalHeight > 1080) {
            physicalWidth to physicalHeight
        } else {
            null
        }
    }
}

object SeekBarHelper {
    fun calcularPasoSeekSeg(
        durSeg: Long,
        repeatCount: Int,
    ): Long {
        val base = if (durSeg > 0L) (durSeg / 40L).coerceIn(10L, 120L) else 10L
        return if (repeatCount >= 2) base * 2L else base
    }

    fun calcularPosicionDestinoSeg(
        posSeg: Long,
        durSeg: Long,
        deltaSeg: Long,
    ): Long {
        val destino = (posSeg + deltaSeg).coerceAtLeast(0L)
        return if (durSeg > 0L) destino.coerceAtMost(durSeg) else destino
    }
}

object ExoStatsFormatter {
    fun etiquetaColorTransfer(colorTransfer: Int): String =
        when (colorTransfer) {
            6 -> "HDR10 (PQ)" // C.COLOR_TRANSFER_ST2084
            7 -> "HLG" // C.COLOR_TRANSFER_HLG
            3 -> "SDR" // C.COLOR_TRANSFER_SDR
            1 -> "Linear" // C.COLOR_TRANSFER_LINEAR
            else -> "Auto"
        }

    fun formatearBitrate(bitrateBps: Int): String =
        when {
            bitrateBps <= 0 -> "-"
            bitrateBps >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f Mbps", bitrateBps / 1_000_000f)
            else -> "${bitrateBps / 1_000} kbps"
        }

    fun formatearBufferAdelante(
        bufferedPosMs: Long,
        currentPosMs: Long,
    ): String {
        val aheadSeg = ((bufferedPosMs - currentPosMs) / 1000L).coerceAtLeast(0L)
        return "${aheadSeg}s"
    }
}

data class SubtitleCandidate(
    val id: Int,
    val lang: String,
    val title: String,
    val coincideNombre: Boolean = false,
)

object SubtitleAutoSelector {
    private val IDIOMAS_ESPANOL = setOf("spa", "es", "esp", "lat", "es-419", "es-la", "es-ar")
    private val IDIOMAS_INGLES = setOf("eng", "en", "en-us")

    fun elegirMejorIndice(candidatos: List<SubtitleCandidate>): Int? {
        if (candidatos.isEmpty()) return null
        candidatos.indexOfFirst { it.coincideNombre }.takeIf { it >= 0 }?.let { return it }
        candidatos.indexOfFirst { esEspanol(it) }.takeIf { it >= 0 }?.let { return it }
        candidatos.indexOfFirst { esIngles(it) }.takeIf { it >= 0 }?.let { return it }
        return 0
    }

    private fun esEspanol(c: SubtitleCandidate): Boolean {
        val l = c.lang.lowercase()
        val t = c.title.lowercase()
        return l in IDIOMAS_ESPANOL || t.contains("español") || t.contains("espanol") || t.contains("spanish") || t.contains("latino")
    }

    private fun esIngles(c: SubtitleCandidate): Boolean {
        val l = c.lang.lowercase()
        val t = c.title.lowercase()
        return l in IDIOMAS_INGLES || t.contains("english") || t.contains("inglés") || t.contains("ingles")
    }
}

object ThumbnailDelayHelper {
    private val REGEX_RFC1918 = Regex("^(10\\.|192\\.168\\.|172\\.(1[6-9]|2[0-9]|3[0-1])\\.).*")

    fun calcularDelayMs(url: String): Long {
        val host =
            try {
                java.net
                    .URI(url)
                    .host
                    ?.lowercase()
                    .orEmpty()
            } catch (_: java.net.URISyntaxException) {
                ""
            } catch (_: IllegalArgumentException) {
                ""
            }
        val esLocal =
            host == "localhost" ||
                host == "127.0.0.1" ||
                host.endsWith(".local") ||
                REGEX_RFC1918.matches(host)
        return if (esLocal) 0L else 750L
    }
}

data class ExternalSubtitle(
    val nombre: String,
    val url: String,
    val coincideNombre: Boolean,
)

@Serializable
data class VideoProgress(
    val posSeg: Long,
    val durSeg: Long,
    val nombre: String = "",
    val urlBase: String = "",
    val updatedAtMs: Long = 0L,
    val audioTrackKey: String? = null,
    val subTrackKey: String? = null,
)
