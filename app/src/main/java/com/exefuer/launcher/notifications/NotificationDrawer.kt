package com.exefuer.launcher.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Text
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DrawerBackground = Color.Black
private val SurfaceContainer = Color(0xFF2E2E2F)
private val OnSurface = Color(0xFFF2F2F2)
private val OnSurfaceVariant = Color(0xFFB0B0B0)
private val AvatarDim = Color(0xFFD98D86)

// 对应导出代码里的 AppTypes（type_title_sml / type_body_med / type_title_med / type_body_lrg）
private val LabelStyle = TextStyle(fontSize = 12.sp, lineHeight = 1.14.em, fontWeight = FontWeight.Medium)
private val TimeStyle = TextStyle(fontSize = 11.sp, lineHeight = 1.14.em, fontWeight = FontWeight.Medium)
private val TitleStyle = TextStyle(fontSize = 14.sp, lineHeight = 1.13.em, fontWeight = FontWeight.Medium)
private val BodyStyle = TextStyle(fontSize = 12.sp, lineHeight = 1.13.em)

/**
 * 通知中心「下拉抽屉」：跟手，从屏幕顶部拉下来。
 * 由 MainActivity 控制 [progress]（0 = 收起，1 = 完全展开）。
 *
 * 顶部居中显示当前时间 + 「通知」；下面每条通知是一张 155×110dp、26dp 圆角的卡片：
 * 头像字母圆 + 应用名 + 相对时间（XXm），然后是标题、正文（按给出的 Card 代码还原）。
 */
@Composable
fun NotificationDrawer(
    progress: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = NotificationStore.entries
    val listState = rememberLazyListState()

    // 顶部时钟与卡片的「XXm」相对时间（每 30 秒刷新一次）
    val nowMillis by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000L)
            value = System.currentTimeMillis()
        }
    }

    // 往上滑关闭（下拉打开是跟随手指的，关闭这里只做一次吸附）
    val dragToCloseModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var dy = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                dy = change.position.y - down.position.y
            }
            if (dy < -40f) onClose()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(dragToCloseModifier)
            .graphicsLayer {
                // 从顶部滑下来：progress=0 时整块在屏幕上方之外
                translationY = -(1f - progress) * size.height
            }
            .background(DrawerBackground),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            // 顶部当前时间，如 9:30
            Text(
                text = remember(nowMillis / 60_000L) {
                    SimpleDateFormat("H:mm", Locale.getDefault()).format(Date(nowMillis))
                },
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
            )
            // 标题「通知」
            Text(
                text = "通知",
                color = Color.White,
                fontSize = 24.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无通知",
                        color = Color.White.copy(alpha = 0.5f),
                        fontSize = 13.sp,
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .requestFocusOnHierarchyActive()
                            .rotaryScrollable(
                                behavior = RotaryScrollableDefaults.behavior(listState),
                                focusRequester = focusRequester,
                            ),
                        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 2.dp, bottom = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        items(entries, key = { it.key }) { entry ->
                            NotificationCard(
                                entry = entry,
                                nowMillis = nowMillis,
                                onClick = {
                                    runCatching { entry.pendingIntent?.send() }
                                    onClose()
                                },
                            )
                        }
                        item {
                            // 保留「清除全部」功能，放在列表末尾（不占顶部标题区域）
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.White.copy(alpha = 0.10f))
                                        .clickable { clearAllNotifications() }
                                        .padding(horizontal = 14.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        text = "清除全部",
                                        color = Color.White.copy(alpha = 0.75f),
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }

                    // 右侧滚动指示条（列表可滚动时显示）
                    val canScroll by remember {
                        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
                    }
                    if (canScroll) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(end = 5.dp)
                                .width(4.dp)
                                .height(26.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.White.copy(alpha = 0.55f)),
                        )
                    }
                }
            }
        }
    }
}

/** 155×110dp 通知卡片（按给出的 Card 代码还原）。 */
@Composable
private fun NotificationCard(
    entry: NotificationEntry,
    nowMillis: Long,
    onClick: () -> Unit,
) {
    val label = entry.appLabel.trim()
    val time = remember(entry.postedAt, nowMillis / 60_000L) {
        relativeTime(entry.postedAt, nowMillis)
    }
    val title = entry.title.ifBlank { entry.text }.trim()
    val body = if (entry.title.isBlank()) "" else entry.text.trim()

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Top),
        modifier = Modifier
            .requiredWidth(width = 155.dp)
            .requiredHeight(height = 110.dp)
            .clip(shape = RoundedCornerShape(26.dp))
            .background(color = SurfaceContainer)
            .clickable(onClick = onClick)
            .padding(all = 12.dp),
    ) {
        // 头：字母头像圆 + 应用名称 + 时间
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.Start),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AvatarMonogram(letter = label.trim().take(1).ifBlank { "A" })
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = label,
                    color = OnSurface,
                    style = LabelStyle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(align = Alignment.CenterVertically),
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = time,
                    color = OnSurfaceVariant,
                    textAlign = TextAlign.End,
                    style = TimeStyle,
                    modifier = Modifier.wrapContentHeight(align = Alignment.CenterVertically),
                )
            }
        }

        // 标题 + 正文
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Top),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (title.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = title,
                        color = OnSurface,
                        style = TitleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (body.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = body,
                        color = OnSurfaceVariant,
                        style = BodyStyle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 18dp 字母头像圆（对应 AvatarMonogram）。 */
@Composable
private fun AvatarMonogram(letter: String) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(RoundedCornerShape(200.dp))
            .background(AvatarDim),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            color = Color.White,
            textAlign = TextAlign.Center,
            lineHeight = 1.5.em,
            style = TextStyle(fontSize = 11.sp, letterSpacing = 0.1.sp),
            modifier = Modifier.wrapContentHeight(align = Alignment.CenterVertically),
        )
    }
}

private fun relativeTime(postedAt: Long, now: Long): String {
    val diff = (now - postedAt).coerceAtLeast(0L)
    val minutes = diff / 60_000L
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "${minutes}m"
        minutes < 24 * 60 -> "${minutes / 60}h"
        else -> "${minutes / (24 * 60)}d"
    }
}

/** 清除全部：先清自己的列表，再让系统把通知也撤掉。 */
fun clearAllNotifications() {
    NotificationStore.clear()
    runCatching { WanQiNotificationListener.instance?.cancelAllNotifications() }
}
