package com.exefuer.launcher.weather

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.flue.launcher.watchface.standard.WatchWeatherLocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ItemColor = Color(0xFF2F3036)
private val FieldColor = Color(0xFF3A3B42)
private val HintColor = Color(0xFF9AA0A8)

/**
 * 天气城市输入页：输入地名 → 搜索（小米城市接口）→ 点结果固定城市。
 */
@Composable
fun CityPickerScreen(
    onClose: () -> Unit,
    onSelected: (WatchWeatherLocation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(emptyList<WatchWeatherLocation>()) }
    var searching by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }

    fun search() {
        val keyword = query.trim()
        if (keyword.isEmpty() || searching) return
        searching = true
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                runCatching { WeatherApi.searchCities(context, keyword, 8) }.getOrDefault(emptyList())
            }
            results = found
            searching = false
            searched = true
        }
    }

    BackHandler(onBack = onClose)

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
                    ) { Text("输入地名") }
                }

                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(FieldColor)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                    ) {
                        if (query.isEmpty()) {
                            Text("如：北京 / 上海", color = HintColor, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                            cursorBrush = SolidColor(Color.White),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { search() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                item {
                    Button(
                        onClick = { search() },
                        enabled = query.isNotBlank() && !searching,
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ItemColor,
                            contentColor = Color.White,
                            disabledContainerColor = ItemColor,
                            disabledContentColor = HintColor,
                        ),
                        label = { Text(if (searching) "搜索中…" else "搜索") },
                    )
                }

                if (searched && results.isEmpty() && !searching) {
                    item {
                        Text(
                            text = "没有找到这个地名",
                            modifier = Modifier.fillMaxWidth(),
                            color = HintColor,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }

                items(results.size) { index ->
                    val location = results[index]
                    Button(
                        onClick = { onSelected(location) },
                        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ItemColor,
                            contentColor = Color.White,
                            secondaryContentColor = HintColor,
                        ),
                        label = { Text(location.label ?: "未知地名") },
                        secondaryLabel = { Text("点击设为此地") },
                    )
                }
            }
        }
    }
}
