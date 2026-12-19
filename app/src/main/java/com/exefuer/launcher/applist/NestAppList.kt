package com.exefuer.launcher.applist

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import com.exefuer.launcher.R
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.data.AppEntry
import com.exefuer.launcher.hex.IconGridAppList
import com.exefuer.launcher.rememberResumeTick
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.roundToInt

/** 每页显示的应用数：6 个应用位（中心 1 + 外围 6 去掉底部入口）。 */
private const val APPS_PER_PAGE = 6

/** 编辑模式：图标直径 */
private val EDIT_ICON_SIZE = 38.dp

/** 编辑模式：X 徽章直径 */
private val EDIT_BADGE_SIZE = 17.dp

/**
 * 「巢」应用列表：黑底对称七宫格。
 *
 * 槽位（相对屏幕中心）：
 * - 正上、左上、右上、中心、左下、右下 = 6 个应用位，按「从上到下、从左到右」填充：
 *   正上 → 左上 → 右上 → 中心 → 左下 → 右下；
 * - 正下方居中的槽位固定为「进入完整应用列表」入口；
 * - 不足 6 个时剩余槽位留空（淡色空圆）；最多只显示前 6 个应用，不翻页。
 *
 * **长按**任意图标进入编辑模式（3/4 交替蜂窝网格 + X 卸载徽章 + 底部「完成」按钮）。
 * 点击入口后显示完整应用列表（基于「图标」风格，鱼眼更强）。
 */
