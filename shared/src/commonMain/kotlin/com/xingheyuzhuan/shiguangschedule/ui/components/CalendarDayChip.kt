package com.xingheyuzhuan.shiguangschedule.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock

private val currentDayOfMonth: Int
    get() = Clock.System.now()
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .day

/** 归一笔画。 */
private sealed interface DigitStroke {
    data class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : DigitStroke
    data class Cubic(
        val x1: Float, val y1: Float,
        val cx1: Float, val cy1: Float,
        val cx2: Float, val cy2: Float,
        val x2: Float, val y2: Float,
    ) : DigitStroke
    data class Oval(val cx: Float, val cy: Float, val rx: Float, val ry: Float) : DigitStroke
}

private fun l(x1: Float, y1: Float, x2: Float, y2: Float) = DigitStroke.Line(x1, y1, x2, y2)
private fun c(
    x1: Float, y1: Float,
    cx1: Float, cy1: Float,
    cx2: Float, cy2: Float,
    x2: Float, y2: Float,
) = DigitStroke.Cubic(x1, y1, cx1, cy1, cx2, cy2, x2, y2)

/** 0~9 的字形。 */
private val DIGIT_GLYPHS: Map<Int, List<DigitStroke>> = mapOf(
    0 to listOf(DigitStroke.Oval(0.50f, 0.50f, 0.40f, 0.46f)),
    1 to listOf(
        l(0.30f, 0.20f, 0.52f, 0.05f),
        l(0.52f, 0.05f, 0.52f, 0.95f),
        l(0.28f, 0.95f, 0.76f, 0.95f),
    ),
    2 to listOf(
        c(0.10f, 0.28f, 0.10f, 0.02f, 0.90f, 0.02f, 0.90f, 0.28f),
        c(0.90f, 0.28f, 0.90f, 0.55f, 0.10f, 0.62f, 0.10f, 0.95f),
        l(0.10f, 0.95f, 0.90f, 0.95f),
    ),
    3 to listOf(
        c(0.14f, 0.20f, 0.22f, 0.03f, 0.78f, 0.03f, 0.84f, 0.26f),
        c(0.84f, 0.26f, 0.92f, 0.50f, 0.42f, 0.50f, 0.42f, 0.50f),
        c(0.42f, 0.50f, 0.92f, 0.50f, 0.92f, 0.74f, 0.84f, 0.82f),
        c(0.84f, 0.82f, 0.78f, 0.96f, 0.22f, 0.96f, 0.14f, 0.82f),
    ),
    4 to listOf(
        l(0.70f, 0.95f, 0.70f, 0.05f),
        l(0.70f, 0.05f, 0.08f, 0.62f),
        l(0.08f, 0.62f, 0.92f, 0.62f),
    ),
    5 to listOf(
        l(0.86f, 0.05f, 0.16f, 0.05f),
        l(0.16f, 0.05f, 0.13f, 0.46f),
        c(0.13f, 0.46f, 0.55f, 0.38f, 0.88f, 0.60f, 0.80f, 0.78f),
        c(0.80f, 0.78f, 0.72f, 0.96f, 0.16f, 0.96f, 0.13f, 0.80f),
    ),
    6 to listOf(
        c(0.78f, 0.12f, 0.32f, 0.04f, 0.10f, 0.40f, 0.10f, 0.62f),
        c(0.10f, 0.62f, 0.10f, 0.90f, 0.90f, 0.90f, 0.90f, 0.62f),
        c(0.90f, 0.62f, 0.90f, 0.42f, 0.10f, 0.44f, 0.10f, 0.62f),
    ),
    7 to listOf(
        l(0.08f, 0.05f, 0.92f, 0.05f),
        l(0.92f, 0.05f, 0.32f, 0.95f),
    ),
    8 to listOf(
        DigitStroke.Oval(0.50f, 0.26f, 0.32f, 0.22f),
        DigitStroke.Oval(0.50f, 0.74f, 0.38f, 0.22f),
    ),
    9 to listOf(
        c(0.22f, 0.88f, 0.68f, 0.96f, 0.90f, 0.60f, 0.90f, 0.38f),
        c(0.90f, 0.38f, 0.90f, 0.10f, 0.10f, 0.10f, 0.10f, 0.38f),
        c(0.10f, 0.38f, 0.10f, 0.58f, 0.90f, 0.56f, 0.90f, 0.38f),
    ),
)

