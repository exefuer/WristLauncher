package com.exefuer.launcher.applist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.Text
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.data.AppEntry

/**
 * 大图标网格（参考截图）：
 * 一行 4 个圆形图标 + 两行名称，上下露出相邻行（鱼眼缩放/淡出），底部一个「布局切换」胶囊按钮。
 */
@Composable
fun LabelGridAppList(
    apps: List<AppEntry>,
    onOpen: (AppEntry) -> Unit,
    onToggleStyle: (() -> Unit)?,
    modifier: Modifier = Modifier,
    accent: Color = Color.White,
) {
    // 统一一行 4 个（和「图标」视图一致，只是带名称）
    val rows = remember(apps) { apps.chunked(4) }

    val listState = rememberLazyListState()

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .requestFocusOnHierarchyActive()
                .rotaryScrollable(
                    behavior = RotaryScrollableDefaults.behavior(listState),
                    focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
                ),
            // 上下留出空间让相邻行「露头」：鱼眼效果下边缘行缩小并淡出
            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, top = 28.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(rows) { index, row ->
                // 鱼眼：越靠近屏幕中心越大，越靠上下边缘越小、越淡
                val layout = listState.layoutInfo
                val itemInfo = layout.visibleItemsInfo.firstOrNull { it.index == index }
                val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                val itemCenter = itemInfo?.let { it.offset + it.size / 2f } ?: viewportCenter
                val half = (layout.viewportEndOffset - layout.viewportStartOffset) / 2f
                val distance = if (half > 0f) {
                    (kotlin.math.abs(itemCenter - viewportCenter) / half).coerceIn(0f, 1f)
                } else {
                    0f
                }
                // 鱼眼强度更大：边缘最多缩小到 40%、淡出到 25%
                val scale = 1f - 0.60f * distance

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - 0.75f * distance
                        },
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    row.forEachIndexed { colIndex, app ->
                        // 横向鱼眼：图标越靠行两端越小、越淡
                        val hDistance = kotlin.math.abs(
                            (colIndex + 0.5f) / row.size - 0.5f
                        ) * 2f
                        LabelGridItem(
                            app = app,
                            onClick = { onOpen(app) },
                            modifier = Modifier.weight(1f),
                            hScale = 1f - 0.40f * hDistance,
                            hAlpha = 1f - 0.50f * hDistance,
                        )
                    }

                }
            }

            // 「布局切换」作为列表最后一项，跟着列表一起滚动
            if (onToggleStyle != null) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, bottom = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.12f))
                                .clickable(onClick = onToggleStyle)
                                .padding(horizontal = 18.dp, vertical = 7.dp),
                        ) {
                            Text(text = "布局切换", color = Color.White.copy(alpha = 0.92f), fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabelGridItem(
    app: AppEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // 横向鱼眼：当前图标在行内的缩放与透明度（由列位置决定）
    hScale: Float = 1f,
    hAlpha: Float = 1f,
) {
    var icon by remember(app) { mutableStateOf<ImageBitmap?>(AppDirectory.icon(app, AppDirectory.HEX_ICON_PX, true)) }
    LaunchedEffect(app) {
        if (icon == null) {
            AppDirectory.ensureIcons(listOf(app), AppDirectory.HEX_ICON_PX, true)
            icon = AppDirectory.icon(app, AppDirectory.HEX_ICON_PX, true)
        }
    }
    Column(
        // 固定行高：图标 + 间距 + 两行名称，收紧后让上下相邻行能露出更多
        // 横向鱼眼：行两端的图标缩小并淡出（与行级纵向鱼眼叠加）
        modifier = modifier
            .height(70.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp)
            .graphicsLayer {
                scaleX = hScale
                scaleY = hScale
                alpha = hAlpha
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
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
        Spacer(Modifier.height(4.dp))
        Text(
            text = app.label,
            color = Color.White.copy(alpha = 0.88f),
            fontSize = 8.sp,
            lineHeight = 9.5.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}