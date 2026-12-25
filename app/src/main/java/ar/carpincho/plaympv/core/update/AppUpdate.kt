/**
 * AppUpdate.kt — Consulta GitHub Releases, compara versiones e instala actualizaciones APK desde Android TV.
 * Uso: llamar a `AppUpdateInstaller.checkForUpdate(context)` y `AppUpdateInstaller.downloadAndInstall(context, info)`.
 */
package ar.carpincho.plaympv.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val apkUrl: String,
    val assetName: String,
    val releaseNotes: String,
)

sealed interface AppUpdateCheckResult {
    data class Available(
        val info: AppReleaseInfo,
    ) : AppUpdateCheckResult

    data object UpToDate : AppUpdateCheckResult

    data class Error(
        val message: String,
    ) : AppUpdateCheckResult
}

object AppUpdatePolicy {
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/keze87/androidtv-media-remote/releases?per_page=10"
    private val SEMVER_REGEX = Regex("""^v?(\d+)\.(\d+)\.(\d+)$""")

    fun releasesApiUrl(): String = RELEASES_API_URL

    /**
     * Compara dos versiones. Prioriza semver (vMAJOR.MINOR.PATCH); si solo la nueva es semver,
     * devuelve positivo para ofrecer actualización sobre builds con fecha.
     */
    fun compareVersion(
        candidate: String,
        current: String,
    ): Int {
        val candParts = parseSemverParts(candidate)
        val currParts = parseSemverParts(current)
        if (candParts != null && currParts != null) {
            for (i in 0 until 3) {
                val diff = candParts[i].compareTo(currParts[i])
                if (diff != 0) return diff
            }
            return 0
        }
        if (candParts != null && currParts == null) return 1
        if (candParts == null && currParts != null) return -1
        return candidate.trim().compareTo(current.trim(), ignoreCase = true)
    }

    private fun parseSemverParts(raw: String): List<Int>? {
        val match = SEMVER_REGEX.find(raw.trim()) ?: return null
        return match.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
    }

    /**
     * Parsea el JSON de GitHub Releases y devuelve el release no-draft más nuevo con un APK
     * si supera a [currentVersion].
     */
    fun parseLatestRelease(
        jsonText: String,
        currentVersion: String,
    ): AppReleaseInfo? {
        val array = runCatching { Json.parseToJsonElement(jsonText).jsonArray }.getOrNull() ?: return null
        var best: AppReleaseInfo? = null
        for (element in array) {
            val obj = runCatching { element.jsonObject }.getOrNull() ?: continue
            if (obj["draft"]?.jsonPrimitive?.booleanOrNull == true) continue
            val tag = obj["tag_name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            if (tag.isEmpty()) continue
            val assets = obj["assets"]?.let { runCatching { it.jsonArray }.getOrNull() } ?: continue
            var apkName = ""
            var apkUrl = ""
            for (assetEl in assets) {
                val asset = runCatching { assetEl.jsonObject }.getOrNull() ?: continue
                val name = asset["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val url = asset["browser_download_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                    apkName = name
                    apkUrl = url
                    break
                }
            }
            if (apkUrl.isEmpty()) continue
            if (compareVersion(tag, currentVersion) <= 0) continue
            val currentBest = best
            if (currentBest == null || compareVersion(tag, currentBest.tagName) > 0) {
                best =
                    AppReleaseInfo(
                        tagName = tag,
                        apkUrl = apkUrl,
                        assetName = apkName,
                        releaseNotes = obj["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
                    )
            }
        }
        return best
    }
}

object AppUpdateInstaller {
    private const val MAX_APK_BYTES = 100L * 1024L * 1024L
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 25_000

    fun currentVersionName(context: Context): String =
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
        }.getOrDefault("0.0.0")

    suspend fun checkForUpdate(context: Context): AppUpdateCheckResult =
        withContext(Dispatchers.IO) {
            val currentVersion = currentVersionName(context)
            val conn =
                (URL(AppUpdatePolicy.releasesApiUrl()).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "CarpinchoQuincho/$currentVersion")
                }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@withContext AppUpdateCheckResult.Error("No se pudo consultar GitHub (HTTP $code)")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val latest = AppUpdatePolicy.parseLatestRelease(body, currentVersion)
                if (latest != null) AppUpdateCheckResult.Available(latest) else AppUpdateCheckResult.UpToDate
            } catch (e: Exception) {
                AppUpdateCheckResult.Error(e.message ?: "Error de red al buscar actualizaciones")
            } finally {
                conn.disconnect()
            }
        }

    suspend fun downloadAndInstall(
        context: Context,
        info: AppReleaseInfo,
    ): String? =
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val intent =
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                runCatching { context.startActivity(intent) }
                return@withContext "Habilitá 'Instalar apps desconocidas' y volvé a tocar Actualizar"
            }
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = info.assetName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val destFile = File(updatesDir, safeName)
            val tmpFile = File(updatesDir, "$safeName.tmp")
            val conn =
                (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("User-Agent", "CarpinchoQuincho/${currentVersionName(context)}")
                }
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    return@withContext "No se pudo descargar el APK (HTTP $code)"
                }
                var total = 0L
                conn.inputStream.use { input ->
                    tmpFile.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            total += read
                            if (total > MAX_APK_BYTES) {
                                return@withContext "El APK supera el tamaño máximo permitido"
                            }
                            output.write(buf, 0, read)
                        }
                    }
                }
                if (destFile.exists()) destFile.delete()
                if (!tmpFile.renameTo(destFile)) {
                    tmpFile.copyTo(destFile, overwrite = true)
                    tmpFile.delete()
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
                val installIntent =
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                context.startActivity(installIntent)
                null
            } catch (e: Exception) {
                tmpFile.delete()
                e.message ?: "Error al descargar o instalar la actualización"
            } finally {
                conn.disconnect()
            }
        }
}
