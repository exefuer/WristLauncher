package com.exefuer.launcher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.exefuer.launcher.data.AppEntry
import com.exefuer.launcher.data.AppListViewStyle
import com.exefuer.launcher.data.AppViewPreferences
import com.exefuer.launcher.theme.腕启Theme
import com.exefuer.launcher.watchface.WatchFaceHomeScreen

class MainActivity : ComponentActivity() {

    /**
     * 作为默认启动器时，用户按 Home 会以 `singleTask` 复用本实例并回调 [onNewIntent]；
     * 这个计数器让 Compose 侧把界面收回表盘（比如应用列表开着时按了 Home）。
     */
    private val homeRequests = mutableStateOf(0)

    private val mainHandler = Handler(Looper.getMainLooper())

    /** 息屏那一刻我们是否在前台：只有这种情况，亮屏才需要把自己拉回顶层。 */
    private var resumeAfterScreenOn = false

    /** 自恢复时系统会补发一次 HOME intent，别让它被当成「用户按了 Home」而切到应用列表。 */
    private var suppressHomeToggle = false

    /** 是否已经真正显示过一次（仅用于日志排查 Home 行为）。 */
    private var resumedOnce = false

    private val restoreRunnable = Runnable {
        if (isFinishing || isDestroyed || lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            return@Runnable
        }
        // 不是默认桌面时没必要抢前台（此时我们只是普通应用，交给系统自己恢复）
        if (anotherAppIsDefaultHome()) return@Runnable
        // 先试 moveTaskToFront：走 REORDER_TASKS，比 startActivity 少受一层前台限制
        val moved = runCatching {
            val task = getSystemService(ActivityManager::class.java)
                ?.appTasks
                ?.firstOrNull { it.taskInfo.taskId == taskId }
            task?.moveToFront()
            task != null
        }.getOrDefault(false)
        // 无论提任务是否成功，再补一次 HOME 意图兜底；已经在前台时这次调用是空操作
        if (!moved) bringSelfToFront() else mainHandler.postDelayed({ bringSelfToFront() }, 600L)
    }

