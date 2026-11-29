package com.flue.launcher.ui.anim

import android.graphics.Bitmap

internal const val LEGACY_BACKDROP_BLUR_DOWNSAMPLE_DIVISOR = 12
internal const val LEGACY_BACKDROP_BLUR_PASSES = 3
internal const val LEGACY_BACKDROP_BLUR_RADIUS = 6

/**
 * 供表盘渲染器使用的稳定背衬模糊（降采样 + 多次盒式模糊）。
 * 返回的 Bitmap 归调用方所有，[source] 不会被修改。
 */
internal fun createLegacyPrebuiltBlur(
    source: Bitmap,
    radius: Int = LEGACY_BACKDROP_BLUR_RADIUS,
): Bitmap = createStrongBlur(source, radius)

private fun createStrongBlur(
    source: Bitmap,
    radius: Int = LEGACY_BACKDROP_BLUR_RADIUS,
): Bitmap {
    val effectiveRadius = radius.coerceIn(1, 32)
    val smallWidth = (source.width / LEGACY_BACKDROP_BLUR_DOWNSAMPLE_DIVISOR).coerceAtLeast(28)
    val smallHeight = (source.height / LEGACY_BACKDROP_BLUR_DOWNSAMPLE_DIVISOR).coerceAtLeast(28)
    val small = Bitmap.createScaledBitmap(source, smallWidth, smallHeight, true)
    val pixels = IntArray(smallWidth * smallHeight)
    val scratch = IntArray(pixels.size)
    small.getPixels(pixels, 0, smallWidth, 0, 0, smallWidth, smallHeight)
    repeat(LEGACY_BACKDROP_BLUR_PASSES) {
        boxBlurHorizontal(pixels, scratch, smallWidth, smallHeight, radius = effectiveRadius)
        boxBlurVertical(scratch, pixels, smallWidth, smallHeight, radius = effectiveRadius)
    }
    small.setPixels(pixels, 0, smallWidth, 0, 0, smallWidth, smallHeight)
    val enlarged = Bitmap.createScaledBitmap(small, source.width, source.height, true)
    if (small !== enlarged && !small.isRecycled) small.recycle()
    return enlarged
}

private fun boxBlurHorizontal(
    input: IntArray,
    output: IntArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val diameter = radius * 2 + 1
    for (y in 0 until height) {
        val row = y * width
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = input[row + offset.coerceIn(0, width - 1)]
            red += color shr 16 and 0xFF
            green += color shr 8 and 0xFF
            blue += color and 0xFF
        }
        for (x in 0 until width) {
            output[row + x] =
                android.graphics.Color.rgb(red / diameter, green / diameter, blue / diameter)
            val outgoing = input[row + (x - radius).coerceIn(0, width - 1)]
            val incoming = input[row + (x + radius + 1).coerceIn(0, width - 1)]
            red += (incoming shr 16 and 0xFF) - (outgoing shr 16 and 0xFF)
            green += (incoming shr 8 and 0xFF) - (outgoing shr 8 and 0xFF)
            blue += (incoming and 0xFF) - (outgoing and 0xFF)
        }
    }
}

private fun boxBlurVertical(
    input: IntArray,
    output: IntArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val diameter = radius * 2 + 1
    for (x in 0 until width) {
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = input[offset.coerceIn(0, height - 1) * width + x]
            red += color shr 16 and 0xFF
            green += color shr 8 and 0xFF
            blue += color and 0xFF
        }
        for (y in 0 until height) {
            output[y * width + x] =
                android.graphics.Color.rgb(red / diameter, green / diameter, blue / diameter)
            val outgoing = input[(y - radius).coerceIn(0, height - 1) * width + x]
            val incoming = input[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            red += (incoming shr 16 and 0xFF) - (outgoing shr 16 and 0xFF)
            green += (incoming shr 8 and 0xFF) - (outgoing shr 8 and 0xFF)
            blue += (incoming and 0xFF) - (outgoing and 0xFF)
        }
    }
}
