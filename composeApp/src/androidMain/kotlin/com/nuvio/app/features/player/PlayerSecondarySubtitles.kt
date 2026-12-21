@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.nuvio.app.features.player

import android.graphics.Typeface
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.nuvio.app.features.addons.httpGetTextWithHeaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

private const val SECONDARY_TAG = "NuvioSecondarySub"
private const val SECONDARY_VIEW_TAG = "nuvio_secondary_subtitle_view"
private const val SECONDARY_RENDER_INTERVAL_MS = 100L
private const val SECONDARY_TOP_LINE_FRACTION = 0.05f
private const val SECONDARY_MAX_LOOKBACK = 16

/**
 * Shows a second subtitle file above the main one while ExoPlayer plays. Media3 draws only one
 * text track, so the second line is a separate [SubtitleView] in the player's overlay frame,
 * driven by a parsed copy of the addon subtitle and the player's position.
 */
internal class SecondarySubtitleController(
    private val scope: CoroutineScope,
    private val getPlayer: () -> Player?,
    private val getSubtitleDelayMs: () -> Int,
) {
    private var job: Job? = null
    private var cues: List<CuesWithTiming> = emptyList()
    private var viewRef: WeakReference<SubtitleView>? = null
    private var style: SubtitleStyleState = SubtitleStyleState.DEFAULT
    private var lastShownIndexes: List<Int>? = null

    /** Adds (or reuses) the overlay view inside [playerView]. */
    fun bind(playerView: PlayerView) {
        val frame = playerView.overlayFrameLayout ?: return
        val existing = frame.findViewWithTag<View>(SECONDARY_VIEW_TAG) as? SubtitleView
        val view = existing ?: SubtitleView(playerView.context).apply {
            tag = SECONDARY_VIEW_TAG
            isClickable = false
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            setApplyEmbeddedStyles(false)
            setApplyEmbeddedFontSizes(false)
            frame.addView(this)
        }
        if (viewRef?.get() !== view) {
            viewRef = WeakReference(view)
            applyStyleToView(view)
            lastShownIndexes = null
        }
    }

    fun applyStyle(newStyle: SubtitleStyleState) {
        style = newStyle
        viewRef?.get()?.let(::applyStyleToView)
    }

    fun start(url: String, headers: Map<String, String>) {
        stop()
        job = scope.launch {
            try {
                val body = withContext(Dispatchers.IO) { httpGetTextWithHeaders(url = url, headers = headers) }
                val parsed = withContext(Dispatchers.Default) { parseSidecarTimedCuesRobust(body, url) }
                if (parsed.cues.isEmpty()) {
                    Log.w(SECONDARY_TAG, "Second subtitle parsed empty for url=$url")
                    return@launch
                }
                cues = parsed.cues.sortedBy { it.startTimeUs }
                lastShownIndexes = null
                while (isActive) {
                    render()
                    delay(SECONDARY_RENDER_INTERVAL_MS)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(SECONDARY_TAG, "Second subtitle failed url=$url: ${e.message}")
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        cues = emptyList()
        lastShownIndexes = null
        viewRef?.get()?.setCues(emptyList())
    }

    private fun render() {
        val view = viewRef?.get() ?: return
        val player = getPlayer() ?: return
        val list = cues
        if (list.isEmpty()) return
        val positionUs = (player.currentPosition.coerceAtLeast(0L) * 1_000L - getSubtitleDelayMs() * 1_000L)
            .coerceAtLeast(0L)

        // Last cue that already started, then walk back over the few that may still be showing.
        var low = 0
        var high = list.size - 1
        var last = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (list[mid].startTimeUs <= positionUs) {
                last = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        val active = ArrayList<Int>(2)
        var index = last
        var checked = 0
        while (index >= 0 && checked < SECONDARY_MAX_LOOKBACK) {
            if (positionUs < endUs(list[index])) active.add(index)
            index--
            checked++
        }
        active.reverse()
        if (active == lastShownIndexes) return
        lastShownIndexes = active
        view.setCues(active.flatMap { list[it].cues }.map(::moveToTop))
    }

    private fun endUs(entry: CuesWithTiming): Long = when {
        entry.endTimeUs != C.TIME_UNSET -> entry.endTimeUs
        entry.durationUs != C.TIME_UNSET -> entry.startTimeUs + entry.durationUs
        else -> Long.MAX_VALUE
    }

    private fun moveToTop(cue: Cue): Cue {
        if (cue.bitmap != null) return cue
        return cue.buildUpon()
            .setLine(SECONDARY_TOP_LINE_FRACTION, Cue.LINE_TYPE_FRACTION)
            .setLineAnchor(Cue.ANCHOR_TYPE_START)
            .build()
    }

    private fun applyStyleToView(view: SubtitleView) {
        view.setBottomPaddingFraction(0f)
        view.setStyle(
            CaptionStyleCompat(
                style.textColor.toArgb(),
                style.backgroundColor.toArgb(),
                android.graphics.Color.TRANSPARENT,
                if (style.outlineEnabled) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_NONE,
                style.outlineColor.toArgb(),
                if (style.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT,
            ),
        )
        view.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP, style.fontSizeSp.toFloat())
    }
}
