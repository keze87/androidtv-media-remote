/**
 * CarpinchoMpvView.kt — SurfaceView nativo de libmpv configurado para Android TV 32-bit y HDR.
 *
 * Extiende `BaseMPVView` de `mpv-android-lib` aplicando las preferencias sanitizadas del usuario
 * (`demuxer-max-bytes`, `vo`, `profile`, subtítulos) y observando propiedades clave para el OSD.
 *
 * Uso: instanciar dentro de `PlayerActivity` y configurar `settings` y `startPosSeg` antes de `initialize(...)`.
 */
package ar.carpincho.plaympv.player

import android.content.Context
import android.util.AttributeSet
import ar.carpincho.plaympv.core.media.PlayerSettings
import `is`.xyz.mpv.BaseMPVView
import `is`.xyz.mpv.MPV

class CarpinchoMpvView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : BaseMPVView(context, attrs) {
        var settings: PlayerSettings = PlayerSettings()
        var startPosSeg: Long = 0L
        var authHeader: String? = null

        override fun initOptions() {
            val safe = settings.sanitized()
            val fontsEmbebidasDir = PlayerFontHelper.asegurarFuentesEmbebidas(context)

            authHeader?.takeIf { it.isNotBlank() }?.let { header ->
                mpv.setOptionString("http-header-fields", "Authorization: $header")
            }

            if (safe.profileFast) {
                mpv.setOptionString("profile", "fast")
            }
            if (startPosSeg > 0L) {
                mpv.setOptionString("start", "+$startPosSeg")
            }
            mpv.setOptionString("vo", safe.vo)
            mpv.setOptionString("gpu-context", "android")
            mpv.setOptionString("opengl-es", "yes")
            mpv.setOptionString("hwdec", "mediacodec,mediacodec-copy")
            mpv.setOptionString("hwdec-codecs", "all")
            mpv.setOptionString("ao", "audiotrack,opensles")

            // Buffer y caché de red configurables aislados dentro del proceso :player
            mpv.setOptionString("cache", "yes")
            mpv.setOptionString("cache-pause", "yes")
            mpv.setOptionString("cache-pause-initial", "yes")
            mpv.setOptionString("cache-pause-wait", "22")
            mpv.setOptionString("demuxer-max-bytes", "${safe.demuxerMaxMiB}MiB")
            mpv.setOptionString("demuxer-max-back-bytes", "${(safe.demuxerMaxMiB / 4).coerceAtLeast(20)}MiB")

            // Soporte HDR, tone-mapping y subtítulos configurables
            mpv.setOptionString("target-colorspace-hint", "yes")
            mpv.setOptionString("tone-mapping", "auto")

            val fuenteElegida = safe.subFont
            val archivoEmbebido = PlayerFontHelper.buscarArchivoFuenteEmbebida(context, fuenteElegida)
            val subFontsDir =
                if (archivoEmbebido != null && fontsEmbebidasDir != null) {
                    fontsEmbebidasDir.absolutePath
                } else {
                    "/system/fonts"
                }

            mpv.setOptionString("sub-auto", "fuzzy")
            mpv.setOptionString("slang", "spa,es,lat,eng,en")
            mpv.setOptionString("sub-fonts-dir", subFontsDir)
            mpv.setOptionString("sub-font-size", safe.subFontSize.toString())
            mpv.setOptionString("sub-color", safe.subColor)
            mpv.setOptionString("sub-font", fuenteElegida)
            mpv.setOptionString("ytdl", "no")
            mpv.setOptionString("keep-open", "no")
            // Mantiene imágenes fijas en pantalla para poder usar zoom, pan, panscan y flip
            mpv.setOptionString("image-display-duration", "inf")
        }

        override fun postInitOptions() {
            // Sin opciones post-init obligatorias
        }

        override fun observeProperties() {
            mpv.observeProperty("time-pos", MPV.mpvFormat.MPV_FORMAT_INT64)
            mpv.observeProperty("duration", MPV.mpvFormat.MPV_FORMAT_INT64)
            mpv.observeProperty("pause", MPV.mpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("paused-for-cache", MPV.mpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("aid", MPV.mpvFormat.MPV_FORMAT_INT64)
            mpv.observeProperty("sid", MPV.mpvFormat.MPV_FORMAT_INT64)
            mpv.observeProperty("chapter", MPV.mpvFormat.MPV_FORMAT_INT64)
        }
    }
