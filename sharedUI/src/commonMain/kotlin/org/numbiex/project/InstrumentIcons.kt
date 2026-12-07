package org.numbiex.project

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.numbiex.project.theme.NumbiexColors

@Composable
internal fun ChevronDownIcon(
    color: Color = Ink,
    size: Dp = 16.dp,
) {
    Canvas(Modifier.size(size)) {
        val width = this.size.width
        val height = this.size.height
        drawLine(color, Offset(width * .22f, height * .38f), Offset(width * .5f, height * .64f), 1.8.dp.toPx())
        drawLine(color, Offset(width * .5f, height * .64f), Offset(width * .78f, height * .38f), 1.8.dp.toPx())
    }
}

@Composable
internal fun CheckIcon(
    color: Color = NumbiexColors.Teal,
    size: Dp = 16.dp,
) {
    Canvas(Modifier.size(size)) {
        val width = this.size.width
        val height = this.size.height
        val path =
            Path().apply {
                moveTo(width * .16f, height * .52f)
                lineTo(width * .4f, height * .76f)
                lineTo(width * .84f, height * .24f)
            }
        drawPath(path, color, style = Stroke(2.dp.toPx()))
    }
}

@Composable
internal fun SettingsIcon(
    color: Color = Ink,
    size: Dp = 18.dp,
) {
    Canvas(Modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val outer = this.size.minDimension * .42f
        repeat(8) { tooth ->
            val angle = tooth * (kotlin.math.PI / 4.0)
            val start =
                Offset(
                    center.x + kotlin.math.cos(angle).toFloat() * outer * .72f,
                    center.y + kotlin.math.sin(angle).toFloat() * outer * .72f,
                )
            val end = Offset(center.x + kotlin.math.cos(angle).toFloat() * outer, center.y + kotlin.math.sin(angle).toFloat() * outer)
            drawLine(color, start, end, 2.dp.toPx())
        }
        drawCircle(color, outer * .72f, center, style = Stroke(2.dp.toPx()))
        drawCircle(color, outer * .27f, center)
    }
}

@Composable
internal fun LiveStatusDot(
    active: Boolean,
    color: Color = NumbiexColors.Forest,
) {
    val reducedMotion = systemPrefersReducedMotion()
    val transition = rememberInfiniteTransition(label = "live status pulse")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = if (active && !reducedMotion) 1f else 0f,
        animationSpec = infiniteRepeatable(tween(900), repeatMode = RepeatMode.Reverse),
        label = "live status opacity",
    )
    Canvas(Modifier.size(12.dp)) {
        val radius = size.minDimension * if (active && !reducedMotion) (.28f + pulse * .2f) else .34f
        drawCircle(
            color.copy(
                alpha =
                    if (active && !reducedMotion) {
                        .55f + pulse * .35f
                    } else if (active) {
                        1f
                    } else {
                        .3f
                    },
            ),
            radius,
        )
    }
}
