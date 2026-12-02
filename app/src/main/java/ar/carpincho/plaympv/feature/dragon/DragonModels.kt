/**
 * DragonModels.kt — Modelos de dominio y resolución de rutas Dufs para Las Series del Dr@gón.
 *
 * Modela las respuestas de `/api/health`, `/api/torrents`, `/api/status` y `/api/history/set`
 * del servidor Dragon, además del algoritmo de candidatos Dufs sobre `abs_path` con encoding
 * seguro por segmento y ordenamiento/filtrado de series y episodios.
 *
 * Uso: utilizado por `DragonApi`, `DragonViewModel` y `DragonScreen`.
 */
package ar.carpincho.plaympv.feature.dragon

import ar.carpincho.plaympv.core.discovery.ServiceDiscoveryHelper
import ar.carpincho.plaympv.core.media.MediaClassifier
import ar.carpincho.plaympv.core.media.MediaKind
import ar.carpincho.plaympv.core.media.ServidorConfig
import ar.carpincho.plaympv.feature.archivos.BrowserFilter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

@Serializable
data class DragonHealthResponse(
    val status: String = "",
    val service: String = "",
    @SerialName("torrents_count")
    val torrentsCount: Int = 0,
    @SerialName("download_state")
    val downloadState: String = "idle",
)

@Serializable
data class DragonFileItem(
    val index: Int = 1,
    val path: String = "",
    @SerialName("abs_path")
    val absPath: String = "",
    val filename: String = "",
    val size: Long = 0L,
    val downloaded: Boolean = false,
    @SerialName("has_aria2")
    val hasAria2: Boolean = false,
    @SerialName("needs_remux")
    val needsRemux: Boolean = false,
)

@Serializable
data class DragonTorrentItem(
    val md5: String = "",
    val title: String = "",
    @SerialName("original_title")
    val originalTitle: String = "",
    @SerialName("torrent_path")
    val torrentPath: String = "",
    @SerialName("relative_path")
    val relativePath: String = "",
    @SerialName("num_files")
    val numFiles: Int = 0,
    @SerialName("total_size")
    val totalSize: Long = 0L,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("download_dir")
    val downloadDir: String = "",
    val category: String? = null,
    @SerialName("file_sort")
    val fileSort: String = "index_asc",
    val notes: String = "",
    @SerialName("created_at")
    val createdAt: Double = 0.0,
    @SerialName("updated_at")
    val updatedAt: Double = 0.0,
    @SerialName("history_index")
    val historyIndex: Int? = null,
    @SerialName("last_filename")
    val lastFilename: String? = null,
    @SerialName("audio_idx")
    val audioIdx: Int? = null,
    @SerialName("sub_idx")
    val subIdx: Int? = null,
    @SerialName("playback_time")
    val playbackTime: Double = 0.0,
    @SerialName("playback_pct")
    val playbackPct: Double = 0.0,
    val duration: Double = 0.0,
    val files: List<DragonFileItem> = emptyList(),
) {
    val tituloVisible: String
        get() = title.ifBlank { originalTitle }.ifBlank { md5 }

    val descargadosCount: Int
        get() = files.count { it.downloaded }
}

@Serializable
data class DragonDownloadStatus(
    val state: String = "idle",
    val title: String = "",
    val filename: String = "",
    val md5: String? = null,
    @SerialName("file_path")
    val filePath: String? = null,
    @SerialName("downloaded_bytes")
    val downloadedBytes: Long = 0L,
    @SerialName("total_bytes")
    val totalBytes: Long = 0L,
    @SerialName("progress_pct")
    val progressPct: Double = 0.0,
    @SerialName("download_rate")
    val downloadRate: Double = 0.0,
    @SerialName("upload_rate")
    val uploadRate: Double = 0.0,
    @SerialName("num_peers")
    val numPeers: Int = 0,
    @SerialName("file_ready")
    val fileReady: Boolean = false,
)

@Serializable
data class DragonDownloadRequestPayload(
    @SerialName("torrent_path")
    val torrentPath: String,
    @SerialName("file_index")
    val fileIndex: Int,
)

@Serializable
data class DragonHistoryPayload(
    val md5: String,
    @SerialName("file_index")
    val fileIndex: Int? = null,
    val filename: String? = null,
    @SerialName("audio_idx")
    val audioIdx: Int? = null,
    @SerialName("sub_idx")
    val subIdx: Int? = null,
    @SerialName("playback_time")
    val playbackTime: Double? = null,
    @SerialName("playback_pct")
    val playbackPct: Double? = null,
    val duration: Double? = null,
)

enum class DragonSortMode(
    val etiqueta: String,
) {
    RECENT("Recientes"),
    TITLE("Título"),
    SIZE("Tamaño"),
    CATEGORY("Categoría"),
}

