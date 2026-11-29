package com.exefuer.launcher.widgets

import android.content.Context

/**
 * 小组件的启用状态与顺序。
 *
 * 小组件列表现在有两类来源：**内置**（[WidgetRegistry.all]）与**第三方**（运行时发现，
 * id 形如 `ext:<包名>/<组件 id>`），所以所有接口都要求调用方传入当前"已知 id 列表"
 * [known]，由它决定默认值与合法性。
 *
 * 存储结构（SharedPreferences `widget_prefs`）：
 * - `enabled_ids`：当前启用的小组件 id，逗号分隔，**顺序即翻页顺序**；
 * - `known_ids`：上次保存时已知的全部 id，用来识别"新出现的组件"（新装的应用、新版本内置组件）。
 *
 * 合并规则：`known` 里出现了 `known_ids` 没有的 id → 追加到启用列表末尾（安装即出现）；
 * 用户主动关掉的组件在 `known_ids` 里，不会被重新加回来。
 */
object WidgetPreferences {

    private const val PREFS = "widget_prefs"
    private const val KEY_ENABLED = "enabled_ids"
    private const val KEY_KNOWN = "known_ids"

    /** 当前启用的小组件 id（已过滤掉不再存在的历史 id）。 */
    fun enabledIds(context: Context, known: List<String>): List<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = prefs.getString(KEY_ENABLED, null)
            ?.split(',')
            ?.map(String::trim)
            ?.filter { it.isNotEmpty() && it in known }
        val storedKnown = prefs.getString(KEY_KNOWN, null)
            ?.split(',')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            ?.toSet()
            ?: emptySet()

        // 首次安装（没有任何存储，或只落过一次空的 known）：一个都不启用。
        // 把当前 known 落盘，之后新装应用带来的组件才走"新 id 自动追加"规则。
        if (stored == null || storedKnown.isEmpty()) {
            save(context, emptyList(), known)
            return emptyList()
        }

        val merged = if (storedKnown.containsAll(known)) {
            stored
        } else {
            stored + known.filterNot { it in storedKnown || it in stored }
        }
        return merged.distinct()
    }

    /** 保存顺序（同时刷新 `known_ids`）。 */
    fun save(context: Context, ids: List<String>, known: List<String>) {
        val sanitized = ids.filter { it in known }.distinct()
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENABLED, sanitized.joinToString(","))
            .putString(KEY_KNOWN, known.joinToString(","))
            .apply()
    }

    /** 打开/关闭某个小组件，返回保存后的启用列表。 */
    fun setEnabled(
        context: Context,
        id: String,
        enabled: Boolean,
        known: List<String>,
    ): List<String> {
        val current = enabledIds(context, known)
        val next = if (enabled) {
            if (id in current) current else current + id
        } else {
            current.filterNot { it == id }
        }
        save(context, next, known)
        return next
    }

    /** 把某个小组件往后挪一位（`offset = -1` 即往前）。 */
    fun move(context: Context, id: String, offset: Int, known: List<String>): List<String> {
        val current = enabledIds(context, known).toMutableList()
        val from = current.indexOf(id)
        if (from < 0) return current
        val to = (from + offset).coerceIn(0, current.lastIndex)
        if (to == from) return current
        current.removeAt(from)
        current.add(to, id)
        save(context, current, known)
        return current
    }

    /** 恢复默认（全部启用、按当前已知顺序）。 */
    fun reset(context: Context, known: List<String>): List<String> {
        save(context, known, known)
        return known
    }
}
