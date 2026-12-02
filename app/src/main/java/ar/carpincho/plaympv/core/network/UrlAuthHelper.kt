/**
 * UrlAuthHelper.kt — Utilidades puras de URLs, Basic Auth y ordenamiento Dufs.
 *
 * Mantiene normalización segura de URLs HTTP/HTTPS (IPv4, IPv6 con corchetes, `.local`,
 * puertos custom, credenciales percent-encoded), validación de límites de ruta para
 * breadcrumbs y generación de candidatos de conexión.
 *
 * Uso: llamar a `UrlAuthHelper.construirAuthHeader(...)`, `UrlAuthHelper.despojarAuthUrl(...)`, etc.
 */
package ar.carpincho.plaympv.core.network

import ar.carpincho.plaympv.core.media.Credenciales
import ar.carpincho.plaympv.core.media.SortDirection
import ar.carpincho.plaympv.core.media.SortMode
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.encodeUtf8
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class DespojarResult(
    val urlLimpia: String,
    val credenciales: Credenciales?,
)

object UrlAuthHelper {
    fun construirAuthHeader(
        usuario: String,
        password: String,
    ): String {
        val token = "$usuario:$password".encodeUtf8().base64()
        return "Basic $token"
    }

    fun esUrlValida(url: String): Boolean {
        val limpia = url.trim()
        if (limpia.isEmpty()) return false
        return limpia.toHttpUrlOrNull() != null
    }

    fun construirUrlConAuth(
        url: String,
        usuario: String,
        password: String,
    ): String {
        val limpia = despojarAuthUrl(url).urlLimpia
        if (limpia.isBlank()) return ""
        val conEsquema = if ("://" in limpia) limpia else "http://$limpia"
        val uri = parsearUriSeguro(conEsquema)
        if (uri != null) {
            val rawHost = uri.host ?: return limpia
            val hostFormateado = if (":" in rawHost && !rawHost.startsWith("[")) "[$rawHost]" else rawHost
            val userEnc = codificarComponente(usuario)
            val passEnc = codificarComponente(password)
            val puertoStr = if (uri.port != -1) ":${uri.port}" else ""
            val path = uri.rawPath ?: ""
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            val fragment = uri.rawFragment?.let { "#$it" } ?: ""
            return "${uri.scheme ?: "http"}://$userEnc:$passEnc@$hostFormateado$puertoStr$path$query$fragment"
        }
        // Fallback para paths con caracteres como '[' o ']' donde java.net.URI rechaza pero OkHttp HttpUrl acepta
        val httpUrl = conEsquema.toHttpUrlOrNull() ?: return limpia
        return httpUrl
            .newBuilder()
            .username(usuario)
            .password(password)
            .build()
            .toString()
    }

    fun despojarAuthUrl(url: String): DespojarResult {
        if (url.isBlank()) return DespojarResult("", null)
        val trimmed = url.trim()
        val tieneEsquema = "://" in trimmed
        val trabajo = agregarEsquemaYCorchetesIpv6(trimmed)
        val uri = parsearUriSeguro(trabajo) ?: return DespojarResult(trimmed, null)

        val rawUserInfo = uri.rawUserInfo
        val creds =
            if (!rawUserInfo.isNullOrEmpty()) {
                val partes = rawUserInfo.split(":", limit = 2)
                val u = decodificarComponente(partes[0])
                val p = if (partes.size > 1) decodificarComponente(partes[1]) else ""
                Credenciales(u, p)
            } else {
                null
            }

        val authoritySinAuth =
            uri.rawAuthority?.let { auth ->
                if ("@" in auth) auth.substringAfter("@") else auth
            } ?: ""
        val path = uri.rawPath ?: ""
        val query = uri.rawQuery?.let { "?$it" } ?: ""
        val fragment = uri.rawFragment?.let { "#$it" } ?: ""

        val urlLimpia =
            if (tieneEsquema) {
                "${uri.scheme}://$authoritySinAuth$path$query$fragment"
            } else {
                "$authoritySinAuth$path$query$fragment"
            }
        return DespojarResult(urlLimpia, creds)
    }

