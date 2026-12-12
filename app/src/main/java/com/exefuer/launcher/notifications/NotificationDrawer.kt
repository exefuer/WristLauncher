package com.exefuer.launcher.notifications

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.Text
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// 设计规范（小米手表 UI：通知）
private val PageBackground = androidx.compose.ui.graphics.Color(0xFF0B0B0B)
private val CardBackground = androidx.compose.ui.graphics.Color(0xFF222222)
private val TextPrimary = androidx.compose.ui.graphics.Color.White
private val TextBody = androidx.compose.ui.graphics.Color(0xFFE5E5E5)
private val TextSecondary = androidx.compose.ui.graphics.Color(0xFFAAAAAA)
private val PillBackground = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.20f)

/**
 * 通知中心「下拉抽屉」：跟手，从屏幕顶部拉下来。
 * 列表头：日期 27sp Demibold + 两行 10sp；卡片圆角 20dp、内边距 12dp、头部图标 24dp；
 * 末尾半透明胶囊「清除」83×30、白 20%、15sp。
 */
@Composable
fun NotificationDrawer(
    progress: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = NotificationStore.entries
    val listState = rememberLazyListState()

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
                translationY = -(1f - progress) * size.height
            }
            .background(PageBackground),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            DateHeader(count = entries.size)
            Spacer(Modifier.height(6.dp))

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "暂无通知", color = TextSecondary, fontSize = 13.sp)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .requestFocusOnHierarchyActive()
                        .rotaryScrollable(
                            behavior = RotaryScrollableDefaults.behavior(listState),
                            focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
                        ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.key }) { entry ->
                        NotificationCard(entry = entry, onClick = {
                            runCatching { entry.pendingIntent?.send() }
                            onClose()
                        })
                    }

                    // 末尾：清除（83×30 白 20% 15sp）+ 收起
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        ) {
                            Pill(text = "清除", width = 83.dp, fontSize = 15.sp) {
                                clearAllNotifications()
                            }
                            Pill(text = "收起", width = 83.dp, fontSize = 15.sp) { onClose() }
                        }
                    }
                }
            }
        }
    }
}

/** 列表头：日期 27sp Demibold + 右侧两行 10sp 白 80%。 */
@Composable
private fun DateHeader(count: Int) {
    val now = remember { Date() }
    val day = remember { SimpleDateFormat("d", Locale.getDefault()).format(now) }
    val month = remember { SimpleDateFormat("M月", Locale.getDefault()).format(now) }
    val weekday = remember {
        val names = arrayOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
        names[now.day]
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp, start = 22.dp, end = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = day,
            color = TextPrimary,
            fontSize = 27.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = weekday,
                color = TextPrimary.copy(alpha = 0.8f),
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = month,
                color = TextPrimary.copy(alpha = 0.8f),
                fontSize = 10.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (count > 0) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "$count",
                color = TextPrimary.copy(alpha = 0.8f),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

/** 通知卡片：圆角 20dp、内边距 12dp；头部高 18dp、图标 24dp。 */
@Composable
private fun NotificationCard(entry: NotificationEntry, onClick: () -> Unit) {
    val context = LocalContext.current
    val icon = remember(entry.packageName) {
        runCatching {
            context.packageManager.getApplicationIcon(entry.packageName)
                .toBitmap(72, 72)
                .asImageBitmap()
        }.getOrNull()
    }
    val time = remember(entry.postedAt) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(entry.postedAt))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CardBackground)
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        // 头部：应用图标 24dp + 名称 + 时间
        Row(
            modifier = Modifier.height(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = entry.appLabel,
                color = TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(text = time, color = TextSecondary, fontSize = 10.sp)
        }

        Text(
            text = entry.title.ifBlank { entry.text },
            color = TextPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (entry.title.isNotBlank() && entry.text.isNotBlank()) {
            Text(
                text = entry.text,
                color = TextBody,
                fontSize = 12.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 半透明胶囊按钮。 */
@Composable
private fun Pill(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    fontSize: androidx.compose.ui.unit.TextUnit,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(width = width, height = 30.dp)
            .clip(RoundedCornerShape(50))
            .background(PillBackground)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = TextPrimary, fontSize = fontSize)
    }
}

/** 清除全部：先清自己的列表，再让系统把通知也撤掉。 */
fun clearAllNotifications() {
    NotificationStore.clear()
    runCatching { WanQiNotificationListener.instance?.cancelAllNotifications() }
}