package com.exefuer.launcher.notifications

import android.app.PendingIntent
import android.content.Context
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.runtime.mutableStateListOf

/** 一条通知的精简视图模型（只保留通知中心要显示/要用的字段）。 */
data class NotificationEntry(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val isOngoing: Boolean,
    val pendingIntent: PendingIntent?,
)

/**
 * 通知中心的数据仓库。
 *
 * 数据来源只有一条：系统通过 [WanQiNotificationListener] 推给我们
 * （通知访问权限通过 root / Shizuku 执行 `cmd notification allow_listener` 自动授予）。
 * 进程被杀后重新绑定会自动补齐当前活动通知。
 */
object NotificationStore {

    private const val TAG = "WanQiNotify"

    /** Compose 侧直接观察这个列表。 */
    val entries = mutableStateListOf<NotificationEntry>()

    /** 通知访问权限是否已授予（读 enabled listener 列表）。 */
    fun hasAccess(context: Context): Boolean = NotificationAccess.hasListenerAccess(context)

    fun onPosted(sbn: StatusBarNotification) {
        val entry = sbn.toEntry()
        if (entry == null) {
            Log.d(TAG, "skip notification from ${sbn.packageName}")
            return
        }
        val index = entries.indexOfFirst { it.key == entry.key }
        if (index >= 0) entries[index] = entry else entries.add(0, entry)
        sort()
    }

    fun onRemoved(key: String) {
        entries.removeAll { it.key == key }
    }

    /** 标记单条通知为已读：立即从列表移除，并让系统撤掉这条通知（状态栏也消失）。 */
    fun markRead(key: String) {
        entries.removeAll { it.key == key }
        runCatching { WanQiNotificationListener.instance?.cancelNotification(key) }
    }

    /** 绑定后用当前活动通知重建列表。 */
    fun rebuild(list: List<StatusBarNotification>) {
        val mapped = list.mapNotNull { it.toEntry() }
        entries.clear()
        entries.addAll(mapped)
        sort()
    }

    fun clear() = entries.clear()

    private fun sort() {
        val sorted = entries.sortedByDescending { it.postedAt }
        entries.clear()
        entries.addAll(sorted)
    }

    private fun StatusBarNotification.toEntry(): NotificationEntry? {
        val extras = notification?.extras ?: return null
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return null
        return NotificationEntry(
            key = key ?: "$packageName:${postTime}",
            packageName = packageName,
            appLabel = NotificationAccess.appLabel(packageName),
            title = title,
            text = text,
            postedAt = postTime,
            isOngoing = (notification.flags and android.app.Notification.FLAG_ONGOING_EVENT) != 0,
            pendingIntent = notification.contentIntent,
        )
    }
}
