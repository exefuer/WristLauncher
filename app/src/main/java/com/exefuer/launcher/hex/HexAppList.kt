package com.exefuer.launcher.hex

import android.graphics.Paint
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.launch
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.data.AppEntry
import com.exefuer.launcher.data.orderKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** 蜂窝里一个格子（坐标以中心那格为原点，单位是未缩放的像素）。 */
private data class HexCell(
    /** null 表示这是中心的「返回表盘」格子。 */
    val app: AppEntry?,
    val x: Float,
    val y: Float,
    /** 到中心那格的距离，用来决定绘制顺序（远的先画）。 */
    val distance: Float,
    val isBack: Boolean = false,
)

/** 六个方向的轴向步进（pointy-top 蜂窝）。 */
private val AXIAL_DIRECTIONS = arrayOf(
    1 to 0,
    1 to -1,
    0 to -1,
    -1 to 0,
    -1 to 1,
    0 to 1,
)

/** 半径方向 / 位置方向的鱼眼强度，供绘制和命中判定共用。 */
private fun falloffAt(normalizedDistance: Float): Float =
    1f - 0.58f * Math.pow(normalizedDistance.toDouble(), 1.25).toFloat()

/** 离屏幕中心越远越淡，形成球面边缘。 */
private fun alphaAt(normalizedDistance: Float): Float =
    (1f - 0.85f * normalizedDistance * normalizedDistance).coerceIn(0.12f, 1f)

/**
 * 蜂窝应用列表。
 *
 * - 应用按「同心六边形环」排布（中心一个，之后每圈 6 边螺旋），和 Apple Watch 的蜂窝一致；
 * - 缩放按「到屏幕中心的距离」实时计算：拖动平移时，图标会随着离屏幕中心远近连续变大变小；
 * - 表冠整体缩放，边缘额外做 alpha 淡出，看起来更像球面；
 * - 点格子启动应用，返回键退出。
 *
 * 绘制全部在一张 Canvas 上完成，缩放/平移只改 draw 阶段读取的状态，不触发重组；
 * 图标预解码成圆形 ImageBitmap，逐帧只做 drawImage。
 */