enum class DragonFileSortMode(
    val apiKey: String,
    val etiqueta: String,
) {
    NAME_ASC("name_asc", "Nombre natural (A-Z / Ep 1-9)"),
    NAME_DESC("name_desc", "Nombre natural (Z-A / Ep 9-1)"),
    INDEX_ASC("index_asc", "Índice Torrent (1-9)"),
    INDEX_DESC("index_desc", "Índice Torrent (9-1)"),
    SIZE_DESC("size_desc", "Más pesados"),
    SIZE_ASC("size_asc", "Más livianitos"),
    ;

    companion object {
        fun fromApiKey(raw: String?): DragonFileSortMode {
            val norm = raw.orEmpty().lowercase(Locale.ROOT)
            return entries.firstOrNull { it.apiKey == norm } ?: INDEX_ASC
        }
    }
}

data class DragonFolderEntry(
    val name: String,
    val itemCount: Int,
    val hasActiveHistory: Boolean = false,
)

data class DragonFolderContents(
    val subfolders: List<DragonFolderEntry>,
    val files: List<DragonFileItem>,
)

data class DufsPathCandidate(
    val prefixKey: String,
    val url: String,
)

object DragonUrlHelper {
    fun construirCandidatosDragon(
        servidores: List<ServidorConfig>,
        ultimoServidorId: String?,
        puertoDefault: Int = 17296,
    ): List<Pair<String, String>> =
        ServiceDiscoveryHelper.construirCandidatos(
            servidores = servidores,
            ultimoServidorId = ultimoServidorId,
            puertoDefault = 17296,
            puertoSolicitado = puertoDefault,
            puertoDeServidor = { it.puertoDragon },
        )

    /**
     * Genera posibles URLs en Dufs para un archivo local reportado por Dragon.
     *
     * Prueba primero la ruta completa (cuando Dufs sirve `/`), luego recorta prefijos de raíz
     * (`/home`, `/home/usuario`, etc.) y finalmente la ruta relativa dentro del torrent.
     */
    fun generarCandidatosDufs(
        dufsBaseUrl: String,
        absPath: String,
        torrentRelPath: String? = null,
    ): List<DufsPathCandidate> {
        val baseParsed = dufsBaseUrl.trim().toHttpUrlOrNull() ?: return emptyList()
        val baseLimpia =
            baseParsed
                .newBuilder()
                .encodedPath(baseParsed.encodedPath.trimEnd('/') + "/")
                .query(null)
                .fragment(null)
                .build()

        val absSegments =
            absPath
                .replace('\\', '/')
                .split('/')
                .filter { it.isNotBlank() && it != "." }
        val candidatos = mutableListOf<DufsPathCandidate>()
        val urlsVistas = mutableSetOf<String>()

        fun agregarCandidato(
            prefixKey: String,
            segments: List<String>,
        ) {
            if (segments.isEmpty()) return
            val builder = baseLimpia.newBuilder()
            segments.forEach { builder.addPathSegment(it) }
            // Codificamos '[' y ']' en el path para compatibilidad con java.net.URI y libmpv
            val urlFinal =
                builder
                    .build()
                    .toString()
                    .replace("[", "%5B")
                    .replace("]", "%5D")
            if (urlsVistas.add(urlFinal)) {
                candidatos += DufsPathCandidate(prefixKey = prefixKey, url = urlFinal)
            }
        }

        if (absSegments.isNotEmpty()) {
            // Priorizamos ruta completa (prefix = "") y recortes progresivos desde la raíz
            for (dropCount in 0 until absSegments.size) {
                val prefixKey =
                    if (dropCount == 0) {
                        ""
                    } else {
                        "/" + absSegments.take(dropCount).joinToString("/")
                    }
                agregarCandidato(prefixKey, absSegments.drop(dropCount))
            }
        }

        val relSegments =
            torrentRelPath
                .orEmpty()
                .replace('\\', '/')
                .split('/')
                .filter { it.isNotBlank() && it != "." }
        if (relSegments.isNotEmpty()) {
            agregarCandidato("rel", relSegments)
        }

        return candidatos
    }

    fun ordenarEpisodios(
        files: List<DragonFileItem>,
        fileSort: String,
    ): List<DragonFileItem> =
        when (fileSort.lowercase(Locale.ROOT)) {
            "index_desc" -> files.sortedByDescending { it.index }
            "name_asc", "alpha_asc" -> files.sortedWith { a, b -> compararNatural(a.filename, b.filename) }
            "name_desc", "alpha_desc" -> files.sortedWith { a, b -> compararNatural(b.filename, a.filename) }
            "size_desc" -> files.sortedByDescending { it.size }
            "size_asc" -> files.sortedBy { it.size }
            else -> files.sortedBy { it.index }
        }

    fun rutaCarpetaParaArchivo(
        serie: DragonTorrentItem,
        file: DragonFileItem,
    ): List<String> {
        var parts =
            file.path
                .replace('\\', '/')
                .split('/')
                .filter { it.isNotBlank() }
        if (parts.size > 1 && parts[0] == serie.originalTitle) {
            parts = parts.drop(1)
        }
        return if (parts.size > 1) parts.dropLast(1) else emptyList()
    }

