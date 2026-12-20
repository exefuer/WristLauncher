package com.exefuer.launcher.controlcenter

import com.exefuer.launcher.DensityActivity

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.exefuer.launcher.R
import com.exefuer.launcher.theme.腕启Theme

/**
 * 控制中心：独立 Activity，从屏幕下方平移进入（不再跟手拖动）。
 *
 * 表冠：逆时针旋转（delta < 0）退回表盘。
 */
class ControlCenterActivity : DensityActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.control_center_in, 0)

        window.setDimAmount(0f)

        setContent {
            腕启Theme {
                val close: () -> Unit = { finish() }
                val focusRequester = androidx.compose.runtime.remember { FocusRequester() }
                val rotaryBehavior = androidx.compose.runtime.remember {
                    object : RotaryScrollableBehavior {
                        override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                            timestampMillis: Long,
                            delta: Float,
                            inputDeviceId: Int,
                            orientation: androidx.compose.foundation.gestures.Orientation,
                        ) {
                            // 逆时针（负向）退回表盘
                            if (delta < 0f) close()
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusRequester(focusRequester)
                        .requestFocusOnHierarchyActive()
                        .rotaryScrollable(
                            behavior = rotaryBehavior,
                            focusRequester = focusRequester,
                        ),
                ) {
                    ControlCenterDrawer(onClose = close)
                }
            }
        }

        // 设计规范：透明窗口 + 窗口背后模糊 24.5dp。
        // 必须等 DecorView 创建后再设置（在 onCreate 里直接调会 NPE）
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            val radius = (24.5f * resources.displayMetrics.density).toInt()
            window.decorView.post {
                runCatching { window.setBackgroundBlurRadius(radius) }
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, R.anim.control_center_out)
    }
}
