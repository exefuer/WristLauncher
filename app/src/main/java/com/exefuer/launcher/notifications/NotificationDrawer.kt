package com.exefuer.launcher.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import com.exefuer.launcher.R

private val DialogBackground = Color.Black
private val SurfaceContainer = Color(0xFF2E2E2F)
private val SemanticGrey = Color(0xFF5A5A5A)

/**
 * 通知中心「下拉抽屉」：跟手，从屏幕顶部拉下来。
 * 由 MainActivity 控制 [progress]（0 = 收起，1 = 完全展开）。
 *
 * 样式对照给出的 Dialog 代码：
 * - 192dp 圆形弹窗（RoundedCornerShape(1000.dp) ≈ 正圆），黑色背景；
 * - 顶部 20dp 起：标题 + 正文（居中、间距 8dp），下方 16dp 间距的圆角胶囊按钮；
 * - 188dp 圆环（5dp 描边，灰 + on-background 双层），即代码里的 Position30Min；
 * - 每条通知渲染为一个这样的圆形弹窗，列表可滚动（表冠 / 滑动）。
 */
@Composable
fun NotificationDrawer(
    progress: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
            .background(DialogBackground),
    ) {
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
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .requestFocusOnHierarchyActive()
                    .rotaryScrollable(
                        behavior = RotaryScrollableDefaults.behavior(listState),
                        focusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
                    ),
                contentPadding = PaddingValues(vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(entries, key = { it.key }) { entry ->
                    NotificationDialog(
                        entry = entry,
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

/** 192dp 圆形通知弹窗（按给出的 Dialog 代码还原）。 */
@Composable
private fun NotificationDialog(
    entry: NotificationEntry,
    onClick: () -> Unit,
) {
    val title = entry.title.ifBlank { entry.appLabel }.trim()
    val body = entry.text.trim()

    Box(
        modifier = Modifier
            .size(192.dp)
            .clip(RoundedCornerShape(1000.dp))
            .background(DialogBackground)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // 188dp 圆环：5dp 灰 + 5dp on-background（白）两层描边（代码里的 Position30Min）
        Box(
            modifier = Modifier
                .size(188.dp)
                .clip(CircleShape)
                .border(5.dp, SemanticGrey, CircleShape),
        )
        Box(
            modifier = Modifier
                .size(188.dp)
                .clip(CircleShape)
                .border(5.dp, Color.White, CircleShape),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 20.dp, start = 10.dp, end = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 标题 + 正文（居中）
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (title.isNotEmpty()) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (body.isNotEmpty()) {
                    Text(
                        text = body,
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // 1dp 分隔线（代码里 Spacer(1.dp) 的位置）
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 12.dp)
                    .fillMaxWidth(0.7f)
                    .height(1.dp)
                    .background(Color.White.copy(alpha = 0.25f)),
            )

            // 圆角胶囊按钮：surface container 底 + 选中状态的勾（代码里的 TypeToggleButton / Checkbox）
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(26.dp))
                    .background(SurfaceContainer)
                    .clickable(onClick = onClick)
                    .padding(horizontal = 14.dp, vertical = 3.dp),
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_check),
                    contentDescription = "打开通知",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .padding(3.dp)
                        .size(20.dp),
                )
            }
        }
    }
}

/** 清除全部：先清自己的列表，再让系统把通知也撤掉。 */
fun clearAllNotifications() {
    NotificationStore.clear()
    runCatching { WanQiNotificationListener.instance?.cancelAllNotifications() }
}
