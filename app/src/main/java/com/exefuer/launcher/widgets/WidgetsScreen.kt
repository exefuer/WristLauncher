package com.exefuer.launcher.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.exefuer.launcher.theme.FacePalette
import com.exefuer.launcher.widgets.external.ExternalWidgetBinding
import com.exefuer.launcher.widgets.external.ExternalWidgetHost
import com.exefuer.launcher.widgets.external.toWatchWidget
import kotlinx.coroutines.delay

/**
 * 小组件页（独立 Activity 的内容）：
 * - 不再有横向 Pager；小组件直接以列表形式呈现；
 * - 列表沿用官方 AppScaffold + ScreenScaffold + TransformingLazyColumn 的方法；
 * - 卡片按给定的 Card 代码（list.txt / gird.txt）做：184dp 宽、26dp 圆角、#383043 底；
 * - 不在这一页响应任何「上拉/下拉 → 控制中心 / 通知中心」的手势（那是表盘页面的事）。
 */
@Composable
fun WidgetsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val container = FacePalette.container.value
    val accent = FacePalette.accent.value

    LaunchedEffect(Unit) { FacePalette.refresh(context) }

    var externalBindings by remember { mutableStateOf(emptyList<ExternalWidgetBinding>()) }
    var discoveryToken by remember { mutableIntStateOf(0) }
    LaunchedEffect(discoveryToken) {
        externalBindings = ExternalWidgetHost.discover(context)
    }

    val allWidgets = remember(externalBindings) {
        WidgetRegistry.all + externalBindings.map { binding -> binding.toWatchWidget(context) }
    }
    val knownIds = remember(allWidgets) { allWidgets.map { it.id } }

    var enabledIds by remember(knownIds) {
        mutableStateOf(WidgetPreferences.enabledIds(context, knownIds))
    }
    val widgets = remember(enabledIds, allWidgets) {
        enabledIds.mapNotNull { id -> allWidgets.firstOrNull { it.id == id } }
    }

    var managerVisible by remember { mutableStateOf(false) }
    var editMode by remember { mutableStateOf(false) }
    var editTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(editMode, editTick) {
        if (editMode) {
            delay(8_000L)
            editMode = false
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (widgets.isEmpty()) {
            EmptyOrManagePage(
                container = container,
                accent = accent,
                empty = true,
                onClick = { managerVisible = true },
            )
        } else {
            WidgetListPage(
                widgets = widgets,
                container = container,
                accent = accent,
                editMode = editMode,
                onRemove = { widget ->
                    enabledIds = WidgetPreferences.setEnabled(context, widget.id, false, knownIds)
                    editTick++
                },
                onLongPress = {
                    editMode = true
                    editTick++
                },
                onManage = {
                    editMode = false
                    managerVisible = true
                },
            )
        }

        if (managerVisible) {
            WidgetManagerScreen(
                widgets = allWidgets,
                enabledIds = enabledIds,
                accent = accent,
                onChange = { id, on -> enabledIds = WidgetPreferences.setEnabled(context, id, on, knownIds) },
                onMove = { id, offset -> enabledIds = WidgetPreferences.move(context, id, offset, knownIds) },
                onReset = { enabledIds = WidgetPreferences.reset(context, knownIds) },
                onRefreshProviders = { discoveryToken++ },
                onDismiss = { managerVisible = false },
            )
        }
    }
}

@Composable
private fun EmptyOrManagePage(
    container: Color,
    accent: Color,
    empty: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SolidColor(widgetPageBackground(container))),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = if (empty) "还没有小组件" else "管理小组件",
                color = Color.White.copy(alpha = 0.9f),
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (empty) "装好支持腕启小组件的应用后，长按卡片可编辑" else "开启 / 排序 / 刷新",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            androidx.wear.compose.material3.Button(
                onClick = onClick,
                colors = androidx.wear.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = container,
                    contentColor = accent,
                ),
            ) { Text("去管理") }
        }
    }
}

