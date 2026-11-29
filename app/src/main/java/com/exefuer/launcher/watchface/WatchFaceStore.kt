package com.exefuer.launcher.watchface

import android.content.Context
import android.net.Uri
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.WatchFaceType
import com.flue.launcher.watchface.standard.WatchmakerWatchFaceStorage

/**
 * 表盘清单与当前选择的持久化。
 *
 * 已安装的第三方表盘来自 [WatchmakerWatchFaceStorage]（`.watch` 包解压到
 * `files/watchmaker_faces/<id>/`）；没有安装任何表盘时退回内置数字表盘。
 */
object WatchFaceStore {

    const val BUILTIN_DIGITAL_ID = "builtin_digital"

    private const val PREFS = "watch_face_prefs"
    private const val KEY_SELECTED = "selected_watch_face_id"

    /** 内置表盘：数字大时钟 + 日期 + 电量。 */
    fun builtInDigital(): WatchFaceDescriptor = WatchFaceDescriptor(
        id = BUILTIN_DIGITAL_ID,
        type = WatchFaceType.BUILTIN,
        displayName = "内置数字表盘",
        summary = "时间 · 日期 · 电量",
    )

    /** 扫描已安装的 Watchmaker 表盘（IO 操作，请在后台线程调用）。 */
    fun installed(context: Context): List<WatchFaceDescriptor> {
        val watchmaker = runCatching { WatchmakerWatchFaceStorage.scan(context) }.getOrDefault(emptyList())
        // Lunch 表盘是独立 APK，扫描失败不影响其它表盘
        val lunch = runCatching {
            com.exefuer.launcher.watchface.lunch.LunchWatchFaceSupport.scan(context)
        }.getOrDefault(emptyList())
        val vela = runCatching {
            com.exefuer.launcher.watchface.vela.VelaFaceStore.scan(context)
        }.getOrDefault(emptyList())
        return watchmaker + lunch + vela
    }

    /** 当前选中的表盘 id；未选择时是内置表盘。 */
    fun selectedId(context: Context): String =
        prefs(context).getString(KEY_SELECTED, BUILTIN_DIGITAL_ID) ?: BUILTIN_DIGITAL_ID

    fun select(context: Context, id: String) {
        prefs(context).edit().putString(KEY_SELECTED, id).apply()
    }

    /** 按 id 找表盘：先找内置，再找已安装列表。 */
    fun resolve(
        context: Context,
        id: String,
        installed: List<WatchFaceDescriptor>,
    ): WatchFaceDescriptor =
        installed.firstOrNull { it.id == id }
            ?: builtInDigital()

    /** 导入一个 `.watch` 包（SAF Uri），返回安装后的描述符。 */
    fun import(context: Context, uri: Uri): Result<WatchFaceDescriptor> =
        runCatching { WatchmakerWatchFaceStorage.importArchive(context, uri) }

    /** 导入一个磁盘上的 `.watch` 文件（自带文件选择器用），返回安装后的描述符。 */
    fun import(context: Context, file: java.io.File): Result<WatchFaceDescriptor> =
        runCatching {
            // 小米 Vela 的 .bin 走另一条解析路径
            if (file.name.endsWith(".bin", ignoreCase = true) &&
                com.exefuer.launcher.watchface.vela.VelaBinReader.isVelaBin(file)
            ) {
                com.exefuer.launcher.watchface.vela.VelaFaceStore.import(context, file)
                    ?: error("无法解析 Vela 表盘")
            } else {
                WatchmakerWatchFaceStorage.importArchiveFile(context, file)
            }
        }

    /** 删除一块表盘，若删的是当前选中项则回退到内置表盘。 */
    fun delete(context: Context, descriptor: WatchFaceDescriptor): Boolean {
        // Lunch 表盘是独立 APK：这里不能删，交给系统卸载
        if (descriptor.isLunch) return false
        if (descriptor.isVela) {
            val removed = com.exefuer.launcher.watchface.vela.VelaFaceStore.delete(context, descriptor)
            if (removed && selectedId(context) == descriptor.id) select(context, BUILTIN_DIGITAL_ID)
            return removed
        }
        val removed = WatchmakerWatchFaceStorage.delete(context, descriptor)
        if (removed && selectedId(context) == descriptor.id) {
            select(context, BUILTIN_DIGITAL_ID)
        }
        return removed
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
