package com.exefuer.launcher.watchface.vela

import android.content.Context
import android.os.BatteryManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.exefuer.launcher.weather.WeatherApi
import com.flue.launcher.watchface.WatchFaceDescriptor
import kotlinx.coroutines.delay
import java.io.File
import java.util.Calendar

/**
 * Vela 表盘渲染：图片层 + 数字/图组控件。
 *
 * dataSrc 映射（由 EdgeUI-崩铁 的预览图与 wfDef 对照反推）：
 * - 0x11（时间）：sub 0x08=时、0x10=分、0x18=秒
 * - 0x12（日期）：sub 0x10=月、0x18=日、0x20=星期（图组）
 * - 0x41（电量）：数字
 * 指针（widge_pointer）与多风格切换尚未实现。
 */
@Composable
fun VelaRenderedFace(
    descriptor: WatchFaceDescriptor,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val face = remember(descriptor.id) { loadFace(descriptor) }
    val clock = rememberClockKey()
    val weather = remember(clock / 60_000L) {
        readWeather(context).also { android.util.Log.d("VelaWeather", "temp=${it?.temperature} high=${it?.high} low=${it?.low}") }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        val loaded = face ?: return@Box
        val battery = remember(clock / 60_000L) { readBattery(context) }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val scale = minOf(
                size.width / loaded.def.designWidth.toFloat(),
                size.height / loaded.def.designHeight.toFloat(),
            )
            val offsetX = (size.width - loaded.def.designWidth * scale) / 2f
            val offsetY = (size.height - loaded.def.designHeight * scale) / 2f
            val debug = VELA_DEBUG
            loaded.def.elements.forEach { element ->
                if (debug && element.type != 8) {
                    val x0 = element.x * scale + offsetX
                    val y0 = element.y * scale + offsetY
                    drawRect(
                        color = Color(0xFFFF0000),
                        topLeft = androidx.compose.ui.geometry.Offset(x0, y0),
                        size = androidx.compose.ui.geometry.Size(120f * scale, 40f * scale),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                    )
                }
                when (element.type) {
                    2 -> {
                        val img = loaded.images[element.imageRef] ?: return@forEach
                        drawScaled(img, element.x, element.y, scale, offsetX, offsetY)
                    }
                    7 -> {
                        val value = resolveValue(element, battery, weather)
                        if (value >= 0) {
                            if (element.widgetKind == 0x30) {
                                // 指针表盘不画秒针（0x11/0x18）：秒针细长、还常超出表盘边缘
                                val isSecondHand = element.src == 0x11 && element.sub == 0x18
                                if (!isSecondHand) {
                                    drawPointer(element, value, loaded, scale, offsetX, offsetY)
                                }
                            } else {
                                drawWidget(element, value, loaded, scale, offsetX, offsetY)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 每秒变一次的时间戳，驱动重绘。 */
@Composable
private fun rememberClockKey(): Long {
    var key by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            key = System.currentTimeMillis()
            delay(1_000L)
        }
    }
    return key
}

private const val VELA_DEBUG = false

private class LoadedFace(
    val def: VelaFaceDef,
    val images: Map<Int, ImageBitmap>,
    val lists: Map<Int, List<ImageBitmap?>>,
)

private fun loadFace(descriptor: WatchFaceDescriptor): LoadedFace? {
    val path = descriptor.sourceDirPath ?: return null
    val bin = File(path)
    if (!bin.exists()) return null
    val def = VelaDefReader.readFace(bin) ?: return null

    val images = HashMap<Int, ImageBitmap>()
    def.images.forEach { img -> img.bitmap?.let { images[img.index] = it.asImageBitmap() } }

    val lists = HashMap<Int, List<ImageBitmap?>>()
    def.imageLists.forEach { list -> lists[list.index] = list.images.map { it?.asImageBitmap() } }
    return LoadedFace(def, images, lists)
}

/**
 * dataSrc -> 当前值；-1 表示**不认识的来源，直接不画**。
 *
 * 只白名单里这些是确认过的：别的来源（步数/心率/天气/农历/日出日落…）
 * 一旦猜错就会把一张文字图当成数字贴出来，看起来就是“错位/花屏”，所以宁可不画。
 */
private fun resolveValue(element: VelaElement, battery: Int, weather: WeatherValues?): Int {
    val now = Calendar.getInstance()
    return when {
        element.src == 0x11 && element.sub == 0x08 -> now.get(Calendar.HOUR_OF_DAY)
        element.src == 0x11 && element.sub == 0x10 -> now.get(Calendar.MINUTE)
        element.src == 0x11 && element.sub == 0x18 -> now.get(Calendar.SECOND)
        element.src == 0x12 && element.sub == 0x10 -> now.get(Calendar.MONTH) + 1
        element.src == 0x12 && element.sub == 0x18 -> now.get(Calendar.DAY_OF_MONTH)
        element.src == 0x12 && element.sub == 0x20 -> now.get(Calendar.DAY_OF_WEEK) - 1
        element.src == 0x31 && element.sub == 0x30 -> weather?.iconIndex ?: -1
        element.src == 0x41 -> battery
        // 天气：0x31=当前温度图标/温度，0x32=今日高/低温
        element.src == 0x31 && element.sub == 0x20 -> weather?.temperature ?: -1
        element.src == 0x32 && element.sub == 0x20 -> weather?.high ?: -1
        element.src == 0x32 && element.sub == 0x18 -> weather?.low ?: -1
        else -> -1
    }
}

/** 指针：绕 (x+pivotX, y+pivotY) 旋转 `value/max*allAngle/100` 度。 */
private fun DrawScope.drawPointer(
    element: VelaElement,
    value: Int,
    face: LoadedFace,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
) {
    val image = face.images[element.listRef] ?: return
    if (element.maxValue <= 0 || element.allAngle == 0) return
    // allAngle 单位是 1/10 度（7200 = 720°、3600 = 360°）
    val degrees = value.toFloat() / element.maxValue * (element.allAngle / 10f)
    val pivot = androidx.compose.ui.geometry.Offset(
        element.x * scale + offsetX + element.pivotX * scale,
        element.y * scale + offsetY + element.pivotY * scale,
    )
    rotate(degrees = degrees, pivot = pivot) {
        drawScaled(image, element.x, element.y, scale, offsetX, offsetY)
    }
}

private fun DrawScope.drawWidget(
    element: VelaElement,
    value: Int,
    face: LoadedFace,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
) {
    val list = face.lists[element.listRef] ?: return
    if (list.isEmpty()) return
    // 数字控件要求图组里至少有 10 张（0-9），否则那是文字/图标图组，不画
    if (element.widgetKind == 0x10 && list.size < 10) return
    if (element.widgetKind != 0x10 && element.imageIndexList.isEmpty()) return

    if (element.widgetKind == 0x20) {
        val pos = element.imageIndexList.getOrNull(value) ?: value
        val img = list.getOrNull(pos) ?: return
        drawScaled(img, element.x, element.y, scale, offsetX, offsetY)
        return
    }

    val text = if (element.showZero) {
        value.toString().padStart(element.showCount.coerceAtLeast(1), '0')
    } else {
        value.toString()
    }
    // 逐位贴图：每位按自己的图宽推进（数字图并不等宽），再叠加 spacing
    val widths = text.map { ch ->
        val d = ch - '0'
        if (d in 0..9) list.getOrNull(d)?.width ?: 0 else 0
    }
    val totalWidth = widths.sum() + element.spacing * (text.length - 1).coerceAtLeast(0)
    // 坐标基准实测不一致（按对照官方预览逐个试出来的）：
    // - 电量（08/41）：x 当右边缘 → 右对齐
    // - 天气温度（20/31）：x 当中心 → 居中对齐
    val rightAligned = element.src == 0x41
    val centered = element.src == 0x31 && element.sub == 0x20
    var x = when {
        rightAligned -> element.x - totalWidth
        centered -> element.x - totalWidth / 2
        else -> element.x
    }
    var lastDigitHeight = 0
    text.forEach { ch ->
        val digit = ch - '0'
        if (digit in 0..9) {
            val img = list.getOrNull(digit) ?: return
            drawScaled(img, x, element.y, scale, offsetX, offsetY)
            lastDigitHeight = img.height
            x += img.width + element.spacing
        }
    }
    // 温度后面补「°」：表盘的图组里没有这个符号，用系统字体画在上标位置
    if (element.src == 0x31 && element.sub == 0x20 && lastDigitHeight > 0) {
        drawDegreeMark(x, element.y, lastDigitHeight, scale, offsetX, offsetY)
    }
}

/** 在数字后面画一个「°」（上标位置，字号约为数字高度的 45%）。 */
private fun DrawScope.drawDegreeMark(
    x: Int,
    y: Int,
    digitHeight: Int,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
) {
    drawIntoCanvas { canvas ->
        val paint = android.graphics.Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textSize = digitHeight * 0.45f * scale
        }
        canvas.nativeCanvas.drawText(
            "°",
            x * scale + offsetX,
            y * scale + offsetY + paint.textSize,
            paint,
        )
    }
}

private fun DrawScope.drawScaled(
    image: ImageBitmap,
    x: Int,
    y: Int,
    scale: Float,
    offsetX: Float,
    offsetY: Float,
) {
    drawImage(
        image = image,
        dstOffset = IntOffset((x * scale + offsetX).toInt(), (y * scale + offsetY).toInt()),
        dstSize = IntSize((image.width * scale).toInt(), (image.height * scale).toInt()),
        alpha = 1f,
        filterQuality = FilterQuality.Low,
    )
}

private data class WeatherValues(val temperature: Int, val high: Int?, val low: Int?, val iconIndex: Int)

private fun readWeather(context: Context): WeatherValues? = runCatching {
    val now = WeatherApi.current(context) ?: return@runCatching null
    val temp = now.temperatureText.filter { it.isDigit() || it == '-' }.toIntOrNull()
        ?: return@runCatching null
    WeatherValues(
        temperature = temp,
        high = now.highText?.filter { it.isDigit() || it == '-' }?.toIntOrNull(),
        low = now.lowText?.filter { it.isDigit() || it == '-' }?.toIntOrNull(),
        iconIndex = weatherIconIndex(now.condition),
    )
}.getOrNull()

/** 天气现象 → 表盘图标序号（各表盘顺序略有差异，这里按 Vela 常见的 8 格顺序）。 */
private fun weatherIconIndex(condition: String?): Int {
    val c = condition.orEmpty().lowercase()
    return when {
        c.contains("thunder") || c.contains("雷") -> 4
        c.contains("snow") || c.contains("sleet") || c.contains("雪") -> 5
        c.contains("rain") || c.contains("drizzle") || c.contains("shower") || c.contains("雨") -> 3
        c.contains("fog") || c.contains("haze") || c.contains("mist") || c.contains("雾") || c.contains("霾") -> 6
        c.contains("wind") || c.contains("风") -> 7
        c.contains("overcast") || c.contains("阴") -> 2
        c.contains("cloud") || c.contains("partly") || c.contains("多云") -> 1
        c.contains("clear") || c.contains("sunny") || c.contains("晴") -> 0
        else -> 0
    }
}

private fun readBattery(context: Context): Int {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    return runCatching {
        manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
    }.getOrDefault(0).coerceIn(0, 100)
}