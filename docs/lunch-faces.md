# Lunch 表盘适配

腕启现在能直接显示 **Lunch 生态的表盘**（Lunch 是 dudu-Dev0 的手表启动器，社区版仓库
[Sine-Desk-Community/SineDesk](https://github.com/Sine-Desk-Community/SineDesk)）。

## Lunch 表盘长什么样

一个 Lunch 表盘就是一个**普通 APK**，由三部分组成：

| 组成 | 说明 |
| --- | --- |
| 占位 Activity | Manifest 里带 `com.dudu.wearlauncher.WATCHFACE` + `CATEGORY_DEFAULT` 的 intent-filter，仅用于被发现 |
| `res/xml/watchface_config.xml` | `preview`（预览图 drawable 名）、`name`（显示名）、`watchface`（实现类全名）、`settings_activity`（可空） |
| 实现类 | 继承 `com.dudu.wearlauncher.model.WatchFace`（是个 `FrameLayout`），带 `public WatchFaceImpl(Context)` 构造方法 |

回调：`updateTime()`、`updateBattery(percent, status)`、`updateStep(steps)`、
`onWatchfaceVisibilityChanged(visible)`、`onScreenStateChanged(on)`。

## 腕启是怎么接的

实现在 `app/src/main/java/com/exefuer/launcher/watchface/lunch/`：

| 文件 | 作用 |
| --- | --- |
| `LunchWatchFaceSupport.kt` | 用 `queryIntentActivities(ACTION_WATCHFACE)` 发现表盘；读插件的 `watchface_config.xml`；把预览图导出成 `files/lunch_previews/<包名>.png` 供选择器使用 |
| `LunchFaceController.kt` | 用**插件自己的 package context** 实例化实现类，再通过**反射**调回调 |
| `LunchWatchFaceHost.kt` | Compose 宿主（`AndroidView`）：每秒 `updateTime`、每分钟 `updateBattery`、可见性变化时通知插件；不可见/离开页面时停掉 tick 并摘掉 View |

两个关键坑：

1. **不能强转成我们自己的 `WatchFace`**：插件把 `watchface-dev-utils` 的 AAR 打进了自己的 dex，
   它的 classloader 会从自己 dex 加载同名类 —— 实测 `super` 名字相同但 `is WatchFace` 为 false。
   所以统一按 `android.view.View` 持有 + 反射调用。
2. **必须用插件的 package context 构造**：`LayoutInflater`、`R.layout.*`、`assets/` 都指向插件 APK。

### 预览图是怎么取的

`watchface_config` 里的 `preview` 写法不统一，按下面顺序兜底，命中即导出：

1. 配置里的值（`@drawable/preview`、`@mipmap/xxx`、`preview.png` 都会归一成资源名）；
2. `preview` / `watchface_preview` / `ic_launcher` / `ic_launcher_foreground` / `icon` 这些常见名字；
3. 以上都失败 → 用该插件的**应用图标**。

资源类型依次尝试 `drawable` → `mipmap` → 任意类型；位图直接 `BitmapFactory.decodeResource`，矢量/XML 再走 `Drawable` 绘制。
导出结果缓存在 `files/lunch_previews/<包名>.png`，文件非空就复用。

## 使用

1. 装任意 Lunch 表盘 APK（例如本仓库的示例 `:sample-lunch-face`）；
2. 长按表盘进选择器 —— 列表里会出现该表盘（名称 + 预览图来自插件自己的配置）；
3. 选中即生效；切到别的表盘/小组件页/应用列表时自动停 tick。

示例模块 [`sample-lunch-face/`](../sample-lunch-face) 是一个最小的 Lunch 表盘（黑底 + 时间 + 日期 + 电量），
可以直接 `./gradlew :sample-lunch-face:assembleDebug` 打出来装到表上。

## 现状与限制

- ✅ 发现、预览、渲染、时间/电量回调、可见性停帧、选择器展示；
- ⏳ 插件自带的 `settings_activity` 目前只在描述里标记（`supportsSettings`），还没有入口；
- ⏳ 插件里的 `updateStep`（步数）尚未驱动（需要接健康数据源）；
- ⚠️ 插件若依赖 `com.blankj:utilcodex` 等第三方库没关系（它自己打包），但如果它引用了
  **Lunch 本体**里的其它类（不是 `watchface-dev-utils`），则无法解析。
