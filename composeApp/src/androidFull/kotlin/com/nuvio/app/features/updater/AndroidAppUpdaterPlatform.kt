package com.nuvio.app.features.updater

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.updates_download_failed_http
import nuvio.composeapp.generated.resources.updates_downloaded_file_missing
import nuvio.composeapp.generated.resources.updates_empty_download_body
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.compose.resources.getString
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

object AndroidAppUpdaterPlatform {
    private const val preferencesName = "nuvio_updater"
    private const val ignoredTagKey = "ignored_release_tag"
    private const val updateChannelKey = "update_channel"

    private val httpClient = OkHttpClient.Builder()
        .dns(com.nuvio.app.core.network.IPv4FirstDns())
        .cache(null)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    private val knownAbis = setOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    /**
     * Update asset selection must match the installed APK flavour: an ABI split carries native libraries for one
     * ABI only, the universal APK for all of them. When a split is installed, return that single ABI so the update
     * stays the same size. When a universal APK is installed, prefer the split for the device's primary ABI: it is
     * a much smaller download (~65 MB instead of ~185 MB) and installs as a normal update.
     */
    fun getSupportedAbis(): List<String> {
        val context = appContext ?: return emptyList()
        val installedAbis = runCatching {
            ZipFile(context.applicationInfo.sourceDir).use { zip ->
                zip.entries().asSequence()
                    .map { it.name }
                    .filter { it.startsWith("lib/") }
                    .mapNotNull { it.split('/').getOrNull(1) }
                    .filter { it in knownAbis }
                    .toSet()
            }
        }.getOrNull().orEmpty()
        installedAbis.singleOrNull()?.let { return listOf(it) }
        return Build.SUPPORTED_ABIS.orEmpty().filter { it in knownAbis }
    }

    fun isDebugBuild(): Boolean {
        val context = appContext ?: return false
        return context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    }

    /** Meta Quest headsets report manufacturer "Oculus" (newer builds "Meta") and a "Quest" model. */
    fun isMetaQuest(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        val product = Build.PRODUCT.orEmpty()
        return manufacturer.equals("Oculus", ignoreCase = true) ||
            model.contains("Quest", ignoreCase = true) ||
            product.contains("hollywood", ignoreCase = true) ||
            product.contains("eureka", ignoreCase = true)
    }

    fun openExternalUrl(url: String): Boolean {
        val context = appContext ?: return false
        return runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
    }

    fun getIgnoredTag(): String? =
        preferences().getString(ignoredTagKey, null)

    fun setIgnoredTag(tag: String?) {
        preferences().edit().apply {
            if (tag == null) remove(ignoredTagKey) else putString(ignoredTagKey, tag)
        }.apply()
    }

    fun getUpdateChannel(): String? = preferences().getString(updateChannelKey, null)

    fun setUpdateChannel(channel: String) {
        preferences().edit().putString(updateChannelKey, channel).apply()
    }

    fun deleteDownloadedApk(path: String) {
        File(path).delete()
    }

    suspend fun downloadApk(
        assetUrl: String,
        assetName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val context = requireContext()
            val safeName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val updatesDir = File(context.cacheDir, "updates")
            val destination = File(updatesDir, safeName)
            val partFile = File(updatesDir, "$safeName.part")
            updatesDir.mkdirs()
            if (partFile.exists()) partFile.delete()
            if (destination.exists()) destination.delete()

            val request = Request.Builder()
                .url(assetUrl)
                .build()

            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        error(runBlocking { getString(Res.string.updates_download_failed_http, response.code) })
                    }

                    val body = response.body ?: error(runBlocking { getString(Res.string.updates_empty_download_body) })
                    val totalBytes = body.contentLength().takeIf { it > 0L }
                    var downloadedBytes = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                currentCoroutineContext().ensureActive()
                                if (read == -1) break
                                if (read == 0) continue
                                output.write(buffer, 0, read)
                                downloadedBytes += read
                                onProgress(downloadedBytes, totalBytes)
                            }
                            output.flush()
                        }
                    }

                    if (totalBytes != null && downloadedBytes != totalBytes) {
                        error("Incomplete APK download: $downloadedBytes of $totalBytes bytes")
                    }
                }

                verifyApkArchive(context, partFile)
                if (!partFile.renameTo(destination)) {
                    partFile.copyTo(destination, overwrite = true)
                    partFile.delete()
                }
                destination.absolutePath
            } catch (t: Throwable) {
                partFile.delete()
                destination.delete()
                throw t
            }
        }
    }

    private fun verifyApkArchive(context: Context, file: File) {
        check(file.exists() && file.length() > 0L) { "Downloaded APK file is empty" }
        ZipFile(file).use { zip ->
            check(zip.getEntry("AndroidManifest.xml") != null) {
                "Downloaded file is not a valid APK"
            }
        }
        val archive = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        check(archive != null) { "Downloaded APK cannot be parsed by Android" }
        check(archive.packageName == context.packageName) {
            "Downloaded APK belongs to a different package"
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        val context = appContext ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                context.packageManager.canRequestPackageInstalls()
            } catch (_: SecurityException) {
            
                true
            }
        } else {
            true
        }
    }

    fun openUnknownSourcesSettings() {
        val context = appContext ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    fun installDownloadedApk(path: String): Result<Unit> = runCatching {
        val context = requireContext()
        val apkFile = File(path)
        check(apkFile.exists()) { runBlocking { getString(Res.string.updates_downloaded_file_missing) } }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )

        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(apkUri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        context.startActivity(intent)
    }

    private fun preferences() = requireContext().getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    private fun requireContext(): Context =
        requireNotNull(appContext) { "AndroidAppUpdaterPlatform.initialize must be called before use." }
}
