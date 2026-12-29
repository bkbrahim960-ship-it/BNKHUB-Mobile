package com.nuvio.app.features.plugins

internal interface CloudstreamBridgeDelegate {
    suspend fun tryParseRepository(url: String): CloudstreamRepoResult?
    suspend fun downloadAndLoadExtension(scraperId: String, downloadUrl: String, fileHash: String?): Boolean
    fun deleteExtension(scraperId: String)
    suspend fun executeDexScraper(
        scraperId: String,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): List<PluginRuntimeResult>
}

internal object CloudstreamBridge {
    var delegate: CloudstreamBridgeDelegate? = null

    suspend fun tryParseRepository(url: String): CloudstreamRepoResult? =
        delegate?.tryParseRepository(url)

    suspend fun downloadAndLoadExtension(scraperId: String, downloadUrl: String, fileHash: String?): Boolean =
        delegate?.downloadAndLoadExtension(scraperId, downloadUrl, fileHash) ?: false

    fun deleteExtension(scraperId: String) {
        delegate?.deleteExtension(scraperId)
    }

    suspend fun executeDexScraper(
        scraperId: String,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): List<PluginRuntimeResult> =
        delegate?.executeDexScraper(scraperId, tmdbId, mediaType, season, episode) ?: emptyList()
}

internal data class CloudstreamRepoResult(
    val name: String,
    val description: String?,
    val scrapers: List<CloudstreamScraperInfo>,
)

internal data class CloudstreamScraperInfo(
    val id: String,
    val name: String,
    val description: String?,
    val downloadUrl: String,
    val tvTypes: List<String>,
    val iconUrl: String?,
    val version: Int,
    val status: Int,
    val fileHash: String? = null,
)
