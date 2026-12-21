package com.nuvio.app.core.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * BNKHUB "glossy glass" accent language, mirrored from the TV app's purple glow identity.
 *
 * Every purple call-to-action (primary buttons, sign-in pill, active detail actions, auth submit)
 * uses [bnkhubGlass] / [bnkhubGlassCard] so accents share one look: a vivid magenta body with a
 * lit-from-above gradient, a thin glass highlight rim, a diagonal shine streak and a soft purple
 * halo cast outside the shape.
 */
object BnkhubGlass {
    val Purple = Color(0xFFD927BC)
    val PurpleBright = Color(0xFFF26BE0)
    val PurpleSoft = Color(0xFFE84DD0)
    val PurpleDeep = Color(0xFF8A1585)
    val PurpleInk = Color(0xFF160A1C)
    val OnPurple = Color(0xFFFFFFFF)

    val BodyStops: Array<Pair<Float, Color>> = arrayOf(
        0f to Color(0xFFF47CE6),
        0.22f to PurpleBright,
        0.52f to Purple,
        0.82f to Color(0xFFB31BA6),
        1f to PurpleDeep,
    )

    val GlowStops: Array<Pair<Float, Color>> = arrayOf(
        0f to Color.White.copy(alpha = 0.85f),
        0.45f to Color.White.copy(alpha = 0.28f),
        0.75f to Purple.copy(alpha = 0.45f),
        1f to Color.White.copy(alpha = 0.12f),
    )
}

fun BnkhubGlassBrush(): Brush = Brush.verticalGradient(*BnkhubGlass.BodyStops)

fun BnkhubGlassRimBrush(): Brush = Brush.verticalGradient(*BnkhubGlass.GlowStops)

/**
 * Solid glossy purple glass surface with outer glow.
 * Apply before clickable/padding so the shape wraps the final composable bounds.
 */
fun Modifier.bnkhubGlass(
    shape: Shape,
    glowColor: Color = BnkhubGlass.Purple,
    glowRadius: Dp = 14.dp,
    enabled: Boolean = true,
    gloss: Boolean = true,
): Modifier {
    if (!enabled) {
        return this
            .clip(shape)
            .background(BnkhubGlass.Purple.copy(alpha = 0.34f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
    }
    return this
        .shadow(
            elevation = glowRadius,
            shape = shape,
            clip = false,
            ambientColor = glowColor.copy(alpha = 0.75f),
            spotColor = glowColor,
        )
        .clip(shape)
        .background(BnkhubGlassBrush(), shape)
        .then(
            if (gloss) {
                Modifier.drawBehind {
                    // Lit-from-above sheen.
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.42f),
                            0.34f to Color.White.copy(alpha = 0.10f),
                            0.48f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.10f),
                        ),
                    )
                    // Diagonal lacquer streak.
                    drawRect(
                        brush = Brush.linearGradient(
                            colorStops = arrayOf(
                                0f to Color.Transparent,
                                0.30f to Color.Transparent,
                                0.42f to Color.White.copy(alpha = 0.26f),
                                0.48f to Color.White.copy(alpha = 0.08f),
                                0.56f to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        ),
                    )
                }
            } else {
                Modifier
            },
        )
        .border(1.dp, BnkhubGlassRimBrush(), shape)
}

/**
 * Translucent dark-violet glass panel (cards, auth panes): blur-like layered background,
 * top sheen, purple corner bloom, glass rim and a soft outer halo.
 */
fun Modifier.bnkhubGlassCard(
    shape: Shape,
    glowColor: Color = BnkhubGlass.Purple,
    glowRadius: Dp = 26.dp,
    backgroundAlpha: Float = 0.88f,
): Modifier = this
    .shadow(
        elevation = glowRadius,
        shape = shape,
        clip = false,
        ambientColor = glowColor.copy(alpha = 0.55f),
        spotColor = glowColor.copy(alpha = 0.70f),
    )
    .clip(shape)
    .background(
        brush = Brush.verticalGradient(
            0f to Color(0xFF2A1738).copy(alpha = backgroundAlpha),
            0.38f to Color(0xFF180E24).copy(alpha = backgroundAlpha),
            1f to Color(0xFF09060F).copy(alpha = (backgroundAlpha + 0.06f).coerceAtMost(1f)),
        ),
        shape = shape,
    )
    .drawBehind {
        val bloomCenter = Offset(size.width * 0.86f, size.height * 0.02f)
        val bloomRadius = maxOf(size.width, size.height) * 0.72f
        if (bloomRadius > 0f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glowColor.copy(alpha = 0.26f), Color.Transparent),
                    center = bloomCenter,
                    radius = bloomRadius,
                ),
                radius = bloomRadius,
                center = bloomCenter,
            )
        }
        val coolCenter = Offset(size.width * 0.08f, size.height * 0.96f)
        if (bloomRadius > 0f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF6D3BFF).copy(alpha = 0.16f), Color.Transparent),
                    center = coolCenter,
                    radius = bloomRadius * 0.82f,
                ),
                radius = bloomRadius * 0.82f,
                center = coolCenter,
            )
        }
        // Top glass sheen.
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color.White.copy(alpha = 0.12f),
                0.22f to Color.White.copy(alpha = 0.03f),
                0.4f to Color.Transparent,
            ),
        )
        // Diagonal light streak.
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.34f to Color.Transparent,
                    0.44f to Color.White.copy(alpha = 0.06f),
                    0.5f to Color.Transparent,
                    1f to Color.Transparent,
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
    }
    .border(
        width = 1.dp,
        brush = Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.30f),
                glowColor.copy(alpha = 0.32f),
                Color.White.copy(alpha = 0.06f),
            ),
        ),
        shape = shape,
    )

/**
 * White pill with a purple "touch": pure white body, cool violet-tinted underside, purple rim
 * and a purple halo, plus a soft gloss. Used for the details page play button.
 */
fun Modifier.bnkhubWhitePurpleTouch(
    shape: Shape,
    glowRadius: Dp = 14.dp,
): Modifier = this
    .shadow(
        elevation = glowRadius,
        shape = shape,
        clip = false,
        ambientColor = BnkhubGlass.Purple.copy(alpha = 0.55f),
        spotColor = BnkhubGlass.Purple.copy(alpha = 0.80f),
    )
    .clip(shape)
    .background(
        brush = Brush.verticalGradient(
            0f to Color.White,
            0.55f to Color(0xFFFBF5FE),
            1f to Color(0xFFF0DFFA),
        ),
        shape = shape,
    )
    .drawBehind {
        // Subtle purple sheen sweeping the pill.
        drawRect(
            brush = Brush.linearGradient(
                colorStops = arrayOf(
                    0f to Color.Transparent,
                    0.34f to Color.Transparent,
                    0.46f to BnkhubGlass.Purple.copy(alpha = 0.16f),
                    0.58f to Color.Transparent,
                    1f to Color.Transparent,
                ),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            ),
        )
    }
    .border(
        width = 1.5.dp,
        brush = Brush.verticalGradient(
            listOf(
                BnkhubGlass.Purple.copy(alpha = 0.80f),
                BnkhubGlass.Purple.copy(alpha = 0.32f),
                BnkhubGlass.Purple.copy(alpha = 0.58f),
            ),
        ),
        shape = shape,
    )
