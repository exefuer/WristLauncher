package com.exefuer.launcher.watchface

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import com.exefuer.launcher.DefaultLauncher
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.standard.WatchmakerWatchFaceHost
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 表盘主页：显示当前选中的表盘（Watchmaker `.watch` 宿主，未安装时退回内置数字表盘）。
 *
 * - 长按表盘：打开表盘选择器（左右翻页预览）
 * - 从下半屏上滑：控制中心；从上半屏下滑：通知中心；转表冠同样可以打开这两个中心
 * - 返回手势 / 左滑返回：进入小组件页（独立 Activity）
 * - 主屏不再放任何常驻按钮，整块屏幕都留给表盘
 */
@Composable
fun WatchFaceHomeScreen(
    onOpenApps: () -> Unit,
    /** 表盘返回手势：进入小组件页（独立 Activity）。 */
    onOpenWidgets: () -> Unit = {},
    /** 打开控制中心（独立 Activity）。 */
    onOpenControlCenter: () -> Unit = {},
    /** 打开通知中心（独立 Activity）：表冠逆时针 / 表盘下拉。 */
    onOpenNotifications: () -> Unit = {},
    /** 外部请求打开表盘选择器（小组件页的「表盘」入口），计数器语义。 */
    openFacePickerRequest: Int = 0,
    /** 表盘是否处于前台；小组件页盖住它时传 false，暂停手势/表冠，避免抢事件。 */
    active: Boolean = true,
    /** 主页键触发的计数器；浮层打开时用它把浮层关掉。 */
    homeRequests: Int = 0,
    /** 浮层（控制中心/选择器/导入器）是否打开，给上层判断主页键要不要切页面。 */
    onOverlayVisibilityChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var installed by remember { mutableStateOf(emptyList<WatchFaceDescriptor>()) }
    var selectedId by remember { mutableStateOf(WatchFaceStore.BUILTIN_DIGITAL_ID) }
    var pickerVisible by remember { mutableStateOf(false) }
    var actionsVisible by remember { mutableStateOf(false) }
    var drawerOpen by remember { mutableStateOf(false) }
    // 控制中心「跟手」进度（0=收起 1=展开）：参考 Flue 的 GestureHost，拖拽时实时跟手，
    // 松手按「速度优先、其次进度」吸附，而不是一过阈值就整段动画。
    var drawerFraction by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var importError by remember { mutableStateOf<String?>(null) }
    var failedFaceId by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var reloadToken by remember { mutableIntStateOf(0) }

    suspend fun reload(preferredId: String? = null) {
        val faces = withContext(Dispatchers.IO) { WatchFaceStore.installed(context) }
        installed = faces
        val target = preferredId
            ?: WatchFaceStore.selectedId(context).takeIf { id ->
                faces.any { it.id == id } || id == WatchFaceStore.BUILTIN_DIGITAL_ID
            }
            ?: WatchFaceStore.BUILTIN_DIGITAL_ID
        selectedId = target
    }

    LaunchedEffect(reloadToken) { reload() }

    // 从表盘商店（独立 Activity）回来时刷新一次已安装列表。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) reloadToken++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 表盘真正"看得见"的条件：当前页面是表盘 **且** Activity 至少 RESUMED。
    // 熄屏时 Activity 会 STOPPED，这样表盘的帧循环也一起停掉，不会在息屏后空转。
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val faceVisible = active && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    // Watchmaker 表盘按分钟重新绑定一次，让日期/天气/电量类标签重算。
    // 非前台时不重绑：表盘被别的页面盖住，重绑只会白花一次整帧重建。
    LaunchedEffect(selectedId, active) {
        if (!active) return@LaunchedEffect
        while (true) {
            delay(60_000L)
            refreshTick++
        }
    }

    // 表盘换了：重新取一次界面主色（所有列表/胶囊都用它）
    LaunchedEffect(selectedId, reloadToken) {
        com.exefuer.launcher.theme.FacePalette.refresh(context)
    }

    // Wear OS 没有系统文件选择器，用自带的
    var importPickerVisible by remember { mutableStateOf(false) }

    fun importWatchFile(file: java.io.File) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { WatchFaceStore.import(context, file) }
            result
                .onSuccess { descriptor ->
                    importError = null
                    WatchFaceStore.select(context, descriptor.id)
                    selectedId = descriptor.id
                    reloadToken++
                    actionsVisible = false
                    importPickerVisible = false
                }
                .onFailure { error ->
                    importError = error.message?.takeIf(String::isNotBlank) ?: "表盘导入失败"
                    importPickerVisible = false
                }
        }
    }

    val selected = installed.firstOrNull { it.id == selectedId }
    val useWatchmaker = selected != null && failedFaceId != selected.id
    // 控制中心已改成独立 Activity：这里只负责发起跳转
    val onOpenDrawer: () -> Unit = { onOpenControlCenter() }

    // 只有带 gyro 图层的「重力表盘」才打开视差、才注册陀螺仪/加速度计
    val gravityFace by produceState(false, selected?.id) {
        value = withContext(Dispatchers.IO) {
            selected?.let { WatchFaceGravity.hasGyroParallax(it) } ?: false
        }
    }

    // 返回键 / 侧滑返回：表盘界面用于打开小组件页，浮层打开时只用来关浮层。
    // 这台表把横向滑动统一转成系统「返回手势」（日志里是 CoreBackPreview.startBackNavigation），
    // 应用侧收不到完整的滑动流，所以「右滑进入小组件」实际由这里承接。
    BackHandler(enabled = active) {
        when {
            importPickerVisible -> importPickerVisible = false
            actionsVisible -> actionsVisible = false
            pickerVisible -> pickerVisible = false
            drawerOpen -> drawerOpen = false
            else -> onOpenWidgets()
        }
    }

    // 有浮层打开时把状态告诉上层：此时按主页键只关浮层，不切到应用列表
    val overlayVisible = pickerVisible || actionsVisible || drawerOpen || importPickerVisible
    LaunchedEffect(overlayVisible) { onOverlayVisibilityChanged(overlayVisible) }

    // 外部请求打开表盘选择器（来自小组件页的「表盘」入口）
    LaunchedEffect(openFacePickerRequest) {
        if (openFacePickerRequest > 0) {
            actionsVisible = false
            pickerVisible = true
        }
    }

    // 主页键：把打开着的浮层收起来，留在表盘
    LaunchedEffect(homeRequests) {
        if (homeRequests <= 0) return@LaunchedEffect
        when {
            importPickerVisible -> importPickerVisible = false
            actionsVisible -> actionsVisible = false
            pickerVisible -> pickerVisible = false
            drawerOpen -> drawerOpen = false
        }
    }

    // 表冠：转一下（任一方向累计到阈值）就打开控制中心 / 通知中心。
    // 选择器 / 商店打开时让出表冠焦点，避免和它们的滚动抢事件。
    val focusRequester = remember { FocusRequester() }
    val rotaryThreshold = with(LocalDensity.current) { 40.dp.toPx() }
    // 回调用 rememberUpdatedState 包一层：rotaryScrollable 的 behavior 不能因为每次重组产生的新 lambda 而重建。
    val openDrawerCallback by rememberUpdatedState(onOpenDrawer)
    val openNotificationsCallback by rememberUpdatedState(onOpenNotifications)

    // 表盘不是前台时不要响应表冠。
    val activeState = rememberUpdatedState(active)

    // 表冠（只在表盘页响应）：顺时针 = 控制中心，逆时针 = 通知中心
    val rotaryHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val rotaryBehavior = remember(rotaryThreshold, rotaryHaptics) {
        object : RotaryScrollableBehavior {
            private var accumulated = 0f
            private var lastTrigger = 0L

            override suspend fun CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: Orientation,
            ) {
                if (!activeState.value) return
                accumulated += delta
                if (abs(accumulated) < rotaryThreshold) return
                val clockwise = accumulated > 0f
                accumulated = 0f
                if (timestampMillis - lastTrigger < 350L) return
                lastTrigger = timestampMillis
                rotaryHaptics.performHapticFeedback(
                    androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove,
                )
                if (clockwise) openDrawerCallback() else openNotificationsCallback()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            // 手势（下拉通知 / 上拉控制中心）统一由 MainActivity 的表盘页手势处理，只有表盘页会挂；
            // 这里只挂表冠：顺时针 = 控制中心，逆时针 = 通知中心。
            .requestFocusOnHierarchyActive()
            .rotaryScrollable(behavior = rotaryBehavior, focusRequester = focusRequester),
    ) {
        if (selected?.isLunch == true) {
            // Lunch 表盘：第三方 APK 里的 FrameLayout，用插件自己的 context 实例化
            if (pickerVisible || importPickerVisible || drawerOpen) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black))
            } else {
                // 插件 View 自己不懂长按，这里补一层：点击进应用列表、长按选表盘
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                            onLongClick = { pickerVisible = true },
                        ),
                ) {
                    com.exefuer.launcher.watchface.lunch.LunchWatchFaceHost(
                        descriptor = selected!!,
                        isFaceVisible = faceVisible,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else if (useWatchmaker && !pickerVisible && !importPickerVisible) {
            WatchmakerWatchFaceHost(
                descriptor = selected,
                // 非前台时停掉 Watchmaker 的帧循环（渲染器见 faceVisible=false 会 cancelTicks），
                // 回到表盘再 bind 一次即可恢复，不会重新加载资源
                // 控制中心拉下时只冻结，不卸载：避免关闭后重建整个表盘
                isFaceVisible = faceVisible && !drawerOpen,
                refreshToken = refreshTick,
                onLongPress = { pickerVisible = true },
                onDoubleTap = null,
                onLoadFailure = { descriptor, _ -> failedFaceId = descriptor.id },
                // 重力感应表盘：打开视差，渲染层会从健康数据源读陀螺仪/加速度计；
                // 普通表盘不注册运动传感器
                gravityParallaxEnabled = gravityFace,
                motionSensorsEnabled = gravityFace,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (useWatchmaker) {
            // 表盘宿主是 AndroidView，会画在所有 Compose 内容之上；浮层打开时先把它摘掉，
            // 否则选择器/商店的界面会被表盘盖住。
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        } else if (pickerVisible || importPickerVisible) {
            // 内建数字表盘也是 Compose，浮层打开时摘掉，避免盖在浮层上
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        } else {
            BuiltinDigitalWatchFace(
                modifier = Modifier.fillMaxSize(),
                onClick = {},
                onLongClick = { pickerVisible = true },
                // 被小组件页 / 应用列表 / 控制中心盖住、或熄屏时冻结秒针与轮询
                active = faceVisible,
            )
        }
    }

    if (pickerVisible) {
        if (actionsVisible) {
            WatchFaceActionsSheet(
                installed = installed,
                selectedId = selectedId,
                isDefaultLauncher = remember { DefaultLauncher.isDefault(context) },
                errorText = importError,
                onImport = { importPickerVisible = true },
                onOpenStore = {
                    // 商店是独立 Activity，直接跳过去；回来时由 ON_RESUME 刷新表盘列表。
                    pickerVisible = false
                    actionsVisible = false
                    runCatching {
                        context.startActivity(
                            Intent(context, com.exefuer.launcher.store.WatchStoreActivity::class.java),
                        )
                    }
                },
                onOpenDefaultLauncherSettings = { DefaultLauncher.openPicker(context) },
                onOpenApps = {
                    pickerVisible = false
                    actionsVisible = false
                    onOpenApps()
                },
                onDeleteSelected = { descriptor ->
                    scope.launch {
                        withContext(Dispatchers.IO) { WatchFaceStore.delete(context, descriptor) }
                        failedFaceId = null
                        reloadToken++
                        actionsVisible = false
                    }
                },
                onDismiss = { actionsVisible = false },
            )
        } else {
            WatchFacePickerScreen(
                installed = installed,
                selectedId = selectedId,
                onSelect = { id ->
                    selectedId = id
                    failedFaceId = null
                    WatchFaceStore.select(context, id)
                },
                onDismiss = { pickerVisible = false },
                onMore = { actionsVisible = true },
                onDelete = { descriptor ->
                    scope.launch {
                        withContext(Dispatchers.IO) { WatchFaceStore.delete(context, descriptor) }
                        if (selectedId == descriptor.id) {
                            selectedId = WatchFaceStore.BUILTIN_DIGITAL_ID
                        }
                        failedFaceId = null
                        reloadToken++
                    }
                },
            )
        }
    }

    // 控制中心：由 drawerFraction 直接驱动（跟手 + 吸附），不再是"bool + 整段动画"。
    // 参考 Flue 的 GestureHost/ControlCenterLayer：拉下多少就露多少，松手才吸附。
    // 自带文件选择器：导入 .watch
    if (importPickerVisible) {
        com.exefuer.launcher.files.WatchFilePickerScreen(
            onClose = { importPickerVisible = false },
            onPicked = { file -> importWatchFile(file) },
        )
    }
}
