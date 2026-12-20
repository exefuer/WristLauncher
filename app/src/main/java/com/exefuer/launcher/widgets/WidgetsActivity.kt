package com.exefuer.launcher.widgets

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.exefuer.launcher.theme.腕启Theme

/**
 * 小组件列表页（独立 Activity）。
 *
 * 以前小组件页是 MainActivity 里 HomePager 的第 1 页（HorizontalPager）；
 * 现在拆成单独 Activity：从表盘页按返回手势 / 侧滑进入，返回键或侧滑退出回表盘。
 */
class WidgetsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            腕启Theme {
                WidgetsScreen()
            }
        }
    }
}
