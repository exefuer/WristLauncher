package com.exefuer.launcher.watchface

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import com.exefuer.launcher.rememberResumeTick
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.foundation.rotary.rotaryScrollable
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.curvedText
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.flue.launcher.watchface.WatchFaceDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CardAccent = Color(0xFFE8C48A)
private val CardAccentContent = Color(0xFF2A2419)
private val CardSecondary = Color(0xFF3A3122)

/**
 * 表盘选择器：整屏卡片式翻页。
 *
 * - 每页是一块铺满屏幕的表盘预览，顶部是表盘名，底部是「编辑（使用）」和「预览」两个圆钮。
 * - 左右滑动或转表冠翻页；长按卡片打开「更多」；返回键退出。
 * - 圆屏裁圆、方屏裁圆角矩形，裁剪在 [maskPreview] 里按位图做。
 */
@Composable
fun WatchFacePickerScreen(
    installed: List<WatchFaceDescriptor>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    onMore: () -> Unit,
    onDelete: (WatchFaceDescriptor) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 第一页永远是内置数字表盘，后面是已安装的 .watch 表盘。
    val selectedPage = remember(installed, selectedId) {
        val index = installed.indexOfFirst { it.id == selectedId }
        if (index >= 0) index + 1 else 0
    }
    val pagerState = rememberPagerState(
        initialPage = selectedPage.coerceAtLeast(0),
        pageCount = { installed.size + 1 },
    )

    val roundScreen = LocalConfiguration.current.isScreenRound
    var pendingDelete by remember { mutableStateOf<WatchFaceDescriptor?>(null) }

    // 表冠：转一格（累计到阈值）就翻到下一块表盘，一格只翻一页
    val rotaryFocusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val rotaryBehavior = remember(pagerState) {
        object : androidx.wear.compose.foundation.rotary.RotaryScrollableBehavior {
            private var accumulated = 0f
            private var cooldownUntil = 0L

            override suspend fun kotlinx.coroutines.CoroutineScope.performScroll(
                timestampMillis: Long,
                delta: Float,
                inputDeviceId: Int,
                orientation: androidx.compose.foundation.gestures.Orientation,
            ) {
                // 翻页后的短时间内忽略后续增量，避免一次拨动连翻好几页
                if (timestampMillis < cooldownUntil) {
                    accumulated = 0f
                    return
                }
                accumulated += delta
                if (kotlin.math.abs(accumulated) < 40f) return
                val step = if (accumulated > 0f) 1 else -1
                accumulated = 0f
                val target = (pagerState.currentPage + step).coerceIn(0, pagerState.pageCount - 1)
                if (target == pagerState.currentPage) return
                cooldownUntil = timestampMillis + 180L
                pagerState.animateScrollToPage(target)
            }
        }
    }

    BackHandler(onBack = onDismiss)

    AppScaffold(timeText = {}) {
        Box(modifier = Modifier.fillMaxSize()) {
        HorizontalPagerScaffold(pagerState = pagerState, pageIndicator = null) {
            // 从别处返回后表冠焦点会丢：用 resumeTick 重建一次容器（应用列表页也是这么做的）
            val resumeTick = rememberResumeTick()
            androidx.compose.runtime.key(resumeTick) {
                HorizontalPager(
                    state = pagerState,
                    modifier = modifier
                        .fillMaxSize()
                        .requestFocusOnHierarchyActive()
                        .rotaryScrollable(rotaryBehavior, focusRequester = rotaryFocusRequester),
                    contentPadding = PaddingValues(all = 22.dp),
                    // 表冠由上面的自定义行为接管，pager 自身的 rotary 关掉避免双重滚动
                    rotaryScrollableBehavior = null,
                ) { page ->
                    val descriptor = installed.getOrNull(page - 1)
                    val isSelected = if (descriptor == null) {
                        selectedId == WatchFaceStore.BUILTIN_DIGITAL_ID
                    } else {
                        descriptor.id == selectedId
                    }
                    FaceCard(
                        descriptor = descriptor,
                        isSelected = isSelected,
                        roundScreen = roundScreen,
                        // 点一下封面：选中并退出选择器
                        onClick = {
                            onSelect(descriptor?.id ?: WatchFaceStore.BUILTIN_DIGITAL_ID)
                            onDismiss()
                        },
                        // 内建表盘不能删，长按仍是「更多」；其它表盘长按 = 删除
                        onLongPress = {
                            if (descriptor == null) onMore() else pendingDelete = descriptor
                        },
                    )
                }
            }
        }

        // 删除确认：淡入 + 轻微缩放（页面转场动画）
        var lastDeleteTarget by remember { mutableStateOf<WatchFaceDescriptor?>(null) }
        androidx.compose.runtime.LaunchedEffect(pendingDelete) {
            if (pendingDelete != null) lastDeleteTarget = pendingDelete
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = pendingDelete != null,
            enter = androidx.compose.animation.fadeIn(
                animationSpec = androidx.compose.animation.core.tween(180),
            ) + androidx.compose.animation.scaleIn(
                animationSpec = androidx.compose.animation.core.tween(180),
                initialScale = 0.90f,
            ),
            exit = androidx.compose.animation.fadeOut(
                animationSpec = androidx.compose.animation.core.tween(140),
            ) + androidx.compose.animation.scaleOut(
                animationSpec = androidx.compose.animation.core.tween(140),
                targetScale = 0.90f,
            ),
        ) {
            lastDeleteTarget?.let { target ->
                DeleteConfirmDialog(
                    descriptor = target,
                    onConfirm = {
                        onDelete(target)
                        pendingDelete = null
                    },
                    onDismiss = { pendingDelete = null },
                )
            }
        }

        }

        // 弧形贴边的进度指示器：沿屏幕底部边缘画一段圆弧，按当前页推进
        val progressColor = MaterialTheme.colorScheme.primary
        if (pendingDelete == null) androidx.compose.foundation.Canvas(
            modifier = Modifier.fillMaxSize(),
        ) {
            val fraction = if (pagerState.pageCount <= 1) {
                1f
            } else {
                (pagerState.currentPage + 1f) / pagerState.pageCount
            }
            val stroke = 4.dp.toPx()
            val radius = size.minDimension / 2f - stroke * 1.2f
            val arcSize = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
            val topLeft = androidx.compose.ui.geometry.Offset(
                (size.width - radius * 2f) / 2f,
                (size.height - radius * 2f) / 2f,
            )
            // 0° = 3 点钟方向、顺时针；30° → 150° 正好经过正下方
            val startAngle = 30f
            val totalSweep = 120f
            drawArc(
                color = Color(0x40FFFFFF),
                startAngle = startAngle,
                sweepAngle = totalSweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
            drawArc(
                color = progressColor,
                // 从左侧（150°）往右增长：f=0 长度为 0，f=1 铺满整段
                startAngle = startAngle + totalSweep * (1f - fraction),
                sweepAngle = totalSweep * fraction,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = stroke,
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
        }
    }
}

/** 一页：整块表盘 + 顶部名字；点击选中并退出，长按进「更多」。 */
@Composable
private fun FaceCard(
    descriptor: WatchFaceDescriptor?,
    isSelected: Boolean,
    roundScreen: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
) {
    val maskShape: Shape = if (roundScreen) CircleShape else RoundedCornerShape(28.dp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                shape = maskShape
                clip = true
            }
            .background(Color.Black)
            .border(1.5.dp, Color(0x33FFFFFF), maskShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                onLongClickLabel = "更多",
            ),
    ) {
        FacePreview(
            descriptor = descriptor,
            roundScreen = roundScreen,
            modifier = Modifier.fillMaxSize(),
        )

        // 顶部压暗一点，保证弧线标题在亮色表盘上也看得清
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(72.dp)
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.5f),
                        1f to Color.Transparent,
                    ),
                ),
        )

        // 表盘名沿圆屏顶部弧线排布，不再压在预览中间
        val accent by com.exefuer.launcher.theme.FacePalette.accent
        CurvedLayout(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            anchor = 270f,
        ) {
            curvedText(
                text = descriptor?.displayName ?: "内置数字表盘",
                // 当前正在用的那块用表盘强调色标出来
                color = if (isSelected) accent else Color.White,
                style = CurvedTextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxSweepAngle = 110f,
            )
        }
    }
}

