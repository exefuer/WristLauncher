package com.exefuer.launcher.widgets.external

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.res.ResourcesCompat
import com.exefuer.launcher.widgets.WidgetBackground
import kotlin.math.max

/**
 * 解析提供方给的**资源描述符**（语法见 `widget-api` 的 `WidgetArtwork`），并做缓存。
 *
 * 解析一律限定在提供方自己的包内：
 * - `res:drawable/x` → `getResourcesForApplication(pkg).getIdentifier(...)`，再按目标尺寸栅格化；
 * - `raw:x.svg` → 读 `res/raw`，交给 [SvgRasterizer] 转位图；
 * - `color:` / `gradient:` → 直接生成 Compose 背景。
 *
 * 任何一步失败都返回 null（图标回退通用图标、背景回退表盘色），不会抛给 UI。
 */
object WidgetArtworkLoader {

    private const val TAG = "WidgetArtworkLoader"

    /** 图标栅格化边长（像素）；表盘 480px，12dp 图标在 320dpi 下约 24px，96 足够清晰。 */
    private const val ICON_SIZE = 96

    /** 背景栅格化边长：卡片约 190dp × 150dp（≈380×300px），512 留足余量。 */
    private const val BACKGROUND_SIZE = 512

    private val cache = LinkedHashMap<String, Any?>(32, 0.75f, true)