@OptIn(ExperimentalWearFoundationApi::class)
@Composable
fun NestAppList(
    apps: List<AppEntry>,
    onOpen: (AppEntry) -> Unit,
    onClose: (() -> Unit)? = null,
    onUninstall: ((AppEntry) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var showEditMode by remember { mutableStateOf(false) }

    // 进入巢的转场（两步同时进行）：
    // 1) 表盘（背景）逐渐变黑；2) 中心图标冒出、四周图标由外向内滑入
    val enterFade = remember { Animatable(0f) }
    val centerPop = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.coroutineScope {
            launch {
                enterFade.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(
                        durationMillis = 420,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
            launch {
                centerPop.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = 0.55f,
                        stiffness = Spring.StiffnessLow,
                    ),
                )
            }
        }
    }

    // 点击底部入口 → 完整应用列表：入口白色光环扩散 → 巢整体模糊淡出、完整列表模糊淡入
    var fullList by remember { mutableStateOf(false) }
    var listTransitionActive by remember { mutableStateOf(false) }
    val listProgress = remember { Animatable(0f) }
    val ringProgress = remember { Animatable(0f) }
    val navScope = rememberCoroutineScope()
    val openFullList: () -> Unit = {
        if (!fullList && !listTransitionActive) {
            listTransitionActive = true
            navScope.launch {
                // 1) 入口按钮白色光环向外扩散
                ringProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                )
                ringProgress.snapTo(0f)
                // 2) 巢模糊淡出，完整列表模糊淡入（同时进行）
                listProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
                )
                fullList = true
                listTransitionActive = false
                listProgress.snapTo(0f)
            }
        }
    }
    val closeFullList: () -> Unit = {
        if (fullList && !listTransitionActive) {
            listTransitionActive = true
            navScope.launch {
                listProgress.snapTo(1f)
                listProgress.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
                )
                fullList = false
                listTransitionActive = false
                listProgress.snapTo(0f)
            }
        }
    }
    // 模糊分 4 档，避免逐帧重组整个列表
    val blurSteps by remember {
        androidx.compose.runtime.derivedStateOf {
            (listProgress.value * 4f).coerceIn(0f, 4f).toInt()
        }
    }

    if (fullList || listTransitionActive) {
        BackHandler {
            if (fullList && !listTransitionActive) closeFullList()
        }
    }

    // 编辑模式优先级最高
    if (showEditMode) {
        BackHandler { showEditMode = false }
        NestEditMode(
            apps = apps,
            onUninstall = { app -> onUninstall?.invoke(app) },
            onDone = { showEditMode = false },
            modifier = modifier,
        )
        return
    }

    if (fullList && !listTransitionActive) {
        IconGridAppList(
            apps = apps,
            onOpen = onOpen,
            modifier = modifier,
            onClose = { closeFullList() },
            // 「图标」风格基础上加强鱼眼：中心更大、边缘更小、过渡用 smoothstep
            fisheyeStrengthPercent = 150,
            fisheyeCenterScale = 1.18f,
            cellSpacingFactor = 1.16f,
        )
        return
    }

    // 巢主视图只显示前 6 个应用，不再翻页
    val pageApps = apps.take(APPS_PER_PAGE)

    // 巢主界面既不滚动也不翻页：必须挂一个「吃掉表冠」的行为，
    // 否则表冠增量会穿透到后面的表盘 Pager（顺时针会误开控制中心）
    val focusRequester = remember { FocusRequester() }
    val swallowRotary = remember {
        object : androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior {
            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                // 空实现：只吞掉事件，不做任何动作
            }
        }
    }
    val resumeTick = rememberResumeTick()

    androidx.compose.runtime.key(resumeTick) {
    Box(modifier = modifier.fillMaxSize()) {
        // 转场时垫一层纯黑，避免下层表盘从淡出的巢/淡入的列表后面透出来
        if (listTransitionActive) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // 转场时巢整体模糊淡出（t=0 时保持原样）
                val t = listProgress.value.coerceIn(0f, 1f)
                alpha = 1f - t
                val s = 1f + 0.05f * t
                scaleX = s
                scaleY = s
            }
            .then(
                if (blurSteps > 0) {
                    Modifier.blur((blurSteps / 4f * 16f).dp)
                } else {
                    Modifier
                },
            )
            .requestFocusOnHierarchyActive()
            .rotaryScrollable(behavior = swallowRotary, focusRequester = focusRequester),
    ) {
        // 表盘逐渐变黑：黑色遮罩从透明渐变到不透明（透明时能看到后面的表盘）
        // 注意顺序：graphicsLayer 必须在 background 之前，alpha 才会作用到背景本身
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = enterFade.value }
                .background(Color.Black),
        )

        val side = minOf(maxWidth, maxHeight)
        val iconSize = side * 0.24f
        val ring = side * 0.29f
        val diagX = ring * 0.866f
        val diagY = ring * 0.5f

        val density = LocalDensity.current
        val sidePx = with(density) { side.toPx() }
        val ringPx = sidePx * 0.29f
        val diagXPx = ringPx * 0.866f
        val diagYPx = ringPx * 0.5f

        // 鱼眼：屏幕中心的图标最大（1.16x），向外圈逐渐缩小（0.86x）
        val fisheyeMaxDist = ringPx * 1.2f
        val fisheyeMaxScale = 1.16f
        val fisheyeMinScale = 0.86f

        // 应用位（不含底部入口），顺序 = 视觉上的「从上到下、从左到右」
        val slotOffsets = listOf(
            0f to -ring.value,       // 正上
            -diagX.value to -diagY.value, // 左上
            diagX.value to -diagY.value,  // 右上
            0f to 0f,                // 中心
            -diagX.value to diagY.value,  // 左下
            diagX.value to diagY.value,   // 右下
        )
        // 槽位相对屏幕中心的偏移（px），用于计算每个图标的鱼眼缩放
        val slotOffsetsPx = listOf(
            Offset(0f, -ringPx),
            Offset(-diagXPx, -diagYPx),
            Offset(diagXPx, -diagYPx),
            Offset.Zero,
            Offset(-diagXPx, diagYPx),
            Offset(diagXPx, diagYPx),
        )
        val entryOffsetPx = Offset(0f, ringPx)

        // 图标/槽位左上角基准（让图标中心正好落在屏幕中心）
        val baseLeft = (maxWidth - iconSize) / 2
        val baseTop = (maxHeight - iconSize) / 2

        // 整个六边形可以拖动，但限定在半径 maxDrag 内；松手后弹回中心
        val maxDrag = with(density) { (side * 0.12f).toPx() }
        val dragOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
        val scope = rememberCoroutineScope()
        val settleBack: () -> Unit = {
            scope.launch {
                dragOffset.animateTo(
                    targetValue = Offset.Zero,
                    animationSpec = spring(
                        dampingRatio = 0.65f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        }
        val dragModifier = Modifier.pointerInput(maxDrag) {
            detectDragGestures(
                onDragEnd = { settleBack() },
                onDragCancel = { settleBack() },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val newOffset = dragOffset.value + dragAmount
                    val length = newOffset.getDistance()
                    val clamped = if (length > maxDrag && length > 0f) {
                        newOffset * (maxDrag / length)
                    } else {
                        newOffset
                    }
                    scope.launch { dragOffset.snapTo(clamped) }
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = dragOffset.value.x
                    translationY = dragOffset.value.y
                }
                .then(dragModifier),
        ) {
            slotOffsets.forEachIndexed { index, (dx, dy) ->
                val slotOffsetPx = slotOffsetsPx[index]
                val slotModifier = Modifier
                    .offset(
                        x = baseLeft + dx.dp,
                        y = baseTop + dy.dp,
                    )
                    .size(iconSize)
                    .graphicsLayer {
                        val fisheye = nestFisheyeScale(
                            slotOffset = slotOffsetPx,
                            dragOffset = dragOffset.value,
                            maxDist = fisheyeMaxDist,
                            maxScale = fisheyeMaxScale,
                            minScale = fisheyeMinScale,
                        )
                        if (index == 3) {
                            // 中心图标：从 0 弹出（spring 带一点回弹）
                            val pop = centerPop.value
                            scaleX = fisheye * pop
                            scaleY = fisheye * pop
                            alpha = pop.coerceIn(0f, 1f)
                        } else {
                            // 四周图标：从屏幕外沿半径方向由外向内滑入
                            val t = enterFade.value
                            val extra = sidePx * 0.35f * (1f - t)
                            val unitX = slotOffsetPx.x / ringPx
                            val unitY = slotOffsetPx.y / ringPx
                            translationX = unitX * extra
                            translationY = unitY * extra
                            scaleX = fisheye
                            scaleY = fisheye
                            alpha = t
                        }
                    }
                val app = pageApps.getOrNull(index)
                if (app != null) {
                    NestAppIcon(
                        app = app,
                        onClick = { onOpen(app) },
                        onLongClick = { showEditMode = true },
                        modifier = slotModifier,
                    )
                } else {
                    NestEmptySlot(modifier = slotModifier)
                }
            }

            // 底部居中的入口：进入完整应用列表
            NestEntryIcon(
                onClick = openFullList,
                glyphSize = iconSize * 0.5f,
                modifier = Modifier
                    .offset(
                        x = baseLeft,
                        y = baseTop + ring,
                    )
                    .size(iconSize)
                    .graphicsLayer {
                        val fisheye = nestFisheyeScale(
                            slotOffset = entryOffsetPx,
                            dragOffset = dragOffset.value,
                            maxDist = fisheyeMaxDist,
                            maxScale = fisheyeMaxScale,
                            minScale = fisheyeMinScale,
                        )
                        // 入口在底部，属于「四周」：由下向外向内滑入
                        val t = enterFade.value
                        val extra = sidePx * 0.35f * (1f - t)
                        translationX = entryOffsetPx.x / ringPx * extra
                        translationY = entryOffsetPx.y / ringPx * extra
                        scaleX = fisheye
                        scaleY = fisheye
                        alpha = t
                    },
            )
        }

        // 入口按钮被按下：白色光环向外扩散，衔接进入完整列表的转场
        Canvas(modifier = Modifier.fillMaxSize()) {
            val p = ringProgress.value
            if (p > 0f) {
                val widthPx = size.width
                val heightPx = size.height
                val iconSizePx = sidePx * 0.24f
                val cx = (widthPx - iconSizePx) / 2f + iconSizePx / 2f + dragOffset.value.x
                val cy = (heightPx - iconSizePx) / 2f + ringPx + iconSizePx / 2f + dragOffset.value.y
                val entryScale = nestFisheyeScale(
                    slotOffset = entryOffsetPx,
                    dragOffset = dragOffset.value,
                    maxDist = fisheyeMaxDist,
                    maxScale = fisheyeMaxScale,
                    minScale = fisheyeMinScale,
                )
                val startR = iconSizePx / 2f * entryScale
                val r = startR * (1f + 1.8f * p)
                drawCircle(
                    color = Color.White.copy(alpha = (1f - p) * 0.85f),
                    radius = r,
                    center = Offset(cx, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()),
                )
            }
        }
    }

        // 完整列表层：模糊淡入（t=1 时清晰）；关闭时反向淡出
        if (listTransitionActive) {
            IconGridAppList(
                apps = apps,
                onOpen = onOpen,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = listProgress.value.coerceIn(0f, 1f)
                        alpha = t
                        val s = 0.95f + 0.05f * t
                        scaleX = s
                        scaleY = s
                    }
                    .then(
                        if (blurSteps < 4) {
                            Modifier.blur(((4 - blurSteps) / 4f * 16f).dp)
                        } else {
                            Modifier
                        },
                    ),
                onClose = { closeFullList() },
                fisheyeStrengthPercent = 150,
                fisheyeCenterScale = 1.18f,
                cellSpacingFactor = 1.16f,
            )
            // 转场期间屏蔽触摸，避免误触
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    },
            )
        }
    }
    }
}

