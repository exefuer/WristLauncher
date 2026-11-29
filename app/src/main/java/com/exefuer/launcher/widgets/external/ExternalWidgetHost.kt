package com.exefuer.launcher.widgets.external

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import android.util.Log
import com.exefuer.wearlauncher.widgetapi.IWatchWidgetService
import com.exefuer.wearlauncher.widgetapi.WidgetCodec
import com.exefuer.wearlauncher.widgetapi.WidgetContent
import com.exefuer.wearlauncher.widgetapi.WidgetDescriptor
import com.exefuer.wearlauncher.widgetapi.WidgetProtocol
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 一个「别人应用提供的小组件」实例。
 *
 * @property packageName 提供方包名
 * @property providerLabel 提供方显示名（应用名或 meta-data），用于管理面板
 * @property descriptor 提供方声明的组件描述
 */
data class ExternalWidgetBinding(
    val packageName: String,
    val providerLabel: String,
    val descriptor: WidgetDescriptor,
) {
    /** 持久化主键：`ext:<包名>/<组件 id>`。 */
    val key: String get() = "ext:$packageName/${descriptor.id}"

    /** 刷新间隔，clamp 到宿主允许区间。 */
    val refreshSeconds: Int
        get() = descriptor.refreshSeconds.coerceIn(
            WidgetProtocol.MIN_REFRESH_SECONDS,
            WidgetProtocol.MAX_REFRESH_SECONDS,
        )
}

/**
 * 宿主侧的第三方组件客户端：发现 → 绑定 → 取内容 / 发事件 → 解绑。
 *
 * 设计取舍：
 * - **每次调用都绑定一次、用完就解绑**。小组件页是低频界面，绑定开销（<10ms）远小于常驻
 *   连接带来的进程保活成本；也避免提供方进程被杀后我们持有死 binder。
 * - 所有 binder 调用都带 3 秒超时：提供方卡死/崩溃不会拖住宿主 UI。
 * - 所有方法都是 `suspend` 且内部切到 IO，调用方（Compose）负责协程作用域。
 */
object ExternalWidgetHost {

    private const val TAG = "ExternalWidgetHost"
    private const val BIND_TIMEOUT_MS = 3_000L

    /**
     * 扫描所有声明了 WIDGET_PROVIDER 的应用，返回它们提供的组件。
     *
     * 单个提供方失败（未响应、抛异常、协议不符）只跳过它自己，不影响其它组件。
     */
    suspend fun discover(context: Context): List<ExternalWidgetBinding> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val packageManager = appContext.packageManager
        val query = Intent(WidgetProtocol.ACTION_WIDGET_PROVIDER)
        val services = runCatching {
            packageManager.queryIntentServices(query, PackageManager.GET_META_DATA)
        }.getOrNull().orEmpty()

        val found = mutableListOf<ExternalWidgetBinding>()
        val seen = mutableSetOf<String>()
        services.forEach { resolved ->
            val serviceInfo = resolved.serviceInfo ?: return@forEach
            val packageName = serviceInfo.packageName
            // 同一应用多个 Service 时，只要有一个能响应即可；这里按"应用"去重发现
            if (!seen.add(packageName)) return@forEach

            val apiVersion = serviceInfo.metaData?.getInt(WidgetProtocol.META_API_VERSION, 0) ?: 0
            if (apiVersion > WidgetProtocol.API_VERSION) {
                Log.w(TAG, "$packageName 声明的 API $apiVersion 高于宿主 ${WidgetProtocol.API_VERSION}，跳过")
                return@forEach
            }

            val label = serviceInfo.metaData?.getString(WidgetProtocol.META_DISPLAY_NAME)
                ?: runCatching {
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(packageName, 0),
                    ).toString()
                }.getOrDefault(packageName)

            val infoJson = call(appContext, packageName) { it.info } ?: return@forEach
            val info = WidgetCodec.decodeInfo(infoJson)
            if (info.apiVersion > WidgetProtocol.API_VERSION) {
                Log.w(TAG, "$packageName 内容 API ${info.apiVersion} 过新，跳过")
                return@forEach
            }
            info.widgets.forEach { descriptor ->
                found += ExternalWidgetBinding(
                    packageName = packageName,
                    providerLabel = label,
                    descriptor = descriptor,
                )
            }
        }
        Log.i(TAG, "discover: ${found.size} widgets from ${found.map { it.packageName }.distinct().size} providers")
        found
    }

    /** 取一次内容；失败返回 null（调用方展示"不可用"）。 */
    suspend fun loadContent(
        context: Context,
        binding: ExternalWidgetBinding,
    ): WidgetContent? = withContext(Dispatchers.IO) {
        val json = call(context.applicationContext, binding.packageName) { service ->
            service.getContent(binding.descriptor.id)
        } ?: return@withContext null
        runCatching { WidgetCodec.decodeContent(json) }.getOrNull()
    }

    /**
     * 发一次交互事件，返回新内容；提供方返回空串表示"不变"，此时返回 null。
     */
    suspend fun sendEvent(
        context: Context,
        binding: ExternalWidgetBinding,
        eventId: String,
    ): WidgetContent? = withContext(Dispatchers.IO) {
        val json = call(context.applicationContext, binding.packageName) { service ->
            service.sendEvent(binding.descriptor.id, eventId, "{}")
        }
        if (json.isNullOrBlank()) return@withContext null
        runCatching { WidgetCodec.decodeContent(json) }.getOrNull()
    }

    /**
     * 绑定 → 执行 [block] → 解绑。超时/绑定失败/远端异常都返回 null。
     */
    private suspend fun <T> call(
        context: Context,
        packageName: String,
        block: (IWatchWidgetService) -> T,
    ): T? = withTimeoutOrNull(BIND_TIMEOUT_MS) {
        suspendCancellableCoroutine { continuation ->
            val intent = Intent(WidgetProtocol.ACTION_WIDGET_PROVIDER).setPackage(packageName)
            var bound = false
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                    val service = binder?.let(IWatchWidgetService.Stub::asInterface)
                    val result = if (service == null) {
                        null
                    } else {
                        runCatching { block(service) }
                            .onFailure { Log.w(TAG, "$packageName 调用失败", it) }
                            .getOrNull()
                    }
                    runCatching { if (bound) context.unbindService(this) }
                    if (continuation.isActive) continuation.resume(result)
                }

                override fun onServiceDisconnected(name: ComponentName?) = Unit
                override fun onBindingDied(name: ComponentName?) = Unit
            }
            bound = runCatching {
                context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)

            if (!bound) {
                if (continuation.isActive) continuation.resume(null)
                return@suspendCancellableCoroutine
            }
            continuation.invokeOnCancellation {
                runCatching { context.unbindService(connection) }
            }
        }
    }
}

/**
 * 内容内存缓存：重新进入小组件页时先显示上次内容，避免一进来就白卡片。
 * 只保留最近 32 条，够用且不会无界增长。
 */
object ExternalWidgetCache {

    private const val MAX_ENTRIES = 32
    private val entries = LinkedHashMap<String, WidgetContent>(MAX_ENTRIES, 0.75f, true)

    @Synchronized
    fun get(key: String): WidgetContent? = entries[key]

    @Synchronized
    fun put(key: String, content: WidgetContent) {
        entries[key] = content
        while (entries.size > MAX_ENTRIES) {
            val oldest = entries.keys.firstOrNull() ?: break
            entries.remove(oldest)
        }
    }

    @Synchronized
    fun clear() = entries.clear()
}
