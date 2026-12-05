# 腕启小组件接入协议（第三方开发者文档）

腕启（`com.exefuer.wearlauncher`）提供一个**小组件宿主**：任何应用只要实现本协议，
它的组件就会出现在腕启表盘右侧的小组件页里，由腕启统一渲染成卡片、处理翻页与配色；
点击、按钮、行这些交互会**回调给提供方自己**，提供方返回新内容后卡片立刻刷新。

```
┌───────────────┐   bindService(WIDGET_PROVIDER)     ┌────────────────────┐
│  腕启（宿主）  │ ─────────────────────────────────▶ │ 你的应用（提供方）   │
│               │   getApiVersion() / getInfo()      │                    │
│  WidgetPage   │   getContent(widgetId)             │ WatchWidgetProvider │
│  ExternalWidget│   sendEvent(widgetId,eventId)  ◀── │ （我们提供的基类）   │
│               │ ◀── JSON（内容/新内容）              │                    │
└───────────────┘                                     └────────────────────┘
```

- **不需要**你的应用带 UI 代码，也不需要 Compose：内容用一组**语义化内容块**描述（JSON），
  宿主负责画成和腕启风格一致的卡片。
- **不是** `AppWidgetProvider`：Wear OS 上没有稳定的 AppWidget 宿主，我们用的是自己定义的
  binder 协议，行为可预期、可测试。
- 你的应用**不持有**任何渲染权限：宿主只读你返回的数据，永远不会把 UI 注入到你的进程，
  也不会执行你返回的任意代码。

- 协议库（接入依赖）：`:widget-api`，包名 `com.exefuer.wearlauncher.widgetapi`
- 参考实现：`:sample-widget`（一个 40 行的 Service，提供两个组件）
- 宿主实现：`app/src/main/java/com/exefuer/launcher/widgets/external/`

---

## 1. 30 秒接入

### 1.1 加依赖

**Maven 坐标**：`com.exefuer.wearlauncher:widget-api:2`

```kotlin
// 你的 app/build.gradle.kts
dependencies {
    implementation("com.exefuer.wearlauncher:widget-api:2")
}
```

发布到本地仓库（本仓库自测用）：

```bash
./gradlew :widget-api:publishToMavenLocal
# 产物：~/.m2/repository/com/exefuer/wearlauncher/widget-api/1/
#   widget-api-1.aar / widget-api-1-sources.jar / widget-api-1.pom
```

同仓库开发时也可以直接用工程依赖：

```kotlin
implementation(project(":widget-api"))
```

协议库 `minSdk 29`，只依赖 Android 框架，不含 Compose / 不含 AndroidX。

### 1.2 写一个 Service

```kotlin
class WaterWidgetService : WatchWidgetProvider() {

    private var drunkMl = 900

    override fun onInfo() = widgetInfo {
        widget(id = "water", title = "喝水", icon = "emoji:💧", refreshSeconds = 30)
    }

    override fun onContent(widgetId: String) = widgetContent {
        stat("$drunkMl ml", "今日已喝")
        progress(drunkMl / 2000f)
        text("距离目标还差 ${2000 - drunkMl} ml", muted = true)
        chips("add200" to "+200", "add500" to "+500", "reset" to "重置")
    }

    override fun onEvent(widgetId: String, eventId: String): WidgetContent? {
        when (eventId) {
            "add200" -> drunkMl += 200
            "add500" -> drunkMl += 500
            "reset" -> drunkMl = 0
            else -> return null
        }
        return onContent(widgetId)
    }
}
```

### 1.3 注册到 manifest

```xml
<service
    android:name=".WaterWidgetService"
    android:exported="true"
    android:label="喝水小组件">
    <intent-filter>
        <action android:name="com.exefuer.wearlauncher.widget.WIDGET_PROVIDER" />
    </intent-filter>
    <meta-data android:name="com.exefuer.wearlauncher.widget.API_VERSION" android:value="1" />
    <meta-data android:name="com.exefuer.wearlauncher.widget.DISPLAY_NAME" android:value="喝水助手" />
</service>
```

装到手表 → 表盘右滑进小组件页 → 点底部 + → 勾选你的组件（首次安装腕启时默认一个都不启用）。
如果腕启已经停在小组件页，点顶部「管理 → ⟳」重新扫描。

