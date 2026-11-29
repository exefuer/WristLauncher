package com.exefuer.launcher.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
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
import com.exefuer.launcher.BuildConfig
import com.exefuer.launcher.DefaultLauncher
import com.exefuer.launcher.store.WatchStoreActivity
import com.exefuer.launcher.watchface.WatchFaceStore
import android.content.Intent
import com.flue.launcher.watchface.WatchFaceDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用设置（独立 Activity 的内容）。
 *
 * 全部用 Wear Material3 组件；这里放的是「应用级」的开关与入口：
 * 默认启动器、表盘商店、导入表盘、删除当前表盘、关于。
 */
@Composable
fun SettingsScreen(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    var installed by remember { mutableStateOf(emptyList<WatchFaceDescriptor>()) }
    var selectedId by remember { mutableStateOf(WatchFaceStore.BUILTIN_DIGITAL_ID) }
    var reloadToken by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(reloadToken) {
        val faces = withContext(Dispatchers.IO) { WatchFaceStore.installed(context) }
        installed = faces
        selectedId = WatchFaceStore.selectedId(context)
    }

    // 自带文件选择器（Wear 没有系统选择器）
    var importPickerVisible by remember { mutableStateOf(false) }

    fun importWatchFile(file: java.io.File) {
        scope.launch {
            withContext(Dispatchers.IO) { WatchFaceStore.import(context, file) }
                .onSuccess { descriptor ->
                    WatchFaceStore.select(context, descriptor.id)
                    message = "已导入：${descriptor.displayName}"
                    reloadToken++
                }
                .onFailure { error ->
                    message = error.message?.takeIf(String::isNotBlank) ?: "导入失败"
                }
            importPickerVisible = false
        }
    }

    LaunchedEffect(Unit) { com.exefuer.launcher.theme.FacePalette.refresh(context) }

    val isDefaultLauncher = remember(reloadToken) { DefaultLauncher.isDefault(context) }
    val selectedFace = installed.firstOrNull { it.id == selectedId }

    // 应用列表样式：蜂窝 / 线性列表
    var viewStyle by remember {
        mutableStateOf(com.exefuer.launcher.data.AppViewPreferences.load(context))
    }

    // 天气：读取本应用天气 API；点按进入地名输入页
    var weather by remember { mutableStateOf<com.exefuer.launcher.weather.WeatherNow?>(null) }
    var weatherTick by remember { mutableIntStateOf(0) }
    var cityPickerVisible by remember { mutableStateOf(false) }
    LaunchedEffect(weatherTick) {
        // 首次拉取要等网络，轮询几次直到拿到数据
        repeat(6) {
            val now = withContext(Dispatchers.IO) {
                runCatching { com.exefuer.launcher.weather.WeatherApi.current(context) }.getOrNull()
            }
            weather = now
            if (now != null) return@LaunchedEffect
            kotlinx.coroutines.delay(2_000L)
        }
    }
    val weatherPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            com.exefuer.launcher.weather.WeatherApi.setCity(context, null)
            com.exefuer.launcher.weather.WeatherApi.refresh(context)
            scope.launch {
                kotlinx.coroutines.delay(1_500L)
                weatherTick++
            }
        } else {
            message = "没有定位权限，天气会停在缓存数据"
        }
    }

    if (importPickerVisible) {
        com.exefuer.launcher.files.WatchFilePickerScreen(
            onClose = { importPickerVisible = false },
            onPicked = { file -> importWatchFile(file) },
        )
        return
    }

    if (cityPickerVisible) {
        com.exefuer.launcher.weather.CityPickerScreen(
            onClose = { cityPickerVisible = false },
            onSelected = { location ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching { com.exefuer.launcher.weather.WeatherApi.setLocation(context, location) }
                    }
                    cityPickerVisible = false
                    kotlinx.coroutines.delay(1_500L)
                    weatherTick++
                }
            },
        )
        return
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
                    ) { Text("设置") }
                }

                item {
                    SettingRow(
                        title = "应用列表样式",
                        subtitle = "当前：${viewStyle.label}（点击切换）",
                        onClick = {
                            viewStyle = com.exefuer.launcher.data.AppViewPreferences
                                .toggle(context, viewStyle)
                        },
                    )
                }

                item {
                    SettingRow(
                        title = "默认启动器",
                        subtitle = if (isDefaultLauncher) {
                            "当前已是默认启动器"
                        } else {
                            "在系统设置中选择「腕启」"
                        },
                        onClick = { DefaultLauncher.openPicker(context) },
                    )
                }

                item {
                    SettingRow(
                        title = "表盘商店",
                        subtitle = "浏览并安装表盘",
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(context, WatchStoreActivity::class.java))
                            }
                        },
                    )
                }

                item {
                    SettingRow(
                        title = "导入 .watch 文件",
                        subtitle = "从文件选择器安装",
                        onClick = { importPickerVisible = true },
                    )
                }

                if (selectedFace != null) {
                    item {
                        SettingRow(
                            title = "删除当前表盘",
                            subtitle = selectedFace.displayName,
                            onClick = {
                                scope.launch {
                                    val removed = withContext(Dispatchers.IO) {
                                        WatchFaceStore.delete(context, selectedFace)
                                    }
                                    message = if (removed) "已删除" else "删除失败"
                                    reloadToken++
                                }
                            },
                        )
                    }
                }

                item {
                    SettingRow(
                        title = "天气",
                        subtitle = weather?.summary ?: "点击输入地名",
                        onClick = { cityPickerVisible = true },
                    )
                }

                item {
                    SettingRow(
                        title = "使用当前定位",
                        subtitle = if (com.exefuer.launcher.weather.WeatherApi.hasLocationPermission(context)) {
                            "按定位刷新天气"
                        } else {
                            "需要授予定位权限"
                        },
                        onClick = {
                            if (com.exefuer.launcher.weather.WeatherApi.hasLocationPermission(context)) {
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            com.exefuer.launcher.weather.WeatherApi.setCity(context, null)
                                        }
                                    }
                                    com.exefuer.launcher.weather.WeatherApi.refresh(context)
                                    kotlinx.coroutines.delay(1_500L)
                                    weatherTick++
                                }
                            } else {
                                weatherPermissionLauncher.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                            }
                        },
                    )
                }

                item {
                    SettingRow(
                        title = "关于",
                        subtitle = "腕启 v${BuildConfig.VERSION_NAME} · 表盘桌面",
                        onClick = null,
                    )
                }

                if (message != null) {
                    item {
                        Text(
                            text = message!!,
                            modifier = Modifier.fillMaxWidth(),
                            color = Color(0xFF9AA0A8),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope.SettingRow(
    title: String,
    subtitle: String,
    onClick: (() -> Unit)?,
) {
    val spec = rememberTransformationSpec()
    // 列表底色取自当前表盘
    val container by com.exefuer.launcher.theme.FacePalette.container
    Button(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = Color.White,
            secondaryContentColor = Color(0xFF9AA0A8),
            disabledContainerColor = container,
            disabledContentColor = Color.White,
            disabledSecondaryContentColor = Color(0xFF9AA0A8),
        ),
        label = { Text(title) },
        secondaryLabel = { Text(subtitle) },
    )
}
