package com.exefuer.launcher.widgets.external

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text
import com.exefuer.launcher.theme.FacePalette
import com.exefuer.launcher.widgets.WidgetChrome
import com.exefuer.wearlauncher.widgetapi.WidgetAction
import com.exefuer.wearlauncher.widgetapi.WidgetBlock
import com.exefuer.wearlauncher.widgetapi.WidgetContent
import com.exefuer.wearlauncher.widgetapi.WidgetOpen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 第三方小组件的卡片内容区。
 *
 * 生命周期：
 * - 进入页面 → 先用内存缓存渲染（避免白卡），同时后台拉一次最新内容；
 * - 之后按提供方声明的 `refreshSeconds`（clamp 15–600s）轮询；
 * - 离开页面（组合销毁）→ 协程取消，不再绑定服务。
 *
 * 错误隔离：绑定失败、超时、远端异常都只让这张卡片变成「不可用」，不影响其它组件与桌面。
 */
@Composable
fun ExternalWidgetBody(binding: ExternalWidgetBinding, chrome: WidgetChrome) {
    val context = LocalContext.current
    val accentFallback = FacePalette.accent.value
    val scope = rememberCoroutineScope()

    var content by remember(binding.key) { mutableStateOf(ExternalWidgetCache.get(binding.key)) }
    var unavailable by remember(binding.key) { mutableStateOf(false) }
    var refreshToken by remember { mutableIntStateOf(0) }

    // 内容里的 background / contentColor 覆盖描述里的默认值；
    // 解析（含 SVG 栅格化）放 IO。给了文字色说明提供方自己设计过对比度，就不再压暗背景。
    val backgroundSpec = content?.background ?: binding.descriptor.background
    val colorSpec = content?.contentColor
    LaunchedEffect(backgroundSpec, colorSpec) {
        val parsedBackground = withContext(Dispatchers.IO) {
            WidgetArtworkLoader.background(context, binding.packageName, backgroundSpec)
        }
        val parsedColor = WidgetArtworkLoader.color(colorSpec)
        chrome.contentColor = parsedColor
        chrome.background = parsedBackground
        chrome.scrim = if (parsedColor != null) 0f else parsedBackground.defaultScrim()
    }

    // 周期性刷新；refreshToken 变化时立即重来一次（点"重试"）
    LaunchedEffect(binding.key, refreshToken) {
        while (true) {
            val next = ExternalWidgetHost.loadContent(context, binding)
            if (next != null) {
                content = next
                unavailable = false
                ExternalWidgetCache.put(binding.key, next)
            } else if (content == null) {
                unavailable = true
            }
            delay(binding.refreshSeconds * 1_000L)
        }
    }

    fun dispatch(eventId: String) {
        scope.launch {
            val previous = content
            val response = ExternalWidgetHost.sendEvent(context, binding, eventId)
            // 兼容「只返回 open、不带 blocks」的提供方：直接采用会让卡片闪成空白，
            // 这里保留旧内容，只替换跳转目标（协议推荐仍然连内容一起返回）。
            val next = when {
                response == null -> null
                response.open != null &&
                    response.blocks.isEmpty() &&
                    previous?.blocks?.isNotEmpty() == true ->
                    response.copy(blocks = previous.blocks)

                else -> response
            }
            if (next != null) {
                content = next
                ExternalWidgetCache.put(binding.key, next)
            }
            // 提供方通过 open 指定"点完去哪个界面"；行点击通常复用内容里已有的 open
            val open = next?.open ?: content?.open
            if (open != null) openTarget(context, open, binding.providerLabel)
        }
    }

    when {
        content?.error != null -> ExternalWidgetMessage(
            title = "组件报错",
            detail = content?.error.orEmpty(),
            accent = accentFallback,
            baseColor = chrome.contentColor ?: Color.White,
        )

        unavailable && content == null -> ExternalWidgetMessage(
            title = "组件不可用",
            detail = "提供方：${binding.providerLabel}",
            accent = accentFallback,
            baseColor = chrome.contentColor ?: Color.White,
            actionText = "重试",
            onAction = { refreshToken++ },
        )

        content == null -> ExternalWidgetMessage(
            title = "读取中…",
            detail = binding.providerLabel,
            accent = accentFallback,
            baseColor = chrome.contentColor ?: Color.White,
        )

        else -> ExternalWidgetRenderer(
            content = content!!,
            fallbackAccent = accentFallback,
            // 提供方给了文字色（浅色背景场景）就用它，否则用腕启默认的白色系
            baseColor = chrome.contentColor ?: Color.White,
            onAction = ::dispatch,
        )
    }
}

/**
 * 把块模型渲染成腕启风格的卡片内容。
 *
 * 所有文字/轨道/胶囊都从 [baseColor] 派生透明度层级，所以提供方只要给一个颜色，
 * 整张卡片的层级关系（主值 100%、正文 78%、次要 45%、轨道 12%）都能保住。
 */
