package com.exefuer.launcher.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.pager.VerticalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.ripple
import com.exefuer.launcher.R
import com.exefuer.launcher.theme.FacePalette
import com.exefuer.launcher.widgets.external.ExternalWidgetBinding
import com.exefuer.launcher.widgets.external.ExternalWidgetHost
import com.exefuer.launcher.widgets.external.toWatchWidget
import kotlin.math.abs
import kotlinx.coroutines.withTimeoutOrNull

/** 卡片固定高度：240dp 圆屏上，140dp 的卡片完整落在圆内（上下各留 50dp）。 */
internal val CardHeight = 140.dp

/** 上下留白：让相邻卡片露出这么多，静止时也有"前后卡更小"的堆叠感。 */
private val NeighborPeek = 50.dp

/** 页面底色：在表盘主色上压一层近黑，保证卡片浮得起来又不跳出整体色调。 */
fun widgetPageBackground(container: Color): Color =
    blendOver(container.copy(alpha = 0.22f), Color(0xFF0A0A0C))

/** 把 [foreground] 按自身 alpha 叠到 [background] 上。 */
fun blendOver(foreground: Color, background: Color): Color {
    val a = foreground.alpha
    return Color(
        red = foreground.red * a + background.red * (1 - a),
        green = foreground.green * a + background.green * (1 - a),
        blue = foreground.blue * a + background.blue * (1 - a),
        alpha = 1f,
    )
}

/**
 * 表盘右侧的「小组件」页：一页一张卡，卡片形状固定，右侧竖排页面指示点。
 *
 * 组件全部来自第三方应用（`widget-api` 协议），应用本身不再内置小组件；
 * 首次安装默认一个都不启用。
 *
 * 交互：
 * - 上下滑 / 表冠：翻页（表冠用 Wear 官方 `snapBehavior`，吸附与震动都由官方实现）；
 * - 长按页面：打开管理面板（开关 / 排序）；
 * - 卡片右上角 ×：把这张卡从翻页列表移除（＝关闭该组件）；
 * - 底部 +：添加组件（打开管理面板）；
 * - 向右滑 / 返回键：回到表盘。
 */
