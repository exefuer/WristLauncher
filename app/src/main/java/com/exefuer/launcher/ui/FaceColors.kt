package com.exefuer.launcher.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color

/** 从表盘预览图取出来的两个颜色。 */
data class FaceColors(
    /** 列表项/胶囊的底色，暗且低饱和，保证白字可读。 */
    val container: Color,
    /** 强调色，用于选中项、状态开启的按钮。 */
    val accent: Color,
)

/** 取不到颜色时的默认值（沿用原来的 #2F3036）。 */
val DefaultFaceColors = FaceColors(
    container = Color(0xFF2F3036),
    accent = Color(0xFF4C8DFF),
)

/**
 * 从表盘预览图里取主色。
 *
 * 做法：把图缩到 12×12，逐像素转 HSV，丢掉透明和太暗/太灰的像素，按色相每 30° 分一桶、
 * 用饱和度加权投票，取票数最高的色相；再用固定饱和度/明度生成两个颜色：
 * 暗色容器（列表底色）和亮色强调色。没有图或整张图都没颜色时返回 null。
 */
fun dominantFaceColors(bitmap: Bitmap?): FaceColors? {
    if (bitmap == null) return null

    val sample = 12
    val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, sample, sample, true) }
        .getOrNull() ?: return null

    val buckets = FloatArray(12)
    val hsv = FloatArray(3)
    for (y in 0 until sample) {
        for (x in 0 until sample) {
            val pixel = scaled.getPixel(x, y)
            if ((pixel ushr 24) and 0xFF < 160) continue
            android.graphics.Color.RGBToHSV(
                (pixel shr 16) and 0xFF,
                (pixel shr 8) and 0xFF,
                pixel and 0xFF,
                hsv,
            )
            if (hsv[1] < 0.22f || hsv[2] < 0.12f) continue
            val bucket = ((hsv[0] / 30f).toInt().coerceIn(0, 11))
            buckets[bucket] += hsv[1]
        }
    }

    val best = buckets.indices.maxByOrNull { buckets[it] } ?: return null
    if (buckets[best] <= 0f) return null

    val hue = best * 30f + 15f
    val container = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.42f, 0.27f))
    val accent = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.62f, 0.82f))
    return FaceColors(container = Color(container), accent = Color(accent))
}