---

## 2. 协议总览

### 2.1 binder 接口（AIDL）

`widget-api/src/main/aidl/.../IWatchWidgetService.aidl`：

| 方法 | 调用时机 | 返回值 |
| --- | --- | --- |
| `int getApiVersion()` | 绑定后立即 | 协议版本，当前 `1` |
| `String getInfo()` | 发现阶段（每次进入小组件页 / 手动刷新） | `WidgetProviderInfo` JSON |
| `String getContent(String widgetId)` | 首次显示、定时刷新 | `WidgetContent` JSON |
| `String sendEvent(widgetId, eventId, argsJson)` | 用户点击 chip/行/主操作 | 新 `WidgetContent` JSON；**空串 = 内容未变** |

协议刻意设计成「字符串进、字符串出」：

- 两端不需要共享 Parcelable，跨版本升级只在 JSON 里加**可选字段**；
- 提供方用 Java/普通 Kotlin 也能实现；
- 宿主可以严格校验与降级（未知字段忽略、未知块类型跳过、超长文本截断）。

### 2.2 常量

| 常量 | 值 | 说明 |
| --- | --- | --- |
| `ACTION_WIDGET_PROVIDER` | `com.exefuer.wearlauncher.widget.WIDGET_PROVIDER` | 必须写进 intent-filter |
| `META_API_VERSION` | `com.exefuer.wearlauncher.widget.API_VERSION` | 可选，发现阶段粗筛 |
| `META_DISPLAY_NAME` | `com.exefuer.wearlauncher.widget.DISPLAY_NAME` | 可选，管理面板显示名 |
| `API_VERSION` | `1` | 当前协议版本（`media`/`grid` 属于"只增不改"的新块类型，协议号不变） |
| 刷新间隔 | `15s – 600s` | 宿主会 clamp `refreshSeconds` |

---

## 3. 数据模型

### 3.1 组件描述（`getInfo`）

```json
{
  "api": 1,
  "widgets": [
    { "id": "water", "title": "喝水", "icon": "emoji:💧", "refreshSeconds": 30 },
    { "id": "device", "title": "设备", "icon": "emoji:⌚", "refreshSeconds": 60 }
  ]
}
```

