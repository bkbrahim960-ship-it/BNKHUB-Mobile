package com.nuvio.app.features.plugins

import com.nuvio.app.features.plugins.cloudstream.ExternalExtensionLoader
import com.nuvio.app.features.plugins.cloudstream.ExternalExtensionRunner
import com.nuvio.app.features.plugins.cloudstream.ExternalRepoParser

internal class AndroidCloudstreamBridgeDelegate : CloudstreamBridgeDelegate {
    override suspend fun tryParseRepository(url: String): CloudstreamRepoResult? {
        val result = ExternalRepoParser.tryParse(url) ?: return null
        return CloudstreamRepoResult(
            name = result.name,
            description = result.description,
            scrapers = result.plugins.map { plugin ->
                CloudstreamScraperInfo(
                    id = plugin.internalName,
                    name = plugin.name,
                    description = plugin.description,
                    downloadUrl = plugin.url,
                    tvTypes = plugin.tvTypes ?: listOf("movie", "tv"),
                    iconUrl = plugin.iconUrl,
                    version = plugin.version,
                    status = plugin.status,
                )
            },
        )
    }

    override suspend fun downloadAndLoadExtension(scraperId: String, downloadUrl: String): Boolean {
        val file = ExternalExtensionLoader.downloadExtension(scraperId, downloadUrl) ?: return false
        val apis = ExternalExtensionLoader.loadExtension(scraperId)
        return apis.isNotEmpty()
    }

    override suspend fun executeDexScraper(
        scraperId: String,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?,
    ): List<PluginRuntimeResult> {
        return ExternalExtensionRunner.execute(
            scraperId = scraperId,
            tmdbId = tmdbId,
            mediaType = mediaType,
            season = season,
            episode = episode,
        )
    }
}