// ==========================================
// 编辑模式：3/4 交替蜂窝 + X 卸载徽章 + 「完成」按钮
// ==========================================

/**
 * 编辑模式：展示全部应用，每个图标带 X 徽章（点击卸载），
 * 底部固定紫色「完成」按钮退出。表冠可滚动。
 */
@OptIn(ExperimentalWearFoundationApi::class)
@Composable
private fun NestEditMode(
    apps: List<AppEntry>,
    onUninstall: (AppEntry) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }

    val iconPx = with(density) { EDIT_ICON_SIZE.toPx() }
    val cellPx = iconPx * 1.12f        // 横向间距：略大于图标，留呼吸感
    val rowHeightPx = iconPx * 1.42f   // 纵向行高：比标准蜂窝高，容纳标签
    val gridTopPx = with(density) { 42.dp.toPx() }
    val doneSpacePx = with(density) { 56.dp.toPx() }  // 底部给「完成」按钮留的空间

    val positions = remember(apps.size, cellPx, rowHeightPx) {
        generateEditHoneycomb(apps.size, cellPx, rowHeightPx)
    }
    val minY = remember(positions) { positions.minOfOrNull { it.y } ?: 0f }
    val maxY = remember(positions) { positions.maxOfOrNull { it.y } ?: 0f }
    val contentHeightPx = gridTopPx * 2f + (maxY - minY) + iconPx + doneSpacePx

    val resumeTick = rememberResumeTick()
    val rotaryBehavior = RotaryScrollableDefaults.behavior(scrollState)

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(Color.Black),
    ) {
        val viewportW = with(density) { maxWidth.toPx() }
        val centerX = viewportW / 2f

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
                    apps.forEachIndexed { index, app ->
                        val pos = positions.getOrNull(index) ?: return@forEachIndexed
                        val baseX = centerX + pos.x - iconPx / 2f
                        val baseY = gridTopPx + (pos.y - minY) - iconPx / 2f

                        EditAppCell(
                            app = app,
                            onUninstall = { onUninstall(app) },
                            modifier = Modifier
                                .offset { IntOffset(baseX.roundToInt(), baseY.roundToInt()) },
                        )
                    }
                }
            }
        }

        // 上下边缘渐隐
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(32.dp)
                .background(Brush.verticalGradient(listOf(Color.Black, Color.Transparent))),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(52.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black))),
        )

        // 底部固定的「完成」按钮
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF7E57C2))
                    .clickable(onClick = onDone)
                    .padding(horizontal = 28.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "完成",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

/**
 * 3/4 交替蜂窝排布（行高可自定义），返回每个图标中心相对网格中心的偏移（Y 已居中）。
 */
private fun generateEditHoneycomb(
    count: Int,
    cellSize: Float,
    rowHeight: Float,
): List<Offset> {
    if (count <= 0) return emptyList()
    val result = ArrayList<Offset>(count)
    val narrowCols = 3
    val wideCols = 4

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

/** 编辑模式的单个格子：圆形图标 + 下方标签 + 右上角 X 徽章。 */
@Composable
private fun EditAppCell(
    app: AppEntry,
    onUninstall: () -> Unit,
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
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(EDIT_ICON_SIZE + EDIT_BADGE_SIZE / 2),
        ) {
            // 图标
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(EDIT_ICON_SIZE)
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
            // X 徽章：右上角，半浮出图标边缘
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .size(EDIT_BADGE_SIZE)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onUninstall),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "卸载 ${app.label}",
                    tint = Color.Black,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = app.label,
            color = Color.White.copy(alpha = 0.82f),
            fontSize = 8.sp,
            lineHeight = 9.5.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(EDIT_ICON_SIZE * 1.5f),
        )
    }
}

