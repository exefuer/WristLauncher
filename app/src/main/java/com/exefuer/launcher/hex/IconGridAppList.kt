package com.exefuer.launcher.hex

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.data.AppEntry
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 图标直径：所有图标同一个尺寸，缩放只由鱼眼（离屏幕中心远近）决定。 */
private val ICON_SIZE = 44.dp

/** 窄行 3 个、宽行 4 个（Flue 的 narrowCols = 3）。 */
private const val NARROW_COLS = 3

/**
 * 鱼眼强度（Flue 的 `fisheyeStrengthPercent`，0–200）：
 * 0 = 关闭，所有图标一样大；100 = 中心 1.0、边缘约 0.58。
 */
private const val FISHEYE_STRENGTH = 100

/**
 * 纯图标蜂窝（第二种蜂窝视图），几何与缩放移植自 Flue：
 * `generateHoneycombRows` / `fisheyeScale` / `edgeSpacingCompressionHorizontalOffset`。
 *
 * - 一行 3 个、一行 4 个交替；图标中心间距 = `cellSize`（图标直径 × 1.02），
 *   行高 = `cellSize × √3 / 2`，4 个一行正好错位嵌进 3 个一行的缝里；
 * - **只显示图标**，没有文字；
 * - 鱼眼：离屏幕中心越远越小、越淡（中心 1.0 → 边缘 `fisheyeMinScale`）；
 * - 边缘行横向压缩：靠上/靠下的行整体向中线收，避免 4 个一行在圆屏左右被切；
 * - 滚动：`verticalScroll` + 表冠（`RotaryScrollableDefaults.behavior`）；
 * - 缩放/位移都在 `graphicsLayer` 里读滚动值，滚动时**不触发重组**。
 */
