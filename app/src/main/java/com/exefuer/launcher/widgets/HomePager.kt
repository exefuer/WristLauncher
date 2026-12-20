package com.exefuer.launcher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.curvedText
import com.exefuer.launcher.theme.FacePalette
import com.exefuer.launcher.widgets.external.ExternalWidgetBinding
import com.exefuer.launcher.widgets.external.ExternalWidgetHost
import com.exefuer.launcher.widgets.external.toWatchWidget

/**
 * 主页 = 一个横向 Pager（跟手）：
 * 第 0 页表盘，第 1..n 页小组件；没有小组件时第 1 页是提示/管理入口。
 *
 * 注意：**不要**用 resumeTick 之类的东西给 Pager 重新建节点，
 * 否则每次回到前台表盘都会重新加载，表现成「先闪一下内置表盘」。
 */
@OptIn(ExperimentalWearFoundationApi::class)
@Composable
fun HomePager(
    modifier: Modifier = Modifier,
    /** 表盘页顺时针旋转表冠（打开控制中心）。 */
    onCrownClockwise: () -> Unit = {},
    /** 表盘页逆时针旋转表冠（打开通知中心）。 */
    onCrownCounterClockwise: () -> Unit = {},
    face: @Composable (active: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val container = FacePalette.container.value
    val accent = FacePalette.accent.value

    var externalBindings by remember { mutableStateOf(emptyList<ExternalWidgetBinding>()) }
    var discoveryToken by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(discoveryToken) {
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
    var editMode by remember { mutableStateOf(false) }
    var editTick by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(editMode, editTick) {
        if (editMode) {
            kotlinx.coroutines.delay(8_000L)
            editMode = false
        }
    }

    val emptyPage = widgets.isEmpty()
    // 第 0 页表盘，第 1 页是小组件列表（空时提示页），编辑态再追加一页管理入口
    val pageCount = 1 + 1 + if (editMode) 1 else 0
    val pagerState = rememberPagerState(initialPage = 0) { pageCount }

    // 表冠：第 0 页（表盘）交给两个抽屉，其它页翻页
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val rotaryThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
    val pagerRotary = remember(pagerState, rotaryThreshold, pageCount, haptics) {
        object : androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior {
            private var accumulated = 0f
            private var lastTrigger = 0L

            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                accumulated += delta
                if (kotlin.math.abs(accumulated) < rotaryThreshold) return
                val clockwise = accumulated > 0f
                accumulated = 0f

                if (pagerState.currentPage == 0) {
                    // 表盘页：顺时针 = 控制中心，逆时针 = 通知抽屉
                    if (timestampMillis - lastTrigger < 350L) return
                    lastTrigger = timestampMillis
                    haptics.performHapticFeedback(
                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                    )
                    if (clockwise) onCrownClockwise() else onCrownCounterClockwise()
                    return
                }

                val target = (pagerState.currentPage + if (clockwise) 1 else -1)
                    .coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                if (target == pagerState.currentPage) return
                haptics.performHapticFeedback(
                    androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                )
                pagerState.animateScrollToPage(target)
            }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            rotaryScrollableBehavior = pagerRotary,
        ) { page ->
            when {
                page == 0 -> {
                    // 表盘页：只有停在这一页时才吃表冠/手势
                    face(page == pagerState.currentPage)
                }

                page == 1 && !emptyPage -> {
                    // 小组件页：官方组件列表（TransformingLazyColumn），卡片自动水平居中
                    WidgetListPage(
                        widgets = widgets,
                        container = container,
                        accent = accent,
                        editMode = editMode,
                        onRemove = { widget ->
                            enabledIds = WidgetPreferences.setEnabled(context, widget.id, false, knownIds)
                            editTick++
                        },
                        onLongPress = {
                            editMode = true
                            editTick++
                        },
                    )
                }

                else -> {
                    EmptyOrManagePage(
                        container = container,
                        accent = accent,
                        empty = emptyPage,
                        onClick = {
                            if (emptyPage) {
                                managerVisible = true
                            } else {
                                editMode = false
                                managerVisible = true
                            }
                        },
                    )
                }
            }
        }

        if (managerVisible) {
            WidgetManagerScreen(
                widgets = allWidgets,
                enabledIds = enabledIds,
                accent = accent,
                onChange = { id, on -> enabledIds = WidgetPreferences.setEnabled(context, id, on, knownIds) },
                onMove = { id, offset -> enabledIds = WidgetPreferences.move(context, id, offset, knownIds) },
                onReset = { enabledIds = WidgetPreferences.reset(context, knownIds) },
                onRefreshProviders = { discoveryToken++ },
                onDismiss = { managerVisible = false },
            )
        }
    }
}

@Composable
private fun EmptyOrManagePage(
    container: Color,
    accent: Color,
    empty: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SolidColor(widgetPageBackground(container))),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (empty) "还没有小组件" else "管理小组件",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (empty) "装好支持腕启小组件的应用后，长按卡片可编辑" else "开启 / 排序 / 刷新",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            androidx.wear.compose.material3.Button(
                onClick = onClick,
                colors = androidx.wear.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = container,
                    contentColor = accent,
                ),
            ) { Text(if (empty) "去管理" else "打开管理") }
        }
    }
}