    fun normalizarUrlDirectorio(url: String): String {
        if (url.isBlank()) return ""
        val sinQueryNiFragment = url.trim().substringBefore('#').substringBefore('?')
        if (sinQueryNiFragment.isBlank()) return ""
        var res = agregarEsquemaYCorchetesIpv6(sinQueryNiFragment)
        if (!res.endsWith("/")) {
            res += "/"
        }
        return res
    }

    fun unirUrl(
        base: String,
        segmento: String,
    ): String {
        val baseNorm = normalizarUrlDirectorio(base)
        val segLimpio = segmento.trimStart('/')
        val terminaEnBarra = segLimpio.endsWith("/")
        val partes = segLimpio.trimEnd('/').split('/').filter { it.isNotEmpty() }
        val invalido = partes.any { it == "." || it == ".." || '\\' in it }
        return when {
            baseNorm.isEmpty() || invalido -> ""
            segLimpio.isEmpty() -> baseNorm
            else -> {
                val partesCodificadas = partes.joinToString("/") { codificarComponente(it) }
                val sufijo = if (terminaEnBarra) "/" else ""
                baseNorm + partesCodificadas + sufijo
            }
        }
    }

    /** Une un nombre literal devuelto por Dufs codificando SIEMPRE cada carácter reservado (incluido `%`). */
    fun unirSegmentoServidor(
        base: String,
        nombre: String,
        esDirectorio: Boolean = false,
    ): String? {
        val baseNorm = normalizarUrlDirectorio(base)
        val valido =
            baseNorm.isNotEmpty() &&
                nombre.isNotEmpty() &&
                nombre != "." &&
                nombre != ".." &&
                '/' !in nombre &&
                '\\' !in nombre
        return if (valido) {
            val sufijo = if (esDirectorio) "/" else ""
            baseNorm + codificarComponente(nombre) + sufijo
        } else {
            null
        }
    }

    /** Variante que respeta percent-encoding válido solo para URLs ingresadas manualmente por el usuario. */
    fun unirUrlYaCodificado(
        base: String,
        segmento: String,
    ): String {
        val baseNorm = normalizarUrlDirectorio(base)
        val segLimpio = segmento.trimStart('/')
        val terminaEnBarra = segLimpio.endsWith("/")
        val partes = segLimpio.trimEnd('/').split('/').filter { it.isNotEmpty() }
        return when {
            baseNorm.isEmpty() -> ""
            segLimpio.isEmpty() -> baseNorm
            else -> {
                val partesCodificadas = partes.joinToString("/") { codificarSegmentoSiFalta(it) }
                val sufijo = if (terminaEnBarra) "/" else ""
                baseNorm + partesCodificadas + sufijo
            }
        }
    }

    fun extraerNombreArchivo(url: String): String {
        if (url.isBlank()) return ""
        val uri = parsearUriSeguro(agregarEsquemaYCorchetesIpv6(url.trim())) ?: return ""
        val ruta = (uri.rawPath ?: "").trimEnd('/')
        if (ruta.isEmpty()) return ""
        val nombre = ruta.substringAfterLast('/')
        return decodificarComponente(nombre)
    }

    /** Verifica con límites de segmento estrictos si `urlActual` pertenece o es descendiente de `urlBase`. */
    fun esDescendienteOIgual(
        urlBase: String,
        urlActual: String,
    ): Boolean {
        val baseNorm = normalizarUrlDirectorio(urlBase)
        val actualNorm = normalizarUrlDirectorio(urlActual)
        if (baseNorm.isEmpty() || actualNorm.isEmpty()) return false
        val uriBase = parsearUriSeguro(baseNorm) ?: return false
        val uriActual = parsearUriSeguro(actualNorm) ?: return false

        val schemeBase = uriBase.scheme?.lowercase(Locale.ROOT) ?: return false
        val schemeActual = uriActual.scheme?.lowercase(Locale.ROOT) ?: return false
        if (schemeBase != schemeActual) return false

        val hostBase = uriBase.host?.lowercase(Locale.ROOT) ?: return false
        val hostActual = uriActual.host?.lowercase(Locale.ROOT) ?: return false
        if (hostBase != hostActual) return false

        if (puertoEfectivo(uriBase) != puertoEfectivo(uriActual)) return false

        val basePath = normalizarPathDirectorio(uriBase.rawPath)
        val actualPath = normalizarPathDirectorio(uriActual.rawPath)
        return actualPath == basePath || actualPath.startsWith(basePath)
    }