    /** 亮屏后系统先把 home 任务（小米桌面）提到前台，这里再把自己的任务带回顶层。 */
    private fun bringSelfToFront() {
        if (isFinishing || isDestroyed || lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            return
        }
        suppressHomeToggle = true
        mainHandler.postDelayed({ suppressHomeToggle = false }, 3_000L)
        runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                        resumeAfterScreenOn = true
                    }
                }

                Intent.ACTION_SCREEN_ON -> {
                    val restore = resumeAfterScreenOn
                    resumeAfterScreenOn = false
                    // 留一点时间给系统完成亮屏转场，再判断自己有没有被顶掉
                    if (restore) mainHandler.postDelayed(restoreRunnable, 700L)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 应用 postSplashScreenTheme（WanQiNoActionBar）：否则 Activity 一直留在 Theme.SplashScreen，
        // 普通安卓上会显示系统 ActionBar 顶栏盖住内容。
        installSplashScreen()
        // 从图标/最近任务打开时，任务的 base intent 是 LAUNCHER，不是 HOME。
        // 这种任务息屏时不会被当作桌面跳过，小米的离线显示会走 hybrid 流程把前台抢走，
        // 所以先把自己重建成 HOME 任务，再渲染界面。
        if (savedInstanceState == null && relaunchAsHomeTask()) return
        // 内容铺满整块表盘：不加这个，底部会留一条系统 inset 的白边
        WindowCompat.setDecorFitsSystemWindows(window, false)
        rescueAfterScreenOn()
        // 普通安卓：没有 Watch 特性时，系统状态栏/导航栏会盖在 edge-to-edge 内容上。
        // 用系统栏 inset 给根布局留边（手表上 inset 为 0，保持原来的铺满圆屏）。
        val hasWatchFeature = packageManager.hasSystemFeature(PackageManager.FEATURE_WATCH)
        if (!hasWatchFeature) {
            // 普通安卓不需要顶栏：隐藏状态栏（从顶部下滑仍可临时呼出系统栏）
            WindowInsetsControllerCompat(window, window.decorView).apply {
                hide(WindowInsetsCompat.Type.statusBars())
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        setContent {
            腕启Theme {
                val rootModifier = if (hasWatchFeature) {
                    Modifier
                } else {
                    Modifier.windowInsetsPadding(WindowInsets.systemBars)
                }
                Box(modifier = Modifier.fillMaxSize().then(rootModifier)) {
                    LauncherRoot(homeRequests)
                }
            }
        }
    }

    /**
     * 把当前实例重启成一个 HOME 任务（base intent 带 `CATEGORY_HOME`）。
     *
     * 用 `CLEAR_TASK` 让新任务从零建立，任务基意图才会被改写成 HOME；
     * 直接 `startActivity` 复用旧任务的话，base intent 仍然是 LAUNCHER。
     *
     * @return 已经发起重建（此时不应继续渲染，本实例马上会被清掉）
     */
    private fun relaunchAsHomeTask(): Boolean {
        if (intent.categories?.contains(Intent.CATEGORY_HOME) == true) return false
        // 默认桌面已经被换成别的应用（比如小米桌面）时不要抢 HOME 任务，
        // 否则用户只是想「当普通应用打开」，我们却把任务伪装成桌面。
        if (anotherAppIsDefaultHome()) return false
        // 万一系统在重建后没带上 HOME 分类，避免无限重启
        val now = SystemClock.elapsedRealtime()
        if (now - lastHomeRelaunchAt < 3_000L) return false
        lastHomeRelaunchAt = now
        return runCatching {
            startActivity(
                Intent(this, MainActivity::class.java).apply {
                    action = Intent.ACTION_MAIN
                    addCategory(Intent.CATEGORY_HOME)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                },
            )
        }.isSuccess
    }

    /**
     * 当前默认桌面是否是别的应用。
     *
     * 注意不能只判断「是不是我自己」：没有设置默认桌面时系统会返回 ResolverActivity
     * （包名 `android`），那种情况仍然应该按桌面处理。
     */
    private fun anotherAppIsDefaultHome(): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
        }.getOrNull() ?: return false
        val pkg = resolved.activityInfo?.packageName ?: return false
        return pkg != packageName && pkg != "android"
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val cats = intent.categories?.joinToString("|") ?: "-"
        if (suppressHomeToggle) {
            suppressHomeToggle = false
            android.util.Log.i("WanQiHome", "onNewIntent suppressed cats=$cats state=${lifecycle.currentState}")
            return
        }
        val isHomeIntent = intent.categories?.contains(Intent.CATEGORY_HOME) == true ||
            intent.action == Intent.ACTION_MAIN
        // 只有「应用已经在前台、用户主动按 Home」时才切换页面；
        // 息屏/亮屏由系统补发的 HOME intent 不能把界面切到应用列表。
        // 注意这里用 STARTED 而不是 RESUMED：按 Home 时系统走 START_TASK_TO_FRONT，
        // 意图是在活动从 STARTED 迁到 RESUMED 的过程中送达的，用 RESUMED 会把按键吞掉。
        val wasVisible = lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        val interactive = getSystemService(PowerManager::class.java)?.isInteractive == true
        android.util.Log.i(
            "WanQiHome",
            "onNewIntent cats=$cats state=${lifecycle.currentState} visible=$wasVisible interactive=$interactive",
        )
        if (isHomeIntent && wasVisible && interactive) {
            homeRequests.value++
        }
    }

    override fun onResume() {
        super.onResume()
        resumedOnce = true
    }

    override fun onStop() {
        super.onStop()
        // 息屏流程会在广播之前就把我们切到后台，光靠 SCREEN_OFF 广播可能收不到「我本来在前台」，
        // 所以这里用「屏幕已经不亮」作为判据，保证亮屏时一定会尝试自恢复。
        if (getSystemService(PowerManager::class.java)?.isInteractive != true) {
            resumeAfterScreenOn = true
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(restoreRunnable)
        runCatching { unregisterReceiver(screenStateReceiver) }
        super.onDestroy()
    }

    /**
     * 小米的显示卸载在息屏时会把应用栈交给 MCU；如果我们的任务不是 HOME 任务，
     * 它会走「hybrid app」重装流程并顺手 force-stop 掉我们（logcat 里 `stop ... due to from pid 6989`）。
     * 这里在亮屏时把自己重新拉到顶层，至少让用户不用再手动点回来。
     */
    private fun rescueAfterScreenOn() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private companion object {
        /** 上次把自己重建成 HOME 任务的时间，用于防止重建循环 */
        var lastHomeRelaunchAt = 0L
    }
}