@Composable
fun IconGridAppList(
    apps: List<AppEntry>,
    onOpen: (AppEntry) -> Unit,
    modifier: Modifier = Modifier,
    /** 由外层 `ScreenScaffold` 持有，便于在滚到底时升起 EdgeButton。 */
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
    /** 在顶部继续逆时针转表冠时回调（回表盘）。 */
    onClose: (() -> Unit)? = null,
    /** 鱼眼强度（0–200），默认 100。 */
    fisheyeStrengthPercent: Int = FISHEYE_STRENGTH,
    /** 中心放大倍数（默认 1.0）；「巢」进入的完整列表用 >1 让中心更突出。 */
    fisheyeCenterScale: Float = 1f,
    /** 图标中心距相对图标直径的倍数（默认 1.02）；中心图标放大时同步放大以留出间距。 */
    cellSpacingFactor: Float = 1.02f,
    /** 列表停在顶部时向下拉：返回巢（动态网格），对应参考应用的 DynamicGridGesture.shouldReturn。 */
    onPullDown: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val scroll = scrollState
    val focusRequester = remember { FocusRequester() }

    val iconPx = with(density) { ICON_SIZE.toPx() }
    val cellPx = iconPx * cellSpacingFactor
    val gridTop = with(density) { 64.dp.toPx() }

    val positions = remember(apps.size, cellPx) {
        generateHoneycombRows(count = apps.size, narrowCols = NARROW_COLS, cellSize = cellPx)
    }
    val minY = remember(positions) { positions.minOfOrNull { it.y } ?: 0f }
    val maxY = remember(positions) { positions.maxOfOrNull { it.y } ?: 0f }
    val contentHeightPx = gridTop * 2f + (maxY - minY) + cellPx
    val minScale = fisheyeMinScale(fisheyeStrengthPercent)
    val closeCallback = androidx.compose.runtime.rememberUpdatedState(onClose)

    // 表冠：和线性列表一样用官方行为（滚动 + 每格震动都由它负责）
    val rotaryBehavior = androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults.behavior(scroll)

    // 参考 DynamicGridGesture.shouldReturn：只在列表顶部（scroll <= 1）监听，
    // 向下净位移 >= 24/400 屏宽、且纵向占优（>= |横向| × 1.5）→ 返回巢。
    // 在 Initial 阶段旁听、不消费事件，列表自己的滚动不受影响。
    val pullDownModifier = if (onPullDown == null) {
        Modifier
    } else {
        Modifier.pointerInput(onPullDown) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (scroll.value > 1) return@awaitEachGesture
                val threshold = size.width * 24f / 400f
                var totalX = 0f
                var totalY = 0f
                var horizontal: Boolean? = null
                var lastX = down.position.x
                var lastY = down.position.y
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dx = change.position.x - lastX
                    val dy = change.position.y - lastY
                    lastX = change.position.x
                    lastY = change.position.y
                    if (horizontal == null && (abs(dx) > 8f || abs(dy) > 8f)) {
                        horizontal = abs(dx) > abs(dy)
                    }
                    when (horizontal) {
                        true -> totalX += dx
                        false -> totalY += dy
                        null -> {}
                    }
                    if (totalY >= threshold && totalY >= abs(totalX) * 1.5f) {
                        onPullDown?.invoke()
                        return@awaitEachGesture
                    }
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(pullDownModifier),
    ) {
        val viewportW = with(density) { maxWidth.toPx() }
        val viewportH = with(density) { maxHeight.toPx() }
        val centerX = viewportW / 2f
        val centerY = viewportH / 2f
        val screenRadius = hypot(viewportW, viewportH) / 2f
        // Flue：fisheyeMaxDistance = screenRadius × (fisheyeRangeRows.coerceIn(1,8) × 0.42)
        val maxDistance = (screenRadius * (4 * 0.42f)).coerceAtLeast(0.42f)

        // 从外部应用返回时重建这层节点，让 requestFocusOnHierarchyActive 重新执行（表冠恢复）
        val resumeTick = com.exefuer.launcher.rememberResumeTick()

        androidx.compose.runtime.key(resumeTick) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(
                    behavior = rotaryBehavior,
                    focusRequester = focusRequester,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(with(density) { contentHeightPx.toDp() }),
            ) {
                apps.forEachIndexed { index, app ->
                    val position = positions.getOrNull(index) ?: return@forEachIndexed
                    val baseX = centerX + position.x - iconPx / 2f
                    val baseY = gridTop + (position.y - minY) - iconPx / 2f
                    IconCell(
                        app = app,
                        onClick = { onOpen(app) },
                        modifier = Modifier
                            .offset { IntOffset(baseX.roundToInt(), baseY.roundToInt()) }
                            .size(ICON_SIZE)
                            .graphicsLayer {
                                // 图标中心的屏幕坐标（滚动值在 draw 阶段读，不触发重组）
                                val screenX = baseX + iconPx / 2f
                                val screenY = baseY + iconPx / 2f - scroll.value
                                val dx = screenX - centerX
                                val dy = screenY - centerY
                                val distance = hypot(dx, dy)

                                val scale = if (fisheyeStrengthPercent > 0) {
                                    fisheyeScale(
                                        distance = distance,
                                        maxDistance = maxDistance,
                                        maxScale = fisheyeCenterScale,
                                        minScale = minScale,
                                        smooth = fisheyeCenterScale > 1f,
                                    )
                                } else {
                                    1f
                                }
                                scaleX = scale
                                scaleY = scale
                                alpha = if (fisheyeStrengthPercent > 0) scale.coerceIn(0.24f, 1f) else 1f

                                // 边缘行横向压缩：越靠上/下，整行越往中线收
                                translationX = edgeSpacingCompressionHorizontalOffset(
                                    centerX = screenX,
                                    screenCenterX = centerX,
                                    rowDistanceFromCenter = dy,
                                    screenHeight = viewportH,
                                    strengthPercent = fisheyeStrengthPercent,
                                )
                            },
                    )
                }

            }
        }
        }

        // 上下边缘渐隐：滚出圆屏的图标淡出，而不是被圆边硬切
        val fadeColor = Color.Black
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(40.dp)
                .background(
                    Brush.verticalGradient(listOf(fadeColor, Color.Transparent)),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(56.dp)
                .background(
                    Brush.verticalGradient(listOf(Color.Transparent, fadeColor)),
                ),
        )
    }
}

