# 对照 Flue：省资源与页面切换的做法

参考对象：`xumidcm/Flue-next`（Flue 的公开源码）。我们的表盘引擎（`com/flue/launcher/watchface/**`）
本来就是从 Flue 移植的，所以这里的对照主要看它**启动器侧**怎么用这套引擎。

## 一、Flue 省资源的关键点

| 机制 | Flue 的实现 | 我们现在的状态 |
| --- | --- | --- |
| 渲染门控 | `WatchFaceRenderGate`：首帧没画出来之前盖加载页，`onRenderReady` 带 token 回传，6s 兜底 | 已有加载回调，但没有"门控 + 超时兜底"的统一封装 |
| 隐藏时停帧 | `WatchmakerWatchFaceView.bind(isFaceVisible)` → `cancelTicks()`；`overlayRenderFrozen` 期间 `invalidate()` 被跳过 | **已对齐**（上一版）：非表盘页 `faceVisible=false`，实测 19fps → 0fps |
| 覆盖层不卸载表盘 | `WatchmakerWatchFaceStageView.setOverlayTransitionActive()` 只 `setOverlayRenderFrozen(true)`，表盘进程/纹理都保留 | **本轮对齐**：控制中心拉下时只 `isFaceVisible=false`，不再把宿主从组合里摘掉 |
| 视频图层 | `MediaVideoBackground`：不可见时换成缓存缩略图（`WatchFaceVideoThumbnailCache`），可见时 `bind(path, isFaceVisible, …)` 只暂停不卸 Surface | 引擎已带同款逻辑（`WatchFaceVideoLayerView` + 缩略图缓存），我们没额外动 |
| 时钟 ticker | 复用同一个 `Calendar` 实例，`ClockSnapshot` 只在秒变化时更新 | 我们用 `produceState` 每秒更新，量级相同；每分钟格式化的地方已缓存 |
| AOD/常亮 | `AodController`：空闲超时 → 降亮度、锁手势、把浮层先收起；熄屏后按配置有限次拉起（带 3s 兜底与 wakelock 释放） | **未实现**（见"下一步"） |
| 应用列表缓存 | `InstalledLaunchableAppCache` | **已对齐**：`AppDirectory`（列表 + 图标位图缓存，装包广播失效） |
| 小部件宿主 | `WidgetHostLifecycleController`：用"所有者计数"保证 Activity 换代时 `AppWidgetHost` 监听不被误停 | 我们的第三方小组件是自研 binder 协议，无此问题 |

## 二、Flue 的页面切换模型

`ui/navigation/ScreenState.kt` 是一个显式状态机：

```
Face / Apps / App / Stack / Notifications / Widgets / ControlCenter / Settings
```

注释写明：**每个状态切换都是 scale + blur + opacity 动画**——即所有页面都是叠在表盘上的"覆盖层"，
表盘始终在下面（缩小/虚化/变暗），而不是整屏替换。

`ui/navigation/GestureHost.kt` 负责手势：

- 拖拽跟手：浮层按手指进度实时展开，不等到阈值再整段动画；
- 松手吸附：`resolveOverlaySettleOpen(progress, velocity, …)`
  - 速度 ≥ 1.6 屏/秒 → 开
  - 速度 ≤ −1.6 屏/秒 → 关
  - 否则看进度是否 > 0.42
- 18px 轴向锁定后再判定横/竖，避免斜滑误触；
- 关闭态时"谁先占住方向谁赢"，避免浮层和列表抢手势。

## 三、本轮落地的改动

1. **控制中心不再卸载表盘**（`WatchFaceHomeScreen`）
   原来 `drawerOpen` 会把表盘宿主从组合里摘掉（黑底占位），关闭时整块 Watchmaker 表盘重建一次；
   现在保持挂载、只把 `isFaceVisible` 置 false 冻结。实测：抽屉打开 0fps，关闭后立刻回到 ~20fps，
   没有重建成本。

2. **控制中心跟手 + 速度吸附**（抄 Flue 的 GestureHost）
   - `drawerFraction` 状态由下拉手势直接驱动：手指拉多少，抽屉露多少（`translationY`）；
   - 松手用 `resolveOverlaySettleOpen` 同款规则：速度 ±1.6 优先，否则进度 0.42 分界；
   - 轴向锁定从 10px 提到 12dp，减少斜滑误判；
   - 关闭走同一条动画（`animate(drawerFraction → 0)`），不再有 `AnimatedVisibility` 的"整段滑出"。

3. **表盘冻结时机**保持上一轮：`faceVisible = active && lifecycle ≥ RESUMED`，
   覆盖小组件页/应用列表/熄屏；控制中心改用 `drawerOpen` 参与冻结。

## 四、下一步可以抄的

| 项 | 价值 | 复杂度 |
| --- | --- | --- |
| `AodController` 那套"空闲降亮度 + 锁手势" | 高（常亮省电最直接） | 中：需要亮度窗口覆写、空闲计时、与系统 AOD 协调 |
| `WatchFaceRenderGate` 封装 | 中（消除表盘加载时的黑屏闪烁） | 低 |
| 覆盖层 scale/blur/opacity 动效（Flue 的三件套） | 中（观感） | 中：圆屏上 blur 成本高，建议只做 scale+opacity |
| 组件级 `overlayTransitionActive` | 低（我们已是冻结而非渐变） | 低 |

## 五、验证记录（本机 Xiaomi Watch 5）

| 场景 | 结果 |
| --- | --- |
| 表盘前台 | ~19–27 fps（取决于表盘动画需求） |
| 小组件页 / 应用列表空闲 | 0 fps |
| 控制中心打开（本轮改动后） | 0 fps，且表盘**未卸载** |
| 关闭控制中心 | 立即回到 ~19.8 fps，无重建 |
| 短距离慢拉（110px，0.5s） | 回弹关闭（进度 0.42 边界、速度低） |
| 长距离快拉（390px，0.18s） | 吸附展开 |
