package com.exefuer.launcher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.curvedText
import kotlin.math.abs

/**
 * 小组件页：一页一张圆形卡片（VerticalPager）。
 * 圆卡直径 = 屏幕直径，贴边显示；表冠翻页，每翻一页震一次。
 */
@OptIn(ExperimentalWearFoundationApi::class)
@Composable
fun WidgetListPage(
    widgets: List<WatchWidget>,
    container: Color,
    accent: Color,
    onRemove: (String) -> Unit,
    onLongPress: () -> Unit,
    editMode: Boolean,
    onEditConsumed: () -> Unit,
    onManage: () -> Unit,
    /** 翻到第 0 页（表盘那一页）时回调，用来把小组件浮层关掉。 */
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // 第 0 页是表盘（透明，透出下面的表盘），后面才是小组件
    val widgetPages = widgets.size + if (editMode) 1 else 0
    val pageCount = widgetPages + 1
    val pagerState = rememberPagerState(initialPage = 1) { pageCount }
    val haptics = LocalHapticFeedback.current
    val resumeTick = com.exefuer.launcher.rememberResumeTick()

    val rotaryThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.toPx() }
    val pagerRotary = remember(pagerState, rotaryThreshold, pageCount, haptics) {
        object : RotaryScrollableBehavior {
            private var accumulated = 0f

            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                accumulated += delta
                if (abs(accumulated) < rotaryThreshold) return
                val step = if (accumulated > 0f) 1 else -1
                accumulated = 0f
                val target = (pagerState.currentPage + step).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                if (target == pagerState.currentPage) return
                haptics.performHapticFeedback(
                    androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                )
                pagerState.animateScrollToPage(target)
            }
        }
    }

    // 停在「表盘页」时把浮层关掉，回到真正的表盘
    androidx.compose.runtime.LaunchedEffect(pagerState) {
        androidx.compose.runtime.snapshotFlow { pagerState.settledPage }.collect { page ->
            if (page == 0) onClose()
        }
    }

    androidx.compose.runtime.key(resumeTick) {
        HorizontalPager(
            state = pagerState,
            modifier = modifier
                .fillMaxSize()
                .requestFocusOnHierarchyActive()
                .then(WidgetPageLongPressModifier(onLongPress)),
            contentPadding = PaddingValues(0.dp),
            rotaryScrollableBehavior = pagerRotary,
        ) { page ->
            if (page == 0) {
                // 表盘页：什么都不画，透出下面的表盘
                return@HorizontalPager
            }
            val widgetIndex = page - 1
            if (widgetIndex >= widgets.size) {
                ManageCard(
                    container = container,
                    accent = accent,
                    onClick = onManage,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(6.dp),
                )
                return@HorizontalPager
            }
            val widget = widgets[widgetIndex]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(SolidColor(widgetPageBackground(container))),
                contentAlignment = Alignment.Center,
            ) {
                CircularWidgetCard(
                    widget = widget,
                    container = container,
                    accent = accent,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    widget.body()
                }
                CurvedClockTime(
                    color = accent,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                )
                if (editMode) {
                    RemoveBadge(
                        title = widget.title,
                        onRemove = {
                            onRemove(widget.id)
                            onEditConsumed()
                        },
                    )
                }
            }
        }
    }
}

/** 顶部弧形时间：沿圆屏上沿排 HH:mm，每分钟刷新。 */
@Composable
private fun CurvedClockTime(color: Color, modifier: Modifier = Modifier) {
    val timeText = androidx.compose.runtime.produceState(initialValue = "") {
        val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        while (true) {
            value = formatter.format(java.util.Date())
            kotlinx.coroutines.delay(15_000L)
        }
    }
    androidx.wear.compose.foundation.CurvedLayout(modifier = modifier, anchor = 270f) {
        curvedText(
            text = timeText.value,
            color = color,
            style = CurvedTextStyle(
                fontSize = 15.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
            ),
            maxSweepAngle = 90f,
        )
    }
}

/** 圆形卡片：图标 -> 标题 -> 内容居中 -> 底部留空。 */
@Composable
private fun CircularWidgetCard(
    widget: WatchWidget,
    container: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val chrome = widget.chrome
    val titleColor = (chrome?.contentColor ?: Color.White).copy(alpha = 0.62f)
    Column(
        modifier = modifier
            .clip(CircleShape)
            .widgetBackground(
                background = chrome?.background,
                fallback = container,
                scrim = chrome?.scrim ?: 0f,
            )
            .border(width = 1.dp, color = accent.copy(alpha = 0.18f), shape = CircleShape)
            .padding(horizontal = 38.dp, vertical = 46.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        WidgetIcon(widget = widget, tint = accent, sizeDp = 16)
        Spacer(Modifier.height(4.dp))
        Text(text = widget.title, color = titleColor, fontSize = 11.sp)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
        }

        Spacer(Modifier.height(16.dp))
    }
}

/** 编辑态右上角的 x */
@Composable
private fun BoxScope.RemoveBadge(title: String, onRemove: () -> Unit) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 18.dp, end = 30.dp)
            .size(20.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.30f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRemove,
            )
            .semantics { contentDescription = "移除$title" },
        contentAlignment = Alignment.Center,
    ) {
        Text(text = "×", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
    }
}