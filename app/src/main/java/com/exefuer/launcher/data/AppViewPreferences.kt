package com.exefuer.launcher.data

import android.content.Context

/** 应用列表的三种视图。 */
enum class AppListViewStyle(val label: String) {
    /** 经典蜂窝：图标 + 名称，鱼眼缩放 */
    HONEYCOMB("蜂窝"),

    /** 纯图标蜂窝：只有图标，一行 3/4 交替，边缘自动缩小 */
    ICON_GRID("图标"),

    /** 线性列表 */
    LIST("列表"),
}

/** 应用列表样式偏好（默认蜂窝）。 */
object AppViewPreferences {

    private const val PREFS = "app_view_prefs"
    private const val KEY_STYLE = "style"

    fun load(context: Context): AppListViewStyle {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, null)
        return AppListViewStyle.entries.firstOrNull { it.name == raw } ?: AppListViewStyle.HONEYCOMB
    }

    fun save(context: Context, style: AppListViewStyle) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, style.name)
            .apply()
    }

    /** 在「线性列表」与「纯图标蜂窝」之间直接切换（应用列表底部的胶囊按钮用）。 */
    fun switchListGrid(context: Context, current: AppListViewStyle): AppListViewStyle {
        val next = if (current == AppListViewStyle.LIST) AppListViewStyle.ICON_GRID else AppListViewStyle.LIST
        save(context, next)
        return next
    }

    /** 在三种视图之间循环：蜂窝 → 图标 → 列表 → 蜂窝。 */
    fun toggle(context: Context, current: AppListViewStyle): AppListViewStyle {
        val entries = AppListViewStyle.entries
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        save(context, next)
        return next
    }
}
