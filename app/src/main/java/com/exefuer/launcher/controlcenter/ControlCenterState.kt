package com.exefuer.launcher.controlcenter

import android.app.NotificationManager
import android.content.Context
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 控制中心的进程级状态。
 *
 * 之前每次下拉控制中心：
 * 1. 在**组合阶段**读 3 个系统状态（NotificationManager / AudioManager / BatteryManager 的
 *    `getIntProperty` 是 binder 调用）——下拉动画期间主线程被这些调用拖慢；
 * 2. 打开后每 1 秒把这 3 个值写回抽屉根部的 state，导致**整个 3×3 抽屉每秒重组一次**。
 *
 * 现在：
 * - 值缓存在这里，重新打开时直接用上一次的结果（不会出现"先显示 0% 再跳成 76%"）；
 * - 读取统一放到 [refresh] 的后台协程里，且只在**值真的变化**时才写 state；
 * - 每个磁贴自己读自己需要的字段，重组的粒度从"整个抽屉"缩到"单个磁贴"。
 */
object ControlCenterState {

    /** 30 秒内重复打开不重复读（系统状态变化本来就不会太快）。 */
    private const val FRESH_MS = 30_000L

    var dndOn by mutableStateOf(false)
        private set

    var silentOn by mutableStateOf(false)
        private set

    var batteryPercent by mutableIntStateOf(-1)
        private set

    private var loadedAt = 0L
    private var loading = false
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * 刷新一次系统状态（后台线程读，主线程只写 state）。
     *
     * @param force true = 忽略 30 秒的新鲜度判断（例如从系统设置返回后）
     */
    fun refresh(context: Context, force: Boolean = false) {
        val appContext = context.applicationContext
        if (!force && SystemClock.elapsedRealtime() - loadedAt < FRESH_MS) return
        if (loading) return
        loading = true
        scope.launch {
            try {
                val dnd = readDnd(appContext)
                val silent = readSilent(appContext)
                val battery = readBatteryPercent(appContext)
                // 只在变化时写，避免无谓重组
                if (dndOn != dnd) dndOn = dnd
                if (silentOn != silent) silentOn = silent
                if (batteryPercent != battery) batteryPercent = battery
                loadedAt = SystemClock.elapsedRealtime()
            } finally {
                loading = false
            }
        }
    }

    private fun readDnd(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
            manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        }.getOrDefault(false)
    }

    private fun readSilent(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return runCatching { audio.ringerMode != AudioManager.RINGER_MODE_NORMAL }.getOrDefault(false)
    }

    private fun readBatteryPercent(context: Context): Int {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return -1
        return runCatching {
            battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        }.getOrDefault(-1)
    }
}
