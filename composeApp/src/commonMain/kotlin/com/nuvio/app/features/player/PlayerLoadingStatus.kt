package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.player_loading_buffering
import nuvio.composeapp.generated.resources.player_loading_building
import nuvio.composeapp.generated.resources.player_loading_starting
import nuvio.composeapp.generated.resources.player_loading_connecting
import nuvio.composeapp.generated.resources.player_loading_failed_trying
import nuvio.composeapp.generated.resources.player_loading_failed_next
import nuvio.composeapp.generated.resources.player_loading_subtitles
import nuvio.composeapp.generated.resources.player_loading_subtitles_from
import nuvio.composeapp.generated.resources.player_loading_subtitles_progress
import nuvio.composeapp.generated.resources.player_loading_subtitles_addon
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The player start-up steps, as NuvioTV shows them: the engine is created, then it opens the
 * source and reads its tracks, then it buffers until it can play.
 */
internal fun playerLoadingStatusResource(
    showStatus: Boolean,
    controllerReady: Boolean,
    snapshot: PlayerPlaybackSnapshot,
): StringResource? = when {
    !showStatus -> null
    !controllerReady -> Res.string.player_loading_building
    snapshot.isLoading && snapshot.isOpening -> Res.string.player_loading_starting
    else -> Res.string.player_loading_buffering
}

@Composable
internal fun playerLoadingStatusMessage(
    showStatus: Boolean,
    controllerReady: Boolean,
    snapshot: PlayerPlaybackSnapshot,
): String? = playerLoadingStatusResource(showStatus, controllerReady, snapshot)
    ?.let { stringResource(it) }

@Composable
internal fun subtitleLoadingStatusMessage(): String {
    val progress by SubtitleRepository.loadingProgress.collectAsStateWithLifecycle()
    return subtitleLoadingStatusMessage(progress)
}

@Composable
internal fun subtitleLoadingStatusMessage(progress: SubtitleLoadingProgress?): String = when {
    progress == null -> stringResource(Res.string.player_loading_subtitles)
    progress.completed == 0 -> stringResource(Res.string.player_loading_subtitles_from, progress.total)
    !progress.addonName.isNullOrBlank() -> stringResource(
        Res.string.player_loading_subtitles_addon,
        progress.addonName,
        progress.completed,
        progress.total,
    )
    else -> stringResource(Res.string.player_loading_subtitles_progress, progress.completed, progress.total)
}

/**
 * The one short line under the loading spinner: "Connecting to X…", "X failed – trying Y…" after a
 * fallback switch, or "Buffering…". [p2pMessage] wins over the connecting line for torrents.
 */
@Composable
internal fun PlayerScreenRuntime.sourceStartupStatusMessage(p2pMessage: String?): String? {
    val failed = sourceFallbackFailedProvider
    if (sourceFallbackAttempts > 0 && !initialLoadCompleted && failed != null) {
        val next = activeProviderName
        return if (next.isNotBlank() && !next.equals(failed, ignoreCase = true)) {
            stringResource(Res.string.player_loading_failed_trying, failed, next)
        } else {
            stringResource(Res.string.player_loading_failed_next, failed)
        }
    }
    if (p2pMessage != null) return p2pMessage
    val resource = playerLoadingStatusResource(true, playerController != null, playbackSnapshot) ?: return null
    val provider = activeProviderName
    return if (resource == Res.string.player_loading_buffering || provider.isBlank()) {
        stringResource(resource)
    } else {
        stringResource(Res.string.player_loading_connecting, provider)
    }
}
