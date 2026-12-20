package com.exefuer.launcher

import android.content.Context
import android.content.res.Configuration
import androidx.activity.ComponentActivity

/**
 * 所有界面 Activity 的基类：应用内固定 density = 320dpi（2x）。
 *
 * 手表上本来就是 480px @ 320dpi（240dp）；换到普通安卓（可能是 480px @ 160/420dpi 等）后，
 * 如果不固定，dp 尺寸会被系统密度放大或缩小，巢/列表/卡片就全乱了。
 * 通过 createConfigurationContext 把 densityDpi 覆盖为 320，让所有 dp 都按手表基准渲染。
 */
abstract class DensityActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val config = Configuration(newBase.resources.configuration)
        config.densityDpi = 320
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }
}
