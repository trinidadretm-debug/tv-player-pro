package com.dual.iptvplayer.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.dual.iptvplayer.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A version published in GitHub Releases */
data class AppUpdate(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
    val sha256: String?
)

data class UpdateState(
    val isChecking: Boolean = false,
    /** Newer than the installed one */
    val available: AppUpdate? = null,
    val isPromptVisible: Boolean = false,
    /** 0..100 while downloading */
    val downloadPercent: Int? = null,
    /** Downloaded and verified */
    val apk: File? = null,
    val message: String? = null
)

/** Looks for a newer release in GitHub, downloads its APK and hands it to the system installer */
class UpdateManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val latestReleaseUrl: String = LATEST_RELEASE_URL,
    private val installedVersion: String = BuildConfig.VERSION_NAME,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val prefs = context.getSharedPreferences("app_update", Context.MODE_PRIVATE)
    private val folder = File(context.cacheDir, "updates")

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    @Volatile private var isInstallPending = false

    /** [isManual]: asked from the settings, so it always answers. The automatic one only speaks when there is something new */
    fun check(isManual: Boolean = false) {
        if (checkJob?.isActive == true || downloadJob?.isActive == true) return
        _state.update { it.copy(isChecking = true, message = null) }
        checkJob = scope.launch(Dispatchers.IO) {
            try {
                val update = fetchLatest()?.takeIf { isNewer(it.version, installedVersion) }
                if (update == null) folder.deleteRecursively() // the APK of the version already installed
                _state.update {
                    it.copy(
                        available = update,
                        apk = it.apk.takeIf { _ -> update == it.available },
                        isPromptVisible = update != null && (isManual || it.isPromptVisible || !isSnoozed(update)),
                        message = if (update == null && isManual) "Ya tienes la última versión." else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isManual) _state.update { it.copy(message = "No se pudo consultar GitHub. Comprueba la conexión a Internet.") }
            } finally {
                _state.update { it.copy(isChecking = false) }
            }
        }
    }

    /** "Más tarde": the same version is not offered again until tomorrow */
    fun snooze() {
        downloadJob?.cancel()
        _state.value.available?.let {
            prefs.edit().putString(KEY_VERSION, it.version).putLong(KEY_UNTIL, System.currentTimeMillis() + SNOOZE_MS).apply()
        }
        _state.update { it.copy(isPromptVisible = false, message = null) }
    }

    private fun isSnoozed(update: AppUpdate): Boolean =
        prefs.getString(KEY_VERSION, null) == update.version &&
            // A clock set back must not silence it for longer than a day
            prefs.getLong(KEY_UNTIL, 0) - System.currentTimeMillis() in 1..SNOOZE_MS

    fun download() {
        val update = _state.value.available ?: return
        if (downloadJob?.isActive == true) return
        _state.update { it.copy(downloadPercent = 0, message = null) }
        downloadJob = scope.launch(Dispatchers.IO) {
            try {
                val apk = fetchApk(update)
                isInstallPending = true
                _state.update { it.copy(apk = apk) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: UpdateException) {
                _state.update { it.copy(message = e.message) }
            } catch (e: Exception) {
                _state.update { it.copy(message = "La descarga se ha interrumpido. Inténtalo de nuevo.") }
            } finally {
                _state.update { it.copy(downloadPercent = null) }
            }
        }
    }

    /** True once per download: closing the installer and coming back later must not open it again by itself */
    fun takeInstallRequest(): Boolean = isInstallPending.also { isInstallPending = false }

    /** The system asks for confirmation, and the first time also for permission to install from this app */
    fun installIntent(apk: File): Intent =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(
                FileProvider.getUriForFile(context, "${context.packageName}.updates", apk),
                "application/vnd.android.package-archive"
            )
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)

    fun onInstallerMissing() = _state.update { it.copy(message = "Este dispositivo no permite instalar la actualización desde la app.") }

    private suspend fun fetchLatest(): AppUpdate? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(latestReleaseUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "TVPlayerPro")
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return@use null // nothing published
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            parseRelease(response.body?.string().orEmpty())
        }
    }

    private suspend fun fetchApk(update: AppUpdate): File {
        val target = File(folder, "TV-Player-Pro-${update.version.filter { it.isLetterOrDigit() || it == '.' }}.apk")
        folder.listFiles()?.filter { it != target }?.forEach { it.delete() }
        if (target.exists() && isValid(target, update)) return target
        folder.mkdirs()
        if (update.sizeBytes > 0 && folder.usableSpace < update.sizeBytes * 3) {
            throw UpdateException("No hay espacio suficiente en el dispositivo para actualizar.")
        }

        val partial = File(folder, "descarga.tmp")
        try {
            client.newCall(Request.Builder().url(update.apkUrl).header("User-Agent", "TVPlayerPro").build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body ?: throw IOException("Respuesta vacía")
                val total = body.contentLength().takeIf { it > 0 } ?: update.sizeBytes
                var done = 0L
                partial.outputStream().use { output ->
                    val input = body.byteStream()
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt().coerceIn(0, 100)
                            _state.update { if (it.downloadPercent == percent) it else it.copy(downloadPercent = percent) }
                        }
                    }
                }
            }
            if (!isValid(partial, update)) throw UpdateException("El archivo descargado no es una actualización válida.")
            if (!partial.renameTo(target)) throw IOException("No se pudo guardar la descarga")
            return target
        } finally {
            partial.delete()
        }
    }

    /** Complete, of this app and newer. The signature is checked by Android: it never installs over it an APK signed by others */
    private fun isValid(apk: File, update: AppUpdate): Boolean {
        if (update.sha256 != null && !update.sha256.equals(sha256(apk), ignoreCase = true)) return false
        val packages = context.packageManager
        val info = packages.getPackageArchiveInfo(apk.path, 0) ?: return false
        return info.packageName == context.packageName &&
            PackageInfoCompat.getLongVersionCode(info) >
            PackageInfoCompat.getLongVersionCode(packages.getPackageInfo(context.packageName, 0))
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private class UpdateException(message: String) : Exception(message)

    companion object {
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/trinidadretm-debug/tv-player-pro/releases/latest"
        private const val KEY_VERSION = "snoozed_version"
        private const val KEY_UNTIL = "snoozed_until"
        private const val SNOOZE_MS = 24 * 60 * 60 * 1000L

        /** null when the release has no APK attached (yet) */
        fun parseRelease(json: String): AppUpdate? {
            val release = JSONObject(json)
            val assets = release.optJSONArray("assets") ?: return null
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) } ?: return null
            return AppUpdate(
                version = release.getString("tag_name").trimStart('v', 'V'),
                notes = plainNotes(if (release.isNull("body")) "" else release.optString("body")),
                apkUrl = apk.getString("browser_download_url"),
                sizeBytes = apk.optLong("size"),
                sha256 = apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")
            )
        }

        /** 1.0.9 < 1.0.10 < 1.1 */
        fun isNewer(candidate: String, installed: String): Boolean {
            fun parts(version: String) = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(installed)
            for (i in 0 until maxOf(a.size, b.size)) {
                val difference = a.getOrElse(i) { 0 }.compareTo(b.getOrElse(i) { 0 })
                if (difference != 0) return difference > 0
            }
            return false
        }

        /** Markdown of the release notes as plain text, only the first section: the rest is how to install it */
        private fun plainNotes(markdown: String): String {
            val lines = markdown.lines().map { it.trim() }.filter { it.isNotEmpty() }
            val body = if (lines.firstOrNull()?.startsWith("#") == true) lines.drop(1) else lines
            return body.takeWhile { !it.startsWith("#") }.joinToString("\n") {
                it.replace("**", "").replace("`", "").replace(Regex("^[-*] "), "• ")
                    .replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
            }
        }
    }
}