@Composable
fun HexAppList(
    apps: List<AppEntry>,
    onOpen: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current

    // 只画圆形图标：相邻图标中心距 = 图标直径 + 一点缝
    val backColor by com.exefuer.launcher.theme.FacePalette.accent

    val iconDiameterPx = with(density) { 46.dp.toPx() }
    val gapPx = with(density) { 1.dp.toPx() }
    val pitchPx = iconDiameterPx + gapPx
    // 蜂窝网格里相邻中心距就是 pitch，用它反推六边形半径
    val radius = pitchPx / sqrt(3f)

    // 图标：先吃 [AppDirectory] 的位图缓存（进入时零解码），只补新装应用缺的那几个
    val icons = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(apps) {
        apps.forEach { app ->
            val key = app.orderKey()
            if (icons.containsKey(key)) return@forEach
            AppDirectory.icon(app, AppDirectory.HEX_ICON_PX, circle = true)?.let { icons[key] = it }
        }
        val missing = apps.filter {
            AppDirectory.icon(it, AppDirectory.HEX_ICON_PX, circle = true) == null
        }
        if (missing.isNotEmpty()) {
            AppDirectory.ensureIcons(missing, AppDirectory.HEX_ICON_PX, circle = true)
            missing.forEach { app ->
                AppDirectory.icon(app, AppDirectory.HEX_ICON_PX, circle = true)
                    ?.let { icons[app.orderKey()] = it }
            }
        }
    }

    // 同心环布局：中心固定是「返回表盘」图标，应用从第 1 格开始一圈圈往外铺
    val cells = remember(apps, pitchPx) {
        val total = apps.size + 1
        var floors = 0
        while (1 + 3 * floors * (floors + 1) < total) floors++

        val axial = ArrayList<Pair<Int, Int>>(total)
        axial.add(0 to 0)
        for (floor in 1..floors) {
            for (side in 0 until 6) {
                val startQ = AXIAL_DIRECTIONS[side].first * floor
                val startR = AXIAL_DIRECTIONS[side].second * floor
                val walk = AXIAL_DIRECTIONS[(side + 2) % 6]
                for (step in 0 until floor) {
                    axial.add(startQ + walk.first * step to startR + walk.second * step)
                    if (axial.size == total) break
                }
                if (axial.size == total) break
            }
            if (axial.size == total) break
        }

        axial.mapIndexed { index, (q, r) ->
            // axial → 像素（pointy-top）
            val x = sqrt(3f) * radius * (q + r / 2f)
            val y = 1.5f * radius * r
            HexCell(
                app = if (index == 0) null else apps[index - 1],
                x = x,
                y = y,
                distance = hypot(x, y),
                isBack = index == 0,
            )
        }.sortedByDescending { it.distance }  // 远的先画，中心压在上面
    }

    // 表冠写目标值，动画平滑逼近；draw 阶段读 zoom.value，只重绘不重组
    val zoomTarget = remember { mutableFloatStateOf(1f) }
    val zoom = animateFloatAsState(
        targetValue = zoomTarget.floatValue,
        animationSpec = tween(durationMillis = 140, easing = LinearEasing),
        label = "hexZoom",
    )
    var pan by remember { mutableStateOf(Offset.Zero) }
    // 打开列表的那一滑还按在屏幕上时，不要把它的尾巴当成拖动
    val dragReadyAt = remember { android.os.SystemClock.uptimeMillis() + 500L }

    // 初始缩放：整块蜂窝刚好铺满屏幕
    val configuration = LocalConfiguration.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    var baseZoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(cells, screenWidthPx, screenHeightPx) {
        if (cells.isEmpty()) return@LaunchedEffect
        val halfWidth = cells.maxOf { abs(it.x) } + radius
        val halfHeight = cells.maxOf { abs(it.y) } + radius
        val fit = minOf(
            if (halfWidth > 0f) screenWidthPx / (2f * halfWidth) else 1f,
            if (halfHeight > 0f) screenHeightPx / (2f * halfHeight) else 1f,
        )
        baseZoom = (fit * 1.0f).coerceIn(0.8f, 1.6f)
        zoomTarget.floatValue = baseZoom
    }

    // 拖完松手：吸附到最近的一格，让它正好落在屏幕中心
    val scope = rememberCoroutineScope()
    var snapJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun offsetOf(cell: HexCell, z: Float, currentPan: Offset) =
        Offset(cell.x * z + currentPan.x, cell.y * z + currentPan.y)

    fun snapToNearestCell() {
        val z = zoom.value
        if (cells.isEmpty() || z <= 0f) return
        val nearest = cells.minByOrNull { cell ->
            val p = offsetOf(cell, z, pan)
            p.x * p.x + p.y * p.y
        } ?: return
        val target = Offset(-nearest.x * z, -nearest.y * z)
        snapJob?.cancel()
        snapJob = scope.launch {
            val start = pan
            androidx.compose.animation.core.animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            ) { fraction, _ ->
                pan = Offset(
                    start.x + (target.x - start.x) * fraction,
                    start.y + (target.y - start.y) * fraction,
                )
            }
        }
    }

    // 放大超过阈值：启动屏幕中心那一格，然后缩回默认大小
    var launchArmed by remember { mutableStateOf(true) }
    val launchThreshold = 1.9f
    LaunchedEffect(cells) {
        snapshotFlow { zoom.value }.collect { z ->
            if (z >= launchThreshold && launchArmed) {
                val centerCell = cells.minByOrNull { cell ->
                    val p = offsetOf(cell, z, pan)
                    p.x * p.x + p.y * p.y
                }
                val distance = centerCell?.let { cell ->
                    val p = offsetOf(cell, z, pan)
                    hypot(p.x, p.y)
                } ?: Float.MAX_VALUE
                if (centerCell != null && distance <= iconDiameterPx * z * 0.6f) {
                    launchArmed = false
                    if (centerCell.isBack) onClose?.invoke() else centerCell.app?.let(onOpen)
                    zoomTarget.floatValue = baseZoom
                }
            } else if (z < launchThreshold * 0.9f) {
                launchArmed = true
            }
        }
    }

    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }

    // 从外部应用返回时重建这层节点，让 requestFocusOnHierarchyActive 重新执行（表冠恢复）
    val resumeTick = com.exefuer.launcher.rememberResumeTick()
    val rotary = remember {
        object : RotaryScrollableBehavior {
            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                // 表冠方向：往前转缩小、往回转为放大（与系统列表的滚动方向一致）
                val next = (zoomTarget.floatValue * (1f - delta * 0.0016f)).coerceIn(0.5f, 2.4f)
                zoomTarget.floatValue = next
            }
        }
    }

    androidx.compose.runtime.key(resumeTick) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .requestFocusOnHierarchyActive()
            .rotaryScrollable(rotary, focusRequester = focusRequester)
            .pointerInput(cells) {
                detectTapGestures { position ->
                    val z = zoom.value
                    val gridX = size.width / 2f + pan.x
                    val gridY = size.height / 2f + pan.y
                    val screenRadius = hypot(size.width / 2f, size.height / 2f).coerceAtLeast(1f)
                    cells.minByOrNull { cell ->
                        val dx = position.x - (gridX + cell.x * z)
                        val dy = position.y - (gridY + cell.y * z)
                        dx * dx + dy * dy
                    }?.let { cell ->
                        val cx = gridX + cell.x * z
                        val cy = gridY + cell.y * z
                        val dx = position.x - cx
                        val dy = position.y - cy
                        val nd = (hypot(cx - size.width / 2f, cy - size.height / 2f) / screenRadius)
                            .coerceIn(0f, 1.25f)
                        val hit = iconDiameterPx * z * falloffAt(nd) * 0.62f
                        if (dx * dx + dy * dy <= hit * hit) {
                            if (cell.isBack) onClose?.invoke() else cell.app?.let(onOpen)
                        }
                    }
                }
            }
            .pointerInput(cells) {
                detectDragGestures(
                    onDragStart = { snapJob?.cancel() },
                    onDragEnd = { snapToNearestCell() },
                    onDragCancel = { snapToNearestCell() },
                ) { change, drag ->
                    change.consume()
                    val z = zoom.value
                    val limitX = maxOf(0f, cells.maxOfOrNull { abs(it.x) } ?: 0f) * z + size.width / 3f
                    val limitY = maxOf(0f, cells.maxOfOrNull { abs(it.y) } ?: 0f) * z + size.height / 3f
                    pan = Offset(
                        (pan.x + drag.x).coerceIn(-limitX, limitX),
                        (pan.y + drag.y).coerceIn(-limitY, limitY),
                    )
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val z = zoom.value
            val screenCx = size.width / 2f
            val screenCy = size.height / 2f
            val gridX = screenCx + pan.x
            val gridY = screenCy + pan.y
            val screenRadius = hypot(screenCx, screenCy).coerceAtLeast(1f)

            cells.forEach { cell ->
                val cx = gridX + cell.x * z
                val cy = gridY + cell.y * z
                // 动态缩放的核心：按「离屏幕中心多远」算大小和透明度
                val nd = (hypot(cx - screenCx, cy - screenCy) / (screenRadius * 0.9f)).coerceIn(0f, 1.25f)
                val scale = z * falloffAt(nd)
                val iconSize = (iconDiameterPx * scale).toInt().coerceAtLeast(6)
                if (cx < -iconSize || cx > size.width + iconSize ||
                    cy < -iconSize || cy > size.height + iconSize
                ) {
                    return@forEach
                }
                val alpha = alphaAt(nd)
                val iconOffset = iconSize / 2
                val app = cell.app
                if (cell.isBack || app == null) {
                    // 中心那格：返回表盘的按钮（圆底 + 房子图标）
                    drawCircle(
                        color = backColor.copy(alpha = backColor.alpha * alpha),
                        radius = iconSize / 2f,
                        center = Offset(cx, cy),
                    )
                    drawHomeGlyph(
                        centerX = cx,
                        centerY = cy,
                        size = iconSize * 0.30f,
                        color = Color.White.copy(alpha = alpha),
                    )
                } else {
                    icons[app.orderKey()]?.let { icon ->
                        drawImage(
                            image = icon,
                            dstOffset = IntOffset((cx - iconOffset).toInt(), (cy - iconOffset).toInt()),
                            dstSize = IntSize(iconSize, iconSize),
                            alpha = alpha,
                        )
                    }
                }
            }
        }
    }
    }
}

