package com.exefuer.launcher.store

import android.content.Context
import com.exefuer.launcher.watchface.WatchFaceStore
import com.flue.launcher.watchface.WatchFaceDescriptor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 表盘下载/安装的进程级管理器。
 *
 * 下载放在应用自己的 CoroutineScope 里，所以退出商店界面（甚至离开应用）下载也会继续；
 * 界面通过 [states] 观察进度，重新进商店时还能看到「已完成」的结果。
 */
object WatchDownloadManager {

    sealed interface State {
        /** percent 为 null 表示总大小未知。 */
        data class Downloading(val percent: Int?) : State
        data object Installing : State
        data class Completed(val descriptor: WatchFaceDescriptor) : State
        data class Failed(val message: String) : State
    }

    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val active = mutableSetOf<String>()

    fun state(faceId: String): State? = _states.value[faceId]

    /** 开始下载并安装；同一个表盘已在下载时直接返回。 */
    fun start(context: Context, faceId: String) {
        val appContext = context.applicationContext
        synchronized(active) {
            if (!active.add(faceId)) return
        }
        publish(faceId, State.Downloading(null))
        scope.launch {
            try {
                val repository = WatchStore.repository(appContext)
                var lastPercent = -1
                val archive = repository.downloadWatchFace(faceId) { bytes, total ->
                    if (total != null && total > 0) {
                        val percent = (bytes * 100 / total).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            publish(faceId, State.Downloading(percent))
                        }
                    }
                }
                publish(faceId, State.Installing)
                val descriptor = withContext(Dispatchers.IO) {
                    WatchStore.install(appContext, archive)
                }
                // 下载完直接切到新表盘，后台下完回来就能用
                runCatching { WatchFaceStore.select(appContext, descriptor.id) }
                publish(faceId, State.Completed(descriptor))
            } catch (error: Throwable) {
                publish(
                    faceId,
                    State.Failed(error.message?.takeIf(String::isNotBlank) ?: "下载失败"),
                )
            } finally {
                synchronized(active) { active.remove(faceId) }
            }
        }
    }

    /** 清掉某个表盘的结果（例如界面已经处理过「已完成」）。 */
    fun clear(faceId: String) {
        _states.update { it - faceId }
    }

    private fun publish(faceId: String, state: State) {
        _states.update { it + (faceId to state) }
    }
}
