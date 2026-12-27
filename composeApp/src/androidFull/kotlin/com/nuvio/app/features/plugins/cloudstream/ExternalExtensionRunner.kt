package com.nuvio.app.features.plugins.cloudstream

import android.util.Log
import com.lagradost.cloudstream3.AnimeLoadResponse
import com.lagradost.cloudstream3.Episode
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.LiveStreamLoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MovieLoadResponse
import com.lagradost.cloudstream3.MovieSearchResponse
import com.lagradost.cloudstream3.TvSeriesSearchResponse
import com.lagradost.cloudstream3.AnimeSearchResponse
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvSeriesLoadResponse
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.metaproviders.TmdbLink
import com.lagradost.cloudstream3.metaproviders.TmdbProvider
import com.lagradost.cloudstream3.utils.AppUtils.toJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.plugins.PluginRuntimeResult
import com.nuvio.app.features.plugins.PluginSubtitleResult
import com.nuvio.app.features.tmdb.TmdbService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tmdb.buildTmdbUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val TAG = "ExtExtensionRunner"
private const val EXECUTION_TIMEOUT_MS = 120_000L
private const val LOADLINKS_TIMEOUT_MS = 60_000L
private const val MIN_TITLE_SIMILARITY = 0.5
private const val MAX_ALT_TITLES = 8

private val json = Json { ignoreUnknownKeys = true }

@Serializable
private data class TmdbDetailsBasic(
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
)

object ExternalExtensionRunner {

    suspend fun execute(
        scraperId: String,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?
    ): List<PluginRuntimeResult> = withContext(Dispatchers.IO) {
        ExternalExtensionLoader.ensureExtractorsLoaded(listOf(scraperId))

        val api = ExternalExtensionLoader.getApi(scraperId)
        if (api == null) {
            Log.e(TAG, "No API loaded for scraper: $scraperId")
            return@withContext emptyList()
        }

        try {
            executeInternal(api, tmdbId, mediaType, season, episode)
        } catch (e: Exception) {
            Log.e(TAG, "Extension ${api.name} failed: ${e.javaClass.simpleName}: ${e.message}", e)
            emptyList()
        } catch (e: Error) {
            Log.e(TAG, "Extension ${api.name} error: ${e.message}", e)
            emptyList()
        }
    }

    private suspend fun executeInternal(
        api: MainAPI,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?
    ): List<PluginRuntimeResult> {
        if (api is TmdbProvider) {
            return executeTmdbProvider(api, tmdbId, mediaType, season, episode)
        }
        return executeSearchBased(api, tmdbId, mediaType, season, episode)
    }

    private suspend fun executeTmdbProvider(
        api: MainAPI,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?
    ): List<PluginRuntimeResult> {
        val tmdbIdInt = tmdbId.toIntOrNull()
        val isMovie = mediaType.lowercase() == "movie"
        val type = if (isMovie) "movie" else "tv"

        val details = fetchTmdbDetails(tmdbId, type)
        val movieName = details?.title ?: details?.name
        val imdbId = if (tmdbIdInt != null) TmdbService.tmdbToImdb(tmdbIdInt, mediaType) else null

        val tmdbLink = TmdbLink(
            imdbID = imdbId,
            tmdbID = tmdbIdInt,
            episode = episode,
            season = season,
            movieName = movieName
        )
        val data = tmdbLink.toJson()

        Log.d(TAG, "TmdbProvider ${api.name}: loadLinks($data)")
        return executeTmdbLoadLinks(api, data)
    }

    private suspend fun executeTmdbLoadLinks(
        api: MainAPI,
        data: String
    ): List<PluginRuntimeResult> {
        val links = java.util.Collections.synchronizedList(mutableListOf<ExtractorLink>())
        val subtitles = java.util.Collections.synchronizedList(mutableListOf<SubtitleFile>())

        val completed = withTimeoutOrNull(LOADLINKS_TIMEOUT_MS) {
            try {
                api.loadLinks(
                    data = data,
                    isCasting = false,
                    subtitleCallback = { subtitles.add(it) },
                    callback = { links.add(it) }
                )
                true
            } catch (e: Exception) {
                Log.w(TAG, "TmdbProvider ${api.name} loadLinks threw: ${e.javaClass.simpleName} (${links.size} links)")
                false
            } catch (e: Error) {
                Log.w(TAG, "TmdbProvider ${api.name} loadLinks error: ${e.message} (${links.size} links)")
                false
            }
        }
        if (completed == null) {
            Log.w(TAG, "TmdbProvider ${api.name} loadLinks timed out (${links.size} links collected)")
        }

        if (links.isEmpty()) return emptyList()

        val domainSubtitles = subtitles.toDomainSubtitles(api.name)
        return links.filterValid().map { it.toPluginResult(api.name, domainSubtitles) }
    }