@Composable
fun WidgetPage(
    onClose: () -> Unit,
    /** 主页键计数器：面板打开时用来关面板。 */
    homeRequests: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val container = FacePalette.container.value
    val accent = FacePalette.accent.value

    // 第三方组件：进入页面时扫描一次（新装的应用下次进入就会出现），管理面板里也能手动刷新
    var externalBindings by remember { mutableStateOf(emptyList<ExternalWidgetBinding>()) }
    var discoveryToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(discoveryToken) {
        externalBindings = ExternalWidgetHost.discover(context)
    }

    val allWidgets = remember(externalBindings) {
        WidgetRegistry.all + externalBindings.map { binding -> binding.toWatchWidget(context) }
    }
    val knownIds = remember(allWidgets) { allWidgets.map { it.id } }

    var enabledIds by remember(knownIds) {
        mutableStateOf(WidgetPreferences.enabledIds(context, knownIds))
    }
    val widgets = remember(enabledIds, allWidgets) {
        enabledIds.mapNotNull { id -> allWidgets.firstOrNull { it.id == id } }
    }
    var managerVisible by remember { mutableStateOf(false) }
    // 编辑态：默认不显示 ×，长按后出现；5 秒无操作自动收起
    var editMode by remember { mutableStateOf(false) }
    var editTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(editMode, editTick) {
        if (editMode) {
            kotlinx.coroutines.delay(8_000L)
            editMode = false
        }
    }

    BackHandler {
        when {
            managerVisible -> managerVisible = false
            editMode -> editMode = false
            else -> onClose()
        }
    }

    // 主页键：先关面板；面板没开时由 LauncherRoot 把页面切回表盘
    LaunchedEffect(homeRequests) {
        if (homeRequests > 0) managerVisible = false
    }

    // 手指从右往左滑（内容向左）→ 回到表盘。
    // key 用 Unit：不要把每次重组新建的 lambda 当 key，否则滑到一半手势节点被重建。
    val closeCallback by rememberUpdatedState(onClose)
    val swipeModifier = if (managerVisible) {
        Modifier
    } else {
        Modifier.pointerInput(Unit) {
            val threshold = 52.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var totalX = 0f
                var horizontal: Boolean? = null
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dx = change.position.x - change.previousPosition.x
                    val dy = change.position.y - change.previousPosition.y
                    if (horizontal == null && (abs(dx) > 10f || abs(dy) > 10f)) {
                        horizontal = abs(dx) > abs(dy)
                    }
                    if (horizontal == true) totalX += dx
                }
                // 向右滑是系统返回手势，这里只承接「从右往左」的滑出
                if (horizontal == true && totalX < -threshold) closeCallback()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(widgetPageBackground(container))
            .then(swipeModifier),
    ) {
        // 同一时刻只挂一个「吃表冠」的滚动容器：
        // 管理屏打开时不再组合 pager，否则 pager 的 requestFocusOnHierarchyActive()
        // 会继续持有焦点，表冠就滚到看不见的列表上去了。
        if (managerVisible) {
            WidgetManagerScreen(
                widgets = allWidgets,
                enabledIds = enabledIds,
                accent = accent,
                onChange = { id, on ->
                    enabledIds = WidgetPreferences.setEnabled(context, id, on, knownIds)
                },
                onMove = { id, offset ->
                    enabledIds = WidgetPreferences.move(context, id, offset, knownIds)
                },
                onReset = { enabledIds = WidgetPreferences.reset(context, knownIds) },
                onRefreshProviders = { discoveryToken++ },
                onDismiss = { managerVisible = false },
            )
        } else if (widgets.isEmpty()) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "还没有小组件",
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "装好支持腕启小组件的应用后，长按页面进入编辑，再翻到「管理小组件」",
                    color = Color.White.copy(alpha = 0.42f),
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            WidgetListPage(
                widgets = widgets,
                container = container,
                accent = accent,
                onRemove = { id ->
                    enabledIds = WidgetPreferences.setEnabled(context, id, false, knownIds)
                },
                onLongPress = {
                    editMode = true
                    editTick++
                },
                editMode = editMode,
                onEditConsumed = { editTick++ },
                onManage = {
                    editMode = false
                    managerVisible = true
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 官方 Wear 分页：`VerticalPager` 自带 `rotaryScrollableBehavior` 参数，
 * 表冠直接挂 `RotaryScrollableDefaults.snapBehavior(pagerState)`（吸附 + 震动由官方实现）。
 */
@OptIn(ExperimentalWearFoundationApi::class)
@Composable
private fun WidgetPager(
    widgets: List<WatchWidget>,
    container: Color,
    accent: Color,
    onRemove: (String) -> Unit,
    onLongPress: () -> Unit,
    editMode: Boolean,
    onEditConsumed: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 编辑态时末尾多一页「管理小组件」，平时不出现
    val pageCount = widgets.size + if (editMode) 1 else 0
    val pagerState = rememberPagerState(initialPage = 0) { pageCount }
    val focusRequester = remember { FocusRequester() }

    // 从外部应用返回时重建 pager 节点，让 requestFocusOnHierarchyActive 重新执行（表冠恢复）
    val resumeTick = com.exefuer.launcher.rememberResumeTick()

    // 表冠翻页：自己实现（官方 snapBehavior 自带震动，这里要静音）
    val rotaryThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
    val pagerRotary = remember(pagerState, rotaryThreshold, pageCount) {
        object : androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior {
            private var accumulated = 0f

            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                accumulated += delta
                if (kotlin.math.abs(accumulated) < rotaryThreshold) return
                val step = if (accumulated > 0f) 1 else -1
                accumulated = 0f
                val target = (pagerState.currentPage + step).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                if (target != pagerState.currentPage) pagerState.animateScrollToPage(target)
            }
        }
    }

    androidx.compose.runtime.key(resumeTick) {
    VerticalPager(
        state = pagerState,
        modifier = modifier
            .requestFocusOnHierarchyActive()
            .then(WidgetPageLongPressModifier(onLongPress)),
        contentPadding = PaddingValues(horizontal = 26.dp, vertical = NeighborPeek),
        // 表冠：一次一格翻页，不带震动
        rotaryScrollableBehavior = pagerRotary,
    ) { index ->
        // 最后一页（仅编辑态存在）：管理小组件卡片
        if (index >= widgets.size) {
            ManageCard(
                container = container,
                accent = accent,
                onClick = onManage,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val offset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                        val distance = abs(offset).coerceIn(0f, 1f)
                        val scale = 1f - 0.16f * distance
                        scaleX = scale
                        scaleY = scale
                        alpha = 1f - 0.40f * distance
                        transformOrigin = TransformOrigin(
                            pivotFractionX = 0.5f,
                            pivotFractionY = if (offset < 0f) 0f else 1f,
                        )
                    },
            )
            return@VerticalPager
        }
        val widget = widgets[index]
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 翻页缩放动画：离当前页越远，卡片越小、越淡（读 pager 状态在 draw 阶段，不触发重组）
                .graphicsLayer {
                    val offset = (pagerState.currentPage - index) + pagerState.currentPageOffsetFraction
                    val distance = abs(offset).coerceIn(0f, 1f)
                    val scale = 1f - 0.16f * distance
                    scaleX = scale
                    scaleY = scale
                    alpha = 1f - 0.40f * distance
                    // 相邻页朝「当前页那一侧」收，看起来像从后面抽出来
                    transformOrigin = TransformOrigin(
                        pivotFractionX = 0.5f,
                        pivotFractionY = if (offset < 0f) 0f else 1f,
                    )
                },
        ) {
            WidgetCard(
                widget = widget,
                container = container,
                accent = accent,
                modifier = Modifier.fillMaxSize(),
            ) {
                widget.body()
            }
            // 编辑态才有右上角 ×：移除这张卡（＝关闭该组件）
            if (editMode) Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 5.dp, end = 9.dp)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.26f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        onRemove(widget.id)
                        onEditConsumed()
                    }
                    .semantics { contentDescription = "移除${widget.title}" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "×",
                    color = Color.White.copy(alpha = 0.88f),
                    fontSize = 13.sp,
                )
            }
        }
    }
    }
}

