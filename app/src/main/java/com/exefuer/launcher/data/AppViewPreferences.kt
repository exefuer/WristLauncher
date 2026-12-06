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
     * 系统桌面：交给小米手表自带的「全部应用」界面
     * （`com.xiaomi.miwear.home` 的 `AllAppsLauncherActivity`）。
     * 只有小米 Watch 5 / eSIM 这类机型上才有这个入口，其它设备不显示。
     */
    SYSTEM_DRAWER("系统桌面"),

    /**
     * NeoWearLauncher（`com.hyperwear.launcher`）的应用抽屉：
     * 装了它就多一个选项，选中后打开应用列表会直接拉起对方的抽屉界面。
     */
    HYPERWEAR("NeoWearLauncher"),
}

/** 应用列表样式偏好（默认蜂窝）。 */
object AppViewPreferences {

    private const val PREFS = "app_view_prefs"
    private const val KEY_STYLE = "style"

    /** 小米手表系统桌面的包名 */
    const val MIWEAR_HOME_PACKAGE = "com.xiaomi.miwear.home"

    /** NeoWearLauncher（HyperWear）包名 */
    const val HYPERWEAR_PACKAGE = "com.hyperwear.launcher"

    /** 系统「全部应用」界面的 Activity（截图中看到的那个） */
    private const val MIWEAR_ALL_APPS_ACTIVITY = "com.xiaomi.miwear.home.launcher.AllAppsLauncherActivity"

    /**
     * 设备上是否有系统桌面入口。小米 Watch 5 / eSIM 版带
     * `com.xiaomi.miwear.home`，其它机型没有，所以直接以「能不能解析到这个界面」为准。
     */
    fun isSystemDrawerAvailable(context: Context): Boolean = resolveSystemDrawerIntent(context) != null

    /** 系统桌面「全部应用」的 Intent：优先显式组件，其次 ALL_APPS，最后启动入口。 */
    fun resolveSystemDrawerIntent(context: Context): Intent? {
        val pm = context.applicationContext.packageManager

        val explicit = Intent().apply {
            setClassName(MIWEAR_HOME_PACKAGE, MIWEAR_ALL_APPS_ACTIVITY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (runCatching { pm.resolveActivity(explicit, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull() != null) {
            return explicit
        }

        val allApps = Intent(Intent.ACTION_ALL_APPS)
            .setPackage(MIWEAR_HOME_PACKAGE)
            .addCategory(Intent.CATEGORY_DEFAULT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { pm.resolveActivity(allApps, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull() != null) {
            return allApps
        }

        return pm.getLaunchIntentForPackage(MIWEAR_HOME_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** NeoWearLauncher 的应用抽屉：优先 ACTION_ALL_APPS，其次它的启动入口。 */
    fun resolveHyperwearDrawer(context: Context): Intent? {
        val pm = context.applicationContext.packageManager
        if (runCatching { pm.getPackageInfo(HYPERWEAR_PACKAGE, 0) }.isFailure) return null

        val allApps = Intent(Intent.ACTION_ALL_APPS)
            .setPackage(HYPERWEAR_PACKAGE)
            .addCategory(Intent.CATEGORY_DEFAULT)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { pm.resolveActivity(allApps, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull() != null) {
            return allApps
        }
        return pm.getLaunchIntentForPackage(HYPERWEAR_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun isHyperwearAvailable(context: Context): Boolean = resolveHyperwearDrawer(context) != null

    /** 当前可用的样式（没有系统桌面入口时不含「系统桌面」）。 */
    fun availableStyles(context: Context): List<AppListViewStyle> {
        val systemDrawer = isSystemDrawerAvailable(context)
        val hyperwear = isHyperwearAvailable(context)
        return AppListViewStyle.entries.filter { style ->
            when (style) {
                AppListViewStyle.SYSTEM_DRAWER -> systemDrawer
                AppListViewStyle.HYPERWEAR -> hyperwear
                else -> true
            }
        }
    }

    fun load(context: Context): AppListViewStyle {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, null)
        val stored = AppListViewStyle.entries.firstOrNull { it.name == raw }
        // 存过「系统桌面」但换到没有它的设备：回落到蜂窝
        if (stored == AppListViewStyle.SYSTEM_DRAWER && !isSystemDrawerAvailable(context)) {
            save(context, AppListViewStyle.HONEYCOMB)
            return AppListViewStyle.HONEYCOMB
        }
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

    /** 在可用视图之间循环：蜂窝 → 图标 → 列表 →（有系统桌面时）系统桌面 → 蜂窝。 */
    fun toggle(context: Context, current: AppListViewStyle): AppListViewStyle {
        val styles = availableStyles(context)
        val index = styles.indexOf(current)
        val next = styles[(if (index < 0) 0 else index + 1) % styles.size]
        save(context, next)
        return next
    }
}
