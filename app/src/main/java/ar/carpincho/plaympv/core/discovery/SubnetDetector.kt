/**
 * SubnetDetector.kt — Detección de subred LAN y expansión de atajos numéricos.
 *
 * Inspecciona las interfaces de red locales del Android TV para encontrar el prefijo
 * IPv4 (ej. `192.168.0.`) y poder tipear solo `99` para conectar a `192.168.1.99`.
 *
 * Uso: llamar `SubnetDetector.obtenerPrefijoRed()` y `SubnetDetector.expandirAtajoNumerico(...)`.
 */
package ar.carpincho.plaympv.core.discovery

import java.net.Inet4Address
import java.net.NetworkInterface

object SubnetDetector {
    private const val PREFIJO_FALLBACK = "192.168.0."

    fun extraerPrefijoDeIp(ip: String?): String? {
        if (ip.isNullOrBlank()) return null
        val limpia = ip.trim()
        if (limpia == "0.0.0.0") return null
        val partes = limpia.split('.')
        if (partes.size != 4) return null
        val octetos = partes.map { it.toIntOrNull() ?: return null }
        if (octetos.any { it !in 0..255 }) return null
        if (octetos[0] == 127) return null
        return "${octetos[0]}.${octetos[1]}.${octetos[2]}."
    }

    fun expandirAtajoNumerico(
        entrada: String,
        prefijo: String,
    ): String {
        val limpia = entrada.trim()
        val numero = limpia.toIntOrNull()
        if (numero != null && numero in 1..254 && limpia.all { it.isDigit() }) {
            return "$prefijo$numero"
        }
        return limpia
    }

    fun obtenerPrefijoRed(): String {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return PREFIJO_FALLBACK
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val prefijo = extraerPrefijoDeIp(addr.hostAddress)
                        if (prefijo != null) return prefijo
                    }
                }
            }
            PREFIJO_FALLBACK
        } catch (_: java.net.SocketException) {
            PREFIJO_FALLBACK
        } catch (_: SecurityException) {
            PREFIJO_FALLBACK
        }
    }
}
