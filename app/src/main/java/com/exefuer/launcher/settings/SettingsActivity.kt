package com.exefuer.launcher.settings

import android.content.pm.PackageManager
import android.os.Bundle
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
import com.exefuer.launcher.DensityActivity
import com.exefuer.launcher.theme.腕启Theme

/**
 * 应用设置：独立应用入口（图标 `@drawable/ic_settings`），内容见 [SettingsScreen]。
 */
class SettingsActivity : DensityActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // 普通安卓：去掉顶栏（主题 WanQiNoActionBar），隐藏状态栏并给内容留系统栏边距
        val hasWatchFeature = packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
        if (!hasWatchFeature) {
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
                    SettingsScreen(onClose = { finish() })
                }
            }
        }
    }
}
