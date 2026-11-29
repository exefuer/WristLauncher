package com.exefuer.launcher.watchface

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.os.BatteryManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * 内置数字表盘：大号时间 + 日期 + 电量，外圈用一条弧表示秒。
 *
 * 装好任何 `.watch` 表盘后这个界面就只在「未安装表盘」或「表盘加载失败」时出现。
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun BuiltinDigitalWatchFace(
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    /** 表盘不在前台（小组件页 / 应用列表 / 控制中心盖在上面）时为 false：冻结秒针与轮询，不再每秒重组。 */
    active: Boolean = true,
) {
    val now by rememberTicker(active)
    val batteryPercent = rememberBatteryPercent(active)

    val timeText = rememberTimeFormatter("HH:mm").format(Date(now))
    val dateText = rememberTimeFormatter("M月d日 EEEE").format(Date(now))
    val seconds = ((now / 1000L) % 60L).toInt()

    Box(
        modifier = modifier
            .fillMaxSize()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = "表盘选择",
            ),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF1B1D24), Color(0xFF000000)),
                    center = Offset(size.width / 2f, size.height / 2.6f),
                    radius = size.maxDimension * 0.75f,
                )
            )
            // 秒针弧：从 12 点开始顺时针画满一整圈代表 60 秒。
            val inset = 6.dp.toPx()
            val stroke = 2.5.dp.toPx()
            drawArc(
                color = Color(0x33FFFFFF),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = stroke),
            )
            drawArc(
                color = Color(0xFF4C8DFF),
                startAngle = -90f,
                sweepAngle = 360f * seconds / 60f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            BasicText(
                text = timeText,
                style = TextStyle(
                    color = Color.White,
                    fontSize = 44.sp,
                    fontWeight = FontWeight.Light,
                    letterSpacing = 0.5.sp,
                    textAlign = TextAlign.Center,
                ),
            )
            BasicText(
                text = dateText,
                modifier = Modifier.padding(top = 2.dp),
                style = TextStyle(
                    color = Color(0xFF8A8F98),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                ),
            )
            BasicText(
                text = "$batteryPercent%",
                modifier = Modifier
                    .offset(y = 26.dp),
                style = TextStyle(
                    color = Color(0xFF5B6068),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

/** 每秒对齐刷新一次的时间戳。 */
@Composable
private fun rememberTicker(active: Boolean): androidx.compose.runtime.State<Long> =
    produceState(System.currentTimeMillis(), active) {
        // 非前台直接冻结：保留最后一次时间，不再每秒推进（表盘被别的页面盖住时省电）
        if (!active) return@produceState
        while (true) {
            value = System.currentTimeMillis()
            delay(1000L - System.currentTimeMillis() % 1000L)
        }
    }

@Composable
private fun rememberBatteryPercent(active: Boolean): Int {
    val context = LocalContext.current
    val percent by produceState(readBatteryPercent(context), active) {
        if (!active) return@produceState
        while (true) {
            value = readBatteryPercent(context)
            delay(60_000L)
        }
    }
    return percent
}

private fun readBatteryPercent(context: android.content.Context): Int {
    val manager = context.getSystemService(BatteryManager::class.java) ?: return 0
    return runCatching {
        manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)
    }.getOrDefault(0)
}

@Composable
private fun rememberTimeFormatter(pattern: String): SimpleDateFormat =
    androidx.compose.runtime.remember(pattern) {
        SimpleDateFormat(pattern, Locale.SIMPLIFIED_CHINESE)
    }