/** 画一个简单的房子图标（返回表盘）。 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHomeGlyph(
    centerX: Float,
    centerY: Float,
    size: Float,
    color: Color,
) {
    val path = androidx.compose.ui.graphics.Path()
    // 屋顶
    path.moveTo(centerX, centerY - size)
    path.lineTo(centerX + size, centerY + size * 0.05f)
    path.lineTo(centerX - size, centerY + size * 0.05f)
    path.close()
    // 屋身
    path.moveTo(centerX - size * 0.62f, centerY)
    path.lineTo(centerX + size * 0.62f, centerY)
    path.lineTo(centerX + size * 0.62f, centerY + size * 0.9f)
    path.lineTo(centerX - size * 0.62f, centerY + size * 0.9f)
    path.close()
    drawPath(path, color = color)
}

/** 把方形图标裁成圆形位图（一次性，避免每帧 clipPath）。 */
private fun android.graphics.Bitmap.circular(size: Int): android.graphics.Bitmap? {
    if (size <= 0) return null
    val scaled = android.graphics.Bitmap.createScaledBitmap(this, size, size, true)
    val output = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.BitmapShader(
            scaled,
            android.graphics.Shader.TileMode.CLAMP,
            android.graphics.Shader.TileMode.CLAMP,
        )
    }
    val half = size / 2f
    canvas.drawCircle(half, half, half, paint)
    return output
}
