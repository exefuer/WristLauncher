package com.exefuer.launcher.store

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.wear.compose.foundation.CurvedLayout
import androidx.wear.compose.foundation.CurvedTextStyle
import androidx.wear.compose.material3.curvedText
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextButton
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.store.WatchStoreCategory
import com.flue.launcher.watchface.store.WatchStoreQuery
import com.flue.launcher.watchface.store.WatchStoreSort
import com.flue.launcher.watchface.store.WatchStoreWatchFace
import com.flue.launcher.watchface.store.WatchStoreWatchFaceDetail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 兜底底色：拿不到表盘预览图时用它。 */
private val DefaultItemColor = Color(0xFF2F3036)

/**
 * 表盘商店（独立 Activity 的内容）。
 *
 * 列表与详情都用 Wear Material3 组件：`AppScaffold` + `ScreenScaffold` +
 * `TransformingLazyColumn` + `Button`；每个列表项的底色从该表盘的预览图里取色，
 * 取不到时退回 [DefaultItemColor]。
 */
@Composable
fun WatchStoreScreen(
    onClose: () -> Unit,
    onInstalled: (WatchFaceDescriptor) -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onClose)

    var detailId by remember { mutableStateOf<String?>(null) }
    val current = detailId
    if (current == null) {
        StoreList(
            modifier = modifier,
            onClose = onClose,
            onOpen = { detailId = it },
        )
    } else {
        StoreDetail(
            watchFaceId = current,
            modifier = modifier,
            onBack = { detailId = null },
            onInstalled = { descriptor ->
                detailId = null
                onInstalled(descriptor)
            },
        )
    }
}

// ==========================================
// 列表
// ==========================================
@Composable
private fun StoreList(
    onClose: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { WatchStore.repository(context) }
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    var categories by remember { mutableStateOf(emptyList<WatchStoreCategory>()) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var sort by remember { mutableStateOf(WatchStoreSort.POPULAR) }
    var items by remember { mutableStateOf(emptyList<WatchStoreWatchFace>()) }
    var page by remember { mutableIntStateOf(1) }
    var totalPages by remember { mutableIntStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        runCatching { withContext(Dispatchers.IO) { repository.getCategories() } }
            .onSuccess { categories = it }
    }

    suspend fun loadPage(target: Int, replace: Boolean) {
        if (loading) return
        loading = true
        errorText = null
        runCatching {
            withContext(Dispatchers.IO) {
                repository.listWatchFaces(
                    WatchStoreQuery(
                        page = target,
                        limit = 12,
                        sort = sort,
                        categorySlug = selectedCategory,
                    ),
                )
            }
        }.onSuccess { result ->
            items = if (replace) result.data else items + result.data
            page = result.pagination.page
            totalPages = result.pagination.totalPages.coerceAtLeast(1)
        }.onFailure { error ->
            errorText = error.message?.takeIf(String::isNotBlank) ?: "商店连接失败"
        }
        loading = false
    }

    LaunchedEffect(sort, selectedCategory) {
        items = emptyList()
        loadPage(1, replace = true)
    }

    LaunchedEffect(listState, items.size, page, totalPages) {
        snapshotFlow { listState.layoutInfo.visibleItems.lastOrNull()?.index ?: 0 }
            .collect { lastVisible ->
                if (items.isNotEmpty() && lastVisible >= items.size - 2 && page < totalPages && !loading) {
                    loadPage(page + 1, replace = false)
                }
            }
    }

    var searchQuery by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }

    // 搜索单独一页：主列表里不放输入框，表冠焦点才不会被输入框抢走
    if (searchOpen) {
        StoreSearchScreen(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            items = items,
            onBack = { searchOpen = false },
            onOpen = { id ->
                searchOpen = false
                onOpen(id)
            },
        )
        return
    }

    // 用 Wear 官方的 TimeText：弧形时间由 AppScaffold 的 timeText 槽位自动摆放
    AppScaffold(timeText = { TimeText() }) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = onClose,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("关闭") }
            },
        ) { padding ->
            TransformingLazyColumn(
                modifier = modifier.fillMaxWidth(),
                state = listState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    ListHeader(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) { Text("表盘商店") }
                }

                // 搜索入口：点开单独一页输入，主列表保持表冠可滚动
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Color(0xFF3A3B42))
                            .focusProperties { canFocus = false }
                            .clickable { searchOpen = true }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = if (searchQuery.isBlank()) "搜索表盘" else "搜索：$searchQuery",
                            color = if (searchQuery.isBlank()) Color(0xFF9AA0A8) else Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(
                            onClick = {
                                sort = if (sort == WatchStoreSort.POPULAR) {
                                    WatchStoreSort.LATEST
                                } else {
                                    WatchStoreSort.POPULAR
                                }
                            },
                        ) { Text(if (sort == WatchStoreSort.POPULAR) "热门" else "最新") }
                        // 分类轮换：全部 → Analog → Anime → …（圆屏上比一排按钮省地方）
                        TextButton(
                            onClick = {
                                val slugs = listOf<String?>(null) + categories.map { it.slug }
                                val index = slugs.indexOf(selectedCategory)
                                selectedCategory = slugs[(index + 1) % slugs.size]
                            },
                        ) {
                            val current = categories.firstOrNull { it.slug == selectedCategory }
                            Text(current?.name ?: "全部", maxLines = 1)
                        }
                    }
                }

                items(items.size) { index ->
                    val face = items[index]
                    StoreItem(face = face, onClick = { onOpen(face.id) })
                }

                if (loading) {
                    item { HintText("加载中…") }
                } else if (errorText != null) {
                    item { HintText(errorText!!, color = Color(0xFFFF8A80)) }
                } else if (items.isEmpty()) {
                    item { HintText("这个分类下还没有表盘") }
                }
            }
        }
    }
}

