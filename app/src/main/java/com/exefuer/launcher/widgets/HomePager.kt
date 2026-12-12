package com.exefuer.launcher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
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
    val pageCount = 1 + widgets.size + if (emptyPage || editMode) 1 else 0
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

                page <= widgets.size -> {
                    val widget = widgets[page - 1]
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(SolidColor(widgetPageBackground(container))),
                    ) {
                        WidgetPageCard(
                            widget = widget,
                            container = container,
                            accent = accent,
                            editMode = editMode,
                            onRemove = {
                                enabledIds = WidgetPreferences.setEnabled(context, widget.id, false, knownIds)
                                editTick++
                            },
                            onLongPress = {
                                editMode = true
                                editTick++
                            },
                        )
                    }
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

/** 单张圆形小组件卡：贴合圆屏，长按进编辑，编辑态右上角 ×。 */
@Composable
fun WidgetPageCard(
    widget: WatchWidget,
    container: Color,
    accent: Color,
    editMode: Boolean,
    onRemove: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = widget.chrome
    val titleColor = (chrome?.contentColor ?: Color.White).copy(alpha = 0.62f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(WidgetPageLongPressModifier(onLongPress)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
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
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    widget.body()
                }
            }

            Spacer(Modifier.height(16.dp))
        }

        // 顶部弧形时间（贴圆屏上沿）
        val timeText = androidx.compose.runtime.produceState(initialValue = "") {
            val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
            while (true) {
                value = formatter.format(java.util.Date())
                kotlinx.coroutines.delay(15_000L)
            }
        }
        CurvedLayout(modifier = Modifier.fillMaxSize().padding(12.dp), anchor = 270f) {
            curvedText(
                text = timeText.value,
                color = accent,
                style = CurvedTextStyle(
                    fontSize = 15.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                ),
                maxSweepAngle = 90f,
            )
        }

        if (editMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 22.dp, end = 34.dp)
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