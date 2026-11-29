package com.exefuer.launcher.widgets

/**
 * 内置小组件注册表。
 *
 * 内置组件已经全部移除：小组件页只展示第三方应用通过
 * `com.exefuer.wearlauncher:widget-api` 协议提供的组件（运行时发现）。
 * 保留这个空注册表是因为：
 * 1. 页面仍按「注册表 + 发现结果」合并，以后要加内置组件只需在这里加一行；
 * 2. 偏好处理的 known 列表来源保持不变。
 */
object WidgetRegistry {

    val all: List<WatchWidget> = emptyList()

    fun byId(id: String): WatchWidget? = all.firstOrNull { it.id == id }
}
