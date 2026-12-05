package com.exefuer.wearlauncher.widgetapi

/**
 * 提供方返回的「我有哪些组件」。
 *
 * @property apiVersion 提供方实现的协议版本
 * @property widgets 组件列表，顺序即宿主默认展示顺序
 */
data class WidgetProviderInfo(
    val apiVersion: Int = WidgetProtocol.API_VERSION,
    val widgets: List<WidgetDescriptor> = emptyList(),
)

/**
 * 一个组件的静态描述。
 *
 * @property id 在**本应用内**唯一即可；宿主会拼成 `ext:<包名>/<id>` 作为持久化主键，所以改名会丢用户排序
 * @property title 卡片标题栏文字（建议 2–6 个汉字）
 * @property icon 可选图标描述符：`"emoji:💧"`、`"res:drawable/ic_water"`、`"raw:icon.svg"`（见 [WidgetArtwork]）
 * @property refreshSeconds 建议刷新间隔（秒），宿主会 clamp 到 15–600
 * @property background 可选**默认**背景描述符（内容里的 `background` 会覆盖它），格式同 [WidgetArtwork]
 */
data class WidgetDescriptor(
    val id: String,
    val title: String,
    val icon: String? = null,
    val refreshSeconds: Int = 60,
    val background: String? = null,
)

/**
 * 组件某一次的内容快照。宿主负责把它渲染成卡片，所以提供方不需要（也无法）控制像素。
 *
 * @property title 覆盖标题；null 表示沿用 [WidgetDescriptor.title]
 * @property accent 覆盖强调色（`#RRGGBB`）；null 表示跟随当前表盘配色
 * @property background 卡片背景描述符；null 表示跟随表盘配色。格式见 [WidgetArtwork]
 * @property contentColor 卡片文字颜色（`#RRGGBB`/`#AARRGGBB`）；null = 白色系。
 *   标题、正文、进度条、胶囊、分隔线都会按它派生透明度层级。设置后宿主**不再压暗背景**（由你保证对比度）
 * @property blocks 内容块，自上而下排列；超出卡片高度时宿主可滚动
 * @property open 若不为空，宿主会在本次内容被「点击主操作/行」后启动这个目标
 * @property error 非空表示提供方内部出错，宿主会展示错误态（不会崩溃、不会白屏）
 */
data class WidgetContent(
    val title: String? = null,
    val accent: String? = null,
    val background: String? = null,
    val contentColor: String? = null,
    val blocks: List<WidgetBlock> = emptyList(),
    val open: WidgetOpen? = null,
    val error: String? = null,
)

/**
 * 内容块。宿主只支持这些类型，未知类型会被忽略（保证向前兼容）。
 */
sealed interface WidgetBlock {

    /** 主数值，例如「1.2 L」「78%」。 */
    data class Stat(val value: String, val label: String? = null) : WidgetBlock

    /** 一行说明文字。[muted] = 次要信息，颜色更淡。 */
    data class Text(val value: String, val muted: Boolean = false) : WidgetBlock

    /** 进度条，[value] 取 0f..1f。 */
    data class Progress(val value: Float, val label: String? = null) : WidgetBlock

    /** 一排可点的胶囊按钮（例如「+200ml」「重置」）。 */
    data class Chips(val items: List<WidgetAction>, val selectedId: String? = null) : WidgetBlock

    /** 若干行可点条目（例如「打开设置 ›」）。 */
    data class Rows(val items: List<WidgetAction>) : WidgetBlock

    /**
     * 音乐播放器模板：封面方块 + 标题/副标题 + 进度条 + 操作按钮。
     *
     * @property artwork 封面描述符（格式见 [WidgetArtwork]）
     * @property playing 是否正在播放（决定封面里的图标）
     * @property progress 0f..1f；null 表示不显示进度
     */
    data class Media(
        val title: String,
        val subtitle: String? = null,
        val artwork: String? = null,
        val playing: Boolean = false,
        val progress: Float? = null,
        val actions: List<WidgetAction> = emptyList(),
    ) : WidgetBlock

    /** 四宫格模板：2×2 快捷操作，每格显示 label。 */
    data class Grid(val items: List<WidgetAction>) : WidgetBlock

    /** 细分隔线。 */
    data object Divider : WidgetBlock
}

/**
 * 一个可交互元素。点击后宿主会调用 [com.exefuer.wearlauncher.widgetapi.IWatchWidgetService.sendEvent]，
 * [id] 原样回传，所以 id 必须在单个组件内唯一且稳定。
 *
 * @property trailing 行尾附加文字，例如 `›`、`24°`
 */
data class WidgetAction(
    val id: String,
    val label: String,
    val trailing: String? = null,
)

/**
 * 事件处理后希望宿主启动的目标（例如打开系统设置页）。
 *
 * @property component `"com.pkg/.Activity"` 形式；用 [android.content.Intent.setClassName] 解析
 */
data class WidgetOpen(
    val component: String,
    val action: String? = null,
    val data: String? = null,
    val extras: Map<String, String> = emptyMap(),
)
