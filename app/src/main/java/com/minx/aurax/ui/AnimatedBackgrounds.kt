package com.minx.aurax.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.minx.aurax.data.BackgroundTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class ParticleSeed(
    val x: Float,
    val y: Float,
    val size: Float,
    val speed: Float,
    val alpha: Float,
    val phase: Float
)

@Composable
fun AuraAnimatedBackground(
    theme: BackgroundTheme,
    modifier: Modifier = Modifier
) {
    if (theme == BackgroundTheme.PURE_DARK) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color(0xFF05070E))
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "aurax_bg_transition")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurax_bg_progress"
    )

    val particles = remember(theme) {
        val rng = Random(theme.ordinal * 997 + 42)
        val count = when (theme) {
            BackgroundTheme.SNOWFALL -> 65
            BackgroundTheme.STARFIELD -> 80
            BackgroundTheme.MATRIX -> 36
            BackgroundTheme.RAIN_RIPPLE -> 50
            else -> 24
        }
        List(count) {
            ParticleSeed(
                x = rng.nextFloat(),
                y = rng.nextFloat(),
                size = 0.5f + rng.nextFloat() * 2.5f,
                speed = 0.6f + rng.nextFloat() * 1.6f,
                alpha = 0.25f + rng.nextFloat() * 0.75f,
                phase = rng.nextFloat() * (2f * PI.toFloat())
            )
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = when (theme) {
                        BackgroundTheme.SNOWFALL -> listOf(Color(0xFF071120), Color(0xFF0C1C34))
                        BackgroundTheme.STARFIELD -> listOf(Color(0xFF04060E), Color(0xFF0B0F26))
                        BackgroundTheme.MATRIX -> listOf(Color(0xFF030A07), Color(0xFF05140D))
                        BackgroundTheme.RAIN_RIPPLE -> listOf(Color(0xFF050714), Color(0xFF0D1029))
                        BackgroundTheme.AURORA -> listOf(Color(0xFF040A14), Color(0xFF091A2B))
                        BackgroundTheme.CYBER_GRID -> listOf(Color(0xFF060412), Color(0xFF140B2D))
                        BackgroundTheme.PURE_DARK -> listOf(Color(0xFF05070E), Color(0xFF05070E))
                    }
                )
            )
    ) {
        val w = size.width
        val h = size.height

        when (theme) {
            BackgroundTheme.SNOWFALL -> {
                for (p in particles) {
                    val y = ((p.y + progress * p.speed) % 1f) * h
                    val drift = sin(progress * 2f * PI.toFloat() + p.phase) * 26f
                    val x = (p.x * w + drift).coerceIn(0f, w)
                    drawCircle(
                        color = Color.White.copy(alpha = p.alpha * 0.85f),
                        radius = p.size * 2.1f,
                        center = Offset(x, y)
                    )
                }
            }

            BackgroundTheme.STARFIELD -> {
                for (p in particles) {
                    val twinkle = 0.5f + 0.5f * sin(progress * 4f * PI.toFloat() * p.speed + p.phase)
                    val x = ((p.x + progress * 0.08f * p.speed) % 1f) * w
                    val y = p.y * h
                    val color = if (p.phase > PI) Color(0xFF00E5FF) else Color.White
                    drawCircle(
                        color = color.copy(alpha = (p.alpha * twinkle).coerceIn(0.1f, 0.95f)),
                        radius = p.size * 1.6f,
                        center = Offset(x, y)
                    )
                }
            }

            BackgroundTheme.MATRIX -> {
                val cols = particles.size
                val colWidth = w / cols.coerceAtLeast(1)
                for ((i, p) in particles.withIndex()) {
                    val x = i * colWidth + colWidth * 0.5f
                    val headY = ((p.y + progress * p.speed * 1.5f) % 1.2f) * h
                    val trailLength = h * (0.12f + p.size * 0.06f)
                    drawLine(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                Color(0xFF00E676).copy(alpha = p.alpha * 0.7f),
                                Color(0xFFB9F6CA).copy(alpha = p.alpha)
                            ),
                            startY = headY - trailLength,
                            endY = headY
                        ),
                        start = Offset(x, headY - trailLength),
                        end = Offset(x, headY),
                        strokeWidth = 3f
                    )
                }
            }

            BackgroundTheme.RAIN_RIPPLE -> {
                for (p in particles) {
                    val y = ((p.y + progress * p.speed * 2.4f) % 1f) * h
                    val x = p.x * w
                    val dropColor = if (p.phase > PI) Color(0xFF00E5FF) else Color(0xFF7C4DFF)
                    drawLine(
                        color = dropColor.copy(alpha = p.alpha * 0.55f),
                        start = Offset(x, y),
                        end = Offset(x - 6f, y + 28f * p.size),
                        strokeWidth = 2.2f
                    )
                    if (y > h * 0.84f) {
                        val rippleRadius = ((y - h * 0.84f) / (h * 0.16f)) * 28f
                        drawCircle(
                            color = dropColor.copy(alpha = (1f - rippleRadius / 28f).coerceIn(0f, 0.45f)),
                            radius = rippleRadius,
                            center = Offset(x, h * 0.92f),
                            style = Stroke(width = 1.5f)
                        )
                    }
                }
            }

            BackgroundTheme.AURORA -> {
                val waveColors = listOf(
                    Color(0xFF00E5FF).copy(alpha = 0.18f),
                    Color(0xFF7C4DFF).copy(alpha = 0.18f),
                    Color(0xFF00E676).copy(alpha = 0.14f)
                )
                for (band in 0 until 3) {
                    val path = Path()
                    val baseY = h * (0.28f + band * 0.16f)
                    val amp = 55f + band * 18f
                    val phaseShift = progress * 2f * PI.toFloat() + band * 1.4f
                    path.moveTo(0f, baseY)
                    val steps = 28
                    for (s in 0..steps) {
                        val ratio = s.toFloat() / steps
                        val x = ratio * w
                        val y = baseY + sin(ratio * 2f * PI.toFloat() + phaseShift) * amp +
                            cos(ratio * PI.toFloat() - phaseShift) * 22f
                        path.lineTo(x, y)
                    }
                    path.lineTo(w, h)
                    path.lineTo(0f, h)
                    path.close()
                    drawPath(path = path, color = waveColors[band])
                }
            }

            BackgroundTheme.CYBER_GRID -> {
                val horizonY = h * 0.45f
                val gridColor = Color(0xFF00E5FF).copy(alpha = 0.28f)
                val accentColor = Color(0xFF7C4DFF).copy(alpha = 0.35f)

                // Horizon glow line
                drawLine(
                    color = accentColor,
                    start = Offset(0f, horizonY),
                    end = Offset(w, horizonY),
                    strokeWidth = 3f
                )

                // Perspective vertical lines
                val verticalCount = 12
                val centerX = w * 0.5f
                for (i in -verticalCount..verticalCount) {
                    val topX = centerX + i * (w * 0.03f)
                    val bottomX = centerX + i * (w * 0.16f)
                    drawLine(
                        color = gridColor,
                        start = Offset(topX, horizonY),
                        end = Offset(bottomX, h),
                        strokeWidth = 1.6f
                    )
                }

                // Moving horizontal lines
                val rowCount = 10
                for (r in 0 until rowCount) {
                    val raw = ((r.toFloat() / rowCount) + progress * 2f) % 1f
                    val curved = raw * raw
                    val y = horizonY + curved * (h - horizonY)
                    drawLine(
                        color = gridColor.copy(alpha = (0.12f + curved * 0.45f)),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1.4f + curved * 1.6f
                    )
                }
            }

            BackgroundTheme.PURE_DARK -> Unit
        }
    }
}
