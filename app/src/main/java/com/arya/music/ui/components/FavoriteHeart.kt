package com.arya.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun FavoriteHeart(
    isFavorite: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    likedColor: Color,
    unlikedColor: Color,
    touchSize: Dp = 40.dp
) {
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()

    Canvas(
        modifier = modifier
            .size(touchSize)
            .clickable {
                onClick()
                scope.launch {
                    scale.animateTo(1.22f, animationSpec = tween(durationMillis = 85))
                    scale.animateTo(
                        1f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessHigh
                        )
                    )
                }
            }
    ) {
        val heart = Path().apply {
            moveTo(12f, 21f)
            cubicTo(10.8f, 20.1f, 3f, 14.1f, 3f, 8.8f)
            cubicTo(3f, 3.7f, 9.1f, 1.7f, 12f, 6.2f)
            cubicTo(14.9f, 1.7f, 21f, 3.7f, 21f, 8.8f)
            cubicTo(21f, 14.1f, 13.2f, 20.1f, 12f, 21f)
            close()
        }
        val factor = (size.minDimension / 24f) * 0.88f * scale.value
        val left = (size.width - 24f * factor) / 2f
        val top = (size.height - 24f * factor) / 2f
        withTransform({
            translate(left, top)
            scale(factor, factor, pivot = Offset.Zero)
        }) {
            drawPath(
                path = heart,
                color = if (isFavorite) likedColor else unlikedColor,
                style = if (isFavorite) androidx.compose.ui.graphics.drawscope.Fill
                else Stroke(width = 1.8f, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round)
            )
        }
    }
}
