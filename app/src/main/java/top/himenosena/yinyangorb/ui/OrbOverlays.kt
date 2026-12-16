package top.himenosena.yinyangorb.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import top.himenosena.yinyangorb.R

/** 悬浮球内容：阴阳玉图标 + 按下/瞄准的轻量渲染反馈。 */
@Composable
fun OrbBallContent(
    state: OrbBallUiState,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (state.pressed) 1.06f else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "orbPressScale"
    )
    val rotation by animateFloatAsState(
        targetValue = if (state.aiming) 22f else 0f,
        animationSpec = tween(durationMillis = 120),
        label = "orbAimRotation"
    )
    Box(modifier = modifier.fillMaxSize().testTag("orb_ball"), contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(id = R.drawable.yinyangorb),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    rotationZ = rotation
                }
        )
    }
}

/** 瞄准层：10dp 十字准星 + 目标框（未达停留时红框，停留达标后橙框高亮）。 */
@Composable
fun AimOverlayContent(
    state: AimOverlayUiState,
    modifier: Modifier = Modifier
) {
    val crosshairColor = MaterialTheme.colorScheme.primary
    val boxColor = if (state.targetConfirmed) Color(0xFFFF9800) else Color(0xFFE53935)
    Canvas(modifier = modifier.fillMaxSize().testTag("aim_layer")) {
        if (!state.visible) return@Canvas
        val half = state.crosshairSizeDp * density / 2f
        val cx = state.crosshairXDp * density
        val cy = state.crosshairYDp * density
        val stroke = 1.5f * density
        drawLine(crosshairColor, Offset(cx - half, cy), Offset(cx + half, cy), strokeWidth = stroke)
        drawLine(crosshairColor, Offset(cx, cy - half), Offset(cx, cy + half), strokeWidth = stroke)

        val l = state.targetLeftDp
        val t = state.targetTopDp
        val r = state.targetRightDp
        val b = state.targetBottomDp
        if (l != null && t != null && r != null && b != null && r > l && b > t) {
            val topLeft = Offset(l * density, t * density)
            val rectSize = Size((r - l) * density, (b - t) * density)
            drawRect(
                color = boxColor.copy(alpha = 0.12f),
                topLeft = topLeft,
                size = rectSize
            )
            drawRect(
                color = boxColor,
                topLeft = topLeft,
                size = rectSize,
                style = Stroke(width = 2f * density)
            )
        }
    }
}

/** 选区层：半透明框选矩形。 */
@Composable
fun SelectionOverlayContent(
    state: SelectionOverlayUiState,
    modifier: Modifier = Modifier
) {
    val fillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
    val borderColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxSize().testTag("selection_layer")) {
        if (!state.visible) return@Canvas
        val l = minOf(state.leftDp, state.rightDp)
        val t = minOf(state.topDp, state.bottomDp)
        val r = maxOf(state.leftDp, state.rightDp)
        val b = maxOf(state.topDp, state.bottomDp)
        if (r <= l || b <= t) return@Canvas
        val topLeft = Offset(l * density, t * density)
        val size = Size((r - l) * density, (b - t) * density)
        drawRect(color = fillColor, topLeft = topLeft, size = size)
        drawRect(color = borderColor, topLeft = topLeft, size = size, style = Stroke(width = 2f * density))
    }
}
