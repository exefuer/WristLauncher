package com.exefuer.wearlauncher.widgetapi

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.exefuer.wearlauncher.widgetapi.IWatchWidgetService

/**
 * 第三方应用接入腕启小组件的唯一基类。
 *
 * 用法（完整示例见 `docs/widget-extension.md` 与 `:sample-widget`）：
 * ```kotlin
 * class MyWidgetService : WatchWidgetProvider() {
 *     override fun onInfo() = widgetInfo {
 *         widget(id = "water", title = "喝水", icon = "emoji:💧", refreshSeconds = 30)
 *     }
 *     override fun onContent(widgetId: String) = widgetContent {
 *         stat("1.2 L", "今日已喝")
 *         progress(0.6f)
 *         chips("add200" to "+200ml", "reset" to "重置")
 *     }
 *     override fun onEvent(widgetId: String, eventId: String): WidgetContent? =
 *         when (eventId) {
 *             "add200" -> { drank += 200; onContent(widgetId) }
 *             "reset" -> { drank = 0; onContent(widgetId) }
 *             else -> null
 *         }
 * }
 * ```
 * manifest：
 * ```xml
 * <service android:name=".MyWidgetService" android:exported="true"
 *          android:label="@string/provider_name">
 *     <intent-filter>
 *         <action android:name="com.exefuer.wearlauncher.widget.WIDGET_PROVIDER" />
 *     </intent-filter>
 *     <meta-data android:name="com.exefuer.wearlauncher.widget.API_VERSION" android:value="1" />
 * </service>
 * ```
 *
 * 线程模型：**所有回调都运行在 binder 线程池**（不是主线程）。实现里如果碰主线程资源
 * （如 UI、`SharedPreferences` 的大量读写、网络），请自行切线程；同样的 widgetId 可能被并发调用。
 */
abstract class WatchWidgetProvider : Service() {

    private val binder = object : IWatchWidgetService.Stub() {

        override fun getApiVersion(): Int = WidgetProtocol.API_VERSION

        override fun getInfo(): String = guarded("getInfo") {
            WidgetCodec.encodeInfo(onInfo())
        } ?: WidgetCodec.encodeInfo(WidgetProviderInfo())

        override fun getContent(widgetId: String): String = guarded("getContent($widgetId)") {
            WidgetCodec.encodeContent(onContent(widgetId))
        } ?: errorContent("onContent 抛出异常")

        override fun sendEvent(widgetId: String, eventId: String, argsJson: String): String {
            val encoded = guarded("sendEvent($widgetId,$eventId)") {
                onEvent(widgetId, eventId)?.let { WidgetCodec.encodeContent(it) }
            }
            // 返回空串 = 内容未变，宿主会保留当前内容
            return encoded ?: ""
        }
    }

    final override fun onBind(intent: Intent?): IBinder = binder

    /** 声明本应用提供的组件列表。每次发现都会调用，应保持轻量。 */
    abstract fun onInfo(): WidgetProviderInfo

    /** 返回指定组件的当前内容。 */
    abstract fun onContent(widgetId: String): WidgetContent

    /**
     * 处理交互事件，返回新内容；返回 null 表示「不变」。
     * [eventId] 来自内容里的 [WidgetAction.id]。
     */
    open fun onEvent(widgetId: String, eventId: String): WidgetContent? = null

    /**
     * 包一层 try/catch：提供方实现出错时不要让异常穿过 binder（会变成宿主侧的
     * `RemoteException` / 进程崩溃），而是降级成一条可读错误，宿主会显示错误卡片。
     */
    private inline fun guarded(tag: String, block: () -> String?): String? = try {
        block()
    } catch (error: Throwable) {
        Log.w(TAG, "$tag failed", error)
        null
    }

    private fun errorContent(message: String) = WidgetCodec.encodeContent(
        WidgetContent(error = "组件内部错误：$message"),
    )

    private companion object {
        const val TAG = "WatchWidgetProvider"
    }
}
