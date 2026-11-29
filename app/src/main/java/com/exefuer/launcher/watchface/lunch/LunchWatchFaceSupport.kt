package com.exefuer.launcher.watchface.lunch

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.Log
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.WatchFaceType
import java.io.File
import java.io.FileOutputStream

/**
 * Lunch 表盘（`com.dudu.wearlauncher` 生态）：一个表盘就是一个第三方 APK，
 * 里面有个带 `com.dudu.wearlauncher.WATCHFACE` 的 Activity 作为占位入口、
 * 一份 `res/xml/watchface_config.xml` 描述（preview / name / watchface / settings_activity），
 * 以及一个继承 `com.dudu.wearlauncher.model.WatchFace`（FrameLayout）的渲染类。
 *
 * 这里做三件事：
 * 1. 扫描装了哪些 Lunch 表盘（[scan]）；
 * 2. 把表盘信息（包名 / 实现类 / 预览图）缓存成 [LunchFaceInfo]；
 * 3. 用对方的 package context 实例化渲染类（[createFace]），资源与类加载都走它自己的 APK。
 */
object LunchWatchFaceSupport {

    const val ACTION_WATCHFACE = "com.dudu.wearlauncher.WATCHFACE"
    private const val TAG = "LunchFace"
    private const val PREVIEW_DIR = "lunch_previews"

    /** 一个 Lunch 表盘的必要信息。 */
    data class LunchFaceInfo(
        val packageName: String,
        val displayName: String,
        val implClass: String,
        val settingsActivity: String?,
        val previewFile: File?,
    ) {
        val id: String get() = idOf(packageName)
    }

    fun idOf(packageName: String): String = "lunch:$packageName"

    private val cache = mutableMapOf<String, LunchFaceInfo>()

    /** 扫描已安装的 Lunch 表盘（IO，请在工作线程调用）。 */
    fun scan(context: Context): List<WatchFaceDescriptor> {
        val pm = context.packageManager
        val intent = Intent(ACTION_WATCHFACE).addCategory(Intent.CATEGORY_DEFAULT)
        @Suppress("DEPRECATION")
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        val packages = resolved.mapNotNull { it.activityInfo?.packageName }.distinct()

        return packages.mapNotNull { pkg ->
            val info = runCatching { readInfo(context, pkg) }.getOrNull()
            if (info == null) {
                null
            } else {
                cache[info.id] = info
                WatchFaceDescriptor(
                    id = info.id,
                    type = WatchFaceType.LUNCH,
                    displayName = info.displayName,
                    summary = "Lunch 表盘 · ${info.packageName}",
                    previewFilePath = info.previewFile?.absolutePath,
                    versionCode = runCatching {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(pkg, 0).longVersionCode
                    }.getOrDefault(0L),
                    author = null,
                    sourceDirPath = null,
                    supportsSettings = !info.settingsActivity.isNullOrBlank(),
                )
            }
        }
    }

    /** 按 id 找缓存的表盘信息；页面重建（进程没重启）时直接从缓存取。 */
    fun infoFor(context: Context, id: String): LunchFaceInfo? {
        cache[id]?.let { return it }
        if (!id.startsWith("lunch:")) return null
        val pkg = id.removePrefix("lunch:")
        return runCatching { readInfo(context, pkg) }.getOrNull()?.also { cache[id] = it }
    }

    private fun readInfo(context: Context, packageName: String): LunchFaceInfo? {
        val pm = context.packageManager
        val resources = runCatching { pm.getResourcesForApplication(packageName) }.getOrNull() ?: return null
        val configId = resources.getIdentifier("watchface_config", "xml", packageName)
        if (configId == 0) return null

        var previewName: String? = null
        var displayName: String? = null
        var implClass: String? = null
        var settingsActivity: String? = null

        runCatching {
            resources.getXml(configId).use { parser ->
                var event = parser.eventType
                while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (event == org.xmlpull.v1.XmlPullParser.START_TAG &&
                        parser.name.equals("config", ignoreCase = true)
                    ) {
                        for (i in 0 until parser.attributeCount) {
                            val name = parser.getAttributeName(i).substringAfter(':')
                            val value = parser.getAttributeValue(i)
                            when (name) {
                                "preview" -> previewName = value
                                "name" -> displayName = value
                                "watchface" -> implClass = value
                                "settings_activity" -> settingsActivity = value
                            }
                        }
                        break
                    }
                    event = parser.next()
                }
            }
        }.onFailure { Log.w(TAG, "解析 $packageName 的 watchface_config 失败: $it") }

