package com.exefuer.wearlauncher.widgetapi

import kotlin.collections.plusAssign

/**
 * 给提供方用的 Kotlin DSL：写组件不需要拼 JSON。
 *
 * ```kotlin
 * override fun onInfo() = widgetInfo {
 *     widget(id = "water", title = "喝水", icon = "emoji:💧", refreshSeconds = 30)
 * }
 *
 * override fun onContent(widgetId: String) = widgetContent {
 *     stat("1.2 L", "今日已喝")
 *     progress(0.6f, "目标 2 L")
 *     chips("add200" to "+200ml", "reset" to "重置", selectedId = "add200")
 *     rows("open" to "打开健康应用")
 * }
 * ```
 */

fun widgetInfo(block: WidgetInfoBuilder.() -> Unit): WidgetProviderInfo =
    WidgetInfoBuilder().apply(block).build()

class WidgetInfoBuilder internal constructor() {
    private val widgets = mutableListOf<WidgetDescriptor>()

    /**
     * @param icon 图标描述符：`emoji:💧` / `res:drawable/x` / `raw:x.svg`（见 [WidgetArtwork]）
     * @param background 默认背景描述符（内容里的 `background` 可覆盖），可省略
     */
    fun widget(
        id: String,
        title: String,
        icon: String? = null,
        refreshSeconds: Int = 60,
        background: String? = null,
    ) {
        widgets += WidgetDescriptor(
            id = id,
            title = title,
            icon = icon,
            refreshSeconds = refreshSeconds,
            background = background,
        )
    }

    internal fun build() = WidgetProviderInfo(widgets = widgets.toList())
}

fun widgetContent(block: WidgetContentBuilder.() -> Unit): WidgetContent =
    WidgetContentBuilder().apply(block).build()

class WidgetContentBuilder internal constructor() {
    var title: String? = null
    var accent: String? = null
    var error: String? = null

    private val blocks = mutableListOf<WidgetBlock>()
    private var background: String? = null
    private var contentColor: String? = null
    private var open: WidgetOpen? = null

    /**
     * 卡片背景描述符，见 [WidgetArtwork]：
     * `color:#1B2430`、`gradient:#1B2430,#2F6F8F,45`、`res:drawable/bg`、`raw:bg.svg`
     */
    fun background(spec: String) {
        background = spec
    }

    /**
     * 卡片文字颜色，例如浅色背景时用 `contentColor("#12232E")`。
     * 标题/正文/进度条/胶囊/分隔线会按它派生层级；设置后宿主不再压暗背景。
     */
    fun contentColor(color: String) {
        contentColor = color.trim()
    }

    /** 纯色背景。 */
    fun backgroundColor(color: String) {
        background = WidgetArtwork.color(color)
    }

    /** 渐变背景，[angle] 0 = 左→右，90 = 上→下。 */
    fun backgroundGradient(from: String, to: String, angle: Int = 90) {
        background = WidgetArtwork.gradient(from, to, angle)
    }

    /** 用提供方自己的 drawable（vector XML / shape / bitmap）做背景。 */
    fun backgroundDrawable(name: String) {
        background = WidgetArtwork.drawable(name)
    }

    /** 用提供方 `res/raw` 里的 SVG 做背景。 */
    fun backgroundSvg(resName: String) {
        background = WidgetArtwork.svg(resName)
    }

    fun stat(value: String, label: String? = null) {
        blocks += WidgetBlock.Stat(value = value, label = label)
    }

    fun text(value: String, muted: Boolean = false) {
        blocks += WidgetBlock.Text(value = value, muted = muted)
    }

    fun progress(value: Float, label: String? = null) {
        blocks += WidgetBlock.Progress(value = value.coerceIn(0f, 1f), label = label)
    }

    /** [items] 形如 `"id" to "文字"`。 */
    fun chips(vararg items: Pair<String, String>, selectedId: String? = null) {
        blocks += WidgetBlock.Chips(
            items = items.map { WidgetAction(id = it.first, label = it.second) },
            selectedId = selectedId,
        )
    }

    /** [items] 形如 `"id" to "文字"`。 */
    fun rows(vararg items: Pair<String, String>) {
        blocks += WidgetBlock.Rows(items = items.map {
            WidgetAction(
                id = it.first,
                label = it.second
            )
        })
    }

    /** 带行尾文字的条目，例如 `row("open", "打开设置", "›")`。 */
    fun row(id: String, label: String, trailing: String? = null) {
        val existing = blocks.lastOrNull()
        val action = WidgetAction(id = id, label = label, trailing = trailing)
        if (existing is WidgetBlock.Rows) {
            blocks[blocks.lastIndex] = WidgetBlock.Rows(existing.items + action)
        } else {
            blocks += WidgetBlock.Rows(listOf(action))
        }
    }

    fun divider() {
        blocks += WidgetBlock.Divider
    }

    /**
     * 音乐播放器模板。
     *
     * @param actions 播放器按钮（如上一首/播放/下一首），形式 `"id" to "⏯"`
     */
    fun media(
        title: String,
        subtitle: String? = null,
        artwork: String? = null,
        playing: Boolean = false,
        progress: Float? = null,
        vararg actions: Pair<String, String>,
    ) {
        blocks += WidgetBlock.Media(
            title = title,
            subtitle = subtitle,
            artwork = artwork,
            playing = playing,
            progress = progress?.coerceIn(0f, 1f),
            actions = actions.map { WidgetAction(id = it.first, label = it.second) },
        )
    }

    /** 四宫格模板：最多 4 个快捷操作，形式 `"id" to "文字"`。 */
    fun grid(vararg items: Pair<String, String>) {
        blocks += WidgetBlock.Grid(
            items = items.take(4).map { WidgetAction(id = it.first, label = it.second) },
        )
    }

    /** 事件处理完后打开某个界面。 */
    fun open(
        component: String,
        action: String? = null,
        data: String? = null,
        vararg extras: Pair<String, String>,
    ) {
        open = WidgetOpen(
            component = component,
            action = action,
            data = data,
            extras = extras.toMap(),
        )
    }

    /** 显式标记错误态（等价于 `error = "..."`）。 */
    fun fail(message: String) {
        error = message
    }

    internal fun build() = WidgetContent(
        title = title,
        accent = accent,
        background = background,
        contentColor = contentColor,
        blocks = blocks.toList(),
        open = open,
        error = error,
    )
}
