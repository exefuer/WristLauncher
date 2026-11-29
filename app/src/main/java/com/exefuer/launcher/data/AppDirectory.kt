package com.exefuer.launcher.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 应用列表的**进程级缓存**。
 *
 * 改这里之前的开销（每次进入应用列表都会发生）：
 * 1. `loadLaunchableApps()`：PackageManager 查一遍所有 launcher activity + 每个条目 `loadIcon()`；
 * 2. 蜂窝视图把**所有**图标重新 `toBitmap(96,96).circular(96)` —— 一次进入就是几十次 Drawable→Bitmap；
 * 3. 列表视图每个条目各自 `produceState { toBitmap() }`，进一次解一次。
 *
 * 现在：
 * - 列表只在「冷启动 / 安装卸载包 / 排序变化 / 超过 10 分钟」时真正重建；
 * - 图标位图按 `(包/入口, 尺寸, 是否圆形)` 缓存，进页面直接命中，主线程只做 Map 写入；
 * - 包变化用广播通知（见 `LauncherApplication`），不需要每次进页面都去查。
 */
object AppDirectory {

    private const val TAG = "WanQiPerf"

    /** 兜底刷新间隔：正常情况下靠包变化广播，这里只防"广播漏了"的极端情况。 */
    private const val STALE_AFTER_MS = 10 * 60 * 1000L

    /** 图标缓存条数：够放 20 个应用 × 两种变体，且不会无界增长。 */
    private const val ICON_CACHE_COUNT = 96

    private val _apps = mutableStateOf<List<AppEntry>?>(null)

    /** Compose 可观察的应用列表；null = 还没加载过。 */
    val apps: State<List<AppEntry>?> get() = _apps

    private val icons = LruCache<String, ImageBitmap>(ICON_CACHE_COUNT)
    private val mutex = Mutex()

    @Volatile
    private var loadedAt = 0L

    @Volatile
    private var dirty = true

    /** 同步读缓存（进入页面第一帧就能用）。 */
    fun cached(): List<AppEntry>? = _apps.value

    /** 安装/卸载/更新了应用：下次进入时重建列表。 */
    fun invalidate() {
        dirty = true
    }

    /**
     * 排序变化：**不重新查包**，只把缓存列表按新顺序重排。
     * 长按移动应用后调用，避免为了一个顺序变化再跑一遍 PackageManager。
     */
    fun resort(context: Context) {
        val current = _apps.value ?: return
        _apps.value = current.sortedWith(appOrderComparator(AppOrderStore.load(context)))
    }

    /**
     * 返回应用列表；缓存新鲜时直接返回，否则在 IO 线程重建（并发调用会合流）。
     */
    suspend fun load(context: Context, force: Boolean = false): List<AppEntry> = mutex.withLock {
        val appContext = context.applicationContext
        val cachedList = _apps.value
        val stale = SystemClock.elapsedRealtime() - loadedAt > STALE_AFTER_MS
        if (!force && cachedList != null && !dirty && !stale) {
            Log.d(TAG, "cache hit (${cachedList.size} apps)")
            return@withLock cachedList
        }

        val startedAt = SystemClock.elapsedRealtime()
        val list = withContext(Dispatchers.IO) {
            loadLaunchableApps(appContext).also(::preloadIcons)
        }
        _apps.value = list
        loadedAt = SystemClock.elapsedRealtime()
        dirty = false
        Log.i(
            TAG,
            "rebuilt in ${loadedAt - startedAt}ms (${list.size} apps, " +
                "${icons.size()} icon bitmaps cached)",
        )
        list
    }

    // ------------------------------------------------------------ 图标缓存

    /** 取已缓存的图标；没有则返回 null（调用方再走 [ensureIcons]）。 */
    fun icon(app: AppEntry, sizePx: Int, circle: Boolean): ImageBitmap? =
        icons.get(iconKey(app, sizePx, circle))

    /**
     * 补齐缺失的图标（IO 线程）。只处理传入列表中**还没有缓存**的项。
     *
     * @param sizePx 0 = 用 Drawable 的原始尺寸（列表视图），>0 = 固定方形边长（蜂窝视图）
     */
    suspend fun ensureIcons(apps: List<AppEntry>, sizePx: Int, circle: Boolean) {
        val missing = apps.filter { icons.get(iconKey(it, sizePx, circle)) == null }
        if (missing.isEmpty()) return
        withContext(Dispatchers.IO) {
            missing.forEach { app ->
                rasterize(app, sizePx, circle)?.let { icons.put(iconKey(app, sizePx, circle), it) }
            }
        }
    }

    /**
     * 预生成两种变体：蜂窝（96px 圆形）+ 列表（原始尺寸方形）。
     * 只做一次，之后进入任何视图都是纯内存命中。
     */
    private fun preloadIcons(apps: List<AppEntry>) {
        apps.forEach { app ->
            if (icons.get(iconKey(app, HEX_ICON_PX, true)) == null) {
                rasterize(app, HEX_ICON_PX, true)?.let { icons.put(iconKey(app, HEX_ICON_PX, true), it) }
            }
            if (icons.get(iconKey(app, 0, false)) == null) {
                rasterize(app, 0, false)?.let { icons.put(iconKey(app, 0, false), it) }
            }
        }
    }

    private fun iconKey(app: AppEntry, sizePx: Int, circle: Boolean): String =
        "${app.orderKey()}|$sizePx|$circle"

    private fun rasterize(app: AppEntry, sizePx: Int, circle: Boolean): ImageBitmap? {
        val drawable = app.iconDrawable ?: return null
        val width = when {
            sizePx > 0 -> sizePx
            else -> drawable.intrinsicWidth.takeIf { it > 0 } ?: return null
        }
        val height = when {
            sizePx > 0 -> sizePx
            else -> drawable.intrinsicHeight.takeIf { it > 0 } ?: width
        }
        return runCatching {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, width, height)
            drawable.draw(Canvas(bitmap))
            val output = if (!circle) {
                bitmap
            } else {
                val round = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(round)
                val path = Path().apply {
                    addCircle(width / 2f, height / 2f, minOf(width, height) / 2f, Path.Direction.CW)
                }
                canvas.clipPath(path)
                canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG))
                bitmap.recycle()
                round
            }
            output.asImageBitmap()
        }.getOrNull()
    }

    /** 蜂窝视图用的图标边长（原来散落在 HexAppList 里）。 */
    const val HEX_ICON_PX = 96

    /** 测试/调试用：清空所有缓存。 */
    fun reset() {
        icons.evictAll()
        _apps.value = null
        loadedAt = 0L
        dirty = true
    }
}
