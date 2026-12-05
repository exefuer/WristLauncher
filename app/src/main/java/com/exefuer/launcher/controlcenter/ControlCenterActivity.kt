package com.exefuer.launcher.controlcenter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.exefuer.launcher.R
import com.exefuer.launcher.theme.腕启Theme

/**
 * 控制中心：独立 Activity，从屏幕下方平移进入（不再跟手拖动）。
 */
class ControlCenterActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.control_center_in, 0)
        setContent {
            腕启Theme {
                ControlCenterDrawer(onClose = { finish() })
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, R.anim.control_center_out)
    }
}
