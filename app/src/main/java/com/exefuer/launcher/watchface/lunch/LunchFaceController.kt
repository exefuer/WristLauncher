package com.exefuer.launcher.watchface.lunch

import android.util.Log
import android.view.View
import java.lang.reflect.Method

/**
 * 一个已实例化的 Lunch 表盘：持有它的 View，并通过**反射**调用基类回调。
 *
 * 为什么反射：Lunch 的表盘 APK 把 `watchface-dev-utils` 的 AAR 打进了自己的 dex，
 * 插件 classloader 会从自己的 dex 里加载 `com.dudu.wearlauncher.model.WatchFace`，
 * 与我们这边如果也定义同名类就不是同一个 Class 对象（实测 `is WatchFace` 为 false）。
 * 只依赖 `android.view.View`（framework 类，必然共享）+ 反射调方法，最稳。
 */
class LunchFaceController(
    val view: View,
    implClass: Class<*>,
) {
    private val timeMethod: Method? = method(implClass, "updateTime")
    private val batteryMethod: Method? = method(implClass, "updateBattery", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
    private val stepMethod: Method? = method(implClass, "updateStep", Int::class.javaPrimitiveType)
    private val visibilityMethod: Method? = method(implClass, "onWatchfaceVisibilityChanged", Boolean::class.javaPrimitiveType)
    private val screenMethod: Method? = method(implClass, "onScreenStateChanged", Boolean::class.javaPrimitiveType)

    fun updateTime() {
        invoke(timeMethod)
    }

    fun updateBattery(percent: Int, status: Int) {
        invoke(batteryMethod, percent, status)
    }

    fun updateStep(steps: Int) {
        invoke(stepMethod, steps)
    }

    fun onVisibilityChanged(visible: Boolean) {
        invoke(visibilityMethod, visible)
    }

    fun onScreenStateChanged(on: Boolean) {
        invoke(screenMethod, on)
    }

    /** 从父容器上摘掉，避免插件 View 一直挂在我们窗口上。 */
    fun detach() {
        runCatching { (view.parent as? android.view.ViewGroup)?.removeView(view) }
    }

    private fun invoke(method: Method?, vararg args: Any?) {
        if (method == null) return
        runCatching { method.invoke(view, *args) }
            .onFailure { Log.w(TAG, "调用 ${method.name} 失败: $it") }
    }

    private companion object {
        const val TAG = "LunchFace"

        fun method(clazz: Class<*>, name: String, vararg params: Class<*>?): Method? =
            runCatching { clazz.getMethod(name, *params) }.getOrNull()
    }
}