| 字段 | 必填 | 说明 |
| --- | --- | --- |
| `id` | ✅ | 应用内唯一；宿主拼成 `ext:<包名>/<id>` 作为持久化主键，**发布后不要改**（会丢用户排序） |
| `title` | ✅ | 卡片标题，建议 2–6 个汉字（管理面板会按 1 行截断） |
| `icon` | ❌ | `"emoji:💧"`、`"res:drawable/ic_water"`、`"raw:icon.svg"`（见 [3.4 图标与背景](#34-图标与背景xml--svg)） |
| `refreshSeconds` | ❌ | 建议刷新间隔，默认 60，宿主 clamp 到 15–600 |
| `background` | ❌ | **默认**背景描述符，内容里的 `background` 会覆盖它 |

### 3.2 内容（`getContent` / `sendEvent`）

```json
{
  "title": "喝水",
  "accent": "#4C8DFF",
  "background": "res:drawable/bg_hydrate",
  "contentColor": "#FFFFFF",
  "blocks": [
    { "type": "stat", "value": "1400 ml", "label": "今日已喝" },
    { "type": "progress", "value": 0.7 },
    { "type": "text", "value": "距离目标还差 600 ml", "muted": true },
    { "type": "chips", "items": [
        { "id": "add200", "label": "+200" },
        { "id": "add500", "label": "+500" },
        { "id": "reset",   "label": "重置" }
      ] }
  ],
  "open": { "component": "", "action": "android.settings.SETTINGS" }
}
```

| 字段 | 说明 |
| --- | --- |
| `title` | 覆盖标题；缺省沿用描述里的 title |
| `accent` | 覆盖强调色 `#RRGGBB`；缺省跟随当前表盘配色 |
| `background` | 卡片背景描述符（`color:` / `gradient:` / `res:` / `raw:`）；缺省跟描述里的 `background`，再缺省跟随表盘配色 |
| `contentColor` | 卡片文字颜色 `#RRGGBB`；缺省白色系。**设了它宿主就不再压暗背景**（对比度由你负责） |
| `blocks` | 内容块数组，自上而下。**卡片内不滚动**：正文可用高度约 112–118dp，超出会被裁切（见 3.4） |
| `open` | 本次内容处理完事件后，宿主启动的目标（`component` 或 `action` 至少一个） |
| `error` | 非空表示提供方内部出错，宿主显示错误态（不会崩溃、不会白屏） |

### 3.3 内容块

| 类型 | 字段 | 宿主渲染 |
| --- | --- | --- |
| `stat` | `value`, `label?` | 24sp 主数值 + 8.5sp 说明 |
| `text` | `value`, `muted?` | 9.5sp 文本（`muted` 更淡） |
| `progress` | `value`(0–1), `label?` | 5dp 高圆角进度条 + 可选说明 |
| `chips` | `items[]`, `selectedId?` | 一排可点胶囊（选中态用强调色） |
| `rows` | `items[]` | 若干可点行：`label` + 右侧 `trailing`（默认 `›`） |
| `divider` | — | 1dp 分隔线 |

`items[]` 的元素：`{ "id": "唯一 id", "label": "文字", "trailing": "›" }`。
**点击任意 item 都会调用 `sendEvent(widgetId, id)`**，`id` 原样回传。

> 宿主会跳过自己不认识的内容块类型，所以将来新增 `"type":"gauge"` 之类不会让旧宿主白屏。

### 3.4 图标与背景（XML & SVG）

图标和背景都用**字符串资源描述符**表达，你的应用自己提供资源，宿主负责解析与栅格化：

| 描述符 | 图标 | 背景 | 说明 |
| --- | --- | --- | --- |
| `emoji:💧` | ✅ | — | 用文本渲染，最省事 |
| `res:drawable/xxx` | ✅ | ✅ | 你自己的 drawable：**vector XML、shape/gradient XML、bitmap** 都行 |
| `raw:xxx.svg` | ✅ | ✅ | 你自己 `res/raw` 里的 **SVG**，宿主内置解析器转位图 |
| `color:#RRGGBB` | — | ✅ | 纯色（也支持 `#AARRGGBB`、`rgb(r,g,b)`） |
| `gradient:#a,#b,角度` | — | ✅ | 线性渐变，角度 0 = 左→右，90 = 上→下 |

Kotlin DSL 里都有对应写法（不必手拼字符串）：

```kotlin
// 描述（图标/默认背景）
widget(id = "water", title = "喝水", icon = WidgetArtwork.svg("icon_drop"),
       background = WidgetArtwork.drawable("bg_hydrate"))

// 内容
widgetContent {
    backgroundDrawable("bg_hydrate")          // res:drawable/bg_hydrate
    backgroundSvg("bg_device")                // raw:bg_device.svg
    backgroundColor("#1B2430")                // color:
    backgroundGradient("#0B2130", "#124A63", angle = 90)
    background("raw:bg_device.svg")           // 直接写字符串
}
```

实际效果（示例应用，真机）：

| XML shape 渐变背景 + SVG 图标 | SVG 背景 + emoji 图标 |
| --- | --- |
| ![渐变背景](images/external-water-gradient-bg.png) | ![SVG 背景](images/external-device-svg-bg.png) |

**宿主怎么画**：

- 背景铺在卡片圆角内部（`26dp` 圆角），图片/矢量按 **等比裁切铺满**（`ContentScale.Crop` 等价）；
- 图片类背景会自动压一层 **34% 暗色蒙版**，渐变压 12%，保证白色文字可读；
  纯色背景不压（请自己选深色）；
- 图标栅格化到 96px、背景到 512px，按 `dp` 尺寸显示，高清屏也不会糊；
- 解析结果按「包名 + 描述符」缓存（LRU 32 条），内容刷新时不会反复解析。

**文字颜色（`contentColor`）**

背景是浅色时必须配深色文字，否则白字会糊在浅底上。给一个颜色，宿主会按层级派生出整套文字/控件颜色：

| 层级 | 派生规则 | 用到哪 |
| --- | --- | --- |
| 主值 | `contentColor` 100% | `stat` 数值、标题文字 62% |
| 正文 | 78% | `text` |
| 次要 | 45% | `text { muted: true }` |
| 说明 | 50% / 42% | `stat.label` / `progress.label` |
| 轨道/胶囊/分隔线 | 14% / 10% / 10% | 进度条底、chip 底、分隔线 |

> **设了 `contentColor` 后宿主不再压暗背景**——对比度完全由提供方负责。
> 不设则保持腕启默认的白色系（此时宿主才用蒙版兜底）。

```kotlin
private fun paperContent() = widgetContent {
    backgroundGradient("#F3F6F9", "#D9E4EC", angle = 90)  // 浅色背景
    contentColor("#12232E")                                // 深色文字
    stat("24°", "室内温度")
    text("浅色背景 + 深色文字", muted = true)
    chips("refresh" to "刷新")
}
```

| 浅色背景 + 深色文字（`contentColor`） | 深色背景 + 默认白字 |
| --- | --- |
| ![浅色](images/external-paper-light-theme.png) | ![深色](images/external-water-gradient-bg.png) |

**SVG 支持范围**（`SvgRasterizer`，内置、无第三方库）：

| 支持 | 不支持（静默忽略） |
| --- | --- |
| `<path>`（`M L H V C S Q T A Z`，含相对坐标） | `<text>`、`<use>`、`<image>` |
| `<circle>` `<rect rx>` `<line>` `<polygon>` | `gradient` / `filter` / `mask` / `clipPath` |
| `fill` / `fill-opacity` / `stroke` / `stroke-width` / `opacity` | `transform` 变换 |
| `#rgb` `#rrggbb` `#aarrggbb` `rgb()` `none` 及常用色名 | CSS class / `<style>` 样式表 |

> 建议：**图标用 vector XML 或 `raw:*.svg`，背景优先 XML shape 渐变**（体积小、渲染稳定）；
> 复杂插画用 PNG/WebP 放 `res/drawable` 也可以（会被栅格化并按裁切铺满）。

**安全约束**：`res:` / `raw:` 只会去**你自己的包**里找资源（`getResourcesForApplication(pkg)`），
无法读取其它应用或系统资源；解析失败不影响卡片其余内容，也不会崩溃。

### 3.5 交互语义

1. 用户点 chip / 行 → 宿主调用 `sendEvent(widgetId, eventId, "{}")`；
2. 你返回**新内容 JSON** → 卡片立即刷新；返回**空串** → 卡片保持不变；
3. 若新内容（或旧内容）带 `open` → 宿主用 `startActivity` 打开它（`NEW_TASK`）；
4. 你返回的 `open` 只会在**事件之后**被使用，单纯刷新内容不会自动跳转。

**两条实战踩坑**（都有真机日志复现过）：

| 坑 | 现象 | 做法 |
| --- | --- | --- |
| 目标 Activity 没 `exported` | 点了没反应，logcat：`Permission Denial: ... not exported from uid ...` | 腕启是**另一个应用**，`open` 的目标必须 `android:exported="true"`；入口页要校验入参（比如只接受 `file://`/`content://`） |
| 只返回 `open`、不带 blocks | 卡片瞬间变空白，直到下次刷新（60s） | 连内容一起返回：`shelfContent(books, target = "...")`。新版宿主会保留旧内容兜底，但别依赖它 |

行 id 也建议用**稳定键**而不是下标（`book:0..3`）：书架顺序一变，下标就指向了另一本书。
用 `book:${book.id.hashCode()}` 并在事件里按 id 反查即可。

`open` 的解析规则：

```json
{ "component": "com.example/.DetailActivity", "action": null, "data": null, "extras": {"k":"v"} }
```
- `component` 含 `/` → `Intent.setComponent(...)`；
- 否则用 `action`（可带 `data`）构造隐式 Intent；
- 目标不存在时宿主静默忽略，不会打断桌面。

---

## 4. 宿主行为（你需要知道的）

### 4.1 发现

- 进入小组件页时：`queryIntentServices(ACTION_WIDGET_PROVIDER)` 扫描全部应用；
- 对每个包**只绑定一次**取 `getInfo()`，失败/超时（3s）则跳过该提供方；
- `api > 宿主 API` → 跳过并在 logcat 警告（避免渲染高版本内容出错）；
- 首次安装：启用列表为空，用户从「管理」里勾选；之后新装的组件自动追加到末尾（「安装即出现」）。

### 4.2 绑定策略

- **每次取内容/发事件都绑定一次、用完解绑**（低频界面，换来零常驻开销与不受提供方进程死亡影响）；
- 所有调用 3 秒超时；binder 调用全部在 IO 线程池；
- 离开小组件页即停止轮询，不再绑定。

### 4.3 刷新

- 首次显示：先用**内存缓存**渲染（`ExternalWidgetCache`，最多 32 条），同时后台拉最新；
- 之后按 `refreshSeconds`（15–600s）轮询；页面不可见即停；
- 用户手动「重试」会立即重拉一次。

### 4.4 错误与降级

| 场景 | 宿主行为 |
| --- | --- |
| `getInfo()` 失败/超时 | 该提供方**整体跳过**（它的组件不出现） |
| `getContent()` 失败/超时 | 有缓存 → 继续显示上次内容；无缓存 → 「组件不可用 + 重试」 |
| `onContent` 抛异常 | 你在 `WatchWidgetProvider` 里已被兜底，返回 `error` 内容 → 宿主显示「组件报错」 |
| `sendEvent` 抛异常/崩溃 | 本次交互无效，卡片保持，不阻塞桌面 |
| 返回非法 JSON | 按空内容处理（卡片显示为空，不会崩） |

### 4.5 安全与信任边界

- 宿主**只读取你返回的数据**，不会在你进程里执行代码、不会注入 View；
- 内容块是白名单模型：文本长度、块数量、`progress` 范围都会被 clamp/截断；
- `open` 只是普通 `Intent` 启动，受系统后台启动策略与权限约束；
- 你的 Service 必须 `exported="true"`（否则宿主无法绑定），但只有声明了该 action 才会被扫描。

---

## 5. 线程与性能

- **所有回调运行在 binder 线程池**，不是主线程；同一个 `widgetId` 可能并发调用。
  状态更新请自己加锁或切到单线程；不要在回调里做网络/大 IO（宿主 3 秒会超时放弃）。
- `getInfo()` 应只返回静态描述，不要做昂贵计算（每次进页面都会调）。
- 内容尽量小：正文可用高度约 112–118dp（约 4 个块），卡片内不滚动，超出会被裁切。
- 需要更高刷新率时可以调小 `refreshSeconds`，但下限是 15 秒；更低频的实时数据
  （如秒表）更适合在应用内做。
- 状态持久化（`SharedPreferences`/数据库）自己负责；进程被回收后内容从你的实现重新读取。

---

## 6. 版本策略

1. `API_VERSION` 只增不改语义；新增能力一律通过**可选字段**或**新块类型**表达；
2. 宿主遇到未知块类型会跳过，遇到未知字段会忽略 → 高版本内容在旧宿主上"降级渲染"；
3. 宿主遇到 `api` 更高的提供方会跳过（避免误解语义），并在日志提示；
4. 破坏性变更才会提升 `API_VERSION`，届时文档会标注迁移方式。

---

## 7. 完整示例（本仓库 `:sample-widget`）

```kotlin
package com.exefuer.wearlauncher.samplewidget

class SampleWidgetService : WatchWidgetProvider() {

    private var waterMl = 900

    override fun onInfo(): WidgetProviderInfo = widgetInfo {
        // 图标用自己 res/raw 里的 SVG（也可以 emoji: 或 res:drawable/...）
        widget(id = "water", title = "喝水", icon = "raw:icon_drop.svg", refreshSeconds = 30)
        widget(id = "device", title = "设备", icon = "emoji:⌚", refreshSeconds = 60)
    }

    override fun onContent(widgetId: String): WidgetContent = when (widgetId) {
        "water" -> waterContent()
        "device" -> deviceContent()
        else -> widgetContent { fail("未知组件：$widgetId") }
    }

    override fun onEvent(widgetId: String, eventId: String): WidgetContent? {
        if (widgetId != "water") return null
        when (eventId) {
            "add200" -> waterMl = (waterMl + 200).coerceAtMost(2000)
            "add500" -> waterMl = (waterMl + 500).coerceAtMost(2000)
            "reset" -> waterMl = 0
            else -> return null
        }
        return waterContent()
    }

    private fun waterContent() = widgetContent {
        backgroundDrawable("bg_hydrate")          // res/drawable/bg_hydrate.xml（渐变 shape）
        stat("$waterMl ml", "今日已喝")
        progress(waterMl / 2000f)
        text(if (waterMl >= 2000) "目标达成 🎉" else "距离目标还差 ${2000 - waterMl} ml", muted = true)
        chips("add200" to "+200", "add500" to "+500", "reset" to "重置")
    }

    private fun deviceContent() = widgetContent {
        backgroundSvg("bg_device")                // res/raw/bg_device.svg
        stat("手表", "当前设备")
        text("通过腕启小组件协议接入", muted = true)
        row("open_settings", "打开系统设置", "›")
        open(component = "", action = Settings.ACTION_SETTINGS)
    }
}
```

实机效果（腕启小组件页）：

| 第三方「喝水」 | 点 `+200` 之后 | 第三方「设备」 | 管理面板（已发现组件） |
| --- | --- | --- | --- |
| ![喝水](images/external-water-gradient-bg.png) | ![点击后](images/external-hydrate-after-tap.png) | ![设备](images/external-device-svg-bg.png) | ![管理](images/manager-with-external.png) |

截图为真机（Xiaomi Watch 5，480×480，release 包）：喝水卡片用的是 XML shape 渐变背景 + SVG 水滴图标，
点击 `+200` 后 900 → 1100 ml 进度与文案同步；设备卡片用 SVG 背景（底纹 + 波浪），点击行打开系统设置。

---

## 8. 接入自检清单

- [ ] `build.gradle.kts` 已依赖 `widget-api`
- [ ] Service 继承 `WatchWidgetProvider`，实现 `onInfo` / `onContent`（`onEvent` 可选）
- [ ] manifest：`exported="true"` + `WIDGET_PROVIDER` intent-filter + `API_VERSION` meta-data
- [ ] `getInfo()` 轻量、`id` 稳定；`title` ≤ 6 个汉字
- [ ] `onEvent` 对未知 `eventId` 返回 `null`
- [ ] 回调里不阻塞超过 3 秒，状态更新有线程安全考虑
- [ ] 图标/背景：`res:` 路径写对（`drawable/xxx`、`raw/xxx.svg`），SVG 只用支持的子集
- [ ] **深色背景**：不设 `contentColor`，靠宿主 12–34% 蒙版保证可读
- [ ] **浅色背景**：必须设 `contentColor`（深色），否则白字看不清
- [ ] 装到手表后：表盘右滑 → 点 + 打开管理并勾选 → 卡片出现（固定 188×140dp）→ 长按出现 × / 点按钮内容变化 → logcat 无 `RemoteException`

验证命令：

```bat
adb install -r app-release.apk
adb logcat -c
adb logcat | findstr /i "ExternalWidgetHost WanQi"
```

正常应看到：
```
I ExternalWidgetHost: discover: 3 widgets from 1 providers
```

---

## 9. 排错

| 现象 | 原因 / 处理 |
| --- | --- |
| 组件根本不出现 | Service 未 `exported`、action 写错、`getInfo()` 超时或抛异常；看 logcat `ExternalWidgetHost` |
| 卡片显示「读取中…」不动 | `getContent()` 未返回或超时；确认没有在 binder 线程做长任务 |
| 卡片显示「组件不可用」 | 无缓存且绑定失败；点「重试」，或检查应用是否被系统停用 |
| 点按钮没反应 | `onEvent` 返回了 null 且事件 id 不匹配；确认 chip/row 的 id 与 `when` 分支一致 |
| 点行没跳转 | `open.component` 或 `open.action` 都为空，或目标不存在（宿主静默忽略） |
| 点行彻底没反应，日志有 `Permission Denial ... not exported` | 目标 Activity 需要 `android:exported="true"`（腕启是另一个应用） |
| 点完后卡片变空白 | 事件响应只带了 `open` 没带 blocks；把内容一起返回 |
| 点了打开了**另一本**书 | 行 id 用了列表下标，书架顺序变化后错位；改用稳定 id（如 `book.id` 的哈希） |
| 末块被裁 / 首行大字顶部被裁 | 内容超出 112–118dp 预算；精简块数或拆成两个组件（卡片内不滚动） |
| 强调色不生效 | `accent` 必须是 `#RRGGBB` / `#AARRGGBB`，否则回落到表盘色 |
| 安装后没出现新组件 | 退出再进小组件页，或在「管理」里点 ⟳ 重新扫描 |
| 图标显示为通用方框 | `res:` 路径要写 `drawable/xxx`；`raw:` 要写文件名（如 `raw/icon.svg`）；看 logcat `WidgetArtworkLoader: 没有资源 ...` |
| 自定义背景没生效 | 描述符要以 `color:` / `gradient:` / `res:` / `raw:` 开头；`gradient` 至少两色 |
| SVG 只有部分图形 | 用了不支持的子集（渐变/滤镜/`use`/`text`/`transform`）；看 logcat `SvgRasterizer` |
| 浅色背景上文字看不清 | 没设 `contentColor`；浅底必须给深色文字（如 `contentColor("#12232E")`） |
| 设了 `contentColor` 但背景变暗 | 说明解析失败（颜色格式不对）；只接受 `#RGB`/`#RRGGBB`/`#AARRGGBB`/`rgb()` |

---

## 10. 局限与后续

5. **不支持自定义绘制/布局**：只渲染白名单内容块 + 图标/背景。需要图表、自定义动画的组件，后续会评估
   `SurfaceControlViewHost`（宿主提供 Surface、提供方自己画）方案，协议里预留 `custom` 块类型的位置。
6. **SVG 只支持常用子集**：渐变、滤镜、遮罩、`use`、`text`、`transform` 不支持；复杂插画建议导出 PNG/WebP。
7. **无推送通道**：刷新是宿主轮询（≥15s）。需要秒级更新的场景建议在应用内做。
8. **仅本机协议**：不支持手机侧远程注入；后续如需，会在 `WidgetProviderInfo` 增加来源标记。

---

## 11. 协议速查（完整 JSON）

```jsonc
// getInfo()
{
  "api": 1,
  "widgets": [
    { "id": "water", "title": "喝水", "icon": "raw:icon_drop.svg",
      "refreshSeconds": 30, "background": "res:drawable/bg_hydrate" }
  ]
}

// getContent() / sendEvent()
{
  "title": "喝水",                       // 可选
  "accent": "#4C8DFF",                  // 可选
  "background": "gradient:#0B2130,#124A63,90",  // 可选：color:/gradient:/res:/raw:
  "contentColor": "#FFFFFF",            // 可选：文字基色，设了就不压暗背景
  "error": null,                        // 可选，非空 = 错误态
  "blocks": [
    { "type": "stat",     "value": "1400 ml", "label": "今日已喝" },
    { "type": "progress", "value": 0.7, "label": null },
    { "type": "text",     "value": "还差 600 ml", "muted": true },
    { "type": "chips",    "items": [{"id":"add200","label":"+200"}], "selectedId": null },
    { "type": "rows",     "items": [{"id":"open","label":"打开设置","trailing":"›"}] },
    { "type": "divider" }
  ],
  "open": { "component": "", "action": "android.settings.SETTINGS",
            "data": null, "extras": {} }
}
```

## 新增布局模板（块类型）

| 类型 | JSON `type` | 字段 | 用途 |
| --- | --- | --- | --- |
| `Media` | `media` | `title` / `subtitle` / `artwork` / `playing` / `progress` / `actions[]` | 音乐播放器：封面方块 + 标题副标题 + 进度 + 按钮 |
| `Grid` | `grid` | `items[]`（最多 4 个） | 四宫格快捷入口（2×2） |

DSL 用法：

```kotlin
media(
    title = "晴天",
    subtitle = "周杰伦 · 3:29",
    playing = true,
    progress = 0.42f,
    "prev" to "⏮", "toggle" to "⏸", "next" to "⏭",
)

grid(
    "home" to "回家",
    "work" to "公司",
    "alarm" to "闹钟",
    "timer" to "计时",
)
```

点击任一按钮/格子都会回调 `sendEvent(widgetId, eventId)`，宿主用返回的新内容刷新卡片。
