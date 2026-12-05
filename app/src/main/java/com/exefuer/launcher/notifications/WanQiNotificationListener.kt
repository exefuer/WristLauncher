package com.exefuer.launcher.notifications

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log

/**
 * 通知监听服务：拿到系统通知后写进 [NotificationStore]。
 *
 * 通知访问权限不需要用户手动去设置里点：
 * 我们优先用 root / Shizuku 执行
 * `cmd notification allow_listener <包名>/<本类>` 自动授予（见 [NotificationAccess]）。
 */
class WanQiNotificationListener : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationAccess.markConnected(true)
        rebuildFromActive()
    }

    override fun onListenerDisconnected() {
        NotificationAccess.markConnected(false)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        NotificationStore.onPosted(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        sbn?.key?.let(NotificationStore::onRemoved)
    }

    companion object {
        /** 当前连接的服务实例；清空通知时用它调 cancelAllNotifications()。 */
        @Volatile
        var instance: WanQiNotificationListener? = null
            private set
    }

    private fun rebuildFromActive() {
        val active = runCatching { activeNotifications?.toList() }.getOrNull() ?: emptyList()
        NotificationStore.rebuild(active)
    }
}

/** 通知访问权限的检测与（自动）授予。 */
object NotificationAccess {

    private const val TAG = "WanQiNotify"
    private var connected = false

    fun markConnected(value: Boolean) {
        connected = value
    }

    fun listenerComponent(context: Context): ComponentName =
        ComponentName(context, WanQiNotificationListener::class.java)

    /** 系统里我们的监听服务是否在「已启用」列表里。 */
    fun hasListenerAccess(context: Context): Boolean {
        val component = listenerComponent(context)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ).orEmpty()
        return enabled.split(':').any { it.equals(component.flattenToString(), true) }
    }

    /** 服务是否已连上（更实时，但只在绑定期间为 true）。 */
    fun isConnected(): Boolean = connected

    /**
     * 自动授予通知访问权限：
     * 1. 先试 root（`su -c cmd notification allow_listener ...`）；
     * 2. 再试 Shizuku（如果装了 Shizuku 且已授权，用它的 shell 通道执行同一条命令）。
     * 失败返回 false，由界面引导用户去系统设置里手动开。
     */
    fun grantAutomatically(context: Context): Boolean {
        val component = listenerComponent(context).flattenToString()
        val command = "cmd notification allow_listener $component"

        // 1) root
        if (runSu(command)) {
            Log.i(TAG, "granted via root")
            return true
        }
        // 2) Shizuku（通过其 binder 执行 shell 命令；未安装/未授权会直接返回 false）
        if (ShizukuShell.run(command)) {
            Log.i(TAG, "granted via Shizuku")
            return true
        }
        return false
    }

    /** 打开系统的「通知使用权」页面，让用户手动开启。 */
    fun openListenerSettings(context: Context) {
        val intents = listOf(
            Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
    }

    /** 取消授权（调试用）。 */
    fun revoke(context: Context): Boolean {
        val component = listenerComponent(context).flattenToString()
        return runSu("cmd notification disallow_listener $component") ||
            ShizukuShell.run("cmd notification disallow_listener $component")
    }

    private fun runSu(command: String): Boolean = runCatching {
        val process = ProcessBuilder("su", "-c", command)
            .redirectErrorStream(true)
            .start()
        val finished = process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) {
            process.destroy()
            return@runCatching false
        }
        val output = process.inputStream.bufferedReader().readText()
        val ok = process.exitValue() == 0 && !output.contains("Exception", ignoreCase = true)
        if (!ok) Log.d(TAG, "su failed: $output")
        ok
    }.getOrDefault(false)

    /** 应用名（缓存不需要，量很小）。 */
    fun appLabel(packageName: String): String = runCatching {
        val pm = appContext?.packageManager ?: return@runCatching packageName
        val info = pm.getApplicationInfo(packageName, 0)
        pm.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)

    /** 由 Application 注入，避免在无 Context 的地方拿不到包名；仅用于取应用名。 */
    var appContext: Context? = null
        private set

    fun init(context: Context) {
        appContext = context.applicationContext
    }
}

/**
 * Shizuku 通道（可选）：用它的 binder 直接跑 shell 命令。
 *
 * 没装 Shizuku / 没授权时所有方法都安全失败，不影响 root 方案和手动授权。
 */
object ShizukuShell {

    fun run(command: String): Boolean = runCatching {
        val shizukuClass = Class.forName("rikka.shizuku.Shizuku")
        val ping = shizukuClass.getMethod("pingBinder").invoke(null) as Boolean
        if (!ping) return@runCatching false
        val newProcess = shizukuClass.getMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        )
        val process = newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
        val finished = process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)
        if (!finished) process.destroy()
        finished && process.exitValue() == 0
    }.getOrDefault(false)
}