    private suspend fun executeSearchBased(
        api: MainAPI,
        tmdbId: String,
        mediaType: String,
        season: Int?,
        episode: Int?
    ): List<PluginRuntimeResult> {
        val type = if (mediaType.lowercase() == "movie") "movie" else "tv"
        val details = fetchTmdbDetails(tmdbId, type) ?: run {
            Log.e(TAG, "Failed to fetch TMDB details for $tmdbId")
            return emptyList()
        }

        val title = details.title ?: details.name ?: return emptyList()
        val year = (details.releaseDate ?: details.firstAirDate)?.take(4)?.toIntOrNull()

        val candidateTitles = buildList {
            add(title)
            val orig = details.originalTitle ?: details.originalName
            if (orig != null && !orig.equals(title, ignoreCase = true)) add(orig)
        }

        Log.d(TAG, "SearchBased ${api.name}: searching for \"$title\"")

        var searchResults = trySearch(api, title)
        if (searchResults.isNullOrEmpty() && title.contains(Regex("[:\\-–—]"))) {
            val simplified = title.replace(Regex("[:\\-–—]"), " ").replace(Regex("\\s+"), " ").trim()
            searchResults = trySearch(api, simplified)
        }

        if (searchResults.isNullOrEmpty() && candidateTitles.size > 1) {
            val alts = candidateTitles.drop(1)
            val altResults = coroutineScope {
                alts.map { alt -> async { trySearch(api, alt) } }.awaitAll()
            }
            searchResults = altResults.firstOrNull { !it.isNullOrEmpty() }
        }

        if (searchResults.isNullOrEmpty()) {
            Log.w(TAG, "SearchBased ${api.name}: 0 search results for \"$title\"")
            return emptyList()
        }

        val bestMatch = findBestMatch(searchResults, candidateTitles, year, mediaType) ?: run {
            Log.d(TAG, "No suitable match in ${api.name} results for: $title ($year)")
            return emptyList()
        }

        val loadResponse = try {
            api.load(bestMatch.url)
        } catch (e: Exception) {
            Log.e(TAG, "SearchBased ${api.name} load() threw: ${e.message}", e)
            null
        } catch (e: Error) {
            null
        }
        if (loadResponse == null) return emptyList()

        val data = extractData(loadResponse, mediaType, season, episode) ?: return emptyList()

        val links = java.util.Collections.synchronizedList(mutableListOf<ExtractorLink>())
        val subtitles = java.util.Collections.synchronizedList(mutableListOf<SubtitleFile>())

        withTimeoutOrNull(LOADLINKS_TIMEOUT_MS) {
            try {
                api.loadLinks(
                    data = data,
                    isCasting = false,
                    subtitleCallback = { subtitles.add(it) },
                    callback = { links.add(it) }
                )
            } catch (e: Exception) {
                Log.e(TAG, "SearchBased ${api.name} loadLinks threw: ${e.message}", e)
                false
            } catch (e: Error) {
                false
            }
        }

        if (links.isEmpty()) return emptyList()

        val domainSubtitles = subtitles.toDomainSubtitles(api.name)
        return links.filterValid().map { it.toPluginResult(api.name, domainSubtitles) }
    }

