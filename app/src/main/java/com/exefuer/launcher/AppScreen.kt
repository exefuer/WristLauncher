package com.exefuer.launcher

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.exefuer.launcher.data.AppDirectory
import com.exefuer.launcher.data.AppEntry
import com.exefuer.launcher.data.AppViewPreferences
import com.exefuer.launcher.data.AppListViewStyle
import com.exefuer.launcher.data.AppOrderStore
import com.exefuer.launcher.theme.FacePalette
import com.exefuer.launcher.data.orderKey
import com.exefuer.launcher.data.loadLaunchableApps
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

// ==========================================
// 应用列表页（蜂窝视图）
// ==========================================
@Composable
fun AppListScreen(
    apps: List<AppEntry>? = null,
    onClose: (() -> Unit)? = null,
) {
    val context = LocalContext.current

    // 进程级缓存：进页面第一帧就有数据；只有"冷启动 / 装了新应用 / 超过 10 分钟"才真的重查。
    val cachedApps by AppDirectory.apps
    val loaded = apps ?: cachedApps

    LaunchedEffect(Unit) {
        if (apps == null) {
            AppDirectory.load(context)
        }
    }
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        return
    }

    // 列表样式可在设置里切换，回到前台时重新读一次
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var style by remember { mutableStateOf(AppViewPreferences.load(context)) }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                style = AppViewPreferences.load(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = onClose != null) { onClose?.invoke() }

    // 切换按钮用官方 EdgeButton：滚到列表末尾时从底边升起，文字是「点下去会切到的视图」
    val toggleTarget = if (style == AppListViewStyle.LIST) {
        AppListViewStyle.ICON_GRID
    } else {
        AppListViewStyle.LIST
    }
    val onToggleStyle: () -> Unit = {
        style = AppViewPreferences.switchListGrid(context, style)
    }
    val toggleLabel = toggleTarget.label

    // 边缘按钮：浅色版本，但色调取自当前表盘（往白色里混表盘容器色，
    // 文字取同一个容器色压深），所以既够浅又能看出是这块表盘的配色。
    val facePalette by FacePalette.container
    LaunchedEffect(Unit) { FacePalette.refresh(context) }
    val edgeContainerColor = androidx.compose.ui.graphics.lerp(facePalette, Color.White, 0.72f)
    val edgeContentColor = androidx.compose.ui.graphics.lerp(facePalette, Color.Black, 0.80f)

    when (style) {
        AppListViewStyle.HONEYCOMB -> com.exefuer.launcher.hex.HexAppList(
            apps = loaded,
            onOpen = { launchApp(context, it) },
            onClose = onClose,
        )

        AppListViewStyle.ICON_GRID -> {
            // 纯图标蜂窝：滚动到底时升起官方 EdgeButton 作为视图切换
            val gridScroll = androidx.compose.foundation.rememberScrollState()
            Box(modifier = Modifier.fillMaxSize()) {
                com.exefuer.launcher.hex.IconGridAppList(
                    apps = loaded,
                    onOpen = { launchApp(context, it) },
                    scrollState = gridScroll,
                    onClose = onClose,
                )
                val atEnd by androidx.compose.runtime.remember {
                    androidx.compose.runtime.derivedStateOf {
                        gridScroll.maxValue > 0 && gridScroll.value >= gridScroll.maxValue - 2
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = atEnd,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 6.dp),
                    enter = androidx.compose.animation.fadeIn() +
                        androidx.compose.animation.slideInVertically { fullHeight -> fullHeight },
                    exit = androidx.compose.animation.fadeOut() +
                        androidx.compose.animation.slideOutVertically { fullHeight -> fullHeight },
                ) {
                    EdgeButton(
                        onClick = onToggleStyle,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = edgeContainerColor,
                            contentColor = edgeContentColor,
                        ),
                    ) { Text(toggleLabel) }
                }
            }
        }

        AppListViewStyle.LIST -> AppScaffold {
            AppListViewScreen(
                apps = loaded,
                onAppClick = { launchApp(context, it) },
                onClose = onClose,
                onToggleStyle = onToggleStyle,
                toggleLabel = toggleLabel,
                edgeContainerColor = edgeContainerColor,
                edgeContentColor = edgeContentColor,
            )
        }

        AppListViewStyle.SYSTEM_DRAWER -> {
            // 交给小米手表系统桌面：直接打开它的「全部应用」界面，然后回到表盘。
            // 和之前的第三方抽屉一样：不要立刻 onClose，否则对方会被带回后台。
            val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            LaunchedEffect(Unit) {
                val intent = com.exefuer.launcher.data.AppViewPreferences.resolveSystemDrawerIntent(context)
                if (intent == null) {
                    onClose?.invoke()
                    return@LaunchedEffect
                }
                runCatching { context.startActivity(intent) }
                    .onFailure { onClose?.invoke() }
            }
            androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                        onClose?.invoke()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }
    }
}


