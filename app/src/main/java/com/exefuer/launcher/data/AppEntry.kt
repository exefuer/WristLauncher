package com.exefuer.launcher.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

data class AppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    /** 具体入口 Activity；为 null 时按包名找默认启动入口。 */
    val activityClass: String? = null,
    val iconDrawable: Drawable? = null,
)

/**
 * 获取所有有启动入口的应用 / Activity。
 *
 * 按「Activity」而不是「包」来列，这样一个包里可以出现多个图标（例如腕启自己的
 * 「表盘商店」）；桌面本身（MainActivity）不列进来。
 */
fun loadLaunchableApps(context: Context): List<AppEntry> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0)
    }

    return resolveInfos
        .mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            // 自己是桌面，不把自己的主界面列进应用列表
            if (activity.packageName == context.packageName &&
                activity.name.endsWith(".MainActivity")
            ) {
                return@mapNotNull null
            }
            val appInfo: ApplicationInfo = activity.applicationInfo ?: return@mapNotNull null
            AppEntry(
                packageName = activity.packageName,
                label = activity.loadLabel(pm).toString(),
                isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                activityClass = activity.name,
                iconDrawable = activity.loadIcon(pm),
            )
        }
        .distinctBy { it.orderKey() }
        .sortedWith(appOrderComparator(AppOrderStore.load(context)))
}

/** 用户手动排过序的项按保存顺序靠前，其余按名称排序。 */
internal fun appOrderComparator(order: List<String>): Comparator<AppEntry> {
    val rank = order.withIndex().associate { (index, key) -> key to index }
    return compareBy<AppEntry>(
        { rank[it.orderKey()] ?: Int.MAX_VALUE },
        { it.label.lowercase() },
    )
}