    private suspend fun fetchTmdbDetails(tmdbId: String, type: String): TmdbDetailsBasic? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey()
        val url = buildTmdbUrl(endpoint = "$type/$tmdbId", apiKey = apiKey)
        return runCatching {
            json.decodeFromString<TmdbDetailsBasic>(httpGetText(url))
        }.onFailure {
            Log.w(TAG, "TMDB details fetch failed for $tmdbId: ${it.message}")
        }.getOrNull()
    }

    private suspend fun trySearch(api: MainAPI, query: String): List<SearchResponse>? = try {
        api.search(query, 1)?.items
    } catch (e: Exception) {
        Log.e(TAG, "search(\"$query\") threw: ${e.message}")
        null
    } catch (e: Error) {
        Log.e(TAG, "search(\"$query\") error: ${e.message}")
        null
    }

    private fun getSearchResponseYear(result: SearchResponse): Int? = when (result) {
        is MovieSearchResponse -> result.year
        is TvSeriesSearchResponse -> result.year
        is AnimeSearchResponse -> result.year
        else -> null
    }

    private fun findBestMatch(
        results: List<SearchResponse>,
        candidateTitles: List<String>,
        targetYear: Int?,
        mediaType: String
    ): SearchResponse? {
        val isMovie = mediaType.lowercase() == "movie"
        val movieTypes = setOf(TvType.Movie, TvType.AnimeMovie, TvType.Documentary)
        val tvTypes = setOf(TvType.TvSeries, TvType.Anime, TvType.OVA, TvType.Cartoon, TvType.AsianDrama)

        return results
            .mapNotNull { result ->
                val resultType = result.type
                val resultYear = getSearchResponseYear(result)
                val titleSimilarity = candidateTitles.maxOf { calculateSimilarity(result.name, it) }
                val isExactTitle = titleSimilarity >= 0.95

                if (resultType != null && !isExactTitle) {
                    val typeOk = if (isMovie) resultType in movieTypes else resultType in tvTypes
                    if (!typeOk) return@mapNotNull null
                }
                if (targetYear != null && resultYear != null &&
                    kotlin.math.abs(targetYear - resultYear) > 1) {
                    return@mapNotNull null
                }

                val yearBonus = if (targetYear != null && resultYear == targetYear) 0.15 else 0.0
                val typeBonus = when {
                    resultType == null -> 0.0
                    isMovie && resultType in movieTypes -> 0.05
                    !isMovie && resultType in tvTypes -> 0.05
                    else -> 0.0
                }
                val score = titleSimilarity + yearBonus + typeBonus
                result to score
            }
            .filter { it.second >= MIN_TITLE_SIMILARITY }
            .maxByOrNull { it.second }
            ?.first
    }

    private fun extractData(
        response: LoadResponse,
        mediaType: String,
        season: Int?,
        episode: Int?
    ): String? = when (response) {
        is MovieLoadResponse -> response.dataUrl
        is LiveStreamLoadResponse -> response.dataUrl
        is TvSeriesLoadResponse -> findEpisode(response.episodes, season, episode)?.data
        is AnimeLoadResponse -> findEpisode(response.episodes.values.flatten(), season, episode)?.data
        else -> null
    }

    private fun findEpisode(episodes: List<Episode>, season: Int?, episode: Int?): Episode? {
        if (episode == null) return episodes.firstOrNull()
        return episodes.firstOrNull { ep ->
            (ep.season == season || (season == null && (ep.season == null || ep.season == 1))) &&
            ep.episode == episode
        } ?: episodes.firstOrNull { ep ->
            ep.episode == episode
        }
    }

    private fun calculateSimilarity(s1: String, s2: String): Double {
        val a = s1.lowercase().trim()
        val b = s2.lowercase().trim()
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0

        val aNorm = normalizeTitleForMatch(a)
        val bNorm = normalizeTitleForMatch(b)
        if (aNorm == bNorm) return 0.95
        if (aNorm.isEmpty() || bNorm.isEmpty()) return 0.0

        if (aNorm.contains(bNorm) || bNorm.contains(aNorm)) {
            val shortLen = minOf(aNorm.length, bNorm.length).toDouble()
            val longLen = maxOf(aNorm.length, bNorm.length).toDouble()
            if (shortLen / longLen >= 0.8) return 0.85
        }

        val distance = levenshteinDistance(aNorm, bNorm)
        val maxLen = maxOf(aNorm.length, bNorm.length)
        return 1.0 - (distance.toDouble() / maxLen)
    }

    private fun normalizeTitleForMatch(lowered: String): String {
        return lowered
            .replace(Regex("\\(\\d{4}\\)"), " ")
            .replace(Regex("\\b\\d{4}\\b"), " ")
            .replace(Regex("\\b(temporada|season)\\s*\\d+\\b"), " ")
            .replace(Regex("\\b[st]\\d{1,2}\\b"), " ")
            .replace(Regex("\\b(part|parte)\\s*\\d+\\b"), " ")
            .replace(Regex("\\b(latino|castellano|subtitulado|sub\\s*espa(ñ|n)ol|espa(ñ|n)ol|dual|vose|vostfr|subbed|dubbed)\\b"), " ")
            .replace(Regex("[:\\-–—]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val m = s1.length
        val n = s2.length
        val dp = Array(m + 1) { IntArray(n + 1) }
        for (i in 0..m) dp[i][0] = i
        for (j in 0..n) dp[0][j] = j
        for (i in 1..m) {
            for (j in 1..n) {
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
            }
        }
        return dp[m][n]
    }

    private fun List<ExtractorLink>.filterValid(): List<ExtractorLink> {
        return filter { link ->
            val url = link.url
            url.isNotBlank() && url != "error" && url != "null" &&
                (url.startsWith("http://") || url.startsWith("https://"))
        }
    }

    private fun List<SubtitleFile>.toDomainSubtitles(addonName: String): List<PluginSubtitleResult> {
        return mapNotNull { file ->
            val subUrl = file.url.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val lang = file.lang.takeIf { it.isNotBlank() } ?: "Unknown"
            val fileHeaders = runCatching {
                val prop = file.javaClass.methods.find { it.name == "getHeaders" }
                @Suppress("UNCHECKED_CAST")
                prop?.invoke(file) as? Map<String, String>
            }.getOrNull()?.ifEmpty { null }

            PluginSubtitleResult(
                url = subUrl,
                language = lang,
                name = "$addonName - $lang",
                headers = fileHeaders,
            )
        }
    }

    private fun ExtractorLink.toPluginResult(
        providerName: String,
        subtitles: List<PluginSubtitleResult> = emptyList()
    ): PluginRuntimeResult {
        val qualityStr = Qualities.getStringByInt(quality).ifEmpty { null }
        val streamType = when (type) {
            ExtractorLinkType.M3U8 -> "hls"
            ExtractorLinkType.DASH -> "dash"
            else -> null
        }
        val allHeaders = buildMap {
            putAll(headers)
            if (referer.isNotBlank()) put("Referer", referer)
        }

        return PluginRuntimeResult(
            title = name,
            name = source,
            url = url,
            quality = qualityStr,
            type = streamType,
            headers = allHeaders.ifEmpty { null },
            provider = providerName,
            subtitles = subtitles,
        )
    }
}
