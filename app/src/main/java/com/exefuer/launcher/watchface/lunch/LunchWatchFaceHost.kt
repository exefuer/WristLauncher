package com.exefuer.launcher.watchface.lunch

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.flue.launcher.watchface.WatchFaceDescriptor
import kotlinx.coroutines.delay

/**
 * Lunch 表盘宿主：把第三方 APK 里的表盘 View 放进 Compose。
 *
 * 生命周期按 Lunch 的约定驱动（用反射调用插件的方法）：
 * - `updateTime()` 每秒一次，不可见时不推进（与我们的停帧策略一致）；
 * - `updateBattery(percent, status)` 每分钟一次；
 * - `onWatchfaceVisibilityChanged` / `onScreenStateChanged` 跟随页面可见性。
 */
@Composable
fun LunchWatchFaceHost(
    descriptor: WatchFaceDescriptor,
    isFaceVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val info = remember(descriptor.id) { LunchWatchFaceSupport.infoFor(context, descriptor.id) }
    if (info == null) return

    val controller = remember(descriptor.id) { LunchWatchFaceSupport.createFace(context, info) }
    if (controller == null) return

    AndroidView(
        factory = { controller.view },
        modifier = modifier.fillMaxSize(),
        update = { },
    )

    DisposableEffect(controller, isFaceVisible) {
        controller.onVisibilityChanged(isFaceVisible)
        controller.onScreenStateChanged(isFaceVisible)
        onDispose { controller.onVisibilityChanged(false) }
    }

    // 时间：每秒一次，不可见时停
    LaunchedEffect(controller, isFaceVisible) {
        if (!isFaceVisible) return@LaunchedEffect
        while (true) {
            controller.updateTime()
            delay(1_000L)
        }
    }

    // 电量：每分钟一次
    LaunchedEffect(controller, isFaceVisible) {
        if (!isFaceVisible) return@LaunchedEffect
        val battery = readBattery(context)
        controller.updateBattery(battery.first, battery.second)
        while (true) {
            delay(60_000L)
            val next = readBattery(context)
            controller.updateBattery(next.first, next.second)
        }
    }

    DisposableEffect(controller) {
        onDispose {
            controller.onVisibilityChanged(false)
            controller.detach()
        }
    }
}

private fun readBattery(context: Context): Pair<Int, Int> {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    val percent = runCatching {
        manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
    }.getOrDefault(0).coerceIn(0, 100)
    val status = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
    }.getOrDefault(BatteryManager.BATTERY_STATUS_UNKNOWN)
    return percent to status
}
