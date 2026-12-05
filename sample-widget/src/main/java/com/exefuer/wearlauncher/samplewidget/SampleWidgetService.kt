package com.exefuer.wearlauncher.samplewidget

import android.provider.Settings
import com.exefuer.wearlauncher.widgetapi.WatchWidgetProvider
import com.exefuer.wearlauncher.widgetapi.WidgetContent
import com.exefuer.wearlauncher.widgetapi.WidgetProviderInfo
import com.exefuer.wearlauncher.widgetapi.widgetContent
import com.exefuer.wearlauncher.widgetapi.widgetInfo

/**
 * 演示用的小组件提供方：一个 Service 同时提供两个组件。
 *
 * - `water`：喝水记录，chip 点击 +200/+500/重置，宿主立刻回读新内容；
 * - `device`：设备信息，行点击后打开系统设置（通过 [WidgetContent.open] 让宿主去启动）。
 *
 * 状态放在 Service 内存里（进程被回收即归零）。真实应用可以落到 SharedPreferences/数据库，
 * 但**注意回调运行在 binder 线程**，需要自己保证线程安全。
 */
class SampleWidgetService : WatchWidgetProvider() {

    private var waterMl = 900

    override fun onInfo(): WidgetProviderInfo = widgetInfo {
        // 图标可以给 emoji，也可以用提供方自己的资源：res:drawable/... 或 raw:xxx.svg
        widget(id = "water", title = "喝水", icon = "raw:icon_drop.svg", refreshSeconds = 30)
        widget(id = "device", title = "设备", icon = "emoji:⌚", refreshSeconds = 60)
        // 演示浅色背景 + 深色文字
        widget(id = "paper", title = "浅色", icon = "emoji:🎨", refreshSeconds = 60)
        // 模板演示：音乐播放器 / 四宫格
        widget(id = "music", title = "音乐", icon = "emoji:🎧", refreshSeconds = 30)
        widget(id = "grid", title = "快捷", icon = "emoji:▦", refreshSeconds = 60)
    }

    override fun onContent(widgetId: String): WidgetContent = when (widgetId) {
        WIDGET_WATER -> waterContent()
        WIDGET_DEVICE -> deviceContent()
        WIDGET_PAPER -> paperContent()
        WIDGET_MUSIC -> musicContent()
        WIDGET_GRID -> gridContent()
        else -> widgetContent { fail("未知组件：$widgetId") }
    }

    override fun onEvent(widgetId: String, eventId: String): WidgetContent? {
        if (widgetId == WIDGET_PAPER && eventId == "refresh") return paperContent()
        if (widgetId != WIDGET_WATER) return null
        when (eventId) {
            "add200" -> waterMl = (waterMl + 200).coerceAtMost(GOAL_ML)
            "add500" -> waterMl = (waterMl + 500).coerceAtMost(GOAL_ML)
            "reset" -> waterMl = 0
            else -> return null
        }
        return waterContent()
    }

    private fun waterContent(): WidgetContent = widgetContent {
        // Android XML shape 渐变背景（宿主会栅格化并按卡片裁切）
        backgroundDrawable("bg_hydrate")
        stat("$waterMl ml", "今日已喝")
        progress(waterMl.toFloat() / GOAL_ML)
        text(if (waterMl >= GOAL_ML) "目标达成 🎉" else "距离目标还差 ${GOAL_ML - waterMl} ml", muted = true)
        chips("add200" to "+200", "add500" to "+500", "reset" to "重置")
    }

    private fun deviceContent(): WidgetContent = widgetContent {
        // res/raw 里的 SVG 背景（宿主内置解析器）
        backgroundSvg("bg_device")
        stat("手表", "当前设备")
        text("通过腕启小组件协议接入", muted = true)
        row(id = "open_settings", label = "打开系统设置", trailing = "›")
        // 事件处理完成后，宿主会启动这个目标；行点击也复用同一个 open。
        open(component = "", action = Settings.ACTION_SETTINGS)
    }

    /** 浅色背景 + 深色文字：验证 contentColor 与「不再压暗背景」的配合。 */
    private fun paperContent(): WidgetContent = widgetContent {
        backgroundGradient("#F3F6F9", "#D9E4EC", angle = 90)
        contentColor("#12232E")
        stat("24°", "室内温度")
        text("浅色背景 + 深色文字", muted = true)
        chips("refresh" to "刷新")
    }

    /** 音乐播放器模板：封面 + 标题/副标题 + 进度 + 三个操作按钮。 */
    private fun musicContent(): WidgetContent = widgetContent {
        media(
            title = "晴天",
            subtitle = "周杰伦 · 3:29",
            artwork = null,
            playing = true,
            progress = 0.42f,
            *arrayOf("prev" to "⏮", "toggle" to "⏸", "next" to "⏭"),
        )
    }

    /** 四宫格模板：2×2 快捷入口。 */
    private fun gridContent(): WidgetContent = widgetContent {
        stat("快捷", "四宫格")
        grid(
            "home" to "回家",
            "work" to "公司",
            "alarm" to "闹钟",
            "timer" to "计时",
        )
    }

    private companion object {
        const val WIDGET_WATER = "water"
        const val WIDGET_DEVICE = "device"
        const val WIDGET_PAPER = "paper"
        const val WIDGET_MUSIC = "music"
        const val WIDGET_GRID = "grid"
        const val GOAL_ML = 2000
    }
}
