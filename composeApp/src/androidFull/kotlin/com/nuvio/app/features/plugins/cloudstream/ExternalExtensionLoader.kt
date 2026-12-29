package com.nuvio.app.features.plugins.cloudstream

import android.content.Context
import android.os.Build
import android.util.Log
import com.lagradost.cloudstream3.AcraApplication
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.plugins.BasePlugin
import com.lagradost.cloudstream3.plugins.Plugin
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.utils.ExtractorApi
import com.lagradost.cloudstream3.utils.extractorApis
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile

private const val TAG = "ExtExtensionLoader"

private fun looksLikePlugin(instance: Any): Boolean {
    if (instance is BasePlugin) return true
    val clazz = instance.javaClass
    val hasLoad = try {
        clazz.getMethod("load", Context::class.java) != null
    } catch (_: NoSuchMethodException) {
        try {
            clazz.getMethod("load", android.app.Activity::class.java) != null
        } catch (_: NoSuchMethodException) {
            try {
                clazz.getMethod("load") != null
            } catch (_: NoSuchMethodException) {
                false
            }
        }
    }
    val hasRegisteredAPIs = try {
        clazz.getMethod("getRegisteredMainAPIs") != null
    } catch (_: NoSuchMethodException) {
        false
    }
    return hasLoad || hasRegisteredAPIs
}

private class ReflectivePluginWrapper(private val foreignInstance: Any) : Plugin() {
    override fun load(activity: android.app.Activity?) {
        load(activity as? Context ?: AcraApplication.context ?: return)
    }

    override fun load(context: Context) {
        val providersBefore = synchronized(APIHolder.allProviders) {
            APIHolder.allProviders.toList()
        }
        val extractorsBefore = extractorApis.toList()

        val clazz = foreignInstance.javaClass
        var loaded = false

        try {
            val m = clazz.getMethod("load", Context::class.java)
            m.invoke(foreignInstance, context)
            loaded = true
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val cause = e.cause
            if (cause is ClassCastException) {
                try {
                    val m = clazz.getMethod("load", android.app.Activity::class.java)
                    m.invoke(foreignInstance, null)
                    loaded = true
                } catch (_: Exception) {}
            }
        } catch (_: NoSuchMethodException) {
            try {
                val m = clazz.getMethod("load", android.app.Activity::class.java)
                m.invoke(foreignInstance, null)
                loaded = true
            } catch (_: NoSuchMethodException) {
                try {
                    val m = clazz.getMethod("load")
                    m.invoke(foreignInstance)
                    loaded = true
                } catch (_: Exception) {}
            } catch (_: Exception) {}
        } catch (_: Exception) {}

        try {
            val getter = clazz.getMethod("getRegisteredMainAPIs")
            @Suppress("UNCHECKED_CAST")
            val apis = getter.invoke(foreignInstance) as? List<MainAPI> ?: emptyList()
            apis.forEach { registerMainAPI(it) }
        } catch (_: Exception) {
            val newProviders = synchronized(APIHolder.allProviders) {
                APIHolder.allProviders.toList()
            } - providersBefore.toSet()
            if (newProviders.isNotEmpty()) {
                newProviders.forEach { registerMainAPI(it) }
            }
        }

        try {
            val getter = clazz.getMethod("getRegisteredExtractorAPIs")
            @Suppress("UNCHECKED_CAST")
            val extractors = getter.invoke(foreignInstance) as? List<ExtractorApi> ?: emptyList()
            extractors.forEach { registerExtractorAPI(it) }
        } catch (_: Exception) {
            val newExtractors = extractorApis.toList() - extractorsBefore.toSet()
            if (newExtractors.isNotEmpty()) {
                newExtractors.forEach { registerExtractorAPI(it) }
            }
        }
    }
}

private const val MAX_DEX_SIZE = 10 * 1024 * 1024L

object ExternalExtensionLoader {
    private var appContext: Context? = null

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    private val apiCache = ConcurrentHashMap<String, MainAPI>()
    private val classLoaderCache = ConcurrentHashMap<String, DexClassLoader>()
    private val extractorPreloadedIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun initialize(context: Context) {
        appContext = context.applicationContext
    }

