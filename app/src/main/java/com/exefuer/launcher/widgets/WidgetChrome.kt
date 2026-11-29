package com.exefuer.launcher.widgets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 卡片可能的自定义背景。内置组件不用它（走表盘配色），第三方组件可以覆盖。
 */
sealed interface WidgetBackground {

    data class Solid(val color: Color) : WidgetBackground

    data class Gradient(val colors: List<Color>, val angleDegrees: Float) : WidgetBackground

    /** 已栅格化的图片/矢量（`res:drawable/...` 或 `raw:xxx.svg`）。 */
    data class Artwork(val image: ImageBitmap) : WidgetBackground
}

/**
 * 一张卡片的可变外观。
 *
 * 卡片外壳（[WidgetCard]）负责绘制，内容区（第三方组件）在拿到新内容后写入；
 * 这样"背景"可以随内容变化（例如天气变化时换配色），又不需要把状态提到页面层。
 */
class WidgetChrome {

    var background by mutableStateOf<WidgetBackground?>(null)

    /** 图片/渐变背景上额外压一层暗色蒙版的比例（0f = 不压），保证白字可读。 */
    var scrim by mutableStateOf(0f)

    /**
     * 卡片文字基色。null = 白色系（腕启默认）。
     * 第三方给了浅色背景时会把这里设成深色，此时 [scrim] 也会被置 0（对比度由提供方负责）。
     */
    var contentColor by mutableStateOf<Color?>(null)
}