/** 预览：优先用 `.watch` 包里的 preview 图，按屏幕形状裁好后铺满卡片。 */
@Composable
private fun FacePreview(
    descriptor: WatchFaceDescriptor?,
    roundScreen: Boolean,
    modifier: Modifier = Modifier,
) {
    if (descriptor == null) {
        BuiltinDigitalWatchFace(modifier = modifier, onClick = {})
        return
    }

    val maskedPreview by produceState<ImageBitmap?>(null, descriptor.previewFilePath, roundScreen) {
        value = withContext(Dispatchers.IO) {
            val path = descriptor.previewFilePath ?: return@withContext null
            val raw = runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
                ?: return@withContext null
            runCatching { maskPreview(raw, roundScreen).asImageBitmap() }.getOrNull()
        }
    }

    val bitmap = maskedPreview
    if (bitmap != null) {
        Image(
            bitmap = bitmap,
            contentDescription = descriptor.displayName,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = modifier.background(Color(0xFF15171C)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "无预览图",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF5B6068),
            )
        }
    }
}

/**
 * 把预览图裁成屏幕形状：圆屏 → 圆形，方屏 → 圆角矩形。裁完后圆角/圆外像素为透明。
 */
private fun maskPreview(
    source: android.graphics.Bitmap,
    round: Boolean,
): android.graphics.Bitmap {
    val size = minOf(source.width, source.height)
    val out = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(out)
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        shader = android.graphics.BitmapShader(
            source,
            android.graphics.Shader.TileMode.CLAMP,
            android.graphics.Shader.TileMode.CLAMP,
        )
    }
    val path = android.graphics.Path().apply {
        if (round) {
            addCircle(size / 2f, size / 2f, size / 2f, android.graphics.Path.Direction.CW)
        } else {
            addRoundRect(
                0f,
                0f,
                size.toFloat(),
                size.toFloat(),
                size * 0.12f,
                size * 0.12f,
                android.graphics.Path.Direction.CW,
            )
        }
    }
    canvas.drawPath(path, paint)
    return out
}

