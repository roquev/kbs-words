package com.kbs.words.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val DURATION = 3200
private const val BURSTS = 6
private const val PER_BURST = 34

private class Spark(
    val x: Float,
    val y: Float,
    val angle: Float,
    val reach: Float,
    val size: Float,
    val start: Float,
    val phase: Float,
    val color: Color,
)

private val colors = listOf(Color(0xFFFFE7A0), Color(0xFFF3C95B), Color(0xFFFFFFFF), Color(0xFFFFB347), Color(0xFFBDE3FF))

private fun sparks(seed: Int): List<Spark> {
    val random = Random(seed)
    val result = ArrayList<Spark>(BURSTS * PER_BURST)
    for (burst in 0 until BURSTS) {
        // Positions en fraction de l'écran : les gerbes se répartissent autour du plateau.
        val x = 0.12f + random.nextFloat() * 0.76f
        val y = 0.14f + random.nextFloat() * 0.50f
        val start = burst * 0.09f
        repeat(PER_BURST) {
            result.add(
                Spark(
                    x, y,
                    angle = random.nextFloat() * 2f * PI.toFloat(),
                    reach = 0.06f + random.nextFloat() * 0.30f,
                    size = 0.006f + random.nextFloat() * random.nextFloat() * 0.024f,
                    start = start + random.nextFloat() * 0.05f,
                    phase = random.nextFloat() * 6f,
                    color = colors[random.nextInt(colors.size)],
                ),
            )
        }
    }
    return result
}

/** Étoile à quatre branches, entourée d'un halo. */
fun DrawScope.sparkle(center: Offset, radius: Float, color: Color, alpha: Float) {
    if (alpha <= 0f || radius <= 0f) return
    drawCircle(
        Brush.radialGradient(listOf(color.copy(alpha = alpha * 0.55f), Color.Transparent), center, radius * 2.2f),
        radius * 2.2f,
        center,
    )
    val waist = radius * 0.18f
    val star = Path().apply {
        moveTo(center.x, center.y - radius * 1.6f)
        lineTo(center.x + waist, center.y - waist)
        lineTo(center.x + radius * 1.6f, center.y)
        lineTo(center.x + waist, center.y + waist)
        lineTo(center.x, center.y + radius * 1.6f)
        lineTo(center.x - waist, center.y + waist)
        lineTo(center.x - radius * 1.6f, center.y)
        lineTo(center.x - waist, center.y - waist)
        close()
    }
    drawPath(star, color.copy(alpha = alpha))
    drawCircle(Color.White.copy(alpha = alpha), waist, center)
}

/**
 * Gerbes d'étincelles par-dessus l'écran après un beau coup. Elles ne captent pas le toucher et
 * s'éteignent seules.
 */
@Composable
fun Sparkles(key: Any, modifier: Modifier = Modifier) {
    val progress = remember(key) { Animatable(0f) }
    val sparks = remember(key) { sparks(key.hashCode()) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(DURATION, easing = LinearEasing)) }
    Canvas(modifier) {
        val now = progress.value
        if (now >= 1f) return@Canvas
        // Un bref éclat doré ouvre la fête.
        if (now < 0.18f) drawRect(Color(0xFFFFD978).copy(alpha = 0.22f * (1f - now / 0.18f)))
        val unit = size.minDimension
        for (spark in sparks) {
            val age = (now - spark.start) / 0.46f
            if (age <= 0f || age >= 1f) continue
            val eased = 1f - (1f - age) * (1f - age) * (1f - age)
            val distance = spark.reach * unit * eased
            val center = Offset(
                spark.x * size.width + cos(spark.angle) * distance,
                spark.y * size.height + sin(spark.angle) * distance + unit * 0.16f * age * age,
            )
            val twinkle = 0.65f + 0.35f * abs(sin(spark.phase + age * 14f))
            val fade = if (age < 0.6f) 1f else (1f - age) / 0.4f
            sparkle(center, spark.size * unit * (1f - 0.35f * age), spark.color, fade * twinkle)
        }
    }
}