/**
 * 长按检测：在 Initial 阶段旁听、不消费事件，所以卡片内按钮和翻页都照常工作。
 * 按下后等 `longPressTimeout`：超时＝长按；期间抬手或移动超过 touch slop 就放弃。
 */
internal fun WidgetPageLongPressModifier(onLongPress: () -> Unit): Modifier = Modifier.pointerInput(Unit) {
    val touchSlop = viewConfiguration.touchSlop
    val timeout = viewConfiguration.longPressTimeoutMillis
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val released = withTimeoutOrNull(timeout) {
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                if (!change.pressed) return@withTimeoutOrNull true
                if ((change.position - down.position).getDistance() > touchSlop) return@withTimeoutOrNull true
            }
            @Suppress("UNREACHABLE_CODE")
            true
        }
        if (released == null) onLongPress()
    }
}

/** 卡片外壳：形状固定，底色/描边/标题栏由宿主统一提供；第三方可覆盖背景与文字色。 */
@Composable
fun WidgetCard(
    widget: WatchWidget,
    container: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(26.dp)
    val chrome = widget.chrome
    // 提供方给了文字色（浅色背景）时标题也跟随，避免"深色正文 + 白色标题"的割裂
    val titleColor = (chrome?.contentColor ?: Color.White).copy(alpha = 0.62f)
    Column(
        modifier = modifier
            .clip(shape)
            .widgetBackground(
                background = chrome?.background,
                fallback = container,
                scrim = chrome?.scrim ?: 0f,
            )
            .border(1.dp, accent.copy(alpha = 0.18f), shape)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WidgetIcon(widget = widget, tint = accent, sizeDp = 12)
            Spacer(Modifier.width(5.dp))
            Text(
                text = widget.title,
                color = titleColor,
                fontSize = 10.sp,
            )
        }
        Spacer(Modifier.height(3.dp))
        // 内容区占满卡片剩余高度：形状固定，内容超出由提供方自己收敛（预算见接入文档）
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            content = content,
        )
    }
}

