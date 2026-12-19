package com.exefuer.launcher.controlcenter

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import com.exefuer.launcher.R
import com.exefuer.launcher.settings.SettingsActivity
import kotlinx.coroutines.delay

// 设计规范（小米手表 UI：控制中心）
private val AccentOn = Color(0xFF277AF7).copy(alpha = 0.55f)
private val ToggleOff = Color.Black.copy(alpha = 0.55f)
private val IconWhite = Color(0xFFFAFAFA)

/**
 * 控制中心（对照 xmw5ui.html「控制中心」一节）：
 * - 透明窗口 + 系统窗口背后模糊（见 ControlCenterActivity），不加压暗层；
 * - 开关 60dp 圆、每行 3 个、间距 2dp；关 = 黑 55%，开 = #277AF7 55%；
 * - 不做边缘缩放；不显示顶部状态栏和底部按钮，仅保留开关网格。
 */
@Composable
fun ControlCenterDrawer(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(Unit) {
        ControlCenterState.refresh(context)
        com.exefuer.launcher.theme.FacePalette.refresh(context)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000L)
            ControlCenterState.refresh(context, force = true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            // 不铺底色：背景由窗口模糊提供
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                onClose()
            },
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val side = minOf(maxWidth, maxHeight)
            // 按钮随圆屏略微缩放（240dp 屏约 58.8dp，233dp 屏约 57.1dp），保证圆屏边缘不裁切
            val buttonSize = minOf(60.dp, side * 0.245f)
            val gap = 2.dp
            val gridHeight = buttonSize * 3 + gap * 2
            val gridTop = (maxHeight - gridHeight) / 2

            // 顶部电量胶囊：在网格正上方，间距与圆形按钮间距一致（2dp）；
            // 网格本身在圆屏里居中（不被胶囊往下顶），避免底部被圆屏裁切
            BatteryPill(
                percent = ControlCenterState.batteryPercent,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = gridTop - gap - 15.dp),
            )

            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            // 开关网格：3 个一行、60dp 圆、2dp 间距
            ToggleRow(
                listOf(
                    ToggleSpec(R.drawable.ic_data, "移动网络") {
                        openSettings(
                            context,
                            Settings.ACTION_WIRELESS_SETTINGS,
                            Settings.ACTION_DATA_USAGE_SETTINGS,
                            Settings.ACTION_SETTINGS,
                        )
                    },
                    ToggleSpec(R.drawable.ic_airplanemode, "飞行模式") {
                        openSettings(
                            context,
                            Settings.ACTION_AIRPLANE_MODE_SETTINGS,
                            Settings.ACTION_WIRELESS_SETTINGS,
                            Settings.ACTION_SETTINGS,
                        )
                    },
                    ToggleSpec(R.drawable.ic_wlan, "WLAN") {
                        openSettings(
                            context,
                            Settings.ACTION_WIFI_SETTINGS,
                            Settings.ACTION_WIRELESS_SETTINGS,
                            Settings.ACTION_SETTINGS,
                        )
                    },
                ),
                buttonSize = buttonSize,
            )
            Spacer(Modifier.height(2.dp))
            ToggleRow(
                listOf(
                    ToggleSpec(R.drawable.ic_nightlight, "勿扰", active = ControlCenterState.dndOn) {},
                    ToggleSpec(R.drawable.ic_volume_off, "静音", active = ControlCenterState.silentOn) {},
                    ToggleSpec(R.drawable.ic_flashlight, "手电筒") {
                        Toast.makeText(context, "手电筒暂未实现", Toast.LENGTH_SHORT).show()
                    },
                ),
                buttonSize = buttonSize,
            )
            Spacer(Modifier.height(2.dp))
            ToggleRow(
                listOf(
                    // 原电量按钮改用显示是否静音：静音（蓝）/ 响铃
                    ToggleSpec(
                        R.drawable.ic_volume_off,
                        "静音",
                        active = ControlCenterState.silentOn,
                        label2 = if (ControlCenterState.silentOn) "静音" else "响铃",
                    ) {},
                    ToggleSpec(R.drawable.ic_settings, "设置") {
                        runCatching {
                            context.startActivity(
                                Intent(context, SettingsActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                    ToggleSpec(R.drawable.ic_widget_face, "回到表盘") { onClose() },
                ),
                buttonSize = buttonSize,
            )
            }
        }
    }
}

private data class ToggleSpec(
    @DrawableRes val iconRes: Int,
    val label: String,
    val active: Boolean = false,
    val label2: String? = null,
    val onClick: () -> Unit,
)

@Composable
private fun ToggleRow(toggles: List<ToggleSpec>, buttonSize: Dp) {
    // 不做边缘缩放：所有开关一样大
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        toggles.forEach { spec ->
            ToggleButton(spec = spec, buttonSize = buttonSize)
        }
    }
}

@Composable
private fun ToggleButton(spec: ToggleSpec, buttonSize: Dp) {
    Column(
        modifier = Modifier.width(buttonSize),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(buttonSize)
                .clip(CircleShape)
                .background(if (spec.active) AccentOn else ToggleOff)
                .border(
                    width = 0.5.dp,
                    color = Color.White.copy(alpha = 0.10f),
                    shape = CircleShape,
                )
                .clickable(onClick = spec.onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (spec.label2 != null) {
                Text(
                    text = spec.label2,
                    color = IconWhite,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                Icon(
                    painter = painterResource(id = spec.iconRes),
                    contentDescription = spec.label,
                    tint = IconWhite,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

/** 顶部电量胶囊：28 × 15 dp，白底黑字。 */
@Composable
private fun BatteryPill(percent: Int, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = 28.dp, height = 15.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (percent in 0..100) "$percent" else "--",
            color = Color.Black,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

private fun openSettings(context: Context, vararg actions: String) {
    for (action in actions) {
        val ok = runCatching {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.isSuccess
        if (ok) return
    }
    Toast.makeText(context, "该设备不支持此设置页", Toast.LENGTH_SHORT).show()
}