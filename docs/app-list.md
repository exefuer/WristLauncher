# 应用列表：三种视图

两种切法：

1. **列表末尾的胶囊按钮**：滚到列表底部，点「图标」/「列表」直接互切（`AppViewPreferences.switchListGrid`）；
2. 设置 → 「应用列表样式」点一下循环：**蜂窝 → 图标 → 列表**（`AppViewPreferences.toggle`）。

> 边缘按钮（`EdgeButton`）用**浅色**：白 92% 底 + 黑 85% 文字，在深色列表和纯黑蜂窝上都清晰；
> 列表底部原来的 `Top` 边缘按钮（回到顶部）已移除：那个位置现在由切换胶囊承担，
> 点胶囊切换视图后，新视图本身就从顶部开始，等于「回顶 + 换视图」一步完成。

两种都写入 `app_view_prefs`，回到前台会重新读取，不用重启。

| 视图 | label | 说明 |
| --- | --- | --- |
| `HONEYCOMB` | 蜂窝 | 经典蜂窝：圆形图标 + 名称，同心六边形排布，靠 Canvas 绘制，鱼眼缩放/淡出，表冠整体缩放 |
| `ICON_GRID` | 图标 | **纯图标蜂窝**：只有图标没有文字，一行 3 个、一行 4 个交替，靠近屏幕边缘自动缩小 |
| `LIST` | 列表 | 线性列表：图标 + 名称 + 分组，长按可拖动排序 |

## 纯图标蜂窝（`ICON_GRID`）

实现：`hex/IconGridAppList.kt`

- **只画图标**：圆形裁切，图标位图来自 `AppDirectory` 缓存（`HEX_ICON_PX = 96`，圆形栅格化），缺的异步补，不阻塞首帧；
- **3 / 4 交替**：`ROW_SIZES = [3, 4]` 按顺序切行，最后一行可能不足；
- **几何**（移植自 Flue `generateHoneycombRows`）：
  - 一行 3 个、一行 4 个交替（`narrowCols = 3`，宽行 = 4）；
  - 图标中心间距 = `cellSize` = 图标直径 × 1.02，行高 = `cellSize × √3 / 2`（0.866），
    所以 4 个一行正好错位嵌进 3 个一行的缝里；
  - 整张网格 Y 中心归零，绝对定位（`Modifier.offset`），滚动由 `verticalScroll` 驱动；
- **鱼眼**（Flue `fisheyeScale` / `fisheyeMinScale`）：`scale = 1 - (1 - minScale) × (dist / maxDist)`，
  `minScale = fisheyeMinScale(FISHEYE_STRENGTH)`（强度 100 → 0.58），
  `maxDist = 屏幕半径 × (4 × 0.42)`；`alpha = scale.coerceIn(0.24, 1)`；
- **边缘横向压缩**（Flue `edgeSpacingCompressionHorizontalOffset`）：越靠上下，整行越往中线收
  （压缩比例 `0.18 × strength × smoothstep(edgeProgress)`，最大 32%），避免 4 个一行被圆屏切掉；
- **参数**：`IconGridAppList.kt` 顶部三个常量——
  `ICON_SIZE = 44.dp`（所有图标同一尺寸）、`NARROW_COLS = 3`、`FISHEYE_STRENGTH = 100`（设 0 即关闭缩放，全部等大）；
- **滚动/表冠**：`verticalScroll` + `RotaryScrollableDefaults.behavior`；
- **上下渐隐**：40dp 渐变遮住滚出圆边的图标；
- **滚动**：上下滑 / 表冠（`ScalingLazyColumn` 原生）；`verticalArrangement.spacedBy(2.dp)` 让上下行略微叠压，接近蜂窝的错位感；
- **点击**：`launchApp`（`AppScreen.kt` 里的 `internal` 函数，和列表视图共用同一套启动/失败提示）；
- **返回**：由 `AppScreen` 的 `BackHandler` 承接，回到表盘；
- **进出动画**：和蜂窝一致（`scaleIn` / `scaleOut`），列表视图仍用上滑。

## 配色

图标本身是应用原始图标；背景用纯黑（和 `AppScaffold` 一致），避免表盘透过来影响辨识度。

## 表冠焦点恢复

从应用列表启动第三方应用、再返回时，窗口焦点由系统重新分配，Compose 不一定把焦点还给滚动容器 → 表冠"有概率没反应"。

`FocusOnResume.kt` 提供 `rememberResumeTick()`：每次 `ON_RESUME` 自增，把「吃表冠」的节点包在 `key(resumeTick) { … }` 里重建，
`requestFocusOnHierarchyActive()` 随之重新执行。已覆盖：

- 经典蜂窝 / 纯图标蜂窝的滚动手势层；
- 线性列表的 `ScreenScaffold`；
- 小组件页的 `VerticalPager`；
- 表盘的旋钮层（单独一层透明 Box，不动 AndroidView 表盘宿主）。

滚动位置由 `remember` 状态持有，重建不会丢失位置。

## 表冠方向

表盘上转动表冠：

- **顺时针**（正向 delta）→ 应用列表；
- **逆时针**（负向 delta）→ 控制中心。

累计 40dp 触发一次，触发后计数清零（见 `WatchFaceHomeScreen` 的 `drawerRotary`）。
如果真机方向相反，把 `val clockwise = accumulated > 0f` 改成 `< 0f` 即可。

其它界面的表冠方向：

- **应用列表**（线性列表 / 纯图标蜂窝，不含旧蜂窝）：正常滚动；**已经在顶部**时继续**逆时针** → 回表盘；
- **控制中心**：**顺时针** → 收起、回表盘；
- 旧蜂窝（经典鱼眼蜂窝）：保持原样，不参与方向语义。

## 应用抽屉（HyperWear）

设备上装了 `com.hyperwear.launcher` 时，样式列表里会多出一项 **「应用抽屉」**（`AppListViewStyle.HYPERWEAR`）：

- 打开应用列表 = 拉起 HyperWear 的 `android.intent.action.ALL_APPS`（它的 MainActivity，即应用抽屉）；
- 从 HyperWear 返回后（本页重新 RESUMED）自动并回表盘，不用手动退出；
- 卸载 HyperWear 后：`load()` 会把存着的 HYPERWEAR 自动回落成「蜂窝」，切换列表里也不再出现该项。

检测与 Intent 构造在 `AppViewPreferences.isHyperwearAvailable()` / `resolveHyperwearDrawer()`。
