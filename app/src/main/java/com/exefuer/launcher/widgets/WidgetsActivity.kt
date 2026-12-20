package com.exefuer.launcher.widgets

import com.exefuer.launcher.DensityActivity

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.exefuer.launcher.theme.腕启Theme

/**
 * 小组件列表页（独立 Activity）。
 *
 * 以前小组件页是 MainActivity 里 HomePager 的第 1 页（HorizontalPager）；
 * 现在拆成单独 Activity：从表盘页按返回手势 / 侧滑进入，返回键或侧滑退出回表盘。
 */
class WidgetsActivity : DensityActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // 普通安卓：避开系统状态栏/导航栏（手表上 inset 为 0，仍铺满圆屏）
        val hasWatchFeature = packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
        if (!hasWatchFeature) {
            // 普通安卓不需要顶栏：隐藏状态栏
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.statusBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        setContent {
            腕启Theme {
                val rootModifier = if (hasWatchFeature) {
                    Modifier
                } else {
                    Modifier.windowInsetsPadding(WindowInsets.systemBars)
                }
                Box(modifier = Modifier.fillMaxSize().then(rootModifier)) {
                    WidgetsScreen()
                }
            }
        }
    }
}
