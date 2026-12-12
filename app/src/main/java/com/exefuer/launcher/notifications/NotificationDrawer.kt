package com.exefuer.launcher.notifications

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import com.exefuer.launcher.theme.FacePalette

/**
 * 通知中心「下拉抽屉」：跟手，从屏幕顶部拉下来。
 * 由 MainActivity 控制 [progress]（0 = 收起，1 = 完全展开）。
 */
@Composable
fun NotificationDrawer(
    progress: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = FacePalette.container.value
    val accent = FacePalette.accent.value
    val entries = NotificationStore.entries
    val listState = rememberLazyListState()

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
            .background(androidx.compose.ui.graphics.Color(0xFF0A0A0C)),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "通知",
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.92f),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(container)
                        .clickable {
                            clearAllNotifications()
                        }
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(text = "清除全部", color = accent, fontSize = 11.sp)
                }
                Spacer(Modifier.size(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "收起",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            if (entries.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "暂无通知",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.5f),
                        fontSize = 12.sp,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .requestFocusOnHierarchyActive()
                        .rotaryScrollable(
                            behavior = RotaryScrollableDefaults.behavior(listState), focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
                        ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(entries, key = { it.key }) { entry ->
                        DrawerNotificationCard(
                            title = entry.title.ifBlank { entry.text },
                            body = if (entry.title.isBlank()) "" else entry.text,
                            appLabel = entry.appLabel,
                            onClick = {
                                runCatching { entry.pendingIntent?.send() }
                                onClose()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerNotificationCard(
    title: String,
    body: String,
    appLabel: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (appLabel != null) {
            Text(
                text = appLabel,
                color = MaterialTheme.colorScheme.primary,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (body.isNotBlank()) {
            Text(
                text = body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 10.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 清除全部：先清自己的列表，再让系统把通知也撤掉。 */
fun clearAllNotifications() {
    NotificationStore.clear()
    runCatching { WanQiNotificationListener.instance?.cancelAllNotifications() }
}