// ==========================================
// 巢主视图的组件
// ==========================================

/** 应用图标位：圆形裁切、无名称、点击启动、长按进入编辑模式。 */
@Composable
private fun NestAppIcon(
    app: AppEntry,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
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
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = "编辑应用",
            ),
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

/** 巢的鱼眼：按图标离屏幕中心的距离缩放（中心最大、向外平滑缩小，随拖动实时变化）。 */
private fun nestFisheyeScale(
    slotOffset: Offset,
    dragOffset: Offset,
    maxDist: Float,
    maxScale: Float,
    minScale: Float,
): Float {
    if (maxDist <= 0f) return maxScale
    val distance = (slotOffset + dragOffset).getDistance()
    val t = (distance / maxDist).coerceIn(0f, 1f)
    val eased = t * t * (3f - 2f * t)
    return maxScale - (maxScale - minScale) * eased
}

/** 空槽位占位：与应用图标位同尺寸、同圆形的淡色圆，保持对称感。 */
@Composable
private fun NestEmptySlot(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.04f)),
    )
}

/** 底部入口：进入完整应用列表（九宫格图标）。 */
@Composable
private fun NestEntryIcon(
    onClick: () -> Unit,
    glyphSize: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_widget_apps),
            contentDescription = "完整应用列表",
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(glyphSize),
        )
    }
}