    fun obtenerRutaRelativa(
        urlBase: String,
        urlActual: String,
    ): String {
        if (!esDescendienteOIgual(urlBase, urlActual)) return "/"
        val uriBase = parsearUriSeguro(normalizarUrlDirectorio(urlBase)) ?: return "/"
        val uriActual = parsearUriSeguro(normalizarUrlDirectorio(urlActual)) ?: return "/"
        val basePath = normalizarPathDirectorio(uriBase.rawPath)
        val actualPath = normalizarPathDirectorio(uriActual.rawPath)
        val rel = actualPath.removePrefix(basePath).trim('/')
        return if (rel.isEmpty()) "/" else "/${decodificarRuta(rel)}"
    }

    fun construirDufsApiUrl(
        urlActual: String,
        modoOrden: SortMode = SortMode.SIZE,
        orden: SortDirection = SortDirection.DESC,
    ): String {
        val urlNorm = normalizarUrlDirectorio(urlActual)
        if (urlNorm.isEmpty()) return ""
        return "$urlNorm?json&sort=${modoOrden.apiValue}&order=${orden.apiValue}"
    }

    fun construirCandidatosConexion(
        host: String,
        respaldo: String?,
        puertos: List<String> = listOf("17298", "80"),
    ): List<String> {
        val candidatos = mutableListOf<String>()

        fun agregarPara(objetivo: String) {
            val limpio = despojarAuthUrl(objetivo.trim()).urlLimpia
            if (limpio.isEmpty()) return
            if ("://" in limpio) {
                val norm = normalizarUrlDirectorio(limpio)
                if (esUrlValida(norm)) candidatos += norm
                return
            }
            if (tienePuertoExplicito(limpio)) {
                val norm = normalizarUrlDirectorio(limpio)
                if (esUrlValida(norm)) candidatos += norm
            } else {
                val sinBarra = limpio.trimEnd('/')
                val hostConPath =
                    if ('/' in sinBarra) {
                        val h = sinBarra.substringBefore('/')
                        val p = "/" + sinBarra.substringAfter('/')
                        formatearHostIpv6(h) to p
                    } else {
                        formatearHostIpv6(sinBarra) to "/"
                    }
                puertos.forEach { puerto ->
                    val url = normalizarUrlDirectorio("http://${hostConPath.first}:$puerto${hostConPath.second}")
                    if (esUrlValida(url)) candidatos += url
                }
            }
        }

        agregarPara(host)
        if (!respaldo.isNullOrBlank()) {
            agregarPara(respaldo)
        }
        return candidatos.distinct()
    }

    fun obtenerDireccionOrden(
        modoOrden: SortMode,
        ordenForzado: SortDirection? = null,
    ): SortDirection {
        if (ordenForzado != null) return ordenForzado
        return when (modoOrden) {
            SortMode.MTIME, SortMode.SIZE -> SortDirection.DESC
            SortMode.NAME -> SortDirection.ASC
        }
    }

    fun alternarModoOrden(modoActual: SortMode): SortMode =
        when (modoActual) {
            SortMode.NAME -> SortMode.MTIME
            SortMode.MTIME -> SortMode.SIZE
            SortMode.SIZE -> SortMode.NAME
        }

    fun extraerHostSinPuerto(hostRaw: String): String? {
        val sinAuth = despojarAuthUrl(hostRaw.trim()).urlLimpia
        val uri = sinAuth.takeIf { it.isNotBlank() }?.let { parsearUriSeguro(agregarEsquemaYCorchetesIpv6(it)) }
        return uri?.host?.takeIf { it.isNotBlank() }?.let(::formatearHostIpv6)
    }

