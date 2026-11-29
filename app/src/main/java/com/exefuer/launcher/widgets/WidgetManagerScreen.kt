package com.exefuer.launcher.widgets

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.ScalingLazyListAnchorType
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.SwitchButtonDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.ripple

/**
 * 小组件管理：**独立的一屏**（整页覆盖小组件页，不是浮层），全部用 Wear Compose 官方控件：
 * `AppScaffold`（顶部 TimeText）+ `ScalingLazyColumn` + `SwitchButton` / `CompactButton` / `Button`。
 *
 * - 开关：`SwitchButton`（官方整行 + 右侧开关）
 * - 顺序：一行「序号 + 名称」+ 两个 `CompactButton`（↑ / ↓）
 * - 底部：`TextButton`（恢复默认）+ `Button`（完成）
 */
@Composable
fun WidgetManagerScreen(
    /** 全部可用组件：内置 + 第三方（发现结果）。 */
    widgets: List<WatchWidget>,
    enabledIds: List<String>,
    accent: Color,
    onChange: (id: String, enabled: Boolean) -> Unit,
    onMove: (id: String, offset: Int) -> Unit,
    onReset: () -> Unit,
    /** 重新扫描第三方提供方（新装了组件应用时用）。 */
    onRefreshProviders: () -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val ordered = enabledIds.mapNotNull { id -> widgets.firstOrNull { it.id == id } }

    BackHandler { onDismiss() }

    AppScaffold(
        timeText = { TimeText() },
    ) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            anchorType = ScalingLazyListAnchorType.ItemStart,
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            scalingParams = ScalingLazyColumnDefaults.scalingParams(
                edgeScale = 0.86f,
                edgeAlpha = 0.7f,
                minElementHeight = 48f,
                maxElementHeight = 64f,
            ),
        ) {
            item {
                ListHeader {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(text = "管理小组件", modifier = Modifier.weight(1f))
                        Text(
                            text = "⟳",
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onRefreshProviders)
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            item { SectionHeader("开关") }
            items(widgets.size) { index ->
                val widget = widgets[index]
                val enabled = widget.id in enabledIds
                SwitchButton(
                    checked = enabled,
                    onCheckedChange = { onChange(widget.id, it) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = SwitchButtonDefaults.switchButtonColors(
                        checkedContainerColor = accent.copy(alpha = 0.26f),
                        checkedContentColor = Color.White,
                        uncheckedContainerColor = Color.White.copy(alpha = 0.08f),
                        uncheckedContentColor = Color.White.copy(alpha = 0.6f),
                    ),
                    icon = {
                        WidgetIcon(widget = widget, tint = accent, sizeDp = 20)
                    },
                    label = { Text(widget.title) },
                    secondaryLabel = { Text(if (enabled) "已启用" else "已关闭") },
                )
            }

            item { SectionHeader("顺序") }
            if (ordered.isEmpty()) {
                item {
                    Text(
                        text = "还没有启用的组件",
                        color = Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                items(ordered.size) { index ->
                    val widget = ordered[index]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${index + 1}",
                            color = accent,
                            modifier = Modifier.width(14.dp),
                        )
                        Text(
                            text = widget.title,
                            color = Color.White.copy(alpha = 0.9f),
                            modifier = Modifier.weight(1f),
                        )
                        CompactButton(
                            onClick = { onMove(widget.id, -1) },
                            enabled = index > 0,
                            modifier = Modifier.size(42.dp),
                        ) { Text("↑") }
                        Spacer(Modifier.width(4.dp))
                        CompactButton(
                            onClick = { onMove(widget.id, 1) },
                            enabled = index < ordered.lastIndex,
                            modifier = Modifier.size(42.dp),
                        ) { Text("↓") }
                    }
                }
            }

            item { Spacer(Modifier.height(4.dp)) }
            item {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent.copy(alpha = 0.30f),
                        contentColor = Color.White,
                    ),
                ) { Text("完成") }
            }
            item {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("恢复默认") }
            }
        }
    }
}

/** 分组标题（用官方的 ListSubHeader，保持 Wear 的设置页层级）。 */
@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        color = Color.White.copy(alpha = 0.55f),
        fontSize = 10.sp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, top = 2.dp, bottom = 1.dp),
    )
}
