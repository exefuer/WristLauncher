package com.exefuer.launcher.store

import com.exefuer.launcher.DensityActivity

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
        setContent {
            腕启Theme {
                WatchStoreScreen(
                    onClose = { finish() },
                    onInstalled = { descriptor ->
                        WatchFaceStore.select(this, descriptor.id)
                        finish()
                    },
                )
            }
        }
    }
}
