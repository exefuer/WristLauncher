package com.exefuer.launcher.widgets

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/**
 * 一个小组件的静态描述。
 *
 * 约定：
 * - [id] 是持久化主键，一旦发布就不要再改（用户的小组件顺序/开关都按它存）；
 *   第三方组件用 `ext:<包名>/<组件 id>`；
 * - [body] 只负责卡片**内容区**，卡片的形状、底色、标题栏、翻页由宿主
 *   （见 `WidgetPage` / `WidgetCard`）统一提供，所以每个小组件不用重复画壳；
 * - 卡片是**固定尺寸**的（见 `WidgetPage` 的 `CardHeight`），内容超出会被裁切，
 *   内容块的高度预算见 `docs/widget-extension.md`。
 *
 * 第三方应用如何接入见 `docs/widget-extension.md`。
 */
class WatchWidget(
    val id: String,
    val title: String,
    @DrawableRes val iconRes: Int = 0,
    /** 第三方组件的字符图标（如 emoji）；非空时优先于 [iconRes]。 */
    val iconEmoji: String? = null,
    /** 第三方组件提供的图标（`res:` / `raw:*.svg` 已栅格化）；非空时优先于 [iconEmoji]、[iconRes]。 */
    val iconImage: ImageBitmap? = null,
    /** 第三方组件的自定义背景状态；为空时跟随表盘配色。 */
    val chrome: WidgetChrome? = null,
    /** 卡片内容区，可用高度约 100dp（固定卡片高度减去标题栏与内边距）。 */
    val body: @Composable () -> Unit,
)