/** Flue `fisheyeScale`：线性插值，中心 = `maxScale`，`maxDistance` 处 = `minScale`。 */
internal fun fisheyeScale(
    distance: Float,
    maxDistance: Float,
    maxScale: Float = 1f,
    minScale: Float = 0.45f,
    smooth: Boolean = false,
): Float {
    if (maxDistance <= 0f) return maxScale
    val t = (distance / maxDistance).coerceIn(0f, 1f)
    // smoothstep：中心/边缘变化更柔，不会出现「突然变小」的折线感
    val eased = if (smooth) t * t * (3f - 2f * t) else t
    return maxScale - (maxScale - minScale) * eased
}

/** Flue `fisheyeMinScale`：强度 100 → 0.58，强度 200 → 0.16。 */
internal fun fisheyeMinScale(strengthPercent: Int): Float {
    val strength = strengthPercent.coerceIn(0, 200) / 100f
    return (1f - 0.42f * strength).coerceIn(0.16f, 1f)
}

/**
 * Flue `edgeSpacingCompressionHorizontalOffset`：按竖向离屏幕中心的进度做平滑压缩，
 * 横向位移 = -(图标相对中线的偏置) × 压缩比例，最大 32%。
 */
internal fun edgeSpacingCompressionHorizontalOffset(
    centerX: Float,
    screenCenterX: Float,
    rowDistanceFromCenter: Float,
    screenHeight: Float,
    strengthPercent: Int,
): Float {
    if (screenHeight <= 0f) return 0f
    val horizontalDistance = centerX - screenCenterX
    if (abs(horizontalDistance) < 0.5f) return 0f
    val edgeProgress = (abs(rowDistanceFromCenter) / (screenHeight * 0.5f)).coerceIn(0f, 1f)
    val eased = edgeProgress * edgeProgress * (3f - 2f * edgeProgress)
    val strength = strengthPercent.coerceIn(0, 200) / 100f
    val compression = (0.18f * strength * eased).coerceIn(0f, 0.32f)
    return -horizontalDistance * compression
}

/**
 * Flue `generateHoneycombRows`：窄行/宽行交替，中心间距 = cellSize，行高 = cellSize·√3/2，
 * 整张网格的 Y 中心平移到 0。
 */
internal fun generateHoneycombRows(count: Int, narrowCols: Int, cellSize: Float): List<Offset> {
    if (count <= 0) return emptyList()
    val result = ArrayList<Offset>(count)
    val wideCols = narrowCols + 1
    val rowHeight = cellSize * sqrt(3f) / 2f

    var row = 0
    var placed = 0
    while (placed < count) {
        val isWideRow = row % 2 == 1
        val cols = if (isWideRow) wideCols else narrowCols
        val itemsInRow = minOf(cols, count - placed)
        val totalWidth = (cols - 1) * cellSize
        for (col in 0 until itemsInRow) {
            result.add(Offset(col * cellSize - totalWidth / 2f, row * rowHeight))
        }
        placed += itemsInRow
        row++
    }

    val totalHeight = (row - 1) * rowHeight
    val yOffset = totalHeight / 2f
    return result.map { Offset(it.x, it.y - yOffset) }
}

/** 单个图标格子：圆形裁切 + 点击启动（图标位图走 AppDirectory 缓存）。 */
@Composable
private fun IconCell(
    app: AppEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var icon by remember(app) {
        mutableStateOf<ImageBitmap?>(AppDirectory.icon(app, AppDirectory.HEX_ICON_PX, true))
    }
    LaunchedEffect(app) {
        if (icon == null) {
            AppDirectory.ensureIcons(listOf(app), AppDirectory.HEX_ICON_PX, true)
            icon = AppDirectory.icon(app, AppDirectory.HEX_ICON_PX, true)
        }
    }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.06f))
            .clickable(onClick = onClick),
    ) {
        icon?.let {
            Image(
                bitmap = it,
                contentDescription = app.label,
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape),
            )
        }
    }
}