    private val context: Context
        get() = appContext ?: throw IllegalStateException("ExternalExtensionLoader not initialized")

    private val extensionsDir: File
        get() = File(context.filesDir, "cs_extensions").also { it.mkdirs() }

    private val codeCacheDir: File
        get() = File(context.codeCacheDir, "cs_dex_cache").also { it.mkdirs() }

    private fun safeFileName(scraperId: String): String =
        scraperId.replace(':', '_').replace('/', '_')

    suspend fun downloadExtension(
        scraperId: String,
        downloadUrl: String,
        fileHash: String? = null,
    ): File? = withContext(Dispatchers.IO) {
        ensureCloudstreamInitialized()
        try {
            val targetFile = File(extensionsDir, "${safeFileName(scraperId)}.cs3")

            // An extension runs inside the app, so its code never comes over an open connection.
            if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
                Log.w(TAG, "Extension $scraperId not downloaded: its address is not https")
                return@withContext null
            }

            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "CinemaOS-Mobile/1.0")
                .header("Cache-Control", "no-cache")
                .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e(TAG, "Failed to download extension $scraperId: HTTP ${response.code}")
                    return@withContext null
                }

                val contentLength = response.header("Content-Length")?.toLongOrNull() ?: 0
                if (contentLength > MAX_DEX_SIZE) {
                    Log.w(TAG, "Extension $scraperId too large: $contentLength bytes")
                    return@withContext null
                }

                val body = response.body ?: return@withContext null
                val bytes = readExtensionBytes(body.byteStream(), MAX_DEX_SIZE)
                if (bytes == null) {
                    Log.w(TAG, "Extension $scraperId too large")
                    return@withContext null
                }
                if (!extensionHashMatches(bytes, fileHash)) {
                    Log.e(TAG, "Extension $scraperId does not match the hash its repository lists")
                    return@withContext null
                }

                val partialFile = File(extensionsDir, "${safeFileName(scraperId)}.cs3.part")
                partialFile.writeBytes(bytes)

                if (targetFile.exists()) {
                    targetFile.setWritable(true)
                    targetFile.delete()
                }
                if (!partialFile.renameTo(targetFile)) {
                    partialFile.delete()
                    Log.e(TAG, "Failed to install extension $scraperId")
                    return@withContext null
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    targetFile.setReadOnly()
                }

                Log.d(TAG, "Downloaded extension $scraperId: ${bytes.size} bytes -> ${targetFile.absolutePath}")
                targetFile
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Error downloading extension $scraperId: ${e.message}", e)
            null
        }
    }

    fun loadExtension(scraperId: String): List<MainAPI> {
        apiCache[scraperId]?.let { return listOf(it) }
        ensureCloudstreamInitialized()

        val dexFile = File(extensionsDir, "${safeFileName(scraperId)}.cs3")
        if (!dexFile.exists()) {
            Log.e(TAG, "DEX file not found for $scraperId: ${dexFile.absolutePath}")
            return emptyList()
        }

        ensureDexReadOnly(dexFile)

        return try {
            val classLoader = DexClassLoader(
                dexFile.absolutePath,
                codeCacheDir.absolutePath,
                null,
                context.classLoader
            )
            classLoaderCache[scraperId] = classLoader

            val plugin = findAndLoadPlugin(classLoader, dexFile)
            if (plugin == null) {
                Log.e(TAG, "No @CloudstreamPlugin class found in $scraperId")
                return emptyList()
            }

            AcraApplication.context = context
            ExternalExtractorRegistry.installGlobal()

            val activity = AcraApplication.getActivity()
            try {
                plugin.load((activity as Context?) ?: context)
            } catch (e: Exception) {
                Log.w(TAG, "plugin.load() threw: ${e.message}", e)
            } catch (e: Error) {
                Log.w(TAG, "plugin.load() error: ${e.message}", e)
            }

            ExternalExtractorRegistry.registerAll(plugin.registeredExtractorAPIs)

            var apis = plugin.registeredMainAPIs

            if (apis.isEmpty() || plugin.registeredExtractorAPIs.isEmpty()) {
                val (fallbackApis, fallbackExtractors) = scanDexForApis(classLoader, dexFile, apis.isEmpty())
                if (fallbackApis.isNotEmpty()) apis = fallbackApis
                if (fallbackExtractors.isNotEmpty()) {
                    ExternalExtractorRegistry.registerAll(fallbackExtractors)
                }
            }

            apis.forEach { api ->
                apiCache["$scraperId:${api.name}"] = api
            }
            if (apis.isNotEmpty()) {
                apiCache[scraperId] = apis.first()
            }

            Log.d(TAG, "Loaded extension $scraperId: ${apis.size} providers (${apis.joinToString { it.name }})")
            apis
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load extension $scraperId: ${e.message}", e)
            emptyList()
        } catch (e: Error) {
            Log.e(TAG, "Failed to load extension $scraperId: ${e.message}", e)
            emptyList()
        }
    }

    fun getApi(scraperId: String): MainAPI? {
        return apiCache[scraperId] ?: run {
            val apis = loadExtension(scraperId)
            apis.firstOrNull()
        }
    }

    fun ensureExtractorsLoaded(scraperIds: List<String>) {
        ensureCloudstreamInitialized()
        val idsToLoad = scraperIds.filter { it !in extractorPreloadedIds }
        if (idsToLoad.isEmpty()) return

        AcraApplication.context = context
        ExternalExtractorRegistry.installGlobal()

        for (scraperId in idsToLoad) {
            extractorPreloadedIds.add(scraperId)

            val dexFile = File(extensionsDir, "${safeFileName(scraperId)}.cs3")
            if (!dexFile.exists()) continue
            ensureDexReadOnly(dexFile)

            try {
                val classLoader = classLoaderCache.getOrPut(scraperId) {
                    DexClassLoader(
                        dexFile.absolutePath,
                        codeCacheDir.absolutePath,
                        null,
                        context.classLoader
                    )
                }

                val plugin = findAndLoadPlugin(classLoader, dexFile)
                if (plugin != null) {
                    val activity = AcraApplication.getActivity()
                    try {
                        plugin.load((activity as Context?) ?: context)
                    } catch (_: Exception) {}
                    catch (_: Error) {}
                    if (plugin.registeredExtractorAPIs.isNotEmpty()) {
                        ExternalExtractorRegistry.registerAll(plugin.registeredExtractorAPIs)
                        continue
                    }
                }

                @Suppress("DEPRECATION")
                val inspectDex = dalvik.system.DexFile(dexFile)
                val allClasses = inspectDex.entries().toList()
                inspectDex.close()

                for (className in allClasses) {
                    if (className.contains('$')) continue
                    try {
                        val clazz = classLoader.loadClass(className)
                        if (ExtractorApi::class.java.isAssignableFrom(clazz)
                            && !java.lang.reflect.Modifier.isAbstract(clazz.modifiers)
                        ) {
                            val instance = clazz.getDeclaredConstructor().newInstance() as ExtractorApi
                            ExternalExtractorRegistry.registerExtractor(instance)
                        }
                    } catch (_: Exception) {}
                    catch (_: Error) {}
                }
            } catch (e: Exception) {
                Log.w(TAG, "ensureExtractorsLoaded: failed for $scraperId: ${e.message}")
            }
        }
    }

    fun deleteExtension(scraperId: String) {
        apiCache.keys.filter { it == scraperId || it.startsWith("$scraperId:") }.forEach { apiCache.remove(it) }
        classLoaderCache.remove(scraperId)
        extractorPreloadedIds.remove(scraperId)
        File(extensionsDir, "${safeFileName(scraperId)}.cs3").delete()
    }

    fun evictCache(scraperId: String) {
        apiCache.keys.filter { it == scraperId || it.startsWith("$scraperId:") }.forEach { apiCache.remove(it) }
        classLoaderCache.remove(scraperId)
        extractorPreloadedIds.remove(scraperId)
    }

    private fun ensureCloudstreamInitialized() {
        AcraApplication.context = context
    }

    private fun ensureDexReadOnly(dexFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && dexFile.canWrite()) {
            dexFile.setReadOnly()
        }
    }

    private fun scanDexForApis(
        classLoader: DexClassLoader,
        dexFile: File,
        needMainApis: Boolean
    ): Pair<List<MainAPI>, List<ExtractorApi>> {
        val fallbackApis = mutableListOf<MainAPI>()
        val fallbackExtractors = mutableListOf<ExtractorApi>()
        try {
            @Suppress("DEPRECATION")
            val inspectDex = dalvik.system.DexFile(dexFile)
            val allClasses = inspectDex.entries().toList()
            inspectDex.close()

            val candidates = allClasses.filter { className ->
                !className.contains('$') &&
                !className.contains("Plugin") &&
                !className.contains("Fragment") &&
                className.startsWith("com.")
            }

            for (className in candidates) {
                try {
                    val clazz = classLoader.loadClass(className)
                    if (needMainApis
                        && MainAPI::class.java.isAssignableFrom(clazz)
                        && !java.lang.reflect.Modifier.isAbstract(clazz.modifiers)
                        && !clazz.isInterface) {
                        val instance = clazz.getDeclaredConstructor().newInstance() as MainAPI
                        fallbackApis.add(instance)
                    } else if (ExtractorApi::class.java.isAssignableFrom(clazz)
                        && !java.lang.reflect.Modifier.isAbstract(clazz.modifiers)) {
                        val instance = clazz.getDeclaredConstructor().newInstance() as ExtractorApi
                        fallbackExtractors.add(instance)
                    }
                } catch (_: Exception) {}
                catch (_: Error) {}
            }
        } catch (e: Exception) {
            Log.w(TAG, "Fallback DEX scan failed: ${e.message}")
        }
        return fallbackApis to fallbackExtractors
    }

    private fun findAndLoadPlugin(classLoader: DexClassLoader, cs3File: File): Plugin? {
        val pluginClassName = readPluginClassNameFromZip(cs3File)
        if (pluginClassName != null) {
            try {
                val clazz = classLoader.loadClass(pluginClassName)
                val instance = clazz.getDeclaredConstructor().newInstance()
                if (instance is Plugin) return instance
                if (looksLikePlugin(instance)) return ReflectivePluginWrapper(instance)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load manifest class $pluginClassName: ${e.message}", e)
            } catch (e: Error) {
                Log.e(TAG, "Linkage error loading manifest class $pluginClassName: ${e.message}", e)
            }
        }
        return scanForPluginClass(classLoader, cs3File)
    }

    private fun readPluginClassNameFromZip(cs3File: File): String? {
        return try {
            ZipFile(cs3File).use { zip ->
                val manifestEntry = zip.getEntry("manifest.json") ?: return null
                val json = zip.getInputStream(manifestEntry).bufferedReader().readText()
                val obj = JSONObject(json)
                obj.optString("pluginClassName", null)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun scanForPluginClass(classLoader: DexClassLoader, cs3File: File): Plugin? {
        try {
            @Suppress("DEPRECATION")
            val dex = dalvik.system.DexFile(cs3File)
            val entries = dex.entries()

            while (entries.hasMoreElements()) {
                val className = entries.nextElement()
                try {
                    val clazz = classLoader.loadClass(className)
                    if (clazz.isAnnotationPresent(CloudstreamPlugin::class.java)) {
                        val instance = clazz.getDeclaredConstructor().newInstance()
                        if (instance is Plugin) {
                            dex.close()
                            return instance
                        }
                        if (looksLikePlugin(instance)) {
                            dex.close()
                            return ReflectivePluginWrapper(instance)
                        }
                    }
                } catch (_: ClassNotFoundException) {}
                catch (_: NoClassDefFoundError) {}
                catch (_: Exception) {}
            }
            dex.close()
        } catch (_: Exception) {}
        return null
    }
}