/** 搜索页：输入关键字过滤已加载的表盘，输入框独立一页，主列表的表冠不受影响。 */
@Composable
private fun StoreSearchScreen(
    query: String,
    onQueryChange: (String) -> Unit,
    items: List<WatchStoreWatchFace>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val focusRequester = remember { androidx.compose.ui.focus.FocusRequester() }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current

    val results = remember(items, query) {
        if (query.isBlank()) {
            items
        } else {
            items.filter { it.name.contains(query.trim(), ignoreCase = true) }
        }
    }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    AppScaffold(timeText = { TimeText() }) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = {
                        keyboard?.hide()
                        onBack()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("返回") }
            },
        ) { padding ->
            TransformingLazyColumn(
                state = listState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    ListHeader(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) { Text("搜索表盘") }
                }

                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Color(0xFF3A3B42))
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text("输入表盘名", color = Color(0xFF9AA0A8), fontSize = 14.sp)
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = query,
                            onValueChange = onQueryChange,
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = Color.White,
                                fontSize = 14.sp,
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input.ImeAction.Search,
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onSearch = { keyboard?.hide() },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                        )
                    }
                }

                items(results.size) { index ->
                    val face = results[index]
                    StoreItem(face = face, onClick = {
                        keyboard?.hide()
                        onOpen(face.id)
                    })
                }

                if (results.isEmpty()) {
                    item { HintText("没有找到相关表盘") }
                }
            }
        }
    }
}

