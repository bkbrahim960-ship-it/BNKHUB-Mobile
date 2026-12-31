package com.nuvio.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.audio.BnkHubAudio
import com.nuvio.app.features.settings.AppBrandWordmark
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.app_brand_name
import org.jetbrains.compose.resources.stringResource

/**
 * BNKHUB launch splash, ported from the TV app's StartupSplashScreen:
 * dark black-violet gradient, pulsing magenta glow behind the wordmark, the
 * "STREAMING SANS LIMITES" tagline and a glowing magenta indeterminate bar.
 */
private val BnkhubBgDark = Color(0xFF000000)
private val BnkhubBgMid = Color(0xFF0A020D)
private val BnkhubMagenta = Color(0xFFD927BC)
private val BnkhubMagentaGlow = Color(0xFFFF5CE1)
private val BnkhubViolet = Color(0xFF9E188B)

private const val IntroDurationMs = 5000f

// Process-wide clock so the intro keeps its place if the overlay is recomposed or handed over.
private val introClock = Animatable(0f)

/** True while the intro toggle is on and the animation has not yet played to its end. */
@Composable
internal fun rememberIntroPending(): Boolean {
    val show by com.nuvio.app.features.settings.CinemaSettingsRepository.showIntro.collectAsState()
    return show && introClock.value < IntroDurationMs
}

@Composable
internal fun CinemaOsSplash(modifier: Modifier = Modifier) {
    val clock = introClock
    LaunchedEffect(Unit) {
        BnkHubAudio.playStartup()
        val remaining = IntroDurationMs - clock.value
        if (remaining > 0f) {
            clock.animateTo(
                IntroDurationMs,
                tween(durationMillis = remaining.toInt().coerceAtLeast(1), easing = LinearEasing),
            )
        }
    }
    DisposableEffect(Unit) {
        onDispose { BnkHubAudio.stopStartup() }
    }

    val transition = rememberInfiniteTransition(label = "bnkhubSplashPulse")
    val glowPulse by transition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glowPulse",
    )
    val barProgress by transition.animateFloat(
        initialValue = -0.55f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "barProgress",
    )

    val brandName = stringResource(Res.string.app_brand_name)
    val t = clock.value
    val enter = FastOutSlowInEasing.transform((t / 620f).coerceIn(0f, 1f))
    val logoScale = 0.86f + 0.14f * enter
    val logoAlpha = enter
    val taglineAlpha = FastOutSlowInEasing.transform(((t - 420f) / 520f).coerceIn(0f, 1f))
    val barAlpha = FastOutSlowInEasing.transform(((t - 620f) / 420f).coerceIn(0f, 1f))

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .background(BnkhubBgDark),
    ) {
        val screenWidth = maxWidth
        // Ambient dark-purple gradient matching the TV splash.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .background(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0f to BnkhubBgDark,
                            0.45f to BnkhubBgMid,
                            1f to BnkhubBgDark,
                        ),
                    ),
                ),
        )
        // Central pulsing magenta radial glow.
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(minOf(maxWidth, maxHeight) * 1.15f)
                .graphicsLayer {
                    scaleX = glowPulse
                    scaleY = glowPulse
                }
                .clip(CircleShape)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            BnkhubMagenta.copy(alpha = 0.34f),
                            BnkhubViolet.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = logoAlpha
                    scaleX = logoScale
                    scaleY = logoScale
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(contentAlignment = Alignment.Center) {
                // Soft glow behind the "hub" arc region of the wordmark.
                Box(
                    modifier = Modifier
                        .size(210.dp)
                        .offset(x = 42.dp, y = (-26).dp)
                        .graphicsLayer {
                            scaleX = glowPulse
                            scaleY = glowPulse
                        }
                        .clip(CircleShape)
                        .background(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    BnkhubMagentaGlow.copy(alpha = 0.42f),
                                    BnkhubMagenta.copy(alpha = 0.14f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
                AppBrandWordmark(
                    modifier = Modifier.height((minOf(screenWidth.value * 0.36f, 132f)).coerceAtLeast(92f).dp),
                    contentDescription = brandName,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "STREAMING SANS LIMITES",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 3.2.sp,
                modifier = Modifier.alpha(0.9f * taglineAlpha),
            )

            Spacer(modifier = Modifier.height(34.dp))

            // Sleek glowing magenta indeterminate progress bar.
            Box(
                modifier = Modifier
                    .width(200.dp)
                    .height(4.dp)
                    .alpha(barAlpha)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.12f)),
            ) {
                Box(
                    modifier = Modifier
                        .width(96.dp)
                        .height(4.dp)
                        .graphicsLayer {
                            translationX = barProgress * 200.dp.toPx()
                        }
                        .clip(RoundedCornerShape(50))
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    BnkhubMagenta,
                                    BnkhubMagentaGlow,
                                    BnkhubMagenta,
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )
            }
        }
    }
}
