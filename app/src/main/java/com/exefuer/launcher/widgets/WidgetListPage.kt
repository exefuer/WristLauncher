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
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text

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
    val listState = rememberScalingLazyListState()
    val resumeTick = com.exefuer.launcher.rememberResumeTick()

    androidx.compose.runtime.key(resumeTick) {
        AppScaffold(timeText = {}) {
            ScreenScaffold(scrollState = listState) { padding ->
                ScalingLazyColumn(
                    state = listState,
                    modifier = modifier
                        .fillMaxSize()
                        .requestFocusOnHierarchyActive()
                        .then(WidgetPageLongPressModifier(onLongPress)),
                    contentPadding = padding,
                ) {
                    widgets.forEach { widget ->
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(CardHeight)
                                    .padding(vertical = 4.dp),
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
                                    .padding(vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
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
