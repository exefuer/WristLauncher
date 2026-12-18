package com.exefuer.launcher.applist

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Text
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.data.AppEntry
import com.exefuer.launcher.hex.edgeSpacingCompressionHorizontalOffset
import com.exefuer.launcher.hex.fisheyeMinScale
import com.exefuer.launcher.hex.fisheyeScale
import com.exefuer.launcher.rememberResumeTick
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 图标直径：所有图标同一个尺寸，缩放只由鱼眼（离屏幕中心远近）决定。 */
private val ICON_SIZE = 40.dp

/** 鱼眼强度（0–200）：0 = 关闭；130 = 中心 1.0、边缘约 0.45。 */
private const val FISHEYE_STRENGTH = 130

/**
 * 带标签的蜂窝网格（参考 Apple Watch 风格）：
 *
 * - 一行 3 个、一行 4 个交替；图标中心间距 = cellSize，行高适当加大容纳标签；
 * - 图标下方显示两行名称（鱼眼淡出后边缘图标自然看不清标签）；
 * - 鱼眼：离屏幕中心越远越小越淡（2D 距离，横竖同时）；
 * - 边缘行横向压缩：靠上/靠下的行整体向中线收；
 * - 上下边缘渐隐；
 * - 滚动：verticalScroll + 表冠。
 */
@Composable
fun LabelGridAppList(
    apps: List<AppEntry>,
    onOpen: (AppEntry) -> Unit,
    onToggleStyle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    accent: Color = Color.White,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }

    val iconPx = with(density) { ICON_SIZE.toPx() }
    // 横向间距：略大于图标直径，留出呼吸感
    val cellPx = iconPx * 1.1f
    // 纵向行高：比标准蜂窝（√3/2≈0.866）大，给标签留空间
    val rowHeightPx = iconPx * 1.35f
    val gridTop = with(density) { 48.dp.toPx() }

    val positions = remember(apps.size, cellPx, rowHeightPx) {
        generateHoneycombWithLabels(apps.size, cellPx, rowHeightPx)
    }
    val minY = remember(positions) { positions.minOfOrNull { it.y } ?: 0f }
    val maxY = remember(positions) { positions.maxOfOrNull { it.y } ?: 0f }

    // 底部留空间放「布局切换」按钮
    val toggleSpacePx = if (onToggleStyle != null) with(density) { 56.dp.toPx() } else 0f
    val contentHeightPx = gridTop * 2f + (maxY - minY) + iconPx + toggleSpacePx
    val minScale = fisheyeMinScale(FISHEYE_STRENGTH)

    val resumeTick = rememberResumeTick()
    val rotaryBehavior = RotaryScrollableDefaults.behavior(scrollState)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(Color.Black),
    ) {
        val viewportW = with(density) { maxWidth.toPx() }
        val viewportH = with(density) { maxHeight.toPx() }
        val centerX = viewportW / 2f
        val centerY = viewportH / 2f
        val screenRadius = hypot(viewportW, viewportH) / 2f
        val maxDistance = (screenRadius * (4 * 0.42f)).coerceAtLeast(0.42f)

        androidx.compose.runtime.key(resumeTick) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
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
                    // —— 应用图标 + 标签 ——
                    apps.forEachIndexed { index, app ->
                        val pos = positions.getOrNull(index) ?: return@forEachIndexed
                        val baseX = centerX + pos.x - iconPx / 2f
                        val baseY = gridTop + (pos.y - minY) - iconPx / 2f

                        LabelHoneycombCell(
                            app = app,
                            onClick = { onOpen(app) },
                            modifier = Modifier
                                .offset { IntOffset(baseX.roundToInt(), baseY.roundToInt()) }
                                .graphicsLayer {
                                    // 图标中心的屏幕坐标（滚动值在 draw 阶段读，不触发重组）
                                    val screenX = baseX + iconPx / 2f
                                    val screenY = baseY + iconPx / 2f - scrollState.value
                                    val dx = screenX - centerX
                                    val dy = screenY - centerY
                                    val distance = hypot(dx, dy)

                                    val scale = fisheyeScale(
                                        distance, maxDistance,
                                        maxScale = 1f,
                                        minScale = minScale,
                                    )
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = scale.coerceIn(0.22f, 1f)

                                    // 边缘行横向压缩
                                    translationX = edgeSpacingCompressionHorizontalOffset(
                                        centerX = screenX,
                                        screenCenterX = centerX,
                                        rowDistanceFromCenter = dy,
                                        screenHeight = viewportH,
                                        strengthPercent = FISHEYE_STRENGTH,
                                    )
                                },
                        )
                    }

                    // —— 「布局切换」按钮：固定在网格下方居中 ——
                    if (onToggleStyle != null) {
                        val toggleY = gridTop + (maxY - minY) + iconPx + with(density) { 6.dp.toPx() }
                        Box(
                            modifier = Modifier
                                .offset { IntOffset(0, toggleY.roundToInt()) }
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.White.copy(alpha = 0.12f))
                                    .clickable(onClick = onToggleStyle)
                                    .padding(horizontal = 18.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "布局切换",
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 上下边缘渐隐：滚出圆屏的图标淡出
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(36.dp)
                .background(Brush.verticalGradient(listOf(Color.Black, Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(52.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))),
        )
    }
}

/**
 * 蜂窝排布（3/4 交替、错位嵌套），行高可自定义（标准蜂窝 = cellSize·√3/2）。
 * 返回每个图标中心相对网格中心的偏移（Y 已居中）。
 */
private fun generateHoneycombWithLabels(
    count: Int,
    cellSize: Float,
    rowHeight: Float,
): List<Offset> {
    if (count <= 0) return emptyList()
    val result = ArrayList<Offset>(count)
    val wideCols = 4
    val narrowCols = 3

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

/** 单个蜂窝格子：圆形图标 + 下方两行名称。 */
@Composable
private fun LabelHoneycombCell(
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
    Column(
        modifier = modifier.clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(ICON_SIZE)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.06f)),
        ) {
            icon?.let {
                Image(
                    bitmap = it,
                    contentDescription = app.label,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = app.label,
            color = Color.White.copy(alpha = 0.85f),
            fontSize = 7.sp,
            lineHeight = 8.5.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(ICON_SIZE * 1.4f),
        )
    }
}
