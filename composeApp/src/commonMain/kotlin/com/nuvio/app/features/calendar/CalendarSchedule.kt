package com.nuvio.app.features.calendar

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.notifications.normalizeSeriesType
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import kotlinx.coroutines.CancellationException

internal suspend fun fetchEpisodeSchedule(target: CalendarTarget): EpisodeScheduleResult {
    val meta = try {
        MetaDetailsRepository.fetch(
            type = normalizeSeriesType(target.contentType),
            id = target.contentId,
            cacheResult = false,
        )
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }
    return meta?.let { EpisodeScheduleResult.Found(it.withTmdbArtwork(target).toEpisodeSchedule()) }
        ?: EpisodeScheduleResult.Failed
}

/**
 * Addon metadata often has no show poster/backdrop or episode stills, which leaves the calendar
 * thumbnails blank. Fill the gaps from TMDB (episode still, else the show backdrop/poster).
 * Runs regardless of the user's TMDB-enrichment toggle, only touches artwork, never throws.
 */
private suspend fun MetaDetails.withTmdbArtwork(target: CalendarTarget): MetaDetails {
    val missingShowArt = poster.isNullOrBlank() && background.isNullOrBlank() &&
        target.poster.isNullOrBlank() && target.background.isNullOrBlank()
    val missingStills = videos.any { it.thumbnail.isNullOrBlank() }
    if (!missingShowArt && !missingStills) return this
    return try {
        val settings = TmdbSettingsRepository.snapshot().copy(
            enabled = true,
            useArtwork = true,
            useEpisodes = true,
            useBasicInfo = false,
            useDetails = false,
            useCredits = false,
            useProductions = false,
            useNetworks = false,
            useSeasonPosters = false,
            useMoreLikeThis = false,
            useCollections = false,
            useTrailers = false,
        )
        TmdbMetadataService.enrichMeta(meta = this, fallbackItemId = target.contentId, settings = settings)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        this
    }
}

internal fun MetaDetails.toEpisodeSchedule(): EpisodeSchedule = EpisodeSchedule(
    name = name.cleaned(),
    poster = poster.cleaned(),
    background = background.cleaned(),
    logo = logo.cleaned(),
    episodes = videos.mapNotNull { it.toCalendarEpisode() },
)

private fun MetaVideo.toCalendarEpisode(): CalendarEpisode? {
    val videoId = id.cleaned() ?: return null
    val seasonNumber = season?.takeIf { it > 0 } ?: return null
    val episodeNumber = episode?.takeIf { it > 0 } ?: return null
    val releasedValue = released.cleaned() ?: return null
    return CalendarEpisode(
        videoId = videoId,
        season = seasonNumber,
        episode = episodeNumber,
        title = title.cleaned(),
        released = releasedValue,
        thumbnail = thumbnail.cleaned(),
    )
}

private fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
