package com.exefuer.launcher.notifications

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.transformedHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.exefuer.launcher.R
import com.exefuer.launcher.theme.腕启Theme

/**
 * 通知中心：独立 Activity，表冠逆时针或表盘下拉进入。
 */
class NotificationCenterActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(R.anim.notification_center_in, 0)
        NotificationAccess.init(this)

        setContent {
            腕启Theme {
                NotificationCenterScreen(onClose = { finish() })
            }
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, R.anim.notification_center_out)
    }
}

@Composable
fun NotificationCenterScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = androidx.wear.compose.material3.lazy.rememberTransformationSpec()
    val focusRequester = remember { FocusRequester() }

    val palette by com.exefuer.launcher.theme.FacePalette.container
    val accent by com.exefuer.launcher.theme.FacePalette.accent
    LaunchedEffect(Unit) { com.exefuer.launcher.theme.FacePalette.refresh(context) }

    var hasAccess by remember { mutableStateOf(NotificationAccess.hasListenerAccess(context)) }
    var grantFailed by remember { mutableStateOf(false) }

    // 没有权限先尝试自动授予（root → Shizuku），失败再显示手动入口
    LaunchedEffect(Unit) {
        if (!hasAccess) {
            // 授予权限会跑 su / Shizuku，必须放到 IO 线程，否则界面会卡住（看起来像黑屏）
            val granted = withContext(Dispatchers.IO) { NotificationAccess.grantAutomatically(context) }
            hasAccess = granted || NotificationAccess.hasListenerAccess(context)
            grantFailed = !hasAccess
        }
    }

    // 表冠：滚动带震动反馈（每滚过约 40px 触发一次），到底部再顺时针退出
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val tickStepPx = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
    val rotaryBehavior = remember(listState, onClose, haptics, tickStepPx) {
        object : RotaryScrollableBehavior {
            private var accumulated = 0f

            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                // 只有滚到**底部**再顺时针才退出；否则交给列表滚动
                if (delta > 0f && !listState.canScrollForward) {
                    haptics.performHapticFeedback(
                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress,
                    )
                    onClose()
                    return
                }
                listState.dispatchRawDelta(delta)
                accumulated += kotlin.math.abs(delta)
                if (accumulated >= tickStepPx) {
                    accumulated = 0f
                    haptics.performHapticFeedback(
                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                    )
                }
            }
        }
    }

    AppScaffold(timeText = { androidx.wear.compose.material3.TimeText() }) {
        ScreenScaffold(
            scrollState = listState,

        ) { padding ->
            TransformingLazyColumn(
                state = listState,
                modifier = Modifier
                    .requestFocusOnHierarchyActive()
                    .focusRequester(focusRequester)
                    .rotaryScrollable(behavior = rotaryBehavior, focusRequester = focusRequester),
                // 顶部只留一点：官方 TimeText 已经占了状态栏高度
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 0.dp,
                    end = 0.dp,
                    top = 18.dp,
                    bottom = padding.calculateBottomPadding(),
                ),
            ) {
                item {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) { Text("通知") }
                }

                item {
                    // 清除全部：标题下方单独一行居中，取表盘主色
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Button(
                            onClick = { clearAllNotifications() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette,
                                contentColor = accent,
                            ),
                        ) { Text("清除全部") }
                    }
                }

                if (grantFailed) {
                    item {
                        NotificationCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            title = "需要通知访问权限",
                            body = "点这里授予：没有 root/Shizuku 时会打开系统设置",
                            appLabel = null,
                            onClick = {
                                if (!NotificationAccess.grantAutomatically(context)) {
                                    NotificationAccess.openListenerSettings(context)
                                }
                            },
                        )
                    }
                }

                val items = NotificationStore.entries
                if (items.isEmpty()) {
                    item {
                        NotificationCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .transformedHeight(this, spec),
                            title = "暂无通知",
                            body = if (hasAccess) "有新通知时会出现在这里" else "还没有授予通知访问权限",
                            appLabel = null,
                            onClick = {},
                        )
                    }
                } else {
                    items.forEach { entry ->
                        item(key = entry.key) {
                            NotificationCard(
                                modifier = Modifier
                                    .fillMaxWidth(),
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
}

/** 清除全部：先清自己的列表，再让系统把通知也撤掉（需要监听服务在线）。 */
private fun clearAllNotifications() {
    NotificationStore.clear()
    runCatching { WanQiNotificationListener.instance?.cancelAllNotifications() }
}

@Composable
private fun NotificationCard(
    modifier: Modifier = Modifier,
    title: String,
    body: String,
    appLabel: String?,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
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
