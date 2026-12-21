package com.nuvio.app.features.settings

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import com.nuvio.app.core.ui.LocalAppTheme
import org.jetbrains.compose.resources.painterResource

/** Aspect ratio of the bundled BNKHUB wordmark artwork (765 x 513). */
internal const val BnkhubWordmarkAspectRatio = 765f / 513f

/**
 * BNKHUB brand wordmark. Renders the same transparent wordmark used by the TV app
 * (white "BNK" + magenta "hub" arc) so every screen shows the shared brand logo.
 */
@Composable
internal fun AppBrandWordmark(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    @Suppress("UNUSED_PARAMETER") icon: AppIconOption? = null,
    alpha: Float = 1f,
    contentScale: ContentScale = ContentScale.Fit,
) {
    val theme = LocalAppTheme.current
    val resource = if (icon == null) {
        theme.wordmarkResource(AppIconOption.ORIGINAL)
    } else {
        icon.wordmarkResource
    }
    Image(
        painter = painterResource(resource),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = contentScale,
        alpha = alpha,
    )
}

/** Brand wordmark is a bundled drawable; nothing to preload beyond the composition. */
@Composable
internal fun PreloadAppBrandWordmark() = Unit
