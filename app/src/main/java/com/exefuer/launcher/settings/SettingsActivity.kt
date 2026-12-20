package com.exefuer.launcher.settings

import com.exefuer.launcher.DensityActivity

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.exefuer.launcher.theme.腕启Theme

/**
 * 应用设置：独立应用入口（图标 `@drawable/ic_settings`），内容见 [SettingsScreen]。
 */
class SettingsActivity : DensityActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            腕启Theme {
                SettingsScreen(onClose = { finish() })
            }
        }
    }
}
