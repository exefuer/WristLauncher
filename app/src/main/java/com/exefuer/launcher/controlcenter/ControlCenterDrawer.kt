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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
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
 * - 设备卡高 64dp、黑 40%、圆角 20dp；
 * - 靠近上下边缘的开关缩小变淡，最小 0.333。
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 240dp 高的圆屏放不下「状态栏 + 设备卡 + 3×60dp 开关」，允许上下滚动
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 状态栏：距顶 12dp，高 30dp；电量块 28×15，蓝牙在半透明白色小方块里
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp)
                    .padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(Modifier.weight(1f))
                BluetoothChip()
                Spacer(Modifier.width(8.dp))
                BatteryPill(percent = ControlCenterState.batteryPercent)
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.height(6.dp))

            // 设备卡：高 64dp、黑 40%、圆角 20dp
            DeviceCard()

            Spacer(Modifier.height(10.dp))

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
                middle = false,
            )
            ToggleRow(
                listOf(
                    ToggleSpec(R.drawable.ic_nightlight, "勿扰", active = ControlCenterState.dndOn) {},
                    ToggleSpec(R.drawable.ic_volume_off, "静音", active = ControlCenterState.silentOn) {},
                    ToggleSpec(R.drawable.ic_flashlight, "手电筒") {
                        Toast.makeText(context, "手电筒暂未实现", Toast.LENGTH_SHORT).show()
                    },
                ),
                middle = true,
            )
            ToggleRow(
                listOf(
                    ToggleSpec(R.drawable.ic_battery, "电量", label2 = "${ControlCenterState.batteryPercent}%") {},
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
                middle = false,
            )

            Spacer(Modifier.weight(1f))

            // 底部「完成」胶囊：80×33，白 18%
            Box(
                modifier = Modifier
                    .size(width = 80.dp, height = 33.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.18f))
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "完成",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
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
private fun ToggleRow(toggles: List<ToggleSpec>, middle: Boolean) {
    // 靠近上下边缘的一行缩小、变淡（最小 0.333）
    val scale = if (middle) 1f else 0.72f
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (middle) 1f else 0.7f
        },
    ) {
        toggles.forEach { spec ->
            ToggleButton(spec = spec)
        }
    }
}

@Composable
private fun ToggleButton(spec: ToggleSpec) {
    Box(
        modifier = Modifier
            .size(60.dp)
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

/** 电量块：28 × 15 dp 白色圆角块，数字写在块内。 */
@Composable
private fun BatteryPill(percent: Int) {
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = 15.dp)
            .clip(RoundedCornerShape(4.dp))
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

/** 蓝牙图标：半透明白色小方块。 */
@Composable
private fun BluetoothChip() {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(Color.White.copy(alpha = 0.22f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_airplanemode),
            contentDescription = "蓝牙",
            tint = Color.White.copy(alpha = 0.9f),
            modifier = Modifier.size(12.dp),
        )
    }
}

/** 设备卡：64dp 高、黑 40%、圆角 20dp，末尾一个「···」。 */
@Composable
private fun DeviceCard() {
    Row(
        modifier = Modifier
            .width(196.dp)
            .height(64.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.40f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        DeviceSlot()
        Spacer(Modifier.width(10.dp))
        DeviceSlot()
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "···", color = Color.White.copy(alpha = 0.8f), fontSize = 16.sp)
        }
    }
}

@Composable
private fun DeviceSlot() {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_widget_face),
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(26.dp),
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