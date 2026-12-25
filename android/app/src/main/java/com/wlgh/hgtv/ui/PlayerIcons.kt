package com.wlgh.hgtv.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 轻量矢量播放控制图标：不依赖 material-icons-extended，零包体膨胀，风格统一。
 */
@Composable
fun PlayPauseIcon(
    isPlaying: Boolean,
    tint: Color,
    size: Dp = 22.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        if (isPlaying) {
            val barW = w * 0.24f
            val barH = h * 0.68f
            val top = (h - barH) / 2f
            val r = CornerRadius(barW * 0.35f, barW * 0.35f)
            drawRoundRect(tint, Offset(w * 0.2f, top), Size(barW, barH), r)
            drawRoundRect(tint, Offset(w * 0.56f, top), Size(barW, barH), r)
        } else {
            val path = Path().apply {
                moveTo(w * 0.26f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.5f)
                lineTo(w * 0.26f, h * 0.84f)
                close()
            }
            drawPath(path, tint)
        }
    }
}

@Composable
fun SkipEpisodeIcon(
    next: Boolean,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val barW = w * 0.12f
        val barH = h * 0.58f
        val top = (h - barH) / 2f
        val r = CornerRadius(barW / 2f, barW / 2f)
        if (next) {
            val tri = Path().apply {
                moveTo(w * 0.22f, h * 0.21f)
                lineTo(w * 0.66f, h * 0.5f)
                lineTo(w * 0.22f, h * 0.79f)
                close()
            }
            drawPath(tri, tint)
            drawRoundRect(tint, Offset(w * 0.72f, top), Size(barW, barH), r)
        } else {
            drawRoundRect(tint, Offset(w * 0.16f, top), Size(barW, barH), r)
            val tri = Path().apply {
                moveTo(w * 0.78f, h * 0.21f)
                lineTo(w * 0.34f, h * 0.5f)
                lineTo(w * 0.78f, h * 0.79f)
                close()
            }
            drawPath(tri, tint)
        }
    }
}

@Composable
fun FullscreenIcon(
    isFullscreen: Boolean,
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path()
        if (!isFullscreen) {
            // 四个向外张开的角
            path.moveTo(w * 0.18f, h * 0.38f); path.lineTo(w * 0.18f, h * 0.18f); path.lineTo(w * 0.38f, h * 0.18f)
            path.moveTo(w * 0.62f, h * 0.18f); path.lineTo(w * 0.82f, h * 0.18f); path.lineTo(w * 0.82f, h * 0.38f)
            path.moveTo(w * 0.18f, h * 0.62f); path.lineTo(w * 0.18f, h * 0.82f); path.lineTo(w * 0.38f, h * 0.82f)
            path.moveTo(w * 0.62f, h * 0.82f); path.lineTo(w * 0.82f, h * 0.82f); path.lineTo(w * 0.82f, h * 0.62f)
        } else {
            // 四个向内收拢的角
            path.moveTo(w * 0.38f, h * 0.18f); path.lineTo(w * 0.38f, h * 0.38f); path.lineTo(w * 0.18f, h * 0.38f)
            path.moveTo(w * 0.62f, h * 0.18f); path.lineTo(w * 0.62f, h * 0.38f); path.lineTo(w * 0.82f, h * 0.38f)
            path.moveTo(w * 0.18f, h * 0.62f); path.lineTo(w * 0.38f, h * 0.62f); path.lineTo(w * 0.38f, h * 0.82f)
            path.moveTo(w * 0.82f, h * 0.62f); path.lineTo(w * 0.62f, h * 0.62f); path.lineTo(w * 0.62f, h * 0.82f)
        }
        drawPath(path, tint, style = stroke)
    }
}

@Composable
fun LockScreenIcon(
    locked: Boolean,
    tint: Color,
    size: Dp = 19.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.1f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // 锁体
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.2f, h * 0.46f),
            size = Size(w * 0.6f, h * 0.4f),
            cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
            style = stroke
        )
        // 锁梁
        val shackle = Path().apply {
            moveTo(w * 0.32f, h * 0.46f)
            lineTo(w * 0.32f, h * 0.3f)
            cubicTo(w * 0.32f, h * 0.14f, w * 0.68f, h * 0.14f, w * 0.68f, h * 0.3f)
            if (locked) {
                lineTo(w * 0.68f, h * 0.46f)
            }
        }
        drawPath(shackle, tint, style = stroke)
        // 锁孔点
        drawCircle(tint, radius = w * 0.06f, center = Offset(w * 0.5f, h * 0.66f))
    }
}

@Composable
fun BackChevronIcon(
    tint: Color,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.64f, h * 0.2f)
            lineTo(w * 0.32f, h * 0.5f)
            lineTo(w * 0.64f, h * 0.8f)
        }
        drawPath(
            path,
            tint,
            style = Stroke(width = w * 0.12f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun EpisodesGridIcon(
    tint: Color,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cell = w * 0.3f
        val r = CornerRadius(w * 0.08f, w * 0.08f)
        val stroke = Stroke(width = w * 0.09f)
        drawRoundRect(tint, Offset(w * 0.14f, h * 0.14f), Size(cell, cell), r, style = stroke)
        drawRoundRect(tint, Offset(w * 0.56f, h * 0.14f), Size(cell, cell), r, style = stroke)
        drawRoundRect(tint, Offset(w * 0.14f, h * 0.56f), Size(cell, cell), r, style = stroke)
        drawRoundRect(tint, Offset(w * 0.56f, h * 0.56f), Size(cell, cell), r, style = stroke)
    }
}

@Composable
fun AspectRatioIcon(
    filled: Boolean,
    tint: Color,
    size: Dp = 19.dp,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = w * 0.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            tint,
            Offset(w * 0.12f, h * 0.22f),
            Size(w * 0.76f, h * 0.56f),
            CornerRadius(w * 0.1f, w * 0.1f),
            style = stroke
        )
        if (filled) {
            drawRoundRect(
                tint.copy(alpha = 0.45f),
                Offset(w * 0.24f, h * 0.34f),
                Size(w * 0.52f, h * 0.32f),
                CornerRadius(w * 0.04f, w * 0.04f)
            )
        } else {
            val inner = Path().apply {
                moveTo(w * 0.28f, h * 0.5f); lineTo(w * 0.28f, h * 0.36f); pathLine(w * 0.42f, h * 0.36f)
                moveTo(w * 0.72f, h * 0.5f); lineTo(w * 0.72f, h * 0.64f); pathLine(w * 0.58f, h * 0.64f)
            }
            drawPath(inner, tint, style = stroke)
        }
    }
}

private fun Path.pathLine(x: Float, y: Float) {
    lineTo(x, y)
}
