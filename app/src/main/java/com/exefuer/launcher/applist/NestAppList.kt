package com.exefuer.launcher.applist

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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

    // 点击底部入口 → 完整应用列表：
    // 1) 中心图标消失、四周图标向外辐射扩散淡出；2) 完整应用列表随后「冒」出来
    var fullList by remember { mutableStateOf(false) }
    var listTransitionActive by remember { mutableStateOf(false) }
    val disperseProgress = remember { Animatable(0f) }
    val listAppear = remember { Animatable(0f) }
    val navScope = rememberCoroutineScope()
    val openFullList: () -> Unit = {
        if (!fullList && !listTransitionActive) {
            listTransitionActive = true
            navScope.launch {
                // 1) 先扩散到 65%：中心图标消失、四周图标加速向外（ease-in 像被弹开）
                disperseProgress.animateTo(
                    targetValue = 0.65f,
                    animationSpec = tween(
                        durationMillis = 240,
                        easing = CubicBezierEasing(0.3f, 0f, 0.7f, 1f),
                    ),
                )
                // 2) 剩余扩散与完整列表「回弹冒出」同时进行，避免中间黑屏干等
                kotlinx.coroutines.coroutineScope {
                    launch {
                        disperseProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = 280,
                                easing = CubicBezierEasing(0.35f, 0f, 0.65f, 1f),
                            ),
                        )
                    }
                    launch {
                        listAppear.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.42f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                }
                fullList = true
                listTransitionActive = false
                disperseProgress.snapTo(0f)
                listAppear.snapTo(0f)
            }
        }
    }
    val closeFullList: () -> Unit = {
        if (fullList && !listTransitionActive) fullList = false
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
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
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
        // 位置对齐参考应用 MeoWearLauncher 的动态网格（368 单位坐标）：
        // 上/下 104，左右 ±90，上下 ±52
        val unitDp = side / 368f
        val ring = unitDp * 104f
        val diagX = unitDp * 90f
        val diagY = unitDp * 52f

        val density = LocalDensity.current
        val sidePx = with(density) { side.toPx() }
        val unitPx = sidePx / 368f
        val ringPx = 104f * unitPx
        val diagXPx = 90f * unitPx
        val diagYPx = 52f * unitPx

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

        // 参考应用 DynamicGridRebound 的橡皮筋拖动：
        // - 径向阻力：maxTravel = 36/368 屏宽、dragGain = 0.8（越拖越难拉）；
        // - 每个图标按 depth 拖尾：中心 1.0 领先，上 .76、两侧 .86、下侧 .92、入口 .70；
        // - 松手后按释放速度做 spring(dampingRatio .58, stiffness 130) 回弹。
        val dragOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
        val scope = rememberCoroutineScope()
        var settleJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
        val maxTravel = 36f * unitPx
        val dragTopDepth = 0.76f
        val dragSideDepth = 0.86f
        val dragLowerSideDepth = 0.92f
        val dragEntryDepth = 0.70f

        val dragModifier = Modifier.pointerInput(unitPx) {
            var raw = Offset.Zero
            var lastPosition = Offset.Zero
            val velocityTracker = androidx.compose.ui.input.pointer.util.VelocityTracker()
            detectDragGestures(
                onDragStart = {
                    settleJob?.cancel()
                    raw = nestDragUnproject(dragOffset.value, maxTravel)
                    velocityTracker.resetTracking()
                },
                onDragEnd = {
                    velocityTracker.addPosition(android.os.SystemClock.uptimeMillis(), lastPosition)
                    val velocity = velocityTracker.calculateVelocity()
                    val initial = nestReleaseVelocity(
                        raw = raw,
                        velocity = Offset(velocity.x, velocity.y),
                        maxTravel = maxTravel,
                    )
                    settleJob = scope.launch {
                        dragOffset.animateTo(
                            targetValue = Offset.Zero,
                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 130f),
                            initialVelocity = initial,
                        )
                    }
                },
                onDragCancel = {
                    settleJob?.cancel()
                    settleJob = scope.launch {
                        dragOffset.animateTo(
                            targetValue = Offset.Zero,
                            animationSpec = spring(dampingRatio = 0.58f, stiffness = 130f),
                        )
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    raw += dragAmount
                    lastPosition = change.position
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    val projected = nestDragProject(raw, maxTravel)
                    scope.launch { dragOffset.snapTo(projected) }
                },
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(dragModifier),
        ) {
            slotOffsets.forEachIndexed { index, (dx, dy) ->
                val slotOffsetPx = slotOffsetsPx[index]
                val dragDepth = when (index) {
                    0 -> dragTopDepth
                    1, 2 -> dragSideDepth
                    4, 5 -> dragLowerSideDepth
                    else -> 1f
                }
                val iconDrag = dragOffset.value * dragDepth
                val slotModifier = Modifier
                    .offset(
                        x = baseLeft + dx.dp,
                        y = baseTop + dy.dp,
                    )
                    .size(iconSize)
                    .graphicsLayer {
                        val fisheye = nestFisheyeScale(
                            slotOffset = slotOffsetPx,
                            dragOffset = iconDrag,
                            maxDist = fisheyeMaxDist,
                            maxScale = fisheyeMaxScale,
                            minScale = fisheyeMinScale,
                        )
                        val dp = disperseProgress.value.coerceIn(0f, 1f)
                        if (index == 3) {
                            // 中心图标：从 0 弹出（spring 带一点回弹）；进列表时先消失
                            val pop = centerPop.value
                            val gone = (dp / 0.55f).coerceIn(0f, 1f)
                            translationX = iconDrag.x
                            translationY = iconDrag.y
                            scaleX = fisheye * pop * (1f - gone)
                            scaleY = fisheye * pop * (1f - gone)
                            alpha = pop.coerceIn(0f, 1f) * (1f - gone)
                        } else {
                            // 四周图标：从屏幕外沿半径方向由外向内滑入；进列表时向外辐射扩散
                            val t = enterFade.value
                            val extra = sidePx * 0.35f * (1f - t)
                            val explode = sidePx * 0.55f * dp
                            val unitX = slotOffsetPx.x / ringPx
                            val unitY = slotOffsetPx.y / ringPx
                            translationX = unitX * (extra + explode) + iconDrag.x
                            translationY = unitY * (extra + explode) + iconDrag.y
                            scaleX = fisheye
                            scaleY = fisheye
                            alpha = t * (1f - dp)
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
                        val entryDrag = dragOffset.value * dragEntryDepth
                        val fisheye = nestFisheyeScale(
                            slotOffset = entryOffsetPx,
                            dragOffset = entryDrag,
                            maxDist = fisheyeMaxDist,
                            maxScale = fisheyeMaxScale,
                            minScale = fisheyeMinScale,
                        )
                        // 入口在底部，属于「四周」：由下向外向内滑入；进列表时向外辐射扩散
                        val t = enterFade.value
                        val dp = disperseProgress.value.coerceIn(0f, 1f)
                        val extra = sidePx * 0.35f * (1f - t)
                        val explode = sidePx * 0.55f * dp
                        translationX = entryOffsetPx.x / ringPx * (extra + explode) + entryDrag.x
                        translationY = entryOffsetPx.y / ringPx * (extra + explode) + entryDrag.y
                        scaleX = fisheye
                        scaleY = fisheye
                        alpha = t * (1f - dp)
                    },
            )
        }

    }

        // 完整列表层：四周图标散开后「冒」出来（缩放 + 淡入，带轻微回弹）
        if (listTransitionActive) {
            IconGridAppList(
                apps = apps,
                onOpen = onOpen,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = listAppear.value.coerceIn(0f, 1f)
                        alpha = t
                        val s = 0.45f + 0.55f * t
                        scaleX = s
                        scaleY = s
                    },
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

// ---- 参考应用 DynamicGridRebound 的橡皮筋拖动（像素坐标，maxTravel 为 36/368 屏宽） ----

/** 越拖越难拉：factor = maxTravel * dragGain / (maxTravel + distance * dragGain)，dragGain = 0.8。 */
private fun nestDragProject(raw: Offset, maxTravel: Float): Offset {
    val gain = 0.8f
    val distance = raw.getDistance()
    val factor = maxTravel * gain / (maxTravel + distance * gain)
    return raw * factor
}

/** 松手重新按下时从当前显示位置反推未投影的原始位移，避免跳变（DynamicGridRebound.unproject）。 */
private fun nestDragUnproject(displayed: Offset, maxTravel: Float): Offset {
    val gain = 0.8f
    val distance = displayed.getDistance().coerceAtMost(maxTravel - 0.01f)
    val factor = maxTravel / (gain * (maxTravel - distance))
    return displayed * factor
}

/** 把松手速度经过橡皮筋曲线变换，并限制最大速度（85 逻辑单位/秒 ≈ 8.3 屏宽/秒）。 */
private fun nestReleaseVelocity(raw: Offset, velocity: Offset, maxTravel: Float): Offset {
    val gain = 0.8f
    val distance = raw.getDistance()
    val denominator = maxTravel + gain * distance
    val factor = maxTravel * gain / denominator
    val radial = if (distance > 0.001f) {
        maxTravel * gain * gain * (raw.x * velocity.x + raw.y * velocity.y) /
            (distance * denominator * denominator)
    } else {
        0f
    }
    val dx = factor * velocity.x - radial * raw.x
    val dy = factor * velocity.y - radial * raw.y
    val cap = maxTravel * 85f / 36f
    val magnitude = kotlin.math.hypot(dx, dy)
    return if (magnitude > cap && magnitude > 0f) {
        Offset(dx * cap / magnitude, dy * cap / magnitude)
    } else {
        Offset(dx, dy)
    }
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
