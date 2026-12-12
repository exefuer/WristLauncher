package com.exefuer.launcher.controlcenter

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.ripple
import com.exefuer.launcher.R
import com.exefuer.launcher.settings.SettingsActivity
import kotlinx.coroutines.delay

// 抽屉底色固定暖黑；胶囊底色取当前表盘的色
private val DrawerBackground = Color(0xFF0E0D0C)
private val IconColor = Color(0xFFEFE3C8)
private val IconActiveColor = Color(0xFF201F1D)
private val RingColor = Color(0x99EFE3C8)

/** 胶囊按钮的基准宽度 / 按下时的宽度。 */
private val TileSize = 54.dp
private val TileWidth = 62.dp
private val TilePressedWidth = 72.dp
private val TileHeight = 46.dp

/**
 * 主界面下拉抽屉：3×3 排列的胶囊按钮（纯图标，无文字），第三行是电量 + 设置。
 *
 * 按下时胶囊变宽、并描一圈米色圆环；「勿扰」「静音」只显示当前状态，点按不改变系统设置；
 * 电量按钮显示当前电量百分比。
 */
@Composable
fun ControlCenterDrawer(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    // 状态从进程缓存读：再次下拉时立刻是上次的值，不会先闪 0% 再跳
    LaunchedEffect(Unit) {
        ControlCenterState.refresh(context)
        com.exefuer.launcher.theme.FacePalette.refresh(context)
    }

    // 打开期间低频刷新（2s）；值没变化就不写 state，抽屉不会每秒整体重组。
    // 读系统状态在 ControlCenterState 内部的后台线程做。
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000L)
            ControlCenterState.refresh(context, force = true)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(DrawerBackground)
            // 点空白处关闭
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {
                onClose()
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                ControlTile(
                    iconRes = R.drawable.ic_data,
                    description = "移动网络",
                    onClick = {
                        openSettings(
                            context,
                            Settings.ACTION_WIRELESS_SETTINGS,
                            Settings.ACTION_DATA_USAGE_SETTINGS,
                            Settings.ACTION_SETTINGS,
                        )
                    },
                )
                ControlTile(
                    iconRes = R.drawable.ic_airplanemode,
                    description = "飞行模式",
                    onClick = {
                        openSettings(
                            context,
                            Settings.ACTION_AIRPLANE_MODE_SETTINGS,
                            Settings.ACTION_WIRELESS_SETTINGS,
                            Settings.ACTION_SETTINGS,
                        )
                    },
                )
                ControlTile(
                    iconRes = R.drawable.ic_wlan,
                    description = "WLAN",
                    onClick = {
                        openSettings(
                            context,
                            Settings.ACTION_WIFI_SETTINGS,
                            Settings.ACTION_WIRELESS_SETTINGS,
                            Settings.ACTION_SETTINGS,
                        )
                    },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                DndTile()
                SilentTile()
                ControlTile(
                    iconRes = R.drawable.ic_flashlight,
                    description = "手电筒",
                    onClick = {
                        Toast.makeText(context, "手电筒暂未实现", Toast.LENGTH_SHORT).show()
                    },
                )
            }

            Row(
                modifier = Modifier.align(Alignment.CenterHorizontally),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BatteryStateTile()
                ControlTile(
                    iconRes = R.drawable.ic_settings,
                    description = "设置",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(context, SettingsActivity::class.java)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
                ControlTile(
                    iconRes = R.drawable.ic_widget_face,
                    description = "回到表盘",
                    onClick = { onClose() },
                )
            }
        }
    }
}

/**
 * 勿扰 / 静音 / 电量三个"只读状态"磁贴：各自读取自己需要的字段，
 * 这样后台刷新时只有值变了的那一个磁贴重组，不会带着整个 3×3 抽屉一起重画。
 */
@Composable
private fun DndTile() {
    val active = ControlCenterState.dndOn
    ControlTile(
        iconRes = R.drawable.ic_nightlight,
        description = "勿扰",
        active = active,
        onClick = { /* 仅显示状态 */ },
    )
}

@Composable
private fun SilentTile() {
    val active = ControlCenterState.silentOn
    ControlTile(
        iconRes = R.drawable.ic_volume_off,
        description = "静音",
        active = active,
        onClick = { /* 仅显示状态 */ },
    )
}

@Composable
private fun BatteryStateTile() {
    BatteryTile(percent = ControlCenterState.batteryPercent)
}

/**
 * 纯图标胶囊按钮：按住时变宽 + 描一圈米色圆环，松手回弹。
 * 状态类按钮（勿扰/静音）开启时整颗胶囊变成米色、图标转深色。
 */
@Composable
private fun ControlTile(
    @DrawableRes iconRes: Int,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()


    val contentColor = if (active) IconActiveColor else IconColor
    // 胶囊底色取当前表盘主色，开启态用同色相的强调色
    val container by com.exefuer.launcher.theme.FacePalette.container
    val accent by com.exefuer.launcher.theme.FacePalette.accent
    Box(
        modifier = Modifier
            .size(TileSize)
            .clip(CircleShape)
            // 玻璃质感：半透明着色 + 竖向高光 + 亮边（近似 HyperOS Glass）
            .background(
                if (active) {
                    accent.copy(alpha = 0.30f)
                } else {
                    container.copy(alpha = 0.26f)
                },
            )
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.04f),
                        Color.Black.copy(alpha = 0.10f),
                    ),
                ),
            )
            .border(
                width = 1.dp,
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.10f),
                        Color.Black.copy(alpha = 0.20f),
                    ),
                ),
                shape = CircleShape,
            )
            .then(
                if (pressed) {
                    Modifier.border(1.5.dp, RingColor, CircleShape)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(),
                onClick = onClick,
            )
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 电量圆钮：电池图标 + 百分比数字，不可点击。 */
@Composable
private fun BatteryTile(percent: Int) {
    val label = if (percent in 0..100) "$percent%" else "--"
    val container by com.exefuer.launcher.theme.FacePalette.container
    Column(
        modifier = Modifier
            .size(TileSize)
            .clip(CircleShape)
            .background(container.copy(alpha = 0.26f))
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.04f),
                        Color.Black.copy(alpha = 0.10f),
                    ),
                ),
            )
            .border(
                width = 1.dp,
                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.10f),
                        Color.Black.copy(alpha = 0.20f),
                    ),
                ),
                shape = CircleShape,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_battery),
            contentDescription = null,
            tint = IconColor,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            color = IconColor,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

/** 依次尝试多个设置页 action，都打不开就提示。 */
private fun openSettings(context: Context, vararg actions: String) {
    for (action in actions) {
        val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (context.packageManager.resolveActivity(intent, 0) == null) continue
        if (runCatching { context.startActivity(intent) }.isSuccess) return
    }
    Toast.makeText(context, "此设备没有对应的设置页", Toast.LENGTH_SHORT).show()
}