/** 小组件列表页：与通知中心一样的官方列表方法（AppScaffold + ScreenScaffold + TransformingLazyColumn）。 */
@Composable
private fun WidgetListPage(
    widgets: List<WatchWidget>,
    container: Color,
    accent: Color,
    editMode: Boolean,
    onRemove: (WatchWidget) -> Unit,
    onLongPress: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    // 列表沿用官方 AppScaffold/ScreenScaffold 方法，但不用它默认的顶部 TimeText（那是通知页面的时钟）
    AppScaffold(timeText = {}, containerColor = widgetPageBackground(container)) {
        ScreenScaffold(scrollState = listState) { contentPadding ->
            TransformingLazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(widgets, key = { it.id }) { widget ->
                    WidgetPageCard(
                        widget = widget,
                        container = container,
                        accent = accent,
                        editMode = editMode,
                        onRemove = { onRemove(widget) },
                        onLongPress = onLongPress,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec),
                    )
                }
            }
        }
    }
}

/** 单张小组件卡片：按提供的卡片代码（184dp 宽、26dp 圆角、#383043 底）展示。 */
@Composable
fun WidgetPageCard(
    widget: WatchWidget,
    container: Color,
    accent: Color,
    editMode: Boolean,
    onRemove: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    val chrome = widget.chrome
    // 卡片代码里的文字颜色：#F5E0FF（主文本）/ #D9C7E3（次文本）
    val primary = chrome?.contentColor ?: Color(0xFFF5E0FF)
    val variant = primary.copy(alpha = 0.78f)

    // 卡片代码里的时间（XXm 位置）：显示当前时间 HH:mm
    val timeText = androidx.compose.runtime.produceState(initialValue = "") {
        val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        while (true) {
            value = formatter.format(java.util.Date())
            kotlinx.coroutines.delay(15_000L)
        }
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                if (transformation != null) {
                    with(transformation) {
                        applyContainerTransformation()
                        applyContentTransformation()
                    }
                }
            }
            .then(WidgetPageLongPressModifier(onLongPress)),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(width = 184.dp, height = 134.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(26.dp))
                    .widgetBackground(
                        background = chrome?.background,
                        fallback = Color(0xFF383043),
                        scrim = chrome?.scrim ?: 0f,
                    )
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Spacer(Modifier.height(12.dp))

                // 头部：18dp 字母头像 + 应用/组件名 14sp + 时间 14sp（list/gird.txt 里的 31×16 行）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetAvatarMonogram(letter = widget.title.trim().take(1).ifBlank { "W" })
                    Text(
                        text = widget.title,
                        color = primary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = timeText.value,
                        color = variant,
                        fontSize = 14.sp,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                    )
                }

                // 内容区：148 × 74dp，放小组件自己的内容
                Box(
                    modifier = Modifier
                        .width(148.dp)
                        .height(74.dp)
                        .align(Alignment.CenterHorizontally),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        widget.body()
                    }
                }

                Spacer(Modifier.height(12.dp))
            }

            if (editMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRemove,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "×", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                }
            }
        }
    }
}

/** 18dp 字母头像（Avatar_Monogram）：粉底 #FF949E、深紫字 #38005E、16sp。 */
@Composable
private fun WidgetAvatarMonogram(letter: String) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(RoundedCornerShape(200.dp))
            .background(Color(0xFFFF949E)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            color = Color(0xFF38005E),
            textAlign = TextAlign.Center,
            fontSize = 16.sp,
            lineHeight = 16.sp,
        )
    }
}