package com.exefuer.wearlauncher.widgetapi

/**
 * 协议常量。改动协议时同时更新 [API_VERSION] 与 `docs/widget-extension.md`。
 */
object WidgetProtocol {

    /** 当前协议版本。宿主会用 `getApiVersion()` 校验，低于宿主最低版本时提示升级应用。 */
    const val API_VERSION: Int = 1

    /** 提供方 Service 的 intent action，必须写进 manifest 的 `<intent-filter>`。 */
    const val ACTION_WIDGET_PROVIDER: String = "com.exefuer.wearlauncher.widget.WIDGET_PROVIDER"

    /** 可选 meta-data：提供方声明的协议版本，宿主发现阶段可先粗筛。 */
    const val META_API_VERSION: String = "com.exefuer.wearlauncher.widget.API_VERSION"

    /** 可选 meta-data：提供方名字，显示在管理面板里；不写则用应用名。 */
    const val META_DISPLAY_NAME: String = "com.exefuer.wearlauncher.widget.DISPLAY_NAME"

    /** 建议刷新间隔的下限/上限（秒），宿主会 clamp。 */
    const val MIN_REFRESH_SECONDS: Int = 15
    const val MAX_REFRESH_SECONDS: Int = 600
}
