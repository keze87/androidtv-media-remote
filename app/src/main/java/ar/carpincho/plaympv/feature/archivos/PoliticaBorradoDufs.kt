/**
 * PoliticaBorradoDufs.kt — Guardas centralizadas para borrado seguro de archivos en Dufs.
 *
 * Valida que la URL objetivo sea un archivo válido (nunca carpeta, raíz ni segmentos `.`/`..`
 * crudos o percent-encoded), que pertenezca a `urlBase` del servidor conectado y coincida en
 * esquema/host/puerto, y aísla las credenciales `Authorization` al servidor correspondiente.
 *
 * Uso: invocar desde `BrowserViewModel.solicitarConfirmacionBorrado` y `OkHttpDufsClient.borrarArchivo`.
 */
package ar.carpincho.plaympv.feature.archivos

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.DufsPathItem
import ar.carpincho.plaympv.core.network.UrlAuthHelper
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

object PoliticaBorradoDufs {
    sealed interface Resultado {
        data class Permitido(
            val urlLimpia: String,
            val credencialesAutorizadas: Credenciales?,
        ) : Resultado

        data class Rechazado(
            val motivo: String,
        ) : Resultado
    }

    fun validarUrl(
        url: String,
        urlBase: String?,
    ): Resultado = validarParaBorrado(url = url, urlBase = urlBase, creds = null)

    fun validarParaBorrado(
        url: String,
        urlBase: String?,
        creds: Credenciales?,
    ): Resultado {
        val (urlLimpia, _) = UrlAuthHelper.despojarAuthUrl(url)
        val httpUrl = urlLimpia.takeIf { UrlAuthHelper.esUrlValida(it) }?.toHttpUrlOrNull()
        val rawPath = extraerRawPathSinNormalizar(urlLimpia)
        val motivo =
            when {
                httpUrl == null -> "🐊 La dirección del archivo no es válida para borrar."
                httpUrl.scheme != "http" && httpUrl.scheme != "https" ->
                    "🐊 Solo se pueden borrar archivos HTTP/HTTPS."
                esRutaCarpetaORaiz(rawPath) ->
                    "🐊 No se puede borrar una carpeta ni la raíz del servidor."
                tieneSegmentosProhibidos(rawPath) ->
                    "🐊 Ruta inválida para borrado: contiene segmentos prohibidos."
                !perteneceABase(urlBase, urlLimpia) ->
                    "🐊 El archivo no pertenece al servidor conectado."
                else -> null
            }

        return if (motivo != null) {
            Resultado.Rechazado(motivo)
        } else {
            // Sin urlBase no se puede determinar a qué servidor pertenece la URL; nunca enviar credenciales.
            val tieneBase = !urlBase.isNullOrBlank()
            Resultado.Permitido(
                urlLimpia = urlLimpia,
                credencialesAutorizadas = if (tieneBase) creds else null,
            )
        }
    }

    fun resolverArchivoEnListado(
        urlActual: String,
        urlObjetivo: String,
        rutasCrudas: List<DufsPathItem>,
    ): DufsPathItem? {
        val enDirectorio = urlActual.isBlank() || UrlAuthHelper.esDescendienteOIgual(urlActual, urlObjetivo)
        val nombre = UrlAuthHelper.extraerNombreArchivo(urlObjetivo)
        val nombreValido = nombre.isNotEmpty() && nombre != "." && nombre != ".."
        return if (!urlObjetivo.endsWith("/") && enDirectorio && nombreValido) {
            rutasCrudas.firstOrNull { it.name == nombre && it.pathType == "File" }
        } else {
            null
        }
    }

    private fun extraerRawPathSinNormalizar(urlLimpia: String): String {
        val sinQueryNiFragment = urlLimpia.substringBefore('#').substringBefore('?')
        val despuesEsquema = sinQueryNiFragment.substringAfter("://", "")
        val slashIdx = despuesEsquema.indexOf('/')
        return if (slashIdx >= 0) despuesEsquema.substring(slashIdx) else ""
    }

    private fun esRutaCarpetaORaiz(rawPath: String): Boolean = rawPath.isEmpty() || rawPath == "/" || rawPath.endsWith("/")

    private fun tieneSegmentosProhibidos(rawPath: String): Boolean =
        rawPath.trimStart('/').split('/').any { it.isEmpty() || esSegmentoTraversal(it) }

    private fun perteneceABase(
        urlBase: String?,
        urlLimpia: String,
    ): Boolean {
        val baseLimpia = urlBase?.let { UrlAuthHelper.despojarAuthUrl(it).urlLimpia }?.takeIf { it.isNotBlank() }
        return baseLimpia == null || UrlAuthHelper.esDescendienteOIgual(baseLimpia, urlLimpia)
    }

    private fun esSegmentoTraversal(
        segmento: String,
        profundidad: Int = 0,
    ): Boolean {
        val esProhibido = segmento == "." || segmento == ".." || '\\' in segmento
        val decodificado = decodificarSeguro(segmento)
        return when {
            esProhibido -> true
            decodificado == null -> profundidad == 0
            profundidad < 2 && decodificado != segmento -> esSegmentoTraversal(decodificado, profundidad + 1)
            else -> false
        }
    }

    private fun decodificarSeguro(valor: String): String? =
        try {
            URLDecoder.decode(valor.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            null
        }
}
