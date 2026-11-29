package com.exefuer.launcher.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.flue.launcher.watchface.standard.WatchWeatherLocation
import com.flue.launcher.watchface.standard.WatchWeatherRepository
import com.flue.launcher.watchface.standard.WatchWeatherSources
import com.flue.launcher.watchface.standard.WatchWeatherSnapshot
import kotlin.math.roundToInt

/** 应用内使用的天气快照（从 Flue 的 `WatchWeatherSnapshot` 精简而来）。 */
data class WeatherNow(
    val temperatureText: String,
    val condition: String,
    val city: String?,
    val highText: String?,
    val lowText: String?,
    val humidity: Int?,
    val observedAtEpochMs: Long?,
    val isDaytime: Boolean?,
) {
    /** 一行摘要，例如「北京 · 晴 19°」。 */
    val summary: String
        get() = listOfNotNull(
            city?.takeIf(String::isNotBlank),
            listOfNotNull(condition.takeIf(String::isNotBlank), temperatureText).joinToString(" "),
        ).joinToString(" · ")
}

/**
 * 天气 API 入口。
 *
 * 底层直接复用从 Flue 移植过来的 [WatchWeatherRepository]（小米天气接口 + 定位/城市解析 +
 * 磁盘缓存 + 15 分钟软刷新）。这里做两件事：
 *
 * 1. 把仓库注册成 [WatchWeatherSources.applicationSource]，这样 Watchmaker 表盘里的
 *    `{wt}` / `{wct}` / `{wcc}` 等天气标签就有数据可用；
 * 2. 给应用自己的界面提供一组简单的读取/刷新/搜索城市 API。
 *
 * 首次调用时惰性初始化，[com.exefuer.launcher.LauncherApplication] 会在启动时调用一次。
 */
object WeatherApi {

    /** 没有定位权限、也没手动选过城市时的默认城市。 */
    private const val DEFAULT_CITY = "北京"

    @Volatile
    private var installed = false

    /** 初始化并返回仓库；可重复调用。 */
    fun init(context: Context): WatchWeatherRepository {
        val appContext = context.applicationContext
        val repository = WatchWeatherRepository.default(appContext)
        if (!installed) {
            synchronized(this) {
                if (!installed) {
                    // 表盘渲染层通过它读取天气
                    WatchWeatherSources.applicationSource = repository
                    // 没有定位权限时用默认城市兜底，否则跟随系统定位
                    if (!hasLocationPermission(appContext) && repository.manualCity() == null) {
                        runCatching { repository.setManualCity(DEFAULT_CITY) }
                    }
                    installed = true
                }
            }
        }
        return repository
    }

    /** 当前天气（缓存优先、过期会后台自动刷新）；还没有数据时返回 null。 */
    fun current(context: Context): WeatherNow? {
        val repository = init(context)
        val snapshot = repository.snapshot(System.currentTimeMillis())
        if (snapshot == null) return null
        return snapshot.toWeatherNow(repository.activeLocationLabel())
    }

    /** 手动触发一次刷新。 */
    fun refresh(context: Context) {
        init(context).requestRefresh()
    }

    /** 按关键字搜索城市。网络调用，请在后台线程执行。 */
    fun searchCities(context: Context, query: String, limit: Int = 8): List<WatchWeatherLocation> =
        init(context).searchLocations(query, limit)

    /** 固定城市（传 null 表示回到跟随系统定位）。 */
    fun setCity(context: Context, city: String?) {
        init(context).setManualCity(city)
    }

    /** 固定到搜索结果里的某个地点（带经纬度，比只传地名更准）。 */
    fun setLocation(context: Context, location: WatchWeatherLocation) {
        init(context).setManualLocation(location)
    }

    /** 当前实际使用的城市名（手动城市或定位解析结果）。 */
    fun activeCity(context: Context): String? = init(context).activeLocationLabel()

    /** 当前是否在跟随系统定位。 */
    fun usesSystemLocation(context: Context): Boolean = init(context).isUsingSystemLocation()

    /** 清空缓存的天气数据。 */
    fun clearCache(context: Context) {
        init(context).clearCache()
    }

    /** 是否有粗略定位权限（没有时会退回手动城市）。 */
    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED

    private fun WatchWeatherSnapshot.toWeatherNow(city: String?): WeatherNow = WeatherNow(
        temperatureText = temperature
            ?: temperatureCelsius?.let { "${it.roundToInt()}°" }
            ?: "--",
        condition = condition.orEmpty(),
        city = location?.takeIf(String::isNotBlank) ?: city,
        highText = high,
        lowText = low,
        humidity = humidity,
        observedAtEpochMs = observedAtEpochMs,
        isDaytime = isDaytime,
    )
}
