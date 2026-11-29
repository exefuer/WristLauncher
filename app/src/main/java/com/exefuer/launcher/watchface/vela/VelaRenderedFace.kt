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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
            loaded.def.elements.forEach { element ->
                when (element.type) {
                    2 -> {
                        val img = loaded.images[element.imageRef] ?: return@forEach
                        drawScaled(img, element.x, element.y, scale, offsetX, offsetY)
                    }
                    7 -> {
                        val value = resolveValue(element, battery)
                        if (value >= 0) drawWidget(element, value, loaded, scale, offsetX, offsetY)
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
private fun resolveValue(element: VelaElement, battery: Int): Int {
    val now = Calendar.getInstance()
    return when {
        element.src == 0x11 && element.sub == 0x08 -> now.get(Calendar.HOUR_OF_DAY)
        element.src == 0x11 && element.sub == 0x10 -> now.get(Calendar.MINUTE)
        element.src == 0x11 && element.sub == 0x18 -> now.get(Calendar.SECOND)
        element.src == 0x12 && element.sub == 0x10 -> now.get(Calendar.MONTH) + 1
        element.src == 0x12 && element.sub == 0x18 -> now.get(Calendar.DAY_OF_MONTH)
        element.src == 0x12 && element.sub == 0x20 -> now.get(Calendar.DAY_OF_WEEK) - 1
        element.src == 0x41 -> battery
        else -> -1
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
    var x = element.x
    text.forEach { ch ->
        val digit = ch - '0'
        if (digit in 0..9) {
            val img = list.getOrNull(digit) ?: return
            drawScaled(img, x, element.y, scale, offsetX, offsetY)
            x += img.width + element.spacing
        }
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

private fun readBattery(context: Context): Int {
    val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
    return runCatching {
        manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0
    }.getOrDefault(0).coerceIn(0, 100)
}