// ==========================================
// 列表视图
// ==========================================
@Composable
private fun AppListViewScreen(
    apps: List<AppEntry>?,
    onAppClick: (AppEntry) -> Unit,
    onClose: (() -> Unit)? = null,
    onToggleStyle: (() -> Unit)? = null,
    toggleLabel: String = "",
    edgeContainerColor: Color? = null,
    edgeContentColor: Color? = null,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scope = rememberCoroutineScope()

    // 从外部应用返回时重建列表节点，让表冠的焦点重新申请一次
    val resumeTick = com.exefuer.launcher.rememberResumeTick()

    // 表冠交给官方 RotaryScrollableDefaults.behavior(listState)（见下方列表），
    // 这样 state.isScrollInProgress 会被正确置位，ScreenScaffold 的侧边指示器才会亮。


    // 列表底色 / 强调色取自当前表盘
    val palette by FacePalette.container
    val accent by FacePalette.accent
    LaunchedEffect(Unit) { FacePalette.refresh(context) }

    // 排序后的列表；长按某一项进入「移动」模式，点目标位置即可挪过去
    var ordered by remember(apps) { mutableStateOf(apps) }
    var editingKey by remember { mutableStateOf<String?>(null) }

    // 返回键：先退出移动模式，再回到表盘
    BackHandler(enabled = onClose != null || editingKey != null) {
        if (editingKey != null) editingKey = null else onClose?.invoke()
    }

    val closeGestureModifier = if (onClose == null) {
        Modifier
    } else {
        // 在 Initial 阶段旁听手势：向右滑动超过阈值就回到表盘，
        // 不消费事件，列表滚动与按钮点击都不受影响。
        Modifier.pointerInput(onClose) {
            val threshold = 72.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(
                    requireUnconsumed = false,
                    pass = PointerEventPass.Initial
                )
                var totalX = 0f
                var horizontal: Boolean? = null
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dx = change.position.x - change.previousPosition.x
                    val dy = change.position.y - change.previousPosition.y
                    if (horizontal == null && (abs(dx) > 8f || abs(dy) > 8f)) {
                        horizontal = abs(dx) > abs(dy)
                    }
                    if (horizontal == true) totalX += dx
                }
                if (horizontal == true && totalX > threshold) {
                    // 移动模式下右滑只退出移动，不直接离开应用列表
                    if (editingKey != null) editingKey = null else onClose()
                }
            }
        }
    }

    // 表冠：官方行为负责滚动与侧边指示器，外面再包一层每约 40dp 的震动反馈
    val listHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val listTickStepPx = with(androidx.compose.ui.platform.LocalDensity.current) { 40.dp.toPx() }
    val officialListRotary =
        androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults.behavior(listState)
    val listRotaryWithHaptics = remember(officialListRotary, listHaptics, listTickStepPx) {
        object : androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior {
            private var accumulated = 0f

            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                with(officialListRotary) {
                    performScroll(timestampMillis, delta, inputDeviceId, orientation)
                }
                accumulated += kotlin.math.abs(delta)
                if (accumulated >= listTickStepPx) {
                    accumulated = 0f
                    listHaptics.performHapticFeedback(
                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                    )
                }
            }
        }
    }

    androidx.compose.runtime.key(resumeTick) {
    ScreenScaffold(
        modifier = closeGestureModifier,
        scrollState = listState,
        // 官方的边缘按钮：滚到底时升起，用来切换「图标/列表」视图；取色跟随表盘
        edgeButton = {
            if (onToggleStyle != null) {
                EdgeButton(
                    onClick = onToggleStyle,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = edgeContainerColor ?: palette,
                        contentColor = edgeContentColor ?: accent,
                    ),
                ) { Text(toggleLabel) }
            }
        },
    ) { padding ->
        // 用官方的表冠行为：它会驱动 state.isScrollInProgress，
        // ScreenScaffold 的侧边指示器才会跟着亮起来（自定义 dispatchRawDelta 不会）。
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.requestFocusOnHierarchyActive(),
            contentPadding = padding,
            rotaryScrollableBehavior =
                androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults.behavior(listState),
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                ) {
                    val picked = ordered?.firstOrNull { it.orderKey() == editingKey }
                    Text(
                        when {
                            picked != null -> "移动「${picked.label}」"
                            else -> "Apps"
                        },
                    )
                }
            }



            val current = ordered
            if (current != null) {
                items(current.size) { index ->
                    val app = current[index]
                    val picked = editingKey == app.orderKey()
                    Button(
                        onClick = {
                            val moving = editingKey
                            when {
                                moving == null -> onAppClick(app)
                                moving == app.orderKey() -> editingKey = null   // 再点一下放下
                                else -> {
                                    // 把选中的那一项挪到被点的位置
                                    val list = current.toMutableList()
                                    val from = list.indexOfFirst { it.orderKey() == moving }
                                    if (from >= 0) {
                                        val item = list.removeAt(from)
                                        list.add(index.coerceIn(0, list.size), item)
                                        ordered = list
                                        AppOrderStore.save(context, list.map { it.orderKey() })
                                        // 顺序变了只重排缓存，不重新查包（否则每次移动都要跑一遍 PackageManager）
                                        AppDirectory.resort(context)
                                    }
                                }
                            }
                        },
                        onLongClick = { editingKey = app.orderKey() },
                        onLongClickLabel = "移动位置",
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        // 列表项底色取当前表盘主色；正在移动的那一项用强调色
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (picked) accent else palette
                        ),
                        icon = {
                            // 图标略微左移，靠近列表项左边缘
                            AppIcon(
                                app = app,
                                modifier = Modifier
                                    .size(36.dp)
                                    .offset(x = (-5).dp)
                            )
                        },
                        label = {
                            // 应用名固定白色
                            Text(
                                text = app.label,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                    )
                }
            }

        }
    }
    }
}

// ==========================================
// 公共辅助组件
// ==========================================
@Composable
private fun AppIcon(app: AppEntry, modifier: Modifier = Modifier) {
    // 先吃图标缓存（进页面就有）；缺的再补一次，不阻塞首帧
    var icon by remember(app) {
        mutableStateOf(AppDirectory.icon(app, sizePx = 0, circle = false))
    }
    LaunchedEffect(app) {
        if (icon == null) {
            AppDirectory.ensureIcons(listOf(app), sizePx = 0, circle = false)
            icon = AppDirectory.icon(app, sizePx = 0, circle = false)
        }
    }
    icon?.let {
        Image(bitmap = it, contentDescription = app.label, modifier = modifier)
    }
}

internal fun launchApp(context: Context, entry: AppEntry) {
    val launchIntent = entry.activityClass
        ?.let { Intent(Intent.ACTION_MAIN).setClassName(entry.packageName, it) }
        ?: context.packageManager.getLaunchIntentForPackage(entry.packageName)
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launchIntent) }
            .onFailure { Toast.makeText(context, "无法启动此应用", Toast.LENGTH_SHORT).show() }
    } else {
        Toast.makeText(context, "无法启动此应用", Toast.LENGTH_SHORT).show()
    }
}
