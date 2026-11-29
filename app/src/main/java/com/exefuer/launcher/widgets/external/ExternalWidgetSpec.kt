package com.exefuer.launcher.widgets.external

import android.content.Context
import com.exefuer.launcher.R
import com.exefuer.launcher.widgets.WatchWidget
import com.exefuer.launcher.widgets.WidgetChrome

/**
 * 把「第三方提供方声明的一个组件」适配成宿主页面可用的 [WatchWidget]。
 *
 * - id 使用 [ExternalWidgetBinding.key]（`ext:<包名>/<组件 id>`），和内置组件、其它应用不冲突；
 * - 图标：`emoji:💧` → 字符；`res:drawable/x` / `raw:x.svg` → 由 [WidgetArtworkLoader] 栅格化；
 *   都没有/加载失败 → 统一「外部组件」图标；
 * - 背景：描述里的默认背景写进 [WidgetChrome]，内容里的 `background` 会覆盖它；
 * - 内容区固定为 [ExternalWidgetBody]，内部负责绑定、刷新、交互、错误隔离与外观更新。
 */
fun ExternalWidgetBinding.toWatchWidget(context: Context): WatchWidget {
    val binding = this
    val iconSpec = binding.descriptor.icon
    val emoji = iconSpec
        ?.takeIf { it.startsWith("emoji:", ignoreCase = true) }
        ?.removePrefix("emoji:")
        ?.takeIf { it.isNotBlank() }
    val iconImage = if (emoji == null && !iconSpec.isNullOrBlank()) {
        WidgetArtworkLoader.icon(context, binding.packageName, iconSpec)
    } else {
        null
    }
    val chrome = WidgetChrome().apply {
        background = WidgetArtworkLoader.background(
            context,
            binding.packageName,
            binding.descriptor.background,
        )
        scrim = background.defaultScrim()
    }
    return WatchWidget(
        id = binding.key,
        title = binding.descriptor.title,
        iconRes = if (emoji == null && iconImage == null) R.drawable.ic_widget_extension else 0,
        iconEmoji = emoji,
        iconImage = iconImage,
        chrome = chrome,
        body = { ExternalWidgetBody(binding, chrome) },
    )
}

/** 自定义背景需要压暗的比例：图片最需要，渐变次之，纯色由提供方自己选深色即可。 */
internal fun com.exefuer.launcher.widgets.WidgetBackground?.defaultScrim(): Float = when (this) {
    is com.exefuer.launcher.widgets.WidgetBackground.Artwork -> 0.34f
    is com.exefuer.launcher.widgets.WidgetBackground.Gradient -> 0.12f
    else -> 0f
}