/**
 * 「更多」页：把不常用的动作收在一张 Wear M3 列表里。
 */
@Composable
fun WatchFaceActionsSheet(
    installed: List<WatchFaceDescriptor>,
    selectedId: String,
    isDefaultLauncher: Boolean,
    errorText: String?,
    onImport: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenDefaultLauncherSettings: () -> Unit,
    onOpenApps: () -> Unit,
    onDeleteSelected: (WatchFaceDescriptor) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    AppScaffold(timeText = {}) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("返回") }
            },
        ) { padding ->
            TransformingLazyColumn(state = listState, contentPadding = padding) {
                item {
                    ListHeader(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) { Text("更多") }
                }

                item {
                    ActionButton(
                        title = "表盘商店",
                        subtitle = "在线挑表盘，下载即安装",
                        onClick = onOpenStore,
                    )
                }

                item {
                    ActionButton(
                        title = if (isDefaultLauncher) "已是默认启动器" else "设为默认启动器",
                        subtitle = if (isDefaultLauncher) {
                            "按 Home 键直接回到表盘"
                        } else {
                            "在系统设置中选择「腕启」"
                        },
                        onClick = onOpenDefaultLauncherSettings,
                    )
                }

                item {
                    ActionButton(
                        title = "导入 .watch 文件",
                        subtitle = "从文件选择器安装",
                        onClick = onImport,
                    )
                }

                item {
                    ActionButton(
                        title = "打开应用列表",
                        subtitle = "所有可启动应用",
                        onClick = onOpenApps,
                    )
                }

                val selected = installed.firstOrNull { it.id == selectedId }
                if (selected != null) {
                    item {
                        ActionButton(
                            title = "删除当前表盘",
                            subtitle = selected.displayName,
                            onClick = { onDeleteSelected(selected) },
                        )
                    }
                }

                if (errorText != null) {
                    item {
                        Text(
                            text = errorText,
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFFFF8A80),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.ActionButton(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    selected: Boolean = false,
) {
    val spec = rememberTransformationSpec()
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Color(0xFF3A3D46) else Color(0xFF2F3036),
            contentColor = Color.White,
            secondaryContentColor = Color(0xFF9AA0A8),
        ),
        label = { Text(title) },
        secondaryLabel = if (subtitle != null) {
            { Text(subtitle) }
        } else {
            null
        },
    )
}

/** 商店里的元信息文案偏长，压成一行能放下的短标签。 */
internal fun WatchFaceDescriptor.shortSummary(): String =
    summary
        .replace("Watchmaker Studio 2.0", "WM 2.0")
        .replace("Watchmaker 1.0", "WM 1.0")
        .replace(" 个图层", " 层")
        .ifBlank { "Watchmaker 表盘" }

/** 删除确认：Wear Compose 列表样式 —— 名称、预览图、删除（淡红）、取消。 */
@Composable
private fun DeleteConfirmDialog(
    descriptor: WatchFaceDescriptor,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    AppScaffold(timeText = {}) {
        ScreenScaffold(scrollState = listState) { padding ->
            TransformingLazyColumn(state = listState, contentPadding = padding) {
                item {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) {
                        Text(
                            text = descriptor.displayName,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                }

                item {
                    Button(
                        onClick = onConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        colors = ButtonDefaults.buttonColors(
                            // 淡红色：把主题的 error 往白色提亮，得到浅粉红
                            containerColor = androidx.compose.ui.graphics.lerp(
                                MaterialTheme.colorScheme.error,
                                Color.White,
                                0.62f,
                            ),
                            contentColor = Color.Black,
                        ),
                    ) {
                        Text("删除")
                    }
                }

                item {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                    ) {
                        Text("取消")
                    }
                }
            }
        }
    }
}