package com.exefuer.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/** 应用列表的视图。 */
enum class AppListViewStyle(val label: String) {
    /** 经典蜂窝：图标 + 名称，鱼眼缩放 */
    HONEYCOMB("蜂窝"),

    /** 纯图标蜂窝：只有图标，一行 3/4 交替，边缘自动缩小 */
    ICON_GRID("图标"),

    /** 线性列表 */
    LIST("列表"),

    /**
     * 交给第三方启动器（HyperWear）的应用抽屉：选中后打开对方的应用抽屉界面。
     * 只有在设备上装了 [AppViewPreferences.HYPERWEAR_PACKAGE] 时才会出现在切换列表里。
     */
    HYPERWEAR("应用抽屉"),
}

/** 应用列表样式偏好（默认蜂窝）。 */
object AppViewPreferences {

    private const val PREFS = "app_view_prefs"
    private const val KEY_STYLE = "style"

    /** 提供「应用抽屉」的第三方启动器。 */
    const val HYPERWEAR_PACKAGE = "com.hyperwear.launcher"

    /** 设备上是否装了 HyperWear（决定「应用抽屉」这一项要不要出现）。 */
    fun isHyperwearAvailable(context: Context): Boolean {
        val pm = context.applicationContext.packageManager
        if (runCatching { pm.getPackageInfo(HYPERWEAR_PACKAGE, 0) }.isFailure) return false
        // 优先找标准「全部应用」入口，其次退回启动入口
        return resolveHyperwearDrawer(context) != null ||
            pm.getLaunchIntentForPackage(HYPERWEAR_PACKAGE) != null
    }

    /** HyperWear 的应用抽屉 Intent：优先 `ACTION_ALL_APPS`，否则用它的启动入口。 */
    fun resolveHyperwearDrawer(context: Context): Intent? {
        val pm = context.applicationContext.packageManager
        val allApps = Intent(Intent.ACTION_ALL_APPS)
            .setPackage(HYPERWEAR_PACKAGE)
            .addCategory(Intent.CATEGORY_DEFAULT)
        if (runCatching { pm.resolveActivity(allApps, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull() != null) {
            return allApps.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return pm.getLaunchIntentForPackage(HYPERWEAR_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** 当前可用的样式列表（没装 HyperWear 时不包含「应用抽屉」）。 */
    fun availableStyles(context: Context): List<AppListViewStyle> {
        val hyperwear = isHyperwearAvailable(context)
        return AppListViewStyle.entries.filter { it != AppListViewStyle.HYPERWEAR || hyperwear }
    }

    fun load(context: Context): AppListViewStyle {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, null)
        val stored = AppListViewStyle.entries.firstOrNull { it.name == raw }
        // 存过「应用抽屉」但对方被卸载了：回到蜂窝，避免卡在一个空页面
        if (stored == AppListViewStyle.HYPERWEAR && !isHyperwearAvailable(context)) {
            save(context, AppListViewStyle.HONEYCOMB)
            return AppListViewStyle.HONEYCOMB
        }
        return stored ?: AppListViewStyle.HONEYCOMB
    }

    fun save(context: Context, style: AppListViewStyle) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STYLE, style.name)
            .apply()
    }

    /** 在「线性列表」与「纯图标蜂窝」之间直接切换（应用列表底部的 EdgeButton 用）。 */
    fun switchListGrid(context: Context, current: AppListViewStyle): AppListViewStyle {
        val next = if (current == AppListViewStyle.LIST) AppListViewStyle.ICON_GRID else AppListViewStyle.LIST
        save(context, next)
        return next
    }

    /** 在可用视图之间循环：蜂窝 → 图标 → 列表 →（装了 HyperWear 时）应用抽屉 → 蜂窝。 */
    fun toggle(context: Context, current: AppListViewStyle): AppListViewStyle {
        val styles = availableStyles(context)
        val index = styles.indexOf(current)
        val next = styles[(if (index < 0) 0 else index + 1) % styles.size]
        save(context, next)
        return next
    }
}