private fun DrawScope.drawDigit(
    digit: Int,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    strokeWidth: Float,
    color: Color,
) {
    val px = { x: Float -> left + x * width }
    val py = { y: Float -> top + y * height }
    val style = Stroke(
        width = strokeWidth,
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )
    for (stroke in DIGIT_GLYPHS[digit].orEmpty()) {
        val path = Path()
        when (stroke) {
            is DigitStroke.Line -> {
                path.moveTo(px(stroke.x1), py(stroke.y1))
                path.lineTo(px(stroke.x2), py(stroke.y2))
            }
            is DigitStroke.Cubic -> {
                path.moveTo(px(stroke.x1), py(stroke.y1))
                path.cubicTo(
                    px(stroke.cx1), py(stroke.cy1),
                    px(stroke.cx2), py(stroke.cy2),
                    px(stroke.x2), py(stroke.y2),
                )
            }
            is DigitStroke.Oval -> {
                path.addOval(
                    Rect(
                        left = px(stroke.cx - stroke.rx),
                        top = py(stroke.cy - stroke.ry),
                        right = px(stroke.cx + stroke.rx),
                        bottom = py(stroke.cy + stroke.ry),
                    )
                )
            }
        }
        drawPath(path = path, color = color, style = style)
    }
}

/**
 * 日历日期徽标。
 *
 * @param modifier 外部修饰符，需通过它指定尺寸。
 * @param day 日期「几号」，默认取当天。
 */
@Composable
fun CalendarDayChip(
    modifier: Modifier = Modifier,
    day: Int = currentDayOfMonth,
) {
    require(day in 1..31)
    val tint = LocalContentColor.current
    val calendarPath = remember {
        Path().apply {
            moveTo(200f, 880f)
            quadraticTo(167f, 880f, 143.5f, 856.5f)
            quadraticTo(120f, 833f, 120f, 800f)
            lineTo(120f, 240f)
            quadraticTo(120f, 207f, 143.5f, 183.5f)
            quadraticTo(167f, 160f, 200f, 160f)
            lineTo(240f, 160f)
            lineTo(240f, 80f)
            lineTo(320f, 80f)
            lineTo(320f, 160f)
            lineTo(640f, 160f)
            lineTo(640f, 80f)
            lineTo(720f, 80f)
            lineTo(720f, 160f)
            lineTo(760f, 160f)
            quadraticTo(793f, 160f, 816.5f, 183.5f)
            quadraticTo(840f, 207f, 840f, 240f)
            lineTo(840f, 800f)
            quadraticTo(840f, 833f, 816.5f, 856.5f)
            quadraticTo(793f, 880f, 760f, 880f)
            close()
            moveTo(200f, 800f)
            lineTo(760f, 800f)
            lineTo(760f, 400f)
            lineTo(200f, 400f)
            close()
            moveTo(200f, 320f)
            lineTo(760f, 320f)
            lineTo(760f, 240f)
            lineTo(200f, 240f)
            close()
        }
    }

    Canvas(modifier = modifier) {
        val s = this.size.minDimension / 960f
        scale(s, pivot = Offset.Zero) {
            drawPath(path = calendarPath, color = tint)

            val cellWidth = 220f
            val gap = 40f
            val digitHeight = 320f
            val count = if (day < 10) 1 else 2
            val totalWidth = count * cellWidth + (count - 1) * gap
            val startX = 480f - totalWidth / 2f
            val top = 600f - digitHeight / 2f
            val strokeWidth = 56f

            day.toString().forEachIndexed { index, ch ->
                drawDigit(
                    digit = ch - '0',
                    left = startX + index * (cellWidth + gap),
                    top = top,
                    width = cellWidth,
                    height = digitHeight,
                    strokeWidth = strokeWidth,
                    color = tint,
                )
            }
        }
    }
}

@Preview
@Composable
private fun CalendarDayChipPreview() {
    MaterialTheme {
        Surface {
            Row(modifier = Modifier.padding(16.dp)) {
                CalendarDayChip(modifier = Modifier.size(24.dp), day = 9)
                Spacer(modifier = Modifier.size(16.dp))
                CalendarDayChip(modifier = Modifier.size(24.dp), day = 18)
                Spacer(modifier = Modifier.size(16.dp))
                CalendarDayChip(modifier = Modifier.size(24.dp), day = 31)
            }
        }
    }
}