    fun obtenerContenidoCarpeta(
        serie: DragonTorrentItem,
        folderPath: List<String>,
        soloVideos: Boolean = false,
    ): DragonFolderContents {
        val currentPathStr = folderPath.joinToString("/")
        val subfolderMap = linkedMapOf<String, Int>()
        val currentLevelFiles = mutableListOf<DragonFileItem>()

        for (file in serie.files) {
            if (soloVideos && MediaClassifier.clasificarArchivo(file.filename) != MediaKind.VIDEO) {
                continue
            }
            val dirParts = rutaCarpetaParaArchivo(serie, file)
            val fileDirStr = dirParts.joinToString("/")

            if (fileDirStr == currentPathStr) {
                currentLevelFiles += file
            } else if (currentPathStr.isEmpty() || fileDirStr.startsWith("$currentPathStr/")) {
                val rel =
                    if (currentPathStr.isEmpty()) {
                        fileDirStr
                    } else {
                        fileDirStr.substring(currentPathStr.length + 1)
                    }
                val subfolderName = rel.substringBefore('/')
                if (subfolderName.isNotEmpty()) {
                    subfolderMap[subfolderName] = (subfolderMap[subfolderName] ?: 0) + 1
                }
            }
        }

        val activeDirParts =
            serie.historyIndex?.let { hIdx ->
                serie.files.firstOrNull { it.index == hIdx }?.let { rutaCarpetaParaArchivo(serie, it) }
            }

        val subfolders =
            subfolderMap.entries
                .map { (name, count) ->
                    val targetPath = folderPath + name
                    val esActiva =
                        activeDirParts != null &&
                            targetPath.size <= activeDirParts.size &&
                            targetPath.indices.all { i -> targetPath[i] == activeDirParts[i] }
                    DragonFolderEntry(
                        name = name,
                        itemCount = count,
                        hasActiveHistory = esActiva,
                    )
                }.sortedWith { a, b -> compararNatural(a.name, b.name) }

        return DragonFolderContents(
            subfolders = subfolders,
            files = currentLevelFiles,
        )
    }

    fun siguienteEpisodio(serie: DragonTorrentItem): DragonFileItem? {
        val hIdx = serie.historyIndex ?: return null
        return serie.files
            .sortedBy { it.index }
            .firstOrNull { it.index > hIdx }
    }

    fun compararNatural(
        a: String,
        b: String,
    ): Int {
        var i = 0
        var j = 0
        val la = a.length
        val lb = b.length
        while (i < la && j < lb) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ia = i
                while (ia < la && a[ia].isDigit()) ia++
                var jb = j
                while (jb < lb && b[jb].isDigit()) jb++
                val numA = a.substring(i, ia).trimStart('0')
                val numB = b.substring(j, jb).trimStart('0')
                if (numA.length != numB.length) {
                    return numA.length.compareTo(numB.length)
                }
                val cmp = numA.compareTo(numB)
                if (cmp != 0) return cmp
                val lenCmp = (ia - i).compareTo(jb - j)
                if (lenCmp != 0) return lenCmp
                i = ia
                j = jb
            } else {
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                i++
                j++
            }
        }
        return la.compareTo(lb)
    }

    fun filtrarYOrdenarSeries(
        series: List<DragonTorrentItem>,
        query: String,
        categoria: String?,
        orden: DragonSortMode,
        mostrarCompletados: Boolean = false,
        mostrarOcultos: Boolean = false,
    ): List<DragonTorrentItem> {
        val porCat =
            if (categoria.isNullOrBlank()) {
                series.filter { item ->
                    val cat = item.category?.trim().orEmpty()
                    when {
                        cat.equals("completed", ignoreCase = true) -> mostrarCompletados
                        cat.equals("hidden", ignoreCase = true) -> mostrarOcultos
                        else -> true
                    }
                }
            } else {
                series.filter { (it.category ?: "").equals(categoria, ignoreCase = true) }
            }

        val qNorm = BrowserFilter.normalizarTextoBusqueda(query)
        val filtradas =
            if (qNorm.isEmpty()) {
                porCat
            } else {
                porCat.filter { serie ->
                    BrowserFilter.normalizarTextoBusqueda(serie.tituloVisible).contains(qNorm) ||
                        BrowserFilter.normalizarTextoBusqueda(serie.category.orEmpty()).contains(qNorm) ||
                        BrowserFilter.normalizarTextoBusqueda(serie.notes).contains(qNorm)
                }
            }

        return when (orden) {
            DragonSortMode.RECENT -> filtradas.sortedByDescending { maxOf(it.updatedAt, it.createdAt) }
            DragonSortMode.TITLE -> filtradas.sortedBy { it.tituloVisible.lowercase(Locale.ROOT) }
            DragonSortMode.SIZE -> filtradas.sortedByDescending { it.totalSize }
            DragonSortMode.CATEGORY ->
                filtradas.sortedWith(
                    compareBy<DragonTorrentItem> { (it.category ?: "zzz").lowercase(Locale.ROOT) }
                        .thenBy { it.tituloVisible.lowercase(Locale.ROOT) },
                )
        }
    }

    fun formatearVelocidad(bytesPorSeg: Double): String {
        if (bytesPorSeg <= 0.0) return "0 KB/s"
        val mb = bytesPorSeg / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mb)
        } else {
            String.format(Locale.US, "%.0f KB/s", bytesPorSeg / 1024.0)
        }
    }
}
