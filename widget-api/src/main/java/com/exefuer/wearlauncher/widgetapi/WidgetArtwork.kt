package com.exefuer.wearlauncher.widgetapi

/**
 * 图标 / 背景的**资源描述符**语法（统一用字符串，便于跨版本演进）。
 *
 * 图标（[WidgetDescriptor.icon]、`widget(...)` 的 `icon`）：
 * ```
 * "emoji:💧"                  # 任意字符/emoji，宿主用文本渲染
 * "res:drawable/ic_water"     # 提供方自己的 drawable（vector XML / shape / bitmap 都行）
 * "raw:icon_water.svg"        # 提供方 res/raw 里的 SVG，宿主内置解析器转成位图
 * ```
 * 背景（[WidgetContent.background]、`widgetContent { background(...) }`）：
 * ```
 * "color:#1B2430"                 # 纯色
 * "gradient:#1B2430,#2F6F8F,45"   # 线性渐变：起色,止色[,角度(0-360)]
 * "res:drawable/bg_water"         # 提供方 drawable（含 XML shape/gradient/vector、位图）
 * "raw:bg_water.svg"              # 提供方 res/raw 里的 SVG
 * ```
 *
 * 约定与限制：
 * - `res:` / `raw:` 只允许引用**提供方自己包内**的资源，宿主只按该包解析；
 * - 宿主会按目标尺寸栅格化（图标 96px、背景 480px 级别），并做失败降级；
 * - SVG 只支持常用绘图子集（`path / circle / rect / line / polygon`，`M L H V C S Q T A Z`，
 *   纯色 fill/stroke），不支持渐变、滤镜、遮罩、文本、`use`；
 * - 解析失败时：图标回退到内置「外部组件」图标，背景回退到表盘配色，不报错、不白屏。
 */
object WidgetArtwork {

    fun emoji(text: String): String = "emoji:$text"

    fun drawable(name: String): String = "res:drawable/$name"

    fun svg(resName: String): String = "raw:$resName"

    fun color(argbOrRgb: String): String = "color:${argbOrRgb.trim()}"

    /**
     * @param angleDegrees 0 = 从左到右，90 = 从上到下
     */
    fun gradient(from: String, to: String, angleDegrees: Int = 90): String =
        "gradient:${from.trim()},${to.trim()},${angleDegrees.coerceIn(0, 360)}"
}
