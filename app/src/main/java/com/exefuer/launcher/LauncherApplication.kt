package com.exefuer.launcher

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.exefuer.launcher.controlcenter.ControlCenterState
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.weather.WeatherApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 应用入口：启动时把天气仓库装好，并监听包变化（安装/卸载/更新）使应用列表缓存失效。
 *
 * 列表缓存失效是"打标记"，真正的重建发生在下一次进入应用列表时（IO 线程），
 * 所以这里不会有启动卡顿。
 */
class LauncherApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        runCatching { WeatherApi.init(this) }
        runCatching { registerPackageWatcher() }
        // 启动后就把应用列表 + 图标位图预热好（IO 线程，不抢主线程）：
        // 用户第一次打开应用列表时也是命内存，而不是在转场里现查 PackageManager。
        appScope.launch { runCatching { AppDirectory.load(this@LauncherApplication) } }
        // 控制中心的勿扰/静音/电量也在启动时读一次：首次下拉不会先显示 "--" 再跳数字
        runCatching { ControlCenterState.refresh(this) }
        // 通知中心：注入 context（取应用名）并尝试自动授予通知访问权限
        runCatching { com.exefuer.launcher.notifications.NotificationAccess.init(this) }
        appScope.launch {
            runCatching {
                if (!com.exefuer.launcher.notifications.NotificationAccess.hasListenerAccess(this@LauncherApplication)) {
                    com.exefuer.launcher.notifications.NotificationAccess.grantAutomatically(this@LauncherApplication)
                }
            }
        }
    }

    private fun registerPackageWatcher() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    AppDirectory.invalidate()
                }
            },
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }
}
