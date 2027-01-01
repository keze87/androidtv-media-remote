/**
 * TrackPreferenceHelper.kt — Codificación y coincidencia de pistas de audio y subtítulos.
 *
 * Permite persistir la elección del usuario entre sesiones y motores (`libmpv` / `ExoPlayer`)
 * usando una clave textual estable con prioridad por id, título e idioma, además de un centinela
 * explícito para subtítulos desactivados (`"off"`).
 *
 * Uso: invocar `codificar(...)` al elegir una pista y `encontrarMejorIndice(...)` al reanudar.
 */
package ar.carpincho.plaympv.core.media

import java.util.Locale

data class TrackPreferenceCandidate(
    val id: String,
    val lang: String = "",
    val title: String = "",
)

object TrackPreferenceHelper {
    const val SUB_DISABLED = "off"

    /** Serializa los datos identificatorios de una pista en formato `id=...|lang=...|title=...`. */
    fun codificar(
        lang: String?,
        title: String?,
        id: String? = null,
    ): String {
        val normLang = lang.orEmpty().trim().lowercase(Locale.ROOT)
        val normTitle = title.orEmpty().trim()
        val normId = id.orEmpty().trim()
        return listOfNotNull(
            normId.takeIf { it.isNotEmpty() }?.let { "id=$it" },
            normLang.takeIf { it.isNotEmpty() }?.let { "lang=$it" },
            normTitle.takeIf { it.isNotEmpty() }?.let { "title=$it" },
        ).joinToString("|")
    }

    /** Recupera el id codificado sin asumir que toda preferencia tiene uno. */
    fun extraerId(preferencia: String?): String? =
        preferencia
            ?.takeIf { it.isNotBlank() && it != SUB_DISABLED }
            ?.let(::parsear)
            ?.id

    /** Indica si la preferencia guardada corresponde a subtítulos explícitamente desactivados. */
    fun esDesactivado(preferencia: String?): Boolean = preferencia == SUB_DISABLED

    /**
     * Busca la mejor coincidencia dentro de las pistas disponibles priorizando:
     * 1) `id` exacto, 2) `title` exacto sin distinguir mayúsculas, 3) `lang` exacto.
     */
    fun encontrarMejorIndice(
        preferencia: String?,
        candidatos: List<TrackPreferenceCandidate>,
    ): Int? {
        if (preferencia.isNullOrBlank() || preferencia == SUB_DISABLED || candidatos.isEmpty()) {
            return null
        }
        val parsed = parsear(preferencia)
        val idxPorId =
            parsed.id?.let { idBuscado ->
                candidatos.indexOfFirst { it.id == idBuscado }.takeIf { it >= 0 }
            }
        val idxPorTitulo =
            parsed.title?.let { tituloBuscado ->
                candidatos.indexOfFirst { it.title.trim().equals(tituloBuscado, ignoreCase = true) }.takeIf { it >= 0 }
            }
        val idxPorIdioma =
            parsed.lang?.let { langBuscado ->
                candidatos.indexOfFirst { it.lang.trim().equals(langBuscado, ignoreCase = true) }.takeIf { it >= 0 }
            }
        return idxPorId ?: idxPorTitulo ?: idxPorIdioma
    }

    private data class ParsedTrackPref(
        val id: String?,
        val lang: String?,
        val title: String?,
    )

    private fun parsear(preferencia: String): ParsedTrackPref {
        var id: String? = null
        var lang: String? = null
        var title: String? = null
        preferencia.split('|').forEach { parte ->
            val idx = parte.indexOf('=')
            if (idx <= 0) return@forEach
            val clave = parte.substring(0, idx).trim()
            val valor = parte.substring(idx + 1).trim().takeIf { it.isNotEmpty() }
            when (clave) {
                "id" -> id = valor
                "lang" -> lang = valor
                "title" -> title = valor
            }
        }
        return ParsedTrackPref(id = id, lang = lang, title = title)
    }
}
