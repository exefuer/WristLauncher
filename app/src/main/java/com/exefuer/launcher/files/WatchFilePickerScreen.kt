package com.exefuer.launcher.files

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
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
import com.exefuer.launcher.theme.FacePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val ItemColor = Color(0xFF2F3036)

/** 一个可浏览的根目录。 */
private data class PickerRoot(val label: String, val dir: File?)

/** 选择结果：目录或文件。 */
private sealed interface PickerEntry {
    data class Directory(val file: File) : PickerEntry
    data class Archive(val file: File) : PickerEntry
}

/**
 * 自带的文件选择器（Wear OS 没有系统文件选择器）。
 *
 * 从「下载 / 存储根目录 / 应用文件目录」三个入口进入，列目录、进子目录，只把
 * `.watch`（Watchmaker）与 `.bin`（小米 Vela）文件当成可选项；选中后交给调用方导入。
 *
 * 读取整个 `/sdcard` 需要「所有文件访问权限」，没有时会显示一行授予入口。
 */
@Composable
fun WatchFilePickerScreen(
    onClose: () -> Unit,
    onPicked: (File) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val palette by FacePalette.container

    val roots = remember {
        listOf(
            PickerRoot("下载", Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)),
            PickerRoot("存储根目录", Environment.getExternalStorageDirectory()),
            PickerRoot("应用文件", context.getExternalFilesDir(null)),
        )
    }

    var currentDir by remember { mutableStateOf(roots.firstOrNull { it.dir?.exists() == true }?.dir) }
    var entries by remember { mutableStateOf(emptyList<PickerEntry>()) }
    var loading by remember { mutableStateOf(false) }
    var reloadToken by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var errorText by remember { mutableStateOf<String?>(null) }
    // targetSdk 29：只要拿到存储权限，就能直接读 /sdcard（传统存储模式）
    var hasStoragePermission by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasStoragePermission = granted
        if (granted) {
            // 重新触发一次目录读取
            reloadToken++
        } else {
            errorText = "没有存储权限，读不到下载目录"
        }
    }

    // 进入选择器就自动申请一次存储权限（这是 D:\Project\4 里腕上小纸条的做法）
    LaunchedEffect(Unit) {
        if (!hasStoragePermission) {
            permissionLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    // Android 11+：/sdcard 列表为空时提示授予「所有文件访问权限」
    // 默认不打扰：API 29 直接申请存储权限就能读 /sdcard；
    // 只有高版本系统（30+）列目录为空、又没有「所有文件访问权限」时才提示。
    // API 29 直接申请存储权限就能读 /sdcard，不需要 MANAGE_EXTERNAL_STORAGE 那套跳转
    var needsAllFiles by remember { mutableStateOf(false) }
    val allFilesLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) {
        needsAllFiles = android.os.Build.VERSION.SDK_INT >= 30 &&
            !android.os.Environment.isExternalStorageManager()
        reloadToken++
    }

    LaunchedEffect(currentDir, reloadToken) {
        val dir = currentDir ?: return@LaunchedEffect
        loading = true
        errorText = null
        val result = withContext(Dispatchers.IO) { runCatching { readEntries(dir) } }
        result
            .onSuccess {
                entries = it

                android.util.Log.d("Picker", "dir=$dir entries=${it.size}")
            }
            .onFailure {
                entries = emptyList()
                errorText = "无法读取这个目录"
            }
        loading = false
    }

    BackHandler {
        val parent = currentDir?.parentFile
        if (parent != null && parent.canRead()) currentDir = parent else onClose()
    }

    AppScaffold(timeText = {}) {
        ScreenScaffold(
            modifier = modifier,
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
                state = listState,
                contentPadding = padding,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    ListHeader(
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                    ) { Text("选择表盘文件") }
                }

                item {
                    Text(
                        text = currentDir?.absolutePath ?: "未选择目录",
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        color = Color(0xFF9AA0A8),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (needsAllFiles) {
                    item {
                        PickerRow(
                            title = "授予所有文件访问权限",
                            subtitle = "Android 11+ 读取 /sdcard 需要它",
                            isDirectory = false,
                            containerColor = palette,
                            onClick = {
                                runCatching {
                                    val intent = android.content.Intent(
                                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                        android.net.Uri.parse("package:" + context.packageName),
                                    )
                                    allFilesLauncher.launch(intent)
                                }.onFailure {
                                    runCatching {
                                        allFilesLauncher.launch(
                                            android.content.Intent(
                                                android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
                                            ),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }

                if (!hasStoragePermission) {
                    item {
                        PickerRow(
                            title = "授予存储权限",
                            subtitle = "读取下载目录需要存储权限",
                            isDirectory = false,
                            containerColor = palette,
                            onClick = {
                                permissionLauncher.launch(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                            },
                        )
                    }
                }

                // 根目录快捷入口
                items(roots.size) { index ->
                    val root = roots[index]
                    val dir = root.dir ?: return@items
                    PickerRow(
                        title = root.label,
                        subtitle = "进入 ${dir.absolutePath}",
                        isDirectory = true,
                        containerColor = palette,
                        onClick = {
                            if (dir.exists()) {
                                currentDir = dir
                            } else {
                                errorText = "这个目录不存在"
                            }
                        },
                    )
                }

                val parent = currentDir?.parentFile
                if (parent != null && parent.canRead()) {
                    item {
                        PickerRow(
                            title = "上一级",
                            subtitle = parent.absolutePath,
                            isDirectory = true,
                            containerColor = palette,
                            onClick = { currentDir = parent },
                        )
                    }
                }

                items(entries.size) { index ->
                    when (val entry = entries[index]) {
                        is PickerEntry.Directory -> PickerRow(
                            title = entry.file.name,
                            subtitle = "文件夹",
                            isDirectory = true,
                            containerColor = palette,
                            onClick = { currentDir = entry.file },
                        )

                        is PickerEntry.Archive -> PickerRow(
                            title = entry.file.name,
                            subtitle = formatSize(entry.file.length()),
                            isDirectory = false,
                            containerColor = palette,
                            onClick = { onPicked(entry.file) },
                        )
                    }
                }

                if (loading) {
                    item { Hint("读取中…") }
                } else if (errorText != null) {
                    item { Hint(errorText!!, Color(0xFFFF8A80)) }
                } else if (entries.isEmpty()) {
                    item { Hint("这个目录里没有表盘文件（.watch / .bin）") }
                }
            }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.PickerRow(
    title: String,
    subtitle: String,
    isDirectory: Boolean,
    containerColor: Color,
    onClick: () -> Unit,
) {
    val spec = rememberTransformationSpec()
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White,
            secondaryContentColor = Color(0xFF9AA0A8),
        ),
        icon = {
            Canvas(modifier = Modifier.size(22.dp)) {
                if (isDirectory) drawFolderGlyph() else drawFileGlyph()
            }
        },
        label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        secondaryLabel = { Text(subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    )
}

/** 文件夹图标：一个带小舌头的圆角矩形。 */
private fun DrawScope.drawFolderGlyph() {
    val w = size.width
    val h = size.height
    drawRoundRect(
        color = Color(0xFFEFE3C8),
        topLeft = Offset(0f, h * 0.22f),
        size = Size(w * 0.55f, h * 0.22f),
        cornerRadius = CornerRadius(w * 0.06f, w * 0.06f),
    )
    drawRoundRect(
        color = Color(0xFFEFE3C8),
        topLeft = Offset(0f, h * 0.36f),
        size = Size(w, h * 0.48f),
        cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
    )
}

/** 文件图标：一张带折角的纸。 */
private fun DrawScope.drawFileGlyph() {
    val w = size.width
    val h = size.height
    drawRoundRect(
        color = Color(0xFFEFE3C8),
        topLeft = Offset(w * 0.16f, 0f),
        size = Size(w * 0.68f, h),
        cornerRadius = CornerRadius(w * 0.1f, w * 0.1f),
    )
    drawRect(
        color = Color(0xFF2F3036),
        topLeft = Offset(w * 0.34f, h * 0.55f),
        size = Size(w * 0.32f, h * 0.14f),
    )
}

@Composable
private fun Hint(text: String, color: Color = Color(0xFF9AA0A8)) {
    Text(
        text = text,
        modifier = Modifier.fillMaxWidth(),
        color = color,
        style = MaterialTheme.typography.bodySmall,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

private fun readEntries(dir: File): List<PickerEntry> {
    val children = dir.listFiles().orEmpty()
    android.util.Log.d("Picker", "readEntries $dir -> ${children.size}")
    val directories = children
        .filter { it.isDirectory && !it.name.startsWith(".") }
        .sortedBy { it.name.lowercase() }
        .map { PickerEntry.Directory(it) }
    val archives = children
        // 直接列出所有文件（不按扩展名过滤），不认识的格式导入时会报错
        .filter { it.isFile }
        .sortedBy { it.name.lowercase() }
        .map { PickerEntry.Archive(it) }
    return directories + archives
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024f)
    else -> "$bytes B"
}
