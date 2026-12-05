package com.exefuer.wearlauncher.widgetapi

import org.json.JSONArray
import org.json.JSONObject
import kotlin.collections.plusAssign

/**
 * 协议编解码。
 *
 * 设计原则：
 * 1. **只增不改**：新增字段一律可选，旧宿主忽略未知字段；
 * 2. **容错优先**：解析失败/字段缺失返回默认值或跳过该块，绝不抛异常给宿主；
 * 3. 两端（提供方 SDK、宿主）都只用 `org.json`，不引入额外依赖。
 */
object WidgetCodec {

    // ---------------------------------------------------------------- info

    fun encodeInfo(info: WidgetProviderInfo): String = JSONObject().apply {
        put("api", info.apiVersion)
        put("widgets", JSONArray().apply {
            info.widgets.forEach { widget ->
                put(JSONObject().apply {
                    put("id", widget.id)
                    put("title", widget.title)
                    widget.icon?.let { put("icon", it) }
                    widget.background?.let { put("background", it) }
                    put("refreshSeconds", widget.refreshSeconds)
                })
            }
        })
    }.toString()

    fun decodeInfo(json: String?): WidgetProviderInfo {
        if (json.isNullOrBlank()) return WidgetProviderInfo()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return WidgetProviderInfo()
        val api = root.optInt("api", WidgetProtocol.API_VERSION)
        val widgets = mutableListOf<WidgetDescriptor>()
        val array = root.optJSONArray("widgets")
        if (array != null) {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                val title = item.optString("title").takeIf { it.isNotBlank() } ?: id
                widgets += WidgetDescriptor(
                    id = id,
                    title = title,
                    icon = item.optString("icon").takeIf { it.isNotBlank() },
                    refreshSeconds = item.optInt("refreshSeconds", 60),
                    background = item.optString("background").takeIf { it.isNotBlank() },
                )
            }
        }
        return WidgetProviderInfo(apiVersion = api, widgets = widgets)
    }

    // ------------------------------------------------------------- content

    fun encodeContent(content: WidgetContent): String = JSONObject().apply {
        content.title?.let { put("title", it) }
        content.accent?.let { put("accent", it) }
        content.background?.let { put("background", it) }
        content.contentColor?.let { put("contentColor", it) }
        content.error?.let { put("error", it) }
        put("blocks", JSONArray().apply {
            content.blocks.forEach { block -> encodeBlock(block)?.let { put(it) } }
        })
        content.open?.let { open ->
            put("open", JSONObject().apply {
                put("component", open.component)
                open.action?.let { put("action", it) }
                open.data?.let { put("data", it) }
                if (open.extras.isNotEmpty()) {
                    put("extras", JSONObject().apply {
                        open.extras.forEach { (key, value) -> put(key, value) }
                    })
                }
            })
        }
    }.toString()

    fun decodeContent(json: String?): WidgetContent {
        if (json.isNullOrBlank()) return WidgetContent()
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return WidgetContent()
        val blocks = mutableListOf<WidgetBlock>()
        val array = root.optJSONArray("blocks")
        if (array != null) {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                decodeBlock(item)?.let(blocks::add)
            }
        }
        val open = root.optJSONObject("open")?.let { obj ->
            val component = obj.optString("component")
            val action = obj.optString("action").takeIf { it.isNotBlank() }
            // component 和 action 至少要有一个，否则这条 open 没有意义
            if (component.isBlank() && action == null) return@let null
            val extras = mutableMapOf<String, String>()
            obj.optJSONObject("extras")?.let { map ->
                map.keys().forEach { key -> extras[key] = map.optString(key) }
            }
            WidgetOpen(
                component = component,
                action = action,
                data = obj.optString("data").takeIf { it.isNotBlank() },
                extras = extras,
            )
        }
        return WidgetContent(
            title = root.optString("title").takeIf { it.isNotBlank() },
            accent = root.optString("accent").takeIf { it.isNotBlank() },
            background = root.optString("background").takeIf { it.isNotBlank() },
            contentColor = root.optString("contentColor").takeIf { it.isNotBlank() },
            blocks = blocks,
            open = open,
            error = root.optString("error").takeIf { it.isNotBlank() },
        )
    }

    // -------------------------------------------------------------- blocks

    private fun encodeBlock(block: WidgetBlock): JSONObject? = when (block) {
        is WidgetBlock.Stat -> JSONObject().apply {
            put("type", "stat")
            put("value", block.value)
            block.label?.let { put("label", it) }
        }

        is WidgetBlock.Text -> JSONObject().apply {
            put("type", "text")
            put("value", block.value)
            if (block.muted) put("muted", true)
        }

        is WidgetBlock.Progress -> JSONObject().apply {
            put("type", "progress")
            put("value", block.value.coerceIn(0f, 1f))
            block.label?.let { put("label", it) }
        }

        is WidgetBlock.Chips -> JSONObject().apply {
            put("type", "chips")
            put("items", JSONArray().apply { block.items.forEach { put(encodeAction(it)) } })
            block.selectedId?.let { put("selectedId", it) }
        }

        is WidgetBlock.Rows -> JSONObject().apply {
            put("type", "rows")
            put("items", JSONArray().apply { block.items.forEach { put(encodeAction(it)) } })
        }

        is WidgetBlock.Media -> JSONObject().apply {
            put("type", "media")
            put("title", block.title)
            block.subtitle?.let { put("subtitle", it) }
            block.artwork?.let { put("artwork", it) }
            if (block.playing) put("playing", true)
            block.progress?.let { put("progress", it.coerceIn(0f, 1f)) }
            if (block.actions.isNotEmpty()) {
                put("actions", JSONArray().apply { block.actions.forEach { put(encodeAction(it)) } })
            }
        }

        is WidgetBlock.Grid -> JSONObject().apply {
            put("type", "grid")
            put("items", JSONArray().apply { block.items.forEach { put(encodeAction(it)) } })
        }

        WidgetBlock.Divider -> JSONObject().apply { put("type", "divider") }
    }

    private fun encodeAction(action: WidgetAction): JSONObject = JSONObject().apply {
        put("id", action.id)
        put("label", action.label)
        action.trailing?.let { put("trailing", it) }
    }

    private fun decodeBlock(json: JSONObject): WidgetBlock? = when (json.optString("type")) {
        "stat" -> WidgetBlock.Stat(
            value = json.optString("value"),
            label = json.optString("label").takeIf { it.isNotBlank() },
        )

        "text" -> WidgetBlock.Text(
            value = json.optString("value"),
            muted = json.optBoolean("muted", false),
        )

        "progress" -> WidgetBlock.Progress(
            value = json.optDouble("value", 0.0).toFloat().coerceIn(0f, 1f),
            label = json.optString("label").takeIf { it.isNotBlank() },
        )

        "chips" -> WidgetBlock.Chips(
            items = decodeActions(json.optJSONArray("items")),
            selectedId = json.optString("selectedId").takeIf { it.isNotBlank() },
        )

        "rows" -> WidgetBlock.Rows(items = decodeActions(json.optJSONArray("items")))

        "media" -> WidgetBlock.Media(
            title = json.optString("title"),
            subtitle = json.optString("subtitle").takeIf { it.isNotBlank() },
            artwork = json.optString("artwork").takeIf { it.isNotBlank() },
            playing = json.optBoolean("playing", false),
            progress = if (json.has("progress")) {
                json.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f)
            } else {
                null
            },
            actions = decodeActions(json.optJSONArray("actions")),
        )

        "grid" -> WidgetBlock.Grid(items = decodeActions(json.optJSONArray("items")))

        "divider" -> WidgetBlock.Divider

        // 未知类型：跳过，保证旧宿主能渲染新提供方的其余内容
        else -> null
    }

    private fun decodeActions(array: JSONArray?): List<WidgetAction> {
        if (array == null) return emptyList()
        val actions = mutableListOf<WidgetAction>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
            actions += WidgetAction(
                id = id,
                label = item.optString("label").takeIf { it.isNotBlank() } ?: id,
                trailing = item.optString("trailing").takeIf { it.isNotBlank() },
            )
        }
        return actions
    }
}
