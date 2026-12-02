/**
 * YouTubeAuthActivity.kt — Inicio de sesión integrado de Google/YouTube para cookies del embed.
 *
 * Comparte el mismo `CookieManager` del proceso principal con `YouTubeEmbedActivity` para
 * que los embeds de YouTube autentiquen al usuario, eviten bloqueos anti-bot y sincronicen
 * historial/restricciones de edad.
 *
 * Uso: lanzada desde `LinksScreen` o desde el overlay de error de `YouTubeEmbedActivity`.
 */
package ar.carpincho.plaympv.feature.youtube

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import ar.carpincho.plaympv.core.ui.theme.CarpinchoColors
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTheme
import ar.carpincho.plaympv.core.ui.theme.CarpinchoTvButton

class YouTubeAuthActivity : ComponentActivity() {
    companion object {
        private const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?service=youtube"
    }

    private var webView: WebView? = null
    private var cargandoState = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val wv =
            WebView(this)
                .apply {
                    layoutParams =
                        ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    YouTubeWebViewConfig.configurar(this)
                    webChromeClient =
                        object : WebChromeClient() {
                            override fun onProgressChanged(
                                view: WebView?,
                                newProgress: Int,
                            ) {
                                cargandoState.value = newProgress < 100
                            }
                        }
                    webViewClient =
                        object : WebViewClient() {
                            override fun onPageFinished(
                                view: WebView?,
                                url: String?,
                            ) {
                                cargandoState.value = false
                                CookieManager.getInstance().flush()
                            }
                        }
                    loadUrl(LOGIN_URL)
                }.also { webView = it }

        setContent {
            CarpinchoTheme {
                val cargando by cargandoState
                var confirmarBorrarCookies by remember { mutableStateOf(false) }

                BackHandler {
                    val currentWv = webView
                    if (currentWv != null && currentWv.canGoBack()) {
                        currentWv.goBack()
                    } else {
                        guardarYSalir()
                    }
                }

                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .background(CarpinchoColors.BgCanvas),
                ) {
                    Row(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .background(CarpinchoColors.BgElevated)
                                .border(1.dp, CarpinchoColors.Hairline)
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cuenta YouTube (Cookies)",
                                color = CarpinchoColors.TextPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "Iniciá sesión una vez para que el embed use tus cookies",
                                color = CarpinchoColors.TextSecondary,
                                fontSize = 12.sp,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CarpinchoTvButton(
                                onClick = { confirmarBorrarCookies = true },
                                containerColor = CarpinchoColors.CoralDangerSoft,
                                borderColor = CarpinchoColors.CoralDanger.copy(alpha = 0.5f),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text("Borrar todas las cookies", fontSize = 12.sp)
                            }
                            Spacer(Modifier.width(4.dp))
                            CarpinchoTvButton(
                                onClick = { guardarYSalir() },
                                containerColor = CarpinchoColors.AmberMiel,
                                contentColor = CarpinchoColors.BgCanvas,
                                borderColor = Color.Transparent,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text("Guardar y volver", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (cargando) {
                        LinearProgressIndicator(
                            color = CarpinchoColors.AmberMiel,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        AndroidView(
                            factory = { wv },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                if (confirmarBorrarCookies) {
                    ar.carpincho.plaympv.core.ui.DeleteConfirmDialog(
                        urlArchivo = LOGIN_URL,
                        nombreVisible = "todas las cookies del navegador",
                        subtituloCustom =
                            "Se van a borrar todas las cookies guardadas del navegador integrado " +
                                "(YouTube, Google y cualquier otro sitio). Tendrás que iniciar sesión de nuevo.",
                        onConfirmar = {
                            confirmarBorrarCookies = false
                            CookieManager.getInstance().removeAllCookies {
                                CookieManager.getInstance().flush()
                                runOnUiThread {
                                    Toast
                                        .makeText(
                                            this@YouTubeAuthActivity,
                                            "Todas las cookies fueron borradas.",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    webView?.loadUrl(LOGIN_URL)
                                }
                            }
                        },
                        onCancelar = { confirmarBorrarCookies = false },
                    )
                }
            }
        }
    }

    private fun guardarYSalir() {
        CookieManager.getInstance().flush()
        setResult(Activity.RESULT_OK)
        finish()
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        CookieManager.getInstance().flush()
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
        webView = null
        super.onDestroy()
    }
}
