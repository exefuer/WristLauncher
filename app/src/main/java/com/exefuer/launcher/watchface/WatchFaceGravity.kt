package com.exefuer.launcher.watchface

import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.standard.WatchmakerDefinitionParser
import java.io.File

/**
 * 判断一块表盘是不是「重力表盘」——即 watch.xml 里存在 `gyro` 非 0 的图层。
 *
 * 渲染层内部用同样的规则算 `hasGyroParallax`；这里在应用侧先判一次，用来决定要不要
 * 打开视差、要不要注册陀螺仪/加速度计，避免普通表盘白白占着传感器。
 */
object WatchFaceGravity {

    private val parser = WatchmakerDefinitionParser()

    /** 解析结果的缓存，key 里带文件修改时间，换表盘或重新安装后会重新解析。 */
    private val cache = HashMap<String, Boolean>()

    fun hasGyroParallax(descriptor: WatchFaceDescriptor): Boolean {
        if (!descriptor.isWatchmaker) return false
        val directory = descriptor.sourceDirPath ?: return false
        val file = File(directory, "watch.xml")
        if (!file.isFile) return false

        val key = "${file.absolutePath}:${file.lastModified()}"
        synchronized(cache) { cache[key] }?.let { return it }

        val result = runCatching {
            parser.parse(file).layers.any { layer ->
                val raw = layer.attributes["gyro"]?.trim()
                if (raw.isNullOrEmpty()) {
                    false
                } else {
                    raw.toFloatOrNull()?.let { it != 0f } ?: true
                }
            }
        }.getOrDefault(false)

        synchronized(cache) { cache[key] = result }
        return result
    }
}