@Composable
private fun ExternalWidgetRenderer(
    content: WidgetContent,
    fallbackAccent: Color,
    baseColor: Color,
    onAction: (String) -> Unit,
) {
    val accent = content.accent?.let(::parseColor) ?: fallbackAccent
    val primary = baseColor
    val secondary = baseColor.copy(alpha = 0.78f)
    val muted = baseColor.copy(alpha = 0.45f)
    val faint = baseColor.copy(alpha = 0.42f)
    val track = baseColor.copy(alpha = 0.14f)

    // 卡片内**不滚动**：这里跟 VerticalPager 手势冲突——内容一旦溢出，
    // 上滑翻页会先被内层滚走几像素，把首行大字的顶部裁掉。
    // 所以内容按固定高度预算排版（见 docs 的「内容预算」），多得放不下就在提供方侧精简。
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        content.blocks.forEach { block ->
            when (block) {
                is WidgetBlock.Stat -> Column {
                    Text(
                        text = block.value,
                        color = primary,
                        fontSize = 24.sp,
                        // 固定行高：默认行高按字体度量算，不同字体会让首行"看起来被裁"，
                        // 显式给一个行高保证 24sp 的大字在多行/单行时都完整。
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    block.label?.let {
                        Text(text = it, color = baseColor.copy(alpha = 0.50f), fontSize = 8.5.sp)
                    }
                }

                is WidgetBlock.Text -> Text(
                    text = block.value,
                    color = if (block.muted) muted else secondary,
                    fontSize = 9.sp,
                )

                is WidgetBlock.Progress -> Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(track),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(block.value)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(accent),
                        )
                    }
                    block.label?.let {
                        Spacer(Modifier.height(1.dp))
                        Text(text = it, color = faint, fontSize = 8.sp)
                    }
                }

                is WidgetBlock.Chips -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    block.items.forEach { item ->
                        ExternalChip(
                            text = item.label,
                            selected = item.id == block.selectedId,
                            accent = accent,
                            baseColor = baseColor,
                            onClick = { onAction(item.id) },
                        )
                    }
                }

                is WidgetBlock.Rows -> Column {
                    block.items.forEach { item ->
                        ExternalRow(
                            item = item,
                            accent = accent,
                            baseColor = baseColor,
                            onClick = { onAction(item.id) },
                        )
                    }
                }

                is WidgetBlock.Media -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // 封面：先用强调色方块 + 播放/暂停符号（artwork 解析后续再接）
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.26f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (block.playing) "❚❚" else "▶",
                                color = baseColor,
                                fontSize = 10.sp,
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = block.title,
                                color = primary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            block.subtitle?.let {
                                Text(
                                    text = it,
                                    color = muted,
                                    fontSize = 8.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    block.progress?.let { value ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(track),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(value)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                        }
                    }

                    if (block.actions.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            block.actions.forEach { item ->
                                ExternalChip(
                                    text = item.label,
                                    selected = false,
                                    accent = accent,
                                    baseColor = baseColor,
                                    onClick = { onAction(item.id) },
                                )
                            }
                        }
                    }
                }

                is WidgetBlock.Grid -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    block.items.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            rowItems.forEach { item ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(baseColor.copy(alpha = 0.10f))
                                        .clickable { onAction(item.id) }
                                        .padding(vertical = 5.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = item.label,
                                        color = secondary,
                                        fontSize = 9.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (rowItems.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }

                WidgetBlock.Divider -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(baseColor.copy(alpha = 0.10f)),
                )
            }
        }
    }
}

/** 第三方内容里的胶囊：比内置 `WidgetChip` 再紧凑一点，保证一行能放下 2–3 个。 */
@Composable
private fun ExternalChip(
    text: String,
    selected: Boolean,
    accent: Color,
    baseColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(
                if (selected) accent.copy(alpha = 0.26f) else baseColor.copy(alpha = 0.10f),
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (selected) accent else baseColor.copy(alpha = 0.78f),
            fontSize = 9.5.sp,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun ExternalRow(
    item: WidgetAction,
    accent: Color,
    baseColor: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = item.label,
            color = baseColor.copy(alpha = 0.86f),
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = item.trailing ?: "›",
            color = accent,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun ExternalWidgetMessage(
    title: String,
    detail: String,
    accent: Color,
    baseColor: Color = Color.White,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, color = baseColor.copy(alpha = 0.86f), fontSize = 12.sp)
        Spacer(Modifier.height(3.dp))
        Text(
            text = detail,
            color = baseColor.copy(alpha = 0.42f),
            fontSize = 9.sp,
            maxLines = 2,
        )
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.22f))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(text = actionText, color = accent, fontSize = 10.sp)
            }
        }
    }
}

/** `#RRGGBB` / `#AARRGGBB` → Color；解析失败返回 null（回落到表盘强调色）。 */
private fun parseColor(raw: String): Color? {
    val hex = raw.trim().removePrefix("#")
    return runCatching {
        when (hex.length) {
            6 -> Color(0xFF000000L or hex.toLong(16))
            8 -> Color(hex.toLong(16))
            else -> null
        }
    }.getOrNull()
}

/**
 * 执行提供方声明的跳转。
 *
 * 失败（目标不存在、对方 Activity 未 exported 等）只记日志不抛给 UI——桌面不能因为
 * 某个第三方组件的目标不可达而崩或卡住。日志前缀 `ExternalWidgetOpen` 方便接入方排查，
 * 最常见的错误是 `Permission Denial: ... not exported`（对方 Activity 需要 `exported="true"`）。
 */
private fun openTarget(context: Context, open: WidgetOpen, providerLabel: String) {
    runCatching {
        val intent = if (open.component.contains('/')) {
            Intent().setComponent(ComponentName.unflattenFromString(open.component))
        } else {
            Intent()
        }
        open.action?.let { intent.action = it }
        open.data?.let { intent.data = Uri.parse(it) }
        open.extras.forEach { (key, value) -> intent.putExtra(key, value) }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.action == null && intent.component == null) return
        context.startActivity(intent)
    }.onFailure { error ->
        Log.w(
            "ExternalWidgetOpen",
            "open failed provider=$providerLabel component=${open.component} " +
                "action=${open.action} data=${open.data}",
            error,
        )
    }
}
