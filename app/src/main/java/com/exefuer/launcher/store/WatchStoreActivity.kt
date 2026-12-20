package com.exefuer.launcher.store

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
import com.exefuer.launcher.watchface.WatchFaceStore

/**
 * 表盘商店：独立应用入口（带自己的图标，出现在应用列表里），内容见 [WatchStoreScreen]。
 *
 * 安装成功后把新表盘设为当前表盘并结束自己，回到桌面即可看到它。
 */
class WatchStoreActivity : DensityActivity() {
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
                    WatchStoreScreen(
                        onClose = { finish() },
                        onInstalled = { descriptor ->
                            WatchFaceStore.select(this@WatchStoreActivity, descriptor.id)
                            finish()
                        },
                    )
                }
            }
        }
    }
}
