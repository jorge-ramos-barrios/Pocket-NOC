package com.pocketnoc.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.neonCardGlow(
    glowColor: Color,
    cornerRadius: Dp = 18.dp,
    glowAlpha: Float = 0.22f
): Modifier = if (NocColors.isLightTheme || NocColors.isCompactMode) this else this.drawBehind {
    if (glowAlpha <= 0.01f) return@drawBehind
    val radiusPx = cornerRadius.toPx()
    val layers = listOf(
        Pair(6.dp.toPx(), glowAlpha * 0.24f),
        Pair(3.dp.toPx(), glowAlpha * 0.45f),
        Pair(1.dp.toPx(), glowAlpha * 0.72f)
    )
    layers.forEach { (spread, alpha) ->
        drawRoundRect(
            color = glowColor.copy(alpha = alpha),
            topLeft = Offset(-spread, -spread),
            size = Size(size.width + spread * 2f, size.height + spread * 2f),
            cornerRadius = CornerRadius(radiusPx + spread, radiusPx + spread),
            style = Stroke(width = spread.coerceAtLeast(1.5.dp.toPx()))
        )
    }
}

fun Modifier.pressBounce(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.975f
): Modifier = composed {
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "press_bounce_scale"
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

fun Modifier.staggeredFadeSlide(
    index: Int,
    maxAnimatedIndex: Int = 8
): Modifier = composed {
    var visible by remember { mutableStateOf(false) }
    val clampedIndex = index.coerceIn(0, maxAnimatedIndex)
    LaunchedEffect(Unit) {
        visible = true
    }
    val progress by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = tween(
            durationMillis = 280,
            delayMillis = clampedIndex * 32,
            easing = FastOutSlowInEasing
        ),
        label = "stagger_fade_slide"
    )
    graphicsLayer {
        alpha = progress
        translationY = (1f - progress) * 18f
    }
}

@Composable
fun PocketNocShieldLogo(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    isScanning: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "shield_glow_transition")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (isScanning) 700 else 2200,
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_pulse"
    )

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height

        fun shieldPath(insetX: Float, insetTop: Float, insetBottom: Float): Path {
            return Path().apply {
                moveTo(w * 0.50f, h * (0.05f + insetTop))
                cubicTo(
                    w * (0.34f + insetX * 0.4f), h * (0.14f + insetTop),
                    w * (0.20f + insetX), h * (0.17f + insetTop),
                    w * (0.12f + insetX), h * (0.19f + insetTop)
                )
                lineTo(w * (0.12f + insetX), h * 0.47f)
                cubicTo(
                    w * (0.12f + insetX), h * 0.72f,
                    w * (0.28f + insetX * 0.5f), h * (0.88f - insetBottom),
                    w * 0.50f, h * (0.96f - insetBottom)
                )
                cubicTo(
                    w * (0.72f - insetX * 0.5f), h * (0.88f - insetBottom),
                    w * (0.88f - insetX), h * 0.72f,
                    w * (0.88f - insetX), h * 0.47f
                )
                lineTo(w * (0.88f - insetX), h * (0.19f + insetTop))
                cubicTo(
                    w * (0.80f - insetX), h * (0.17f + insetTop),
                    w * (0.66f - insetX * 0.4f), h * (0.14f + insetTop),
                    w * 0.50f, h * (0.05f + insetTop)
                )
                close()
            }
        }

        val outerBrush = Brush.linearGradient(
            colors = listOf(NocColors.ShieldPurple, NocColors.ShieldBlue, NocColors.ShieldMint),
            start = Offset(0f, 0f),
            end = Offset(w, h)
        )

        if (isScanning) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        NocColors.NeonPurpleVibrant.copy(alpha = 0.28f * pulse),
                        NocColors.ShieldMint.copy(alpha = 0.10f * pulse),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = w * 0.65f
                ),
                radius = w * 0.65f,
                center = Offset(w * 0.5f, h * 0.5f)
            )
        }

        val outerPath = shieldPath(0f, 0f, 0f)
        drawPath(
            path = outerPath,
            brush = outerBrush,
            style = Stroke(
                width = w * 0.085f,
                join = StrokeJoin.Round,
                cap = StrokeCap.Round
            )
        )

        val innerLeft = Path().apply {
            moveTo(w * 0.50f, h * 0.16f)
            cubicTo(w * 0.38f, h * 0.22f, w * 0.28f, h * 0.25f, w * 0.22f, h * 0.26f)
            lineTo(w * 0.22f, h * 0.48f)
            cubicTo(w * 0.22f, h * 0.67f, w * 0.34f, h * 0.79f, w * 0.50f, h * 0.86f)
            close()
        }

        val innerRight = Path().apply {
            moveTo(w * 0.50f, h * 0.16f)
            cubicTo(w * 0.62f, h * 0.22f, w * 0.72f, h * 0.25f, w * 0.78f, h * 0.26f)
            lineTo(w * 0.78f, h * 0.48f)
            cubicTo(w * 0.78f, h * 0.67f, w * 0.66f, h * 0.79f, w * 0.50f, h * 0.86f)
            close()
        }

        drawPath(
            path = innerLeft,
            brush = Brush.linearGradient(
                colors = listOf(NocColors.ShieldPurple, NocColors.ShieldBlue),
                start = Offset(w * 0.18f, h * 0.18f),
                end = Offset(w * 0.52f, h * 0.86f)
            )
        )

        drawPath(
            path = innerRight,
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF7C8CF8), Color(0xFF47C5E8), NocColors.ShieldMint),
                start = Offset(w * 0.50f, h * 0.16f),
                end = Offset(w * 0.80f, h * 0.86f)
            )
        )
    }
}

@Composable
fun PulsingStatusDot(
    color: Color,
    isPulsing: Boolean,
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "live_dot_transition")
    val ringScale by transition.animateFloat(
        initialValue = 1f,
        targetValue = 2.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_dot_scale"
    )
    val ringAlpha by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "live_dot_alpha"
    )

    Canvas(modifier = modifier.size(dotSize * 2f)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = dotSize.toPx() / 2f
        if (isPulsing) {
            drawCircle(
                color = color.copy(alpha = ringAlpha),
                radius = baseRadius * ringScale,
                center = center
            )
        }
        drawCircle(
            color = color,
            radius = baseRadius,
            center = center
        )
    }
}

@Composable
fun AnimatedRadarIcon(
    isScanning: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    accentColor: Color = NocColors.NeonPurpleLight
) {
    val transition = rememberInfiniteTransition(label = "radar_sweep")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_angle"
    )

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val maxR = this.size.minDimension * 0.45f
        val strokeW = 1.8.dp.toPx()

        drawCircle(
            color = accentColor.copy(alpha = 0.35f),
            radius = maxR,
            center = center,
            style = Stroke(width = strokeW)
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.55f),
            radius = maxR * 0.62f,
            center = center,
            style = Stroke(width = strokeW * 0.85f)
        )
        drawCircle(
            color = accentColor,
            radius = maxR * 0.22f,
            center = center
        )

        rotate(degrees = if (isScanning) angle else 45f, pivot = center) {
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Transparent,
                        accentColor.copy(alpha = if (isScanning) 0.65f else 0.35f)
                    ),
                    center = center
                ),
                startAngle = -60f,
                sweepAngle = 60f,
                useCenter = true,
                topLeft = Offset(center.x - maxR, center.y - maxR),
                size = Size(maxR * 2f, maxR * 2f)
            )
            drawLine(
                color = accentColor,
                start = center,
                end = Offset(center.x + maxR, center.y),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
    }
}
