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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val CardBackground = Color(0xFF383043)
private val TimeTextColor = Color(0xFFE6E1E5)
// 卡片代码里的文字颜色：Color(0.96, 0.88, 1.0) / Color(0.85, 0.78, 0.89)
private val PrimaryTextColor = Color(0xFFF5E0FF)
private val VariantTextColor = Color(0xFFD9C7E3)
// 头像底色 Color(1.0, 0.58, 0.62)
private val AvatarBackground = Color(0xFFFF949E)
private val AvatarTextColor = Color(0xFF4A2A2A)
private val CardShape = RoundedCornerShape(26.dp)

/**
 * 通知中心「下拉抽屉」：跟手，从屏幕顶部拉下来。
 * 由 MainActivity 控制 [progress]（0 = 收起，1 = 完全展开）。
 *
 * 列表按参考的 WearGun 列表写法：
 * - AppScaffold + ScreenScaffold(scrollState = listState)，TransformingLazyColumn(state = listState,
 *   contentPadding = 脚手架给的 contentPadding)；
 * - 每张卡片 `Modifier.transformedHeight(this, transformationSpec)` + `SurfaceTransformation(transformationSpec)`，
 *   滚动时由 Wear 的 TransformationSpec 自动做缩放/变淡；
 * - 顶部叠放当前时间（20sp）+「通知」（18sp Bold）；右侧滚动指示条由 ScreenScaffold 自带。
 */
@Composable
fun NotificationDrawer(
    progress: Float,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = NotificationStore.entries
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    // 「XXm」相对时间（每 30 秒刷新一次）
    var nowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            nowMillis = System.currentTimeMillis()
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
            .background(Color.Black),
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
            AppScaffold(
                // 顶部时间用我们自己的叠放标题（与示例一致），关掉 AppScaffold 自带的 TimeText
                timeText = {},
                containerColor = Color.Black,
            ) {
                ScreenScaffold(
                    scrollState = listState,
                    contentPadding = PaddingValues(top = 64.dp, bottom = 36.dp, start = 14.dp, end = 14.dp),
                ) { contentPadding ->
                    // 1. 列表：TransformingLazyColumn（参考 WearGun 列表）
                    TransformingLazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        items(
                            items = entries,
                            key = { it.key },
                        ) { entry ->
                            NotificationCard(
                                entry = entry,
                                nowMillis = nowMillis,
                                onClick = {
                                    runCatching { entry.pendingIntent?.send() }
                                    onClose()
                                },
                                transformation = SurfaceTransformation(transformationSpec),
                                modifier = Modifier.transformedHeight(this, transformationSpec),
                            )
                        }
                        item {
                            // 保留「清除全部」功能，放在列表末尾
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

                    // 2. 顶部叠放：时间 + 「通知」
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = remember(nowMillis / 60_000L) {
                                SimpleDateFormat("H:mm", Locale.getDefault()).format(Date(nowMillis))
                            },
                            color = TimeTextColor,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "通知",
                            color = Color.White,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationCard(
    entry: NotificationEntry,
    nowMillis: Long,
    onClick: () -> Unit,
    transformation: SurfaceTransformation,
    modifier: Modifier = Modifier,
) {
    val appName = entry.appLabel.trim()
    val appInitial = appName.take(1).ifBlank { "A" }
    val title = entry.title.ifBlank { entry.text }.trim()
    val content = if (entry.title.isBlank()) "" else entry.text.trim()
    val context = LocalContext.current
    val appIcon: ImageBitmap? = remember(entry.packageName) {
        runCatching {
            context.packageManager.getApplicationIcon(entry.packageName)
                .toBitmap(72, 72)
                .asImageBitmap()
        }.getOrNull()
    }

    // 用 Wear 的 Card，透传 SurfaceTransformation，让容器与内容都参与滚动形变
    Card(
        onClick = onClick,
        modifier = modifier.width(158.dp),
        shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = CardBackground, contentColor = PrimaryTextColor),
        contentPadding = PaddingValues(0.dp),
        transformation = transformation,
    ) {
        // 按卡片代码：宽 158dp、上下留 12dp、块间距 6dp（内部内容宽 134dp）
        Column(
            modifier = Modifier
                .width(158.dp)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.Start,
        ) {
            Spacer(modifier = Modifier.height(12.dp))

            // 头：18dp 头像 + 应用名 14sp + 时间 14sp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Avatar_AppEg：18dp 圆、粉底（#FF949E），里面是 18dp、12dp 圆角的应用图标
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(AvatarBackground),
                    contentAlignment = Alignment.Center,
                ) {
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon,
                            contentDescription = appName,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Text(
                            text = appInitial,
                            color = AvatarTextColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Text(
                    text = appName,
                    color = PrimaryTextColor,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )

                Text(
                    text = relativeTime(entry.postedAt, nowMillis),
                    color = VariantTextColor,
                    fontSize = 14.sp,
                    maxLines = 1,
                )
            }

            // 标题 16sp + 内容 16sp，间距 2dp
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = Alignment.Start,
            ) {
                Text(
                    text = title,
                    color = PrimaryTextColor,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (content.isNotEmpty()) {
                    Text(
                        text = content,
                        color = VariantTextColor,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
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