/** 卡片标题栏图标：第三方可以用 emoji、自己提供的图标（已栅格化）或矢量资源。 */
@Composable
internal fun WidgetIcon(widget: WatchWidget, tint: Color, sizeDp: Int) {
    val image = widget.iconImage
    val emoji = widget.iconEmoji
    when {
        image != null -> Image(
            bitmap = image,
            contentDescription = null,
            modifier = Modifier.size(sizeDp.dp),
            contentScale = ContentScale.Fit,
        )

        emoji != null -> Text(
            text = emoji,
            fontSize = (sizeDp * 0.92f).sp,
            color = tint,
        )

        widget.iconRes != 0 -> Icon(
            painter = painterResource(widget.iconRes),
            contentDescription = null,
            modifier = Modifier.size(sizeDp.dp),
            tint = tint,
        )
    }
}

/**
 * 卡片背景修饰符：纯色 / 渐变 / 图片三种，图片按等比裁切铺满并叠 [scrim]。
 */
internal fun Modifier.widgetBackground(
    background: WidgetBackground?,
    fallback: Color,
    scrim: Float,
): Modifier {
    if (background == null) return background(fallback)
    return drawBehind {
        when (background) {
            is WidgetBackground.Solid -> drawRect(background.color)

            is WidgetBackground.Gradient -> {
                val rad = Math.toRadians(background.angleDegrees.toDouble())
                val dx = kotlin.math.cos(rad).toFloat()
                val dy = kotlin.math.sin(rad).toFloat()
                val half = kotlin.math.hypot(size.width.toDouble(), size.height.toDouble()).toFloat() / 2f
                val center = center
                drawRect(
                    brush = Brush.linearGradient(
                        colors = background.colors,
                        start = Offset(center.x - dx * half, center.y - dy * half),
                        end = Offset(center.x + dx * half, center.y + dy * half),
                    ),
                )
                if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
            }

            is WidgetBackground.Artwork -> {
                val image = background.image
                val scale = maxOf(
                    size.width / image.width.toFloat(),
                    size.height / image.height.toFloat(),
                )
                val drawWidth = image.width * scale
                val drawHeight = image.height * scale
                drawImage(
                    image = image,
                    dstOffset = IntOffset(
                        ((size.width - drawWidth) / 2f).toInt(),
                        ((size.height - drawHeight) / 2f).toInt(),
                    ),
                    dstSize = IntSize(drawWidth.toInt(), drawHeight.toInt()),
                    alpha = 1f,
                )
                if (scrim > 0f) drawRect(Color.Black.copy(alpha = scrim))
            }
        }
    }
}

/** 编辑态末尾的「管理小组件」页：点开管理面板（开关 / 排序 / 恢复默认 / 重扫）。 */
@Composable
internal fun ManageCard(
    container: Color,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(container.copy(alpha = 0.92f))
            .border(1.dp, accent.copy(alpha = 0.18f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            )
            .semantics { contentDescription = "管理小组件" }
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = null,
                tint = accent.copy(alpha = 0.9f),
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "管理小组件",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "开关 / 排序 / 重新扫描",
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun EmptyState(accent: Color, onManage: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "还没有小组件",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "装好支持腕启小组件的应用后，长按页面进入编辑，再翻到「管理小组件」",
                color = Color.White.copy(alpha = 0.42f),
                fontSize = 9.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f))
                    .clickable(onClick = onManage)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(text = "去管理", color = accent, fontSize = 11.sp)
            }
        }
    }
}