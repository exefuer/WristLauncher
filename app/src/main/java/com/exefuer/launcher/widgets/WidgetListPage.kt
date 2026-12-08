package com.exefuer.launcher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.curvedText

/**
 * 小组件页的「列表」形态：一列卡片，表冠上下滚动（官方行为，自带震动）。
 * 长按进入编辑态：每张卡右上角出现 ×，末尾多一条「管理小组件」。
 */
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
    modifier: Modifier = Modifier,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = androidx.wear.compose.material3.lazy.rememberTransformationSpec()
    val resumeTick = com.exefuer.launcher.rememberResumeTick()

    androidx.compose.runtime.key(resumeTick) {
        AppScaffold(timeText = {}) {
            Box(modifier = Modifier.fillMaxSize()) {
                ScreenScaffold(scrollState = listState) { padding ->
                TransformingLazyColumn(
                    state = listState,
                    modifier = modifier
                        .fillMaxSize()
                        .requestFocusOnHierarchyActive()
                        .then(WidgetPageLongPressModifier(onLongPress)),
                    // 顶部留出弧形时钟的高度：不加的话第一张卡会被圆屏切掉
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 0.dp,
                        end = 0.dp,
                        top = 46.dp,
                        bottom = padding.calculateBottomPadding(),
                    ),
                ) {
                    widgets.forEach { widget ->
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(CardHeight)
                                    .padding(vertical = 4.dp)
                                    .transformedHeight(this, spec),
                            ) {
                                WidgetCard(
                                    widget = widget,
                                    container = container,
                                    accent = accent,
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    widget.body()
                                }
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

                    if (editMode) {
                        item {
                            ManageCard(
                                container = container,
                                accent = accent,
                                onClick = onManage,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(CardHeight)
                                    .padding(vertical = 4.dp)
                                    .transformedHeight(this, spec),
                            )
                        }
                    }
                }
                }

                // 官方风格的顶部弧形时间（沿圆屏上沿排布）
                CurvedClockTime(
                    color = accent,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                )
            }
        }
    }
}

/** 顶部弧形时钟：沿屏幕上方弧线排 HH:mm，每分钟刷新一次。 */
@Composable
private fun CurvedClockTime(color: Color, modifier: Modifier = Modifier) {
    val timeText = androidx.compose.runtime.produceState(initialValue = "") {
        val formatter = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        while (true) {
            value = formatter.format(java.util.Date())
            kotlinx.coroutines.delay(15_000L)
        }
    }
    CurvedLayout(
        modifier = modifier,
        anchor = 270f,
    ) {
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

/** 编辑态右上角的 × */
@Composable
private fun BoxScope.RemoveBadge(title: String, onRemove: () -> Unit) {
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(top = 9.dp, end = 13.dp)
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
