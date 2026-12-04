package com.flue.launcher.watchface

/**
 * 表盘来源类型。
 *
 * 说明：本文件是从 Flue 启动器移植 Watchmaker 表盘宿主时保留的最小描述模型，
 * 去掉了依赖宿主资源的「内置表盘描述表」，仅保留渲染器需要的字段。
 */
enum class WatchFaceType {
    BUILTIN,
    JBWATCH,

    /** Native Watchmaker 1.0/Studio 2.0 archive. */
    WATCHMAKER,

    /** Lunch 生态的表盘：第三方 APK，实现 com.dudu.wearlauncher.model.WatchFace。 */
    LUNCH,


}

/** 一块表盘的元数据。 */
data class WatchFaceDescriptor(
    val id: String,
    val type: WatchFaceType,
    val displayName: String,
    val summary: String = "",
    val previewFilePath: String? = null,
    val versionCode: Long = 0,
    val author: String? = null,
    val sourceDirPath: String? = null,
    val supportsSettings: Boolean = false,
    /** 加入时间（毫秒）：用来按「从老到新」排序。 */
    val addedAt: Long = 0L,
) {
    val isBuiltin: Boolean get() = type == WatchFaceType.BUILTIN
    val isJbWatch: Boolean get() = type == WatchFaceType.JBWATCH
    val isWatchmaker: Boolean get() = type == WatchFaceType.WATCHMAKER
    val isLunch: Boolean get() = type == WatchFaceType.LUNCH
    val stableKey: String get() = id
}