private enum class LauncherScreen {
    /** 表盘主页（主活动启动后直接显示） */
    WATCH_FACE,

    /** 应用抽屉 */
    APPS,
}

/**
 * 表盘桌面。
 *
 * 表盘始终留在组合里，应用列表以「铺满 + 淡入」的方式盖上来，同时后面的表盘
 * 轻微缩小、变暗，形成一个有纵深的转场；关闭时反向退出。
 */
@Composable
private fun LauncherRoot(homeRequests: MutableState<Int>) {
    // 记住当前页面：进程/界面被系统回收后回来仍是原来那一屏
    val mainContext = androidx.compose.ui.platform.LocalContext.current
    var screen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(LauncherScreen.WATCH_FACE) }
    // 小组件页里点「表盘」：回到表盘并要求它打开选择器
    val facePickerRequests = remember { mutableStateOf(0) }

    // 列表样式决定转场：蜂窝从中心放大，线性列表上滑
    val context = LocalContext.current
    var viewStyle by remember { mutableStateOf(AppViewPreferences.load(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewStyle = AppViewPreferences.load(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 主页键：表盘/应用列表/小组件之间切换；但表盘上有浮层（控制中心、选择器、导入选择器）时，
    // 主页键只用来关掉浮层、留在表盘，不切到应用列表。
    var homeOverlayOpen by remember { mutableStateOf(false) }
    // 拉起系统桌面（小米 AllApps）时先用纯黑盖住表盘：
    // 对方的窗口是半透明的，不盖的话表盘会从上方漏出来
    var blackout by remember { mutableStateOf(false) }
    LaunchedEffect(homeRequests.value) {
        android.util.Log.i("WanQiHome", "toggle req=${homeRequests.value} overlay=$homeOverlayOpen screen=$screen")
        if (homeRequests.value > 0 && !homeOverlayOpen) {
            if (screen == LauncherScreen.WATCH_FACE) {
                // 应用列表样式选了「系统桌面」时：按下表冠直接拉起系统桌面，
                // 不走「先显示应用列表页、再跳转」那一步（那样会闪一下黑屏）
                val style = com.exefuer.launcher.data.AppViewPreferences.load(mainContext)
                if (style == com.exefuer.launcher.data.AppListViewStyle.SYSTEM_DRAWER) {
                    val intent = com.exefuer.launcher.data.AppViewPreferences
                        .resolveSystemDrawerIntent(mainContext)
                    if (intent != null && runCatching { mainContext.startActivity(intent) }.isSuccess) {
                        // 系统桌面是半透明窗口：先把表盘盖成纯黑
                        blackout = true
                        return@LaunchedEffect
                    }
                }
                screen = LauncherScreen.APPS
            } else {
                screen = LauncherScreen.WATCH_FACE
            }
        }
    }


    val drawerOpen = screen == LauncherScreen.APPS
    val isNestStyle = viewStyle == AppListViewStyle.NEST
    val faceScale by animateFloatAsState(
        targetValue = if (drawerOpen && !isNestStyle) 0.92f else 1f,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "faceScale",
    )
    val faceAlpha by animateFloatAsState(
        targetValue = if (drawerOpen && !isNestStyle) 0.22f else 1f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "faceAlpha",
    )


    // ---- 通知中心：跟手下拉抽屉 ----
    var notificationsOpen by remember { mutableStateOf(false) }
    val drawerProgress = remember { androidx.compose.animation.core.Animatable(0f) }
    val uiScope = rememberCoroutineScope()

    fun openNotificationDrawer() {
        notificationsOpen = true
        uiScope.launch {
            drawerProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            )
        }
    }

    fun closeNotificationDrawer() {
        uiScope.launch {
            drawerProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
            )
            notificationsOpen = false
        }
    }

    val faceSwipeUpThreshold = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }

    // 表盘页手势（只有这个 Activity 在表盘页挂这个 modifier）：
    // - 从顶部落下 → 通知中心抽屉跟手展开；
    // - 从下半屏往上滑 → 控制中心 Activity。
    val notificationDragModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val height = size.height.toFloat()
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position.y > height * 0.35f && !notificationsOpen) {
                // 从下半屏往上滑 → 控制中心
                var totalDy = 0f
                var lastY = down.position.y
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    totalDy += change.position.y - lastY
                    lastY = change.position.y
                }
                if (down.position.y > height * 0.55f && totalDy < -faceSwipeUpThreshold) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                context,
                                com.exefuer.launcher.controlcenter.ControlCenterActivity::class.java,
                            ),
                        )
                    }
                }
                return@awaitEachGesture
            }
            val startProgress = drawerProgress.value
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val dy = change.position.y - down.position.y
                val target = (startProgress + dy / (height * 0.7f)).coerceIn(0f, 1f)
                uiScope.launch { drawerProgress.snapTo(target) }
            }
            if (drawerProgress.value > 0.35f) openNotificationDrawer() else closeNotificationDrawer()
        }
    }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = faceScale
                    scaleY = faceScale
                    alpha = faceAlpha
                }
                // 下拉通知只在表盘页生效；应用列表打开时不再响应
                .then(
                    if (notificationsOpen || screen != LauncherScreen.WATCH_FACE) {
                        Modifier
                    } else {
                        notificationDragModifier
                    },
                ),
        ) {
            // 表盘为主 Activity 内容；小组件页已拆成独立 Activity（WidgetsActivity）
            WatchFaceHomeScreen(
                onOpenApps = { screen = LauncherScreen.APPS },
                onOpenWidgets = {
                    runCatching {
                        context.startActivity(
                            Intent(context, com.exefuer.launcher.widgets.WidgetsActivity::class.java),
                        )
                    }
                },
                onOpenNotifications = { openNotificationDrawer() },
                onOpenControlCenter = {
                    runCatching {
                        context.startActivity(
                            Intent(
                                context,
                                com.exefuer.launcher.controlcenter.ControlCenterActivity::class.java,
                            ),
                        )
                    }
                },
                openFacePickerRequest = facePickerRequests.value,
                active = screen == LauncherScreen.WATCH_FACE && !notificationsOpen,
                homeRequests = homeRequests.value,
                onOverlayVisibilityChanged = { homeOverlayOpen = it },
            )
        }

        // 蜂窝视图从中心放大进入，线性列表保持上滑
        // 通知中心下拉抽屉
        if (notificationsOpen || drawerProgress.value > 0f) {
            com.exefuer.launcher.notifications.NotificationDrawer(
                progress = drawerProgress.value,
                onClose = { closeNotificationDrawer() },
            )
        }

        // 系统桌面启动期间：整屏纯黑，避免半透明窗口透出表盘
        if (blackout) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black))
        }

        val style = viewStyle
        AnimatedVisibility(
            visible = drawerOpen,
            enter = when (style) {
                // 巢自己处理转场（表盘渐黑 + 中心冒出/四周由外向内）：外层直接显示，
                // 不要再叠加缩放/淡入，否则会盖掉它自己的动画
                AppListViewStyle.NEST -> androidx.compose.animation.EnterTransition.None
                AppListViewStyle.LIST -> slideInVertically(
                    animationSpec = tween(durationMillis = 340, easing = FastOutSlowInEasing),
                    initialOffsetY = { fullHeight -> fullHeight },
                ) + fadeIn(animationSpec = tween(durationMillis = 200))
                else -> scaleIn(
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                    initialScale = 0.25f,
                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                ) + fadeIn(animationSpec = tween(durationMillis = 220))
            },
            exit = if (style != AppListViewStyle.LIST) {
                scaleOut(
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
                    targetScale = 0.25f,
                    transformOrigin = TransformOrigin(0.5f, 0.5f),
                ) + fadeOut(animationSpec = tween(durationMillis = 200))
            } else {
                slideOutVertically(
                    animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                    targetOffsetY = { fullHeight -> fullHeight },
                ) + fadeOut(animationSpec = tween(durationMillis = 160))
            },
        ) {
            AppListScreen(
                onClose = { screen = LauncherScreen.WATCH_FACE },
            )
        }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
fun DefaultPreview() {
    // 预览用的假数据
    val fakeApps = List(15) { index ->
        AppEntry("com.example.$index", "App $index", false)
    }
    腕启Theme {
        AppListScreen(fakeApps)
    }
}