    fun reemplazarHostPorIp(
        url: String,
        ipResuelta: String,
    ): String {
        if (url.isBlank() || ipResuelta.isBlank()) return url
        val uri = parsearUriSeguro(url) ?: return url
        val userInfo = uri.rawUserInfo?.let { "$it@" } ?: ""
        val hostFormateado = formatearHostIpv6(ipResuelta.trim())
        val puertoStr = if (uri.port != -1) ":${uri.port}" else ""
        val path = uri.rawPath ?: ""
        val query = uri.rawQuery?.let { "?$it" } ?: ""
        val fragment = uri.rawFragment?.let { "#$it" } ?: ""
        return "${uri.scheme ?: "http"}://$userInfo$hostFormateado$puertoStr$path$query$fragment"
    }

    private fun parsearUriSeguro(url: String): URI? =
        try {
            URI.create(url)
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun puertoEfectivo(uri: URI): Int {
        if (uri.port != -1) return uri.port
        return when (uri.scheme?.lowercase(Locale.ROOT)) {
            "https" -> 443
            "http" -> 80
            else -> -1
        }
    }

    private fun normalizarPathDirectorio(rawPath: String?): String {
        val base = rawPath.orEmpty().ifEmpty { "/" }
        return if (base.endsWith("/")) base else "$base/"
    }

    private fun formatearHostIpv6(host: String): String = if (":" in host && !host.startsWith("[")) "[$host]" else host

    private fun tienePuertoExplicito(sinEsquema: String): Boolean {
        val autoridad = sinEsquema.substringBefore('/')
        val hostPort = if ('@' in autoridad) autoridad.substringAfter('@') else autoridad
        if (hostPort.startsWith("[")) {
            return Regex("^\\[[^\\]]+]:\\d+$").matches(hostPort)
        }
        val colonIdx = hostPort.lastIndexOf(':')
        if (colonIdx <= 0 || hostPort.count { it == ':' } > 1) return false
        val portPart = hostPort.substring(colonIdx + 1)
        return portPart.isNotEmpty() && portPart.all { it.isDigit() }
    }

    private fun agregarEsquemaYCorchetesIpv6(entrada: String): String {
        if ("://" in entrada) return entrada
        val slashIdx = entrada.indexOf('/')
        val autoridad = if (slashIdx >= 0) entrada.substring(0, slashIdx) else entrada
        val resto = if (slashIdx >= 0) entrada.substring(slashIdx) else ""

        val userInfo = if ('@' in autoridad) autoridad.substringBefore('@') + "@" else ""
        val hostPart = if ('@' in autoridad) autoridad.substringAfter('@') else autoridad
        val hostFormateado =
            if (hostPart.count { it == ':' } >= 2 && !hostPart.startsWith("[")) {
                "[$hostPart]"
            } else {
                hostPart
            }
        return "http://$userInfo$hostFormateado$resto"
    }

    private fun codificarComponente(valor: String): String = URLEncoder.encode(valor, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun decodificarComponente(valor: String): String =
        try {
            URLDecoder.decode(valor.replace("+", "%2B"), StandardCharsets.UTF_8.name())
        } catch (_: IllegalArgumentException) {
            valor
        }

    private fun decodificarRuta(ruta: String): String = ruta.split('/').joinToString("/") { decodificarComponente(it) }

    private fun codificarSegmentoSiFalta(segmento: String): String {
        // Si ya viene percent-encoded válido sin espacios/acentos crudos, lo respetamos
        val yaLimpio =
            segmento.all { c ->
                c in 'A'..'Z' ||
                    c in 'a'..'z' ||
                    c in '0'..'9' ||
                    c in "-._~!$ &'()*+,;=:@%"
            } &&
                !segmento.contains(' ')
        if (yaLimpio && !Regex("%(?![0-9A-Fa-f]{2})").containsMatchIn(segmento)) {
            return segmento
        }
        return codificarComponente(segmento)
    }
}
