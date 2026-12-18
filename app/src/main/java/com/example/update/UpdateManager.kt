package com.example.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Checks GitHub Releases for a newer version and installs it ON TOP of the
 * current app (same signing key + higher versionCode → in-place update that
 * keeps all user data).
 *
 * When a compatible delta patch exists, ONLY the patch is downloaded and it is
 * applied over the currently installed APK — the full app is not downloaded
 * again.
 */
class UpdateManager(private val context: Context) {

    companion object {
        private const val TAG = "UpdateManager"
        private const val CONNECT_TIMEOUT_MS = 15000
        private const val READ_TIMEOUT_MS = 30000
        private const val USER_AGENT = "EnginePreview-Updater"
    }

    val currentVersionCode: Long
        get() = try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pi.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pi.versionCode.toLong()
            }
        } catch (e: Exception) {
            -1L
        }

    val currentVersionName: String
        get() = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
        } catch (e: Exception) {
            "?"
        }

    /** SHA-256 of the currently installed APK file (the delta patch base). */
    fun installedApkSha256(): String {
        val path = context.applicationInfo.sourceDir
        val md = MessageDigest.getInstance("SHA-256")
        File(path).inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().toHex()
    }

    /** True when the update's delta patch can be applied over our installed APK. */
    fun isPatchApplicable(update: ReleaseUpdate): Boolean {
        if (!update.hasPatch) return false
        if (update.patchFromVersionCode != null && update.patchFromVersionCode != currentVersionCode) return false
        return update.patchBaseSha256.equals(installedApkSha256(), ignoreCase = true)
    }

    /** Returns the newest published update, or null when already up to date. */
    suspend fun checkForUpdate(): ReleaseUpdate? = withContext(Dispatchers.IO) {
        val repo = BuildConfig.UPDATE_REPO
        val body = httpGet("https://api.github.com/repos/$repo/releases?per_page=20")
        val releases = JSONArray(body)
        for (i in 0 until releases.length()) {
            val rel = releases.getJSONObject(i)
            if (rel.optBoolean("draft", false)) continue
            val assets = rel.optJSONArray("assets") ?: continue
            var manifestUrl: String? = null
            for (j in 0 until assets.length()) {
                val asset = assets.getJSONObject(j)
                if (asset.optString("name") == "update.json") {
                    manifestUrl = asset.optString("browser_download_url")
                }
            }
            if (manifestUrl.isNullOrEmpty()) continue
            val update = parseManifest(httpGet(manifestUrl), rel.optString("tag_name"))
            if (update != null && update.versionCode > currentVersionCode) {
                return@withContext update
            }
        }
        null
    }

    /**
     * Downloads the update (delta patch when possible, full APK otherwise),
     * verifies its checksum and its signature against the installed app, and
     * returns a ready-to-install APK file.
     */
    suspend fun downloadUpdate(
        update: ReleaseUpdate,
        usePatch: Boolean,
        onProgress: (bytes: Long, total: Long) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }

        if (usePatch && update.hasPatch) {
            try {
                val patchFile = File(dir, "update.patch")
                downloadTo(update.patchUrl!!, patchFile, update.patchSha256) { b, t -> onProgress(b, t) }
                val patched = File(dir, "update-patched.apk")
                if (patched.exists()) patched.delete()
                val old = File(context.applicationInfo.sourceDir)
                if (DeltaPatcher.apply(old, patchFile.readBytes(), patched) &&
                    sha256Of(patched).equals(update.apkSha256, ignoreCase = true)
                ) {
                    verifySignatureOrThrow(patched)
                    return@withContext patched
                }
                Log.w(TAG, "delta patch failed verification, falling back to full APK")
            } catch (e: Exception) {
                Log.w(TAG, "delta path failed, falling back to full APK", e)
            }
        }

        val apkFile = File(dir, "update-full.apk")
        downloadTo(update.apkUrl, apkFile, update.apkSha256) { b, t -> onProgress(b, t) }
        verifySignatureOrThrow(apkFile)
        apkFile
    }

    /** Installs [apk] on top of the current app via the system installer. */
    fun install(apk: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        val sessionId = installer.createSession(params)
        val session = installer.openSession(sessionId)
        try {
            session.openWrite("update.apk", 0, apk.length()).use { output ->
                apk.inputStream().use { input -> input.copyTo(output) }
                session.fsync(output)
            }
            // IMPORTANT: the PackageInstaller status receiver PendingIntent MUST
            // be MUTABLE. The system delivers EXTRA_STATUS and the confirmation
            // dialog (EXTRA_INTENT) through the send() fill-in intent, and
            // FLAG_IMMUTABLE silently DROPS it — the install dialog would never
            // appear and the update would look like it "did not install".
            val callback = PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(callback.intentSender)
            // The system owns the committed session now — do not close it here.
        } catch (e: Exception) {
            try {
                session.abandon()
            } catch (_: Exception) {
                // ignore
            }
            try {
                session.close()
            } catch (_: Exception) {
                // ignore
            }
            throw e
        }
    }

    /** Fallback installer using the system "install package" dialog. */
    fun installWithSystemDialog(apk: File) {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".update.provider",
            apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    // ------------------------------------------------------------------ core

    private fun parseManifest(body: String, fallbackTag: String): ReleaseUpdate? {
        return try {
            val json = JSONObject(body)
            val apk = json.getJSONObject("apk")
            val patch = json.optJSONObject("patch")
            ReleaseUpdate(
                versionCode = json.getLong("versionCode"),
                versionName = json.optString("versionName", "?"),
                tag = json.optString("tag", fallbackTag),
                apkUrl = apk.getString("url"),
                apkSha256 = apk.getString("sha256"),
                apkSize = apk.optLong("size", -1L),
                patchUrl = patch?.optString("url"),
                patchSha256 = patch?.optString("sha256"),
                patchSize = patch?.optLong("size", -1L),
                patchBaseSha256 = patch?.optString("baseSha256"),
                patchFromVersionCode = patch?.optLong("fromVersionCode", -1L)?.takeIf { it > 0 }
            )
        } catch (e: Exception) {
            Log.w(TAG, "failed to parse update.json", e)
            null
        }
    }

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            if (conn.responseCode != 200) {
                throw IllegalStateException("HTTP ${conn.responseCode} for $url")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadTo(url: String, dest: File, expectedSha256: String?, onProgress: (Long, Long) -> Unit) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode != 200) {
                throw IllegalStateException("HTTP ${conn.responseCode} for $url")
            }
            val total = conn.contentLengthLong
            val md = MessageDigest.getInstance("SHA-256")
            var done = 0L
            conn.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val r = input.read(buf)
                        if (r <= 0) break
                        out.write(buf, 0, r)
                        md.update(buf, 0, r)
                        done += r
                        onProgress(done, total)
                    }
                }
            }
            val actual = md.digest().toHex()
            if (expectedSha256 != null && !actual.equals(expectedSha256, ignoreCase = true)) {
                dest.delete()
                throw IllegalStateException("checksum mismatch for $url")
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * Refuses any package whose signing certificate differs from the one used
     * for the currently installed app — updates must come from the same
     * unified key, otherwise Android would reject them anyway.
     */
    private fun verifySignatureOrThrow(apk: File) {
        val pm = context.packageManager
        val installed = signerDigests(pm.getPackageInfo(context.packageName, signingFlags()))
        val archiveInfo = pm.getPackageArchiveInfo(apk.absolutePath, signingFlags())
            ?: throw IllegalStateException("cannot read update package")
        val archive = signerDigests(archiveInfo)
        if (installed.isEmpty() || archive.isEmpty() || installed != archive) {
            throw IllegalStateException("update signature does not match the installed app")
        }
    }

    private fun signingFlags(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

    private fun signerDigests(info: android.content.pm.PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val signatures: Array<Signature>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si: SigningInfo? = info.signingInfo
            if (si == null) {
                null
            } else if (si.hasMultipleSigners()) {
                si.apkContentsSigners
            } else {
                si.signingCertificateHistory
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures?.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).toHex()
        }?.toSet() ?: emptySet()
    }

    private fun sha256Of(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().toHex()
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it) }
}
