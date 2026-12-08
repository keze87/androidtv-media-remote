/**
 * YouTubeWebViewConfig.kt — Configuración compartida de WebView y CookieManager para YouTube.
 *
 * Centraliza los ajustes comunes entre `YouTubeAuthActivity` y `YouTubeEmbedActivity` para
 * compartir el almacén de cookies de Google/YouTube, habilitar DOM storage y quitar el token `; wv`.
 *
 * Uso: llamar `YouTubeWebViewConfig.configurar(webView)` al inicializar el WebView.
 */
package ar.carpincho.plaympv.feature.youtube

import android.annotation.SuppressLint
import android.content.pm.ApplicationInfo
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView

internal object YouTubeWebViewConfig {
    @SuppressLint("SetJavaScriptEnabled")
    fun configurar(webView: WebView) {
        if ((webView.context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            WebView.setWebContentsDebuggingEnabled(true)
        }
        val cookieManager =
            CookieManager.getInstance().apply {
                setAcceptCookie(true)
            }
        cookieManager.setAcceptThirdPartyCookies(webView, true)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            // Quitamos el marcador `; wv` para evitar bloqueos de login OAuth y embeds en Google/YouTube
            userAgentString = userAgentString.replace("; wv", "")
        }
    }
}