/** 一行表盘：底色取自预览图的主色，默认 #2F3036。 */
@Composable
private fun TransformingLazyColumnItemScope.StoreItem(
    face: WatchStoreWatchFace,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { WatchStore.repository(context) }
    val spec = rememberTransformationSpec()
    // 圆屏用圆形缩略图，方屏用圆角矩形
    val roundScreen = com.flue.launcher.ui.common.isFlueScreenRound()

    var thumbnail by remember(face.id) { mutableStateOf<ImageBitmap?>(null) }
    var container by remember(face.id) { mutableStateOf(DefaultItemColor) }

    val downloads by WatchDownloadManager.states.collectAsState()
    val downloadState = downloads[face.id]

    LaunchedEffect(face.id) {
        val result = withContext(Dispatchers.IO) {
            val bitmap = runCatching { repository.loadPreview(face.id, 96, 96) }.getOrNull()
            bitmap?.asImageBitmap() to dominantContainerColor(bitmap)
        }
        thumbnail = result.first
        container = result.second
    }

    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = Color.White,
            secondaryContentColor = Color(0xFFD2D6DD),
        ),
        icon = thumbnail?.let { image ->
            {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(if (roundScreen) CircleShape else RoundedCornerShape(10.dp)),
                )
            }
        },
        label = {
            Text(text = face.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        secondaryLabel = {
            Text(
                text = when (val state = downloadState) {
                    is WatchDownloadManager.State.Downloading ->
                        state.percent?.let { "下载中 $it%" } ?: "下载中…"
                    WatchDownloadManager.State.Installing -> "安装中…"
                    is WatchDownloadManager.State.Completed -> "已安装"
                    is WatchDownloadManager.State.Failed -> "下载失败"
                    null -> "${face.category.name} · ↓${face.downloadCount}"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
    )
}

// ==========================================
// 详情
// ==========================================
@Composable
private fun StoreDetail(
    watchFaceId: String,
    onBack: () -> Unit,
    onInstalled: (WatchFaceDescriptor) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val repository = remember { WatchStore.repository(context) }
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    var detail by remember { mutableStateOf<WatchStoreWatchFaceDetail?>(null) }
    var preview by remember { mutableStateOf<ImageBitmap?>(null) }
    var container by remember { mutableStateOf(DefaultItemColor) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // 下载在进程级管理器里跑，离开这个页面也不会中断
    val roundScreen = com.flue.launcher.ui.common.isFlueScreenRound()
    val downloads by WatchDownloadManager.states.collectAsState()
    val downloadState = downloads[watchFaceId]

    LaunchedEffect(downloadState) {
        when (val state = downloadState) {
            is WatchDownloadManager.State.Completed -> {
                WatchDownloadManager.clear(watchFaceId)
                onInstalled(state.descriptor)
            }
            is WatchDownloadManager.State.Failed -> errorText = state.message
            else -> Unit
        }
    }

    LaunchedEffect(watchFaceId) {
        runCatching { withContext(Dispatchers.IO) { repository.getWatchFace(watchFaceId) } }
            .onSuccess { loaded ->
                detail = loaded
                val (image, color) = withContext(Dispatchers.IO) {
                    val bitmap = runCatching { repository.loadPreview(watchFaceId, 240, 240) }.getOrNull()
                    bitmap?.asImageBitmap() to dominantContainerColor(bitmap)
                }
                preview = image
                container = color
            }
            .onFailure { error ->
                errorText = error.message?.takeIf(String::isNotBlank) ?: "表盘详情加载失败"
            }
    }

    AppScaffold(timeText = { TimeText() }) {
        ScreenScaffold(
            scrollState = listState,
            edgeButton = {
                EdgeButton(
                    onClick = onBack,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                ) { Text("返回") }
            },
        ) { padding ->
            TransformingLazyColumn(
                modifier = modifier,
                state = listState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                item {
                    ListHeader(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) { Text(detail?.name ?: "表盘详情") }
                }

                val image = preview
                if (image != null) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Image(
                                bitmap = image,
                                contentDescription = detail?.name,
                                modifier = Modifier
                                    .size(120.dp)
                                    .clip(if (roundScreen) CircleShape else RoundedCornerShape(28.dp)),
                            )
                        }
                    }
                }

                val current = detail
                if (current != null) {
                    item {
                        Text(
                            text = buildString {
                                append(current.category.name)
                                if (current.uploader.username.isNotBlank()) {
                                    append(" · ").append(current.uploader.username)
                                }
                                append(" · ↓").append(current.downloadCount)
                                current.wmVersion?.let { append(" · WM ").append(it) }
                                if (current.layerCount > 0) append(" · ").append(current.layerCount).append(" 层")
                            },
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF9AA0A8),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (current.description.isNotBlank()) {
                        item {
                            Text(
                                text = current.description,
                                modifier = Modifier.fillMaxWidth(),
                                color = Color(0xFFD8DBE0),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                errorText = null
                                WatchDownloadManager.start(context, current.id)
                            },
                            modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                            transformation = SurfaceTransformation(spec),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = container,
                                contentColor = Color.White,
                            ),
                        ) {
                            Text(
                                when (val state = downloadState) {
                                    is WatchDownloadManager.State.Downloading ->
                                        state.percent?.let { "$it%" } ?: "下载中…"
                                    WatchDownloadManager.State.Installing -> "安装中…"
                                    is WatchDownloadManager.State.Failed -> "重试安装"
                                    else -> "安装表盘"
                                },
                            )
                        }
                    }
                }

                if (errorText != null) {
                    item { HintText(errorText!!, color = Color(0xFFFF8A80)) }
                }
            }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.HintText(
    text: String,
    color: Color = Color(0xFF9AA0A8),
) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        color = color,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
    )
}

/**
 * 从表盘预览图里取一个适合做列表项底色的颜色：
 * 把下采样后的像素按色相分成 12 个区间，取「最鲜艳的那一撮」的色相，
 * 再用固定的饱和度/明度生成底色（保证白字可读），太灰的图回落到 [DefaultItemColor]。
 */
private fun dominantContainerColor(bitmap: Bitmap?): Color {
    if (bitmap == null) return DefaultItemColor

    val sample = 12
    val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, sample, sample, true) }
        .getOrNull() ?: return DefaultItemColor

    val buckets = FloatArray(12)
    val hsv = FloatArray(3)
    for (y in 0 until sample) {
        for (x in 0 until sample) {
            val pixel = scaled.getPixel(x, y)
            if ((pixel ushr 24) and 0xFF < 160) continue
            android.graphics.Color.RGBToHSV(
                (pixel shr 16) and 0xFF,
                (pixel shr 8) and 0xFF,
                pixel and 0xFF,
                hsv,
            )
            if (hsv[1] < 0.22f || hsv[2] < 0.12f) continue
            val bucket = ((hsv[0] / 30f).toInt().coerceIn(0, 11))
            buckets[bucket] += hsv[1]
        }
    }

    val best = buckets.indices.maxByOrNull { buckets[it] } ?: return DefaultItemColor
    if (buckets[best] <= 0f) return DefaultItemColor

    val hue = best * 30f + 15f
    val color = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.42f, 0.27f))
    return Color(color)
}
