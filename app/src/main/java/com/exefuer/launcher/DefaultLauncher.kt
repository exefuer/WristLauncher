package com.exefuer.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * 默认启动器（HOME）相关的小工具。
 *
 * 腕启在 Manifest 里带 `MAIN/LAUNCHER` 与 `MAIN/HOME/DEFAULT` 两组过滤器，系统
 * 「默认主屏幕应用」里就能选到它；这里负责把用户送到那个设置页，并判断当前状态。
 */
object DefaultLauncher {

    /** 当前默认 HOME 是否就是腕启。 */
    fun isDefault(context: Context): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull()
        return resolved?.activityInfo?.packageName == context.packageName
    }

    /**
     * 打开系统的「默认主屏幕应用」选择页。
     *
     * Wear OS 上这条设置由 PermissionController 的 `DefaultAppActivity` 提供；万一某个
     * 机型没有，就依次退回应用详情页与 HOME 选择器。
     */
    fun openPicker(context: Context): Boolean {
        val candidates = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", context.packageName, null)),
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        for (intent in candidates) {
            if (context.packageManager.resolveActivity(intent, 0) == null) continue
            val launched = runCatching {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (launched) return true
        }
        return false
    }
}