/** 小组件列表：与通知中心一样的官方列表方法（AppScaffold + ScreenScaffold + TransformingLazyColumn）。 */
@Composable
private fun WidgetListPage(
    widgets: List<WatchWidget>,
    container: Color,
    accent: Color,
    editMode: Boolean,
    onRemove: (WatchWidget) -> Unit,
    onLongPress: () -> Unit,
    onManage: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val transformationSpec = rememberTransformationSpec()

    // 列表沿用官方 AppScaffold/ScreenScaffold 方法：页面顶部保留官方 TimeText 时间
    AppScaffold(containerColor = widgetPageBackground(container)) {
        ScreenScaffold(scrollState = listState) { contentPadding ->
            TransformingLazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    // 顶部留白：默认 padding 24dp + 这段 21dp + 排列间距 8dp = 53dp，
                    // 正好是 (240 - 134) / 2，第一张 134dp 卡片在屏幕上观感居中。
                    Spacer(Modifier.height(21.dp))
                }
                items(widgets, key = { it.id }) { widget ->
                    WidgetPageCard(
                        widget = widget,
                        container = container,
                        accent = accent,
                        editMode = editMode,
                        onRemove = { onRemove(widget) },
                        onLongPress = onLongPress,
                        transformation = SurfaceTransformation(transformationSpec),
                        modifier = Modifier.transformedHeight(this, transformationSpec),
                    )
                }
                item {
                    // 原来「小组件页 → 管理小组件」是 Pager 的附加页；现在收成列表末尾的入口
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
                                .clickable(onClick = onManage)
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "管理小组件",
                                color = Color.White.copy(alpha = 0.75f),
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 单张小组件卡片：按提供的卡片代码（184dp 宽、26dp 圆角、#383043 底）展示。 */
@Composable
fun WidgetPageCard(
    widget: WatchWidget,
    container: Color,
    accent: Color,
    editMode: Boolean,
    onRemove: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier,
    transformation: SurfaceTransformation? = null,
) {
    val chrome = widget.chrome
    // 卡片代码里的文字颜色：#F5E0FF（主文本）
    val primary = chrome?.contentColor ?: Color(0xFFF5E0FF)

    Box(
        modifier = modifier
            .graphicsLayer {
                if (transformation != null) {
                    with(transformation) {
                        applyContainerTransformation()
                        applyContentTransformation()
                    }
                }
            }
            .then(WidgetPageLongPressModifier(onLongPress)),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(width = 184.dp, height = 134.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(26.dp))
                    .widgetBackground(
                        background = chrome?.background,
                        fallback = Color(0xFF383043),
                        scrim = chrome?.scrim ?: 0f,
                    )
                    .padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Spacer(Modifier.height(12.dp))

                // 头部：18dp 字母头像 + 应用/组件名 14sp（卡片内不显示时间，页面的顶部时间由 AppScaffold 提供）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WidgetCardAvatar(widget = widget, tint = accent)
                    Text(
                        text = widget.title,
                        color = primary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }

                // 内容区：148 × 74dp，放小组件自己的内容
                Box(
                    modifier = Modifier
                        .width(148.dp)
                        .height(74.dp)
                        .align(Alignment.CenterHorizontally),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        widget.body()
                    }
                }

                Spacer(Modifier.height(12.dp))
            }

            if (editMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.32f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onRemove,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(text = "×", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                }
            }
        }
    }
}

/** 卡片头部图标：优先使用组件提供方声明的图标（image / emoji / 矢量）；没有声明时才退回字母头像。 */
@Composable
private fun WidgetCardAvatar(widget: WatchWidget, tint: Color) {
    val hasDeclaredIcon = widget.iconImage != null || widget.iconEmoji != null || widget.iconRes != 0
    if (hasDeclaredIcon) {
        Box(
            modifier = Modifier.size(18.dp),
            contentAlignment = Alignment.Center,
        ) {
            WidgetIcon(widget = widget, tint = tint, sizeDp = 18)
        }
    } else {
        WidgetAvatarMonogram(letter = widget.title.trim().take(1).ifBlank { "W" })
    }
}

/** 18dp 字母头像（Avatar_Monogram）：粉底 #FF949E、深紫字 #38005E、16sp。 */
@Composable
private fun WidgetAvatarMonogram(letter: String) {
    Box(
        modifier = Modifier
            .size(18.dp)
            .clip(RoundedCornerShape(200.dp))
            .background(Color(0xFFFF949E)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letter,
            color = Color(0xFF38005E),
            textAlign = TextAlign.Center,
            fontSize = 16.sp,
            lineHeight = 16.sp,
        )
    }
}
