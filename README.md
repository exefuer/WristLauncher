# 腕启 WristLauncher

面向 Wear OS 手表的启动器：表盘 + 应用列表 + 控制中心 + **第三方小组件**（自研 `widget-api` 协议）。

包名 `com.exefuer.wearlauncher`。

> **想给自己的应用接入小组件？** 直接看 **[小组件接入指南](docs/widget-extension.md)**。

| 应用列表（纯图标蜂窝） | 应用列表（线性列表） |
| --- | --- |
| ![纯图标蜂窝](docs/images/applist-icon-grid.png) | ![线性列表](docs/images/applist-edge-button.png) |

| 小组件页 | 编辑态（右上角 ×、末尾管理卡） |
| --- | --- |
| ![小组件页](docs/images/widgets-page.png) | ![管理卡](docs/images/widgets-manage-card.png) |

| 小组件管理（独立一屏） | 第三方组件示例 |
| --- | --- |
| ![管理](docs/images/widgets-manager.png) | ![示例](docs/images/external-water-gradient-bg.png) |

---

## 小组件：给自己的应用接入

> **小组件 = 由其它应用按协议提供的内容卡片**，腕启负责发现、渲染、翻页与交互转发。

- 接入指南（协议字段、内容块、背景/图标、排错）：**[docs/widget-extension.md](docs/widget-extension.md)**
- 宿主侧架构（页面、卡片、持久化、性能约定）：[docs/widgets.md](docs/widgets.md)
- 面向接入方的完整手册（含 SDK、示例工程、截图）：[docs/接入指南.md](docs/%E6%8E%A5%E5%85%A5%E6%8C%87%E5%8D%97.md)
- SDK 源码（AAR `com.exefuer.wearlauncher:widget-api`）：[`widget-api/`](widget-api)
- 示例工程（独立可编译的接入 Demo）：[`sample-widget/`](sample-widget)

接入只需要三步：

1. 依赖 `widget-api`（或把 `widget-api/src` 拷进项目）；
2. 实现 `IWatchWidgetService`（`getInfo` / `getContent` / `sendEvent`），返回 JSON 内容块；
3. 在 Manifest 声明 provider（`com.exefuer.wearlauncher.WIDGET_PROVIDER`），装到手表后进「小组件 → 编辑态 → 管理小组件」勾选。

内容块白名单：`stat` / `text` / `progress` / `chips` / `rows` / `divider`；卡片固定 188×140dp、内容区约 100dp，不滚动。

---

## 功能

### 表盘

- 支持 Watchmaker `.watch` 标准表盘（自带渲染引擎，`com/flue/launcher/watchface/**`）、**Lunch 表盘**（第三方 APK 插件，见 [docs/lunch-faces.md](docs/lunch-faces.md)）、**小米 Vela 表盘**（`.bin`，预览图静态渲染，见 [docs/vela-faces.md](docs/vela-faces.md)），内置数字表盘兜底；
- 表盘商店、导入 `.watch`；
- 表冠：**顺时针 → 应用列表**、**逆时针 → 控制中心**；
- 非表盘界面自动**停帧**（表盘帧循环 `cancelTicks`），熄屏同样停。

### 应用列表（三种视图，设置里切换）

| 视图 | 说明 |
| --- | --- |
| 蜂窝 | 经典鱼眼蜂窝：Canvas 绘制，按到中心的距离缩放/淡出 |
| 图标 | 纯图标蜂窝：一行 3 / 4 交替，几何与鱼眼算法移植自 [Flue](https://github.com/xumidcm/Flue-next) |
| 列表 | 线性列表：图标 + 名称，长按排序 |

底部 `EdgeButton` 在列表与图标蜂窝之间快速切换；到顶后表冠逆时针回表盘。详见 [docs/app-list.md](docs/app-list.md)。

### 控制中心

- 从表盘上沿下拉，**跟手下拉 + 速度/进度吸附**（参考 Flue 的 `GestureHost`）；
- 3×3 快捷开关（LTE / 飞行 / Wi-Fi / 勿扰 / 静音 / 手电 / 电量 / 设置）；
- 打开时表盘**冻结而不是卸载**，关闭立即恢复；表冠顺时针收起。

### 小组件页

- 一页一张卡（`VerticalPager`），静止时前后卡片露边并缩小，翻页带缩放动画；
- 长按进入编辑态：卡片右上角出现 ×（移除），末尾多一页「管理小组件」；
- 管理面板是**独立一屏**，用 Wear Compose 官方控件（`AppScaffold` + `ScalingLazyColumn` + `SwitchButton`）；
- 表冠翻页，无震动。

---

## 构建

环境：JDK 17+、Android SDK（compileSdk 36.1）、AGP 9.1.1、Kotlin 2.2.10。

```bash
# 在项目根目录
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew :app:assembleDebug           # 调试包
./gradlew :app:assembleRelease         # 发布包（已启用 R8：代码+资源压缩）
./gradlew :widget-api:assembleRelease  # 小组件 SDK 的 AAR
```

模块：

```
app/             启动器本体（表盘、应用列表、控制中心、小组件宿主）
widget-api/      第三方小组件协议库（AIDL + 数据模型），发布为 AAR
sample-lunch-face/  Lunch 表盘示例（第三方 APK 形式，装到表上就能在腕启里选到）
sample-widget/   接入示例工程（可独立编译安装）
docs/            文档与截图
cnwearoverlay/   子模块：网络通话相关 overlay（可选，不影响构建）
```

## 说明

- `minSdk 29` / `targetSdk 29`：刻意使用 legacy storage，方便读写 `.watch` 文件与应用图标；
- 小组件页首次安装**不启用任何组件**，需要在编辑态的管理屏里勾选；
- 从外部应用返回后表冠焦点会自动恢复（见 [docs/app-list.md](docs/app-list.md) 的「表冠焦点恢复」）；
- 更多文档：[docs/widgets.md](docs/widgets.md)、[docs/widget-extension.md](docs/widget-extension.md)、[docs/app-list.md](docs/app-list.md)、[docs/flue-align.md](docs/flue-align.md)。

## 致谢

- 表盘渲染引擎与部分交互模型参考 [Flue-next](https://github.com/xumidcm/Flue-next)；
- 交互控件使用 AndroidX Wear Compose。