        val impl = implClass ?: return null
        val preview = previewName?.trim()
        val previewFile = if (preview.isNullOrBlank()) {
            null
        } else {
            exportPreview(context, packageName, resources, preview.let { "preview" })
        }

        return LunchFaceInfo(
            packageName = packageName,
            displayName = displayName?.takeIf { it.isNotBlank() } ?: packageName,
            implClass = impl,
            settingsActivity = settingsActivity?.takeIf { it.isNotBlank() },
            previewFile = previewFile,
        )
    }

    /** 把插件里的 `@drawable/xxx` 预览图导出成我们自己的 PNG，供选择器显示。 */
    private fun exportPreview(
        context: Context,
        packageName: String,
        resources: android.content.res.Resources,
        drawableName: String,
    ): File? {
        val dir = File(context.filesDir, PREVIEW_DIR).apply { mkdirs() }
        val out = File(dir, "${packageName}.png")
        if (out.exists() && out.length() > 0) return out

        val resId = runCatching {
            resources.getIdentifier(drawableName, "drawable", packageName)
        }.getOrDefault(0)
        if (resId == 0) return null

        val drawable = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                resources.getDrawable(resId, null)
            } else {
                resources.getDrawable(resId)
            }
        }.getOrNull() ?: return null

        val bitmap = drawable.toBitmapSafe() ?: return null
        return runCatching {
            FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            out
        }.getOrNull()
    }

    private fun Drawable.toBitmapSafe(): Bitmap? {
        val w = intrinsicWidth
        val h = intrinsicHeight
        if (w <= 0 || h <= 0) return null
        return runCatching {
            val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            setBounds(0, 0, w, h)
            draw(canvas)
            bitmap
        }.getOrNull()
    }

    /**
     * 用**插件自己的 package context** 实例化表盘：这样 `LayoutInflater`、`R.layout.*`、
     * `assets/` 都指向插件 APK，类也从插件的 classloader 解析。
     */
    /**
     * 用**插件自己的 package context** 实例化表盘：`LayoutInflater`、`R.layout.*`、`assets/`
     * 都指向插件 APK。
     *
     * 注意：这里**不能**把实例强转成我们自己的 `com.dudu.wearlauncher.model.WatchFace`——
     * 插件的 classloader 会把 AAR 里的同名类从它自己的 dex 里再加载一份，两个类对象不是同一个
     * （实测 super 名字相同但 `is WatchFace` 为 false）。所以统一用反射调它的回调。
     */
    fun createFace(context: Context, info: LunchFaceInfo): LunchFaceController? = runCatching {
        val flags = Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
        val pluginContext = context.createPackageContext(info.packageName, flags)
        val clazz = pluginContext.classLoader.loadClass(info.implClass)
        val instance = clazz.getConstructor(Context::class.java).newInstance(pluginContext)
        val view = instance as? android.view.View ?: return@runCatching null
        LunchFaceController(view = view, implClass = clazz)
    }.onFailure { Log.w(TAG, "创建表盘 ${info.packageName} 失败: $it") }.getOrNull()

    /** 打开表盘自带的设置页（如果声明了）。 */
    fun openSettings(context: Context, info: LunchFaceInfo): Boolean {
        val activity = info.settingsActivity ?: return false
        return runCatching {
            val intent = Intent().apply {
                setClassName(info.packageName, activity)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun isInstalled(context: Context): Boolean {
        val pm = context.packageManager
        val intent = Intent(ACTION_WATCHFACE).addCategory(Intent.CATEGORY_DEFAULT)
        @Suppress("DEPRECATION")
        return runCatching { pm.queryIntentActivities(intent, 0).isNotEmpty() }.getOrDefault(false)
    }
}
