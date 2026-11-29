// 腕启小组件协议（v1）
//
// 提供方（第三方应用）在 manifest 里注册一个 exported Service，实现本接口；
// 宿主动态发现、绑定它，用 JSON 交换「组件描述 / 内容 / 交互事件」。
//
// 协议刻意保持为「字符串进、字符串出」：
// - 不需要双方共享 Parcelable，跨版本升级只需在 JSON 里加可选字段；
// - 提供方即使只写 Java/普通 Kotlin 也能接入；
// - 宿主可以严格校验与降级（未知字段忽略、未知块类型跳过）。
//
// 字段定义见 com.exefuer.wearlauncher.widgetapi.WidgetCodec 与 docs/widget-extension.md。
package com.exefuer.wearlauncher.widgetapi;

interface IWatchWidgetService {
    /** 协议版本，宿主用它协商（当前为 1）。 */
    int getApiVersion();

    /**
     * 返回该应用提供的全部组件描述（WidgetProviderInfo 的 JSON）。
     * 宿主在发现阶段调用一次，可能被缓存；实现应保持轻量、不要做网络请求。
     */
    String getInfo();

    /**
     * 返回某个组件的当前内容（WidgetContent 的 JSON）。
     * [widgetId] 是 getInfo() 里给出的组件 id。
     */
    String getContent(String widgetId);

    /**
     * 处理一次交互事件，返回新内容；返回空字符串表示「内容未变」。
     * [eventId] 来自内容里 WidgetAction.id（chips / rows / primaryAction 都可能产生）。
     */
    String sendEvent(String widgetId, String eventId, String argsJson);
}
