package com.exefuer.launcher.data

import android.content.Context

/** 应用项的唯一 key：同一个包里可能有多个入口（例如「表盘商店」「设置」）。 */
fun AppEntry.orderKey(): String = "$packageName/${activityClass.orEmpty()}"

/**
 * 应用列表的手动排序。
 *
 * 长按应用项进入「移动」模式后，用户点目标位置把这一项挪过去；顺序存在
 * SharedPreferences 里，[loadLaunchableApps] 读取时按这个顺序排在前面，未登记的
 * 项再按名称排序。
 */
object AppOrderStore {

    private const val PREFS = "app_order_prefs"
    private const val KEY_ORDER = "order"

    fun load(context: Context): List<String> =
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ORDER, null)
            ?.split('\n')
            ?.filter(String::isNotBlank)
            ?: emptyList()

    fun save(context: Context, keys: List<String>) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORDER, keys.joinToString("\n"))
            .apply()
    }
}
