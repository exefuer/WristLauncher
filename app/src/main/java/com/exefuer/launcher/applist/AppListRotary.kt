package com.exefuer.launcher.applist

import androidx.compose.foundation.gestures.Orientation
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import kotlinx.coroutines.CoroutineScope
import kotlin.math.abs

/**
 * 应用列表共用的表冠行为，替换各视图里各自手写的一份。
 *
 * 规则：
 * 1. 正常滚动内容（列表分发原始 delta / 网格按像素滚动）；
 * 2. **已经到顶**时，顺时针（`delta > 0`）退出回表盘；
 * 3. 退出后 300ms 内忽略后续增量，避免一次拨动连发多次退出；
 * 4. `onClose == null`（不支持退出）时只滚动；
 * 5. 每滚过 [tickStepPx] 像素调用一次 [onTick]，用来做震动反馈。
 */
fun appListRotary(
    canScrollBackward: () -> Boolean,
    scrollBy: suspend (Float) -> Unit,
    onClose: (() -> Unit)?,
    tickStepPx: Float = 0f,
    onTick: (() -> Unit)? = null,
): RotaryScrollableBehavior = object : RotaryScrollableBehavior {
    private var ignoreUntil = 0L
    private var accumulated = 0f

    override suspend fun CoroutineScope.performScroll(
        timestampMillis: Long,
        delta: Float,
        inputDeviceId: Int,
        orientation: Orientation,
    ) {
        if (delta == 0f) return
        if (timestampMillis < ignoreUntil) return

        if (delta > 0f && !canScrollBackward() && onClose != null) {
            // 到顶再顺时针 = 回表盘，并且短时间内不再重复触发
            ignoreUntil = timestampMillis + 300L
            onClose()
            return
        }
        scrollBy(delta)

        if (tickStepPx > 0f && onTick != null) {
            accumulated += abs(delta)
            if (accumulated >= tickStepPx) {
                accumulated = 0f
                onTick()
            }
        }
    }
}
