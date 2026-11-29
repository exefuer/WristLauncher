package com.exefuer.launcher.theme

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import com.exefuer.launcher.ui.DefaultFaceColors
import com.exefuer.launcher.ui.FaceColors
import com.exefuer.launcher.ui.dominantFaceColors
import com.exefuer.launcher.watchface.WatchFaceStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 全局的「表盘取色」。
 *
 * 当前表盘换了（或者换了一张预览图）之后，读它的预览图取主色，把所有界面的
 * 列表底色/强调色换掉；取不到时用 [DefaultFaceColors]（#2F3036）。
 *
 * 界面里直接读 [container]／[accent] 这两个 Compose State 即可自动重组。
 */
object FacePalette {

    private val containerState = mutableStateOf(DefaultFaceColors.container)
    private val accentState = mutableStateOf(DefaultFaceColors.accent)

    val container: State<Color> = containerState
    val accent: State<Color> = accentState

    /** 当前生效的表盘 key，用来避免重复解析同一块表盘。 */
    @Volatile
    private var appliedKey: String? = null

    private val busy = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** 按当前选中的表盘刷新一次（便宜，同一块表盘只解析一次）。 */
    fun refresh(context: Context) {
        val appContext = context.applicationContext
        if (!busy.compareAndSet(false, true)) return
        scope.launch {
            try {
                val selectedId = WatchFaceStore.selectedId(appContext)
                val face = WatchFaceStore.installed(appContext).firstOrNull { it.id == selectedId }
                val key = face?.id ?: BUILTIN_KEY
                if (key == appliedKey) return@launch
                val bitmap = face?.previewFilePath?.let { path ->
                    runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                }
                apply(key, dominantFaceColors(bitmap) ?: DefaultFaceColors)
            } catch (error: Throwable) {
                Log.w(TAG, "face palette refresh failed", error)
            } finally {
                busy.set(false)
            }
        }
    }

    /** 直接给一块表盘的颜色（例如商店里点开某一块时）。 */
    fun preview(colors: FaceColors?) {
        apply(PREVIEW_KEY, colors ?: DefaultFaceColors)
    }

    private fun apply(key: String, colors: FaceColors) {
        appliedKey = key
        if (containerState.value != colors.container) containerState.value = colors.container
        if (accentState.value != colors.accent) accentState.value = colors.accent
    }

    private const val TAG = "FacePalette"
    private const val BUILTIN_KEY = "builtin"
    private const val PREVIEW_KEY = "preview"
}