    /** 解析背景描述符；不合法/加载失败返回 null。 */
    fun background(context: Context, packageName: String?, spec: String?): WidgetBackground? {
        val raw = spec?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val key = "bg|$packageName|$raw"
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] as WidgetBackground? }
        val parsed = runCatching { parseBackground(context, packageName, raw) }
            .onFailure { Log.w(TAG, "background($raw) failed", it) }
            .getOrNull()
        synchronized(cache) { cache[key] = parsed }
        return parsed
    }

    /** 解析图标描述符（`res:` / `raw:`）；不合法返回 null。`emoji:` 不在此处理。 */
    fun icon(context: Context, packageName: String?, spec: String?): ImageBitmap? {
        val raw = spec?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val key = "icon|$packageName|$raw"
        synchronized(cache) { if (cache.containsKey(key)) return cache[key] as ImageBitmap? }
        val parsed = runCatching {
            when {
                raw.startsWith("res:", true) -> drawableBitmap(
                    context, packageName, raw.substringAfter(':'), ICON_SIZE,
                )

                raw.startsWith("raw:", true) -> svgBitmap(
                    context, packageName, raw.substringAfter(':'), ICON_SIZE,
                )

                else -> null
            }
        }.onFailure { Log.w(TAG, "icon($raw) failed", it) }.getOrNull()
        synchronized(cache) { cache[key] = parsed }
        return parsed
    }

    /** 换表盘/换内容时不需要清，测试或内存吃紧时可调用。 */
    fun clearCache() = synchronized(cache) { cache.clear() }

    /** 解析 `#RGB` / `#RRGGBB` / `#AARRGGBB` / `rgb()`；失败返回 null（由调用方回退默认）。 */
    fun color(raw: String?): Color? = parseColor(raw.orEmpty())

    // ------------------------------------------------------------ internals

    private fun parseBackground(context: Context, pkg: String?, raw: String): WidgetBackground? {
        if (raw.startsWith("color:", true)) {
            val color = parseColor(raw.substringAfter(':')) ?: return null
            return WidgetBackground.Solid(color)
        }
        if (raw.startsWith("gradient:", true)) {
            val parts = raw.substringAfter(':').split(',').map(String::trim)
            if (parts.size < 2) return null
            val from = parseColor(parts[0]) ?: return null
            val to = parseColor(parts[1]) ?: return null
            val angle = parts.getOrNull(2)?.toFloatOrNull()?.coerceIn(0f, 360f) ?: 90f
            return WidgetBackground.Gradient(listOf(from, to), angle)
        }
        if (raw.startsWith("res:", true)) {
            val bitmap = drawableBitmap(context, pkg, raw.substringAfter(':'), BACKGROUND_SIZE)
                ?: return null
            return WidgetBackground.Artwork(bitmap)
        }
        if (raw.startsWith("raw:", true)) {
            val bitmap = svgBitmap(context, pkg, raw.substringAfter(':'), BACKGROUND_SIZE)
                ?: return null
            return WidgetBackground.Artwork(bitmap)
        }
        return null
    }

    private fun drawableBitmap(
        context: Context,
        packageName: String?,
        name: String,
        sizePx: Int,
    ): ImageBitmap? {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return null
        val resources = runCatching {
            context.packageManager.getResourcesForApplication(pkg)
        }.getOrNull() ?: return null
        val id = resolve(resources, pkg, name, "drawable")
        if (id == 0) {
            Log.w(TAG, "$pkg 没有资源 drawable/$name")
            return null
        }
        val drawable = ResourcesCompat.getDrawable(resources, id, null) ?: return null
        val intrinsicWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: sizePx
        val intrinsicHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: sizePx
        // 等比缩放到目标边长，避免 vector 24dp 被硬拉成方图
        val scale = sizePx.toFloat() / max(intrinsicWidth, intrinsicHeight).toFloat()
        val width = (intrinsicWidth * scale).toInt().coerceIn(1, sizePx * 2)
        val height = (intrinsicHeight * scale).toInt().coerceIn(1, sizePx * 2)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, width, height)
        runCatching { drawable.draw(Canvas(bitmap)) }.onFailure { return null }
        return bitmap.asImageBitmap()
    }

    private fun svgBitmap(
        context: Context,
        packageName: String?,
        name: String,
        sizePx: Int,
    ): ImageBitmap? {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: return null
        val resources = runCatching {
            context.packageManager.getResourcesForApplication(pkg)
        }.getOrNull() ?: return null
        val id = resolve(resources, pkg, name, "raw")
        if (id == 0) {
            Log.w(TAG, "$pkg 没有资源 raw/$name")
            return null
        }
        return SvgRasterizer.rasterize(resources, id, sizePx)
    }

    /**
     * 解析资源 id：`res/raw/foo.svg` 在 AAPT2 里既可能登记为 `foo`，也可能保留扩展名，
     * 所以这里多试几种写法（不同 AGP 版本行为不完全一致）。
     */
    private fun resolve(resources: android.content.res.Resources, pkg: String, name: String, type: String): Int {
        val clean = name.trim().removePrefix("@").removePrefix("$type/")
        val base = clean.substringBeforeLast('.')
        val candidates = listOfNotNull(
            clean.takeIf { it.isNotEmpty() }?.let { resources.getIdentifier(it, type, pkg) },
            "$type/$clean".let { resources.getIdentifier(it, null, pkg) },
            base.takeIf { it.isNotEmpty() && it != clean }?.let { resources.getIdentifier(it, type, pkg) },
            "$type/$base".let { resources.getIdentifier(it, null, pkg) },
        )
        val id = candidates.firstOrNull { it != 0 } ?: 0
        if (id == 0) Log.w(TAG, "resolve($pkg, $type/$name) 失败")
        return id
    }

    private fun parseColor(raw: String): Color? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        if (text.startsWith("#")) {
            val hex = text.drop(1)
            return runCatching {
                when (hex.length) {
                    3 -> android.graphics.Color.rgb(
                        hex[0].digit() * 17,
                        hex[1].digit() * 17,
                        hex[2].digit() * 17,
                    )

                    6 -> 0xFF000000.toInt() or hex.toLong(16).toInt()
                    8 -> hex.toLong(16).toInt()
                    else -> return null
                }
            }.getOrNull()?.let { Color(it) }
        }
        if (text.startsWith("rgb", true)) {
            val numbers = text.substringAfter('(').substringBefore(')')
                .split(',')
                .mapNotNull { it.trim().toIntOrNull() }
            if (numbers.size >= 3) {
                return Color(android.graphics.Color.rgb(numbers[0], numbers[1], numbers[2]))
            }
        }
        return null
    }

    private fun Char.digit(): Int = when {
        this in '0'..'9' -> this - '0'
        this in 'a'..'f' -> this - 'a' + 10
        this in 'A'..'F' -> this - 'A' + 10
        else -> 0
    }
}
