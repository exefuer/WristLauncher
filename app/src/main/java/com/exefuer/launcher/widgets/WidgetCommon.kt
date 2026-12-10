package com.exefuer.launcher.widgets

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.size
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.withTimeoutOrNull

/** 页面底色：在表盘主色上压一层近黑，保证卡片浮得起来又不跳出整体色调。 */
fun widgetPageBackground(container: Color): Color =
    blendOver(container.copy(alpha = 0.22f), Color(0xFF0A0A0C))

/** 把 [foreground] 按自身 alpha 叠到 [background] 上。 */
fun blendOver(foreground: Color, background: Color): Color {
    val a = foreground.alpha
    return Color(
        red = foreground.red * a + background.red * (1 - a),
        green = foreground.green * a + background.green * (1 - a),
        blue = foreground.blue * a + background.blue * (1 - a),
        alpha = 1f,
    )
}



/**
 * 长按检测：在 Initial 阶段旁听、不消费事件，所以卡片内按钮和翻页都照常工作。
 * 按下后等 `longPressTimeout`：超时＝长按；期间抬手或移动超过 touch slop 就放弃。
 */
internal fun WidgetPageLongPressModifier(onLongPress: () -> Unit): Modifier = Modifier.pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop
    val timeout = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val released = withTimeoutOrNull(timeout) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                if (!change.pressed) return@withTimeoutOrNull true
                if ((change.position - down.position).getDistance() > touchSlop) return@withTimeoutOrNull true
            }
            @Suppress("UNREACHABLE_CODE")
            true
        }
        if (released == null) onLongPress()
    }
}



/** 卡片标题栏图标：第三方可以用 emoji、自己提供的图标（已栅格化）或矢量资源。 */
@Composable
internal fun WidgetIcon(widget: WatchWidget, tint: Color, sizeDp: Int) {
    val image = widget.iconImage
    val emoji = widget.iconEmoji
    when {
        image != null -> Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.size(sizeDp.dp),
            contentScale = ContentScale.Fit,
        )

        emoji != null -> Text(
            text = emoji,
            fontSize = (sizeDp * 0.92f).sp,
            color = tint,
        )

        widget.iconRes != 0 -> Icon(
            painter = painterResource(widget.iconRes),
            contentDescription = null,
            modifier = Modifier.size(sizeDp.dp),
            tint = tint,
        )
    }
}



/**
 * 卡片背景修饰符：纯色 / 渐变 / 图片三种，图片按等比裁切铺满并叠 [scrim]。
 */
internal fun Modifier.widgetBackground(
    background: WidgetBackground?,
    fallback: Color,
    scrim: Float,
): Modifier {
    if (background == null) return background(fallback)
    return drawBehind {
        when (background) {
            is WidgetBackground.Solid -> drawRect(background.color)

            is WidgetBackground.Gradient -> {
                val rad = Math.toRadians(background.angleDegrees.toDouble())
                val dx = kotlin.math.cos(rad).toFloat()
                val dy = kotlin.math.sin(rad).toFloat()
                val half = kotlin.math.hypot(size.width.toDouble(), size.height.toDouble()).toFloat() / 2f
                val center = center
                drawRect(
                    brush = Brush.linearGradient(
                        colors = background.colors,
                        start = Offset(center.x - dx * half, center.y - dy * half),
                        end = Offset(center.x + dx * half, center.y + dy * half),
                    ),
                )
                if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
            }

            is WidgetBackground.Artwork -> {
                val image = background.image
                val scale = maxOf(
                    size.width / image.width.toFloat(),
                    size.height / image.height.toFloat(),
                )
                val drawWidth = image.width * scale
                val drawHeight = image.height * scale
                drawImage(
                    image = image,
                    dstOffset = IntOffset(
                        ((size.width - drawWidth) / 2f).toInt(),
                        ((size.height - drawHeight) / 2f).toInt(),
                    ),
                    dstSize = IntSize(drawWidth.toInt(), drawHeight.toInt()),
                    alpha = 1f,
                )
                if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
            }
        }
    }
}


