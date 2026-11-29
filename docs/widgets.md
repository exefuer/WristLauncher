# 腕启小组件（Widget）架构

表盘界面**右滑**（本机上等价于系统返回手势，详见第 2 节）进入「小组件」页：

- **一页一张卡**：`VerticalPager`，一次只翻一页，卡片形状固定（188×140dp、26dp 圆角）；
- **堆叠缩放**：`contentPadding` 上下各留 28dp，静止时前后卡片会露出来；
  按 `(currentPage - index) + currentPageOffsetFraction` 算距离，距离 0 → 1.0 倍/不透明，
  距离 1 → 0.84 倍/透明度 0.60；缩放中心朝当前页一侧（`transformOrigin` 0/1），像从后面抽出来；
  状态在 `graphicsLayer` 里读，滚动/翻页不触发重组；
- **长按页面进入编辑态**：卡片右上角出现 ×，翻页末尾多出一张「管理小组件」卡片；8 秒无操作（或翻页后 8 秒）自动收起；
- 点「管理小组件」卡片打开管理面板（开关 / 排序 / 恢复默认 / 重新扫描）；
- 组件**只来自第三方应用**（`com.exefuer.wearlauncher:widget-api` 协议），本应用不再内置任何小组件；
- **首次安装一个都不启用**：页面显示「还没有小组件」，点底部 + 或长按添加。

第三方接入（协议、SDK、示例、排错）见 [widget-extension.md](widget-extension.md)。

---

## 1. 用户可见行为

| 操作 | 结果 |
| --- | --- |
| 表盘上右滑 | 进入小组件页（从左侧滑入） |
| 小组件页上滑 / 下滑 | 下一张 / 上一张（一次一页，不会甩过头） |
| 转动表冠 | 翻页（40dp 一格） |
| 小组件页左滑（手指从右往左）/ 返回键 | 回到表盘（页面同时向左滑出） |
| 点「管理」 | 打开管理面板 |
| 点卡片内容 | 由各小组件自己定义（胶囊、行、跳转） |
| 表盘上按 Home | 在表盘 / 应用列表之间切换，不会进小组件页 |
| 首次安装 | 空页面（长按 → 编辑态 → 翻到「管理小组件」） |
| 新装一个组件应用 | 下次进入页面自动出现在末尾（可在管理里关掉） |

页面配色跟随当前表盘：背景是表盘主色压暗 78%，卡片底色用 `FacePalette.container`，
图标/选中态用 `FacePalette.accent`。

---

## 2. 手势规格

| 手势 | 处理 |
| --- | --- |
| 上滑 / 下滑 | `VerticalPager` 翻页，`PagerSnapDistance.atMost(1)` |
| 表冠 | 自写 `RotaryScrollableBehavior`：累计 40dp 翻一页（`animateScrollToPage`），**不震动**（官方 snapBehavior 带震动，故替换） |
| 左滑（手指从右往左） | 小组件页显式退出：横向位移超过 52dp 触发，页面向左滑出 |
| 右滑（手指向右） | 本机把横向滑动统一转成系统返回手势，应用侧收不到完整滑动流，由 `BackHandler` 承接，同样回表盘 |
| 返回键 | 面板打开时先关面板，否则回表盘 |

横滑由系统接管的证据：logcat 里能看到 `CoreBackPreview.startBackNavigation`，
应用只收到约 29px 就收到 CANCEL。

---

## 3. 目录结构

```
app/src/main/java/com/exefuer/launcher/widgets/
├── WidgetSpec.kt            # WatchWidget 描述（id/title/icon/chrome/body）
├── WidgetRegistry.kt        # 注册表：现在为空（内置组件已移除，只保留扩展点）
├── WidgetPreferences.kt     # 启用状态 + 顺序（第三方组件共用一套）
├── WidgetPage.kt            # 页面：VerticalPager、指示点、管理胶囊、空状态、卡片外壳
├── WidgetChrome.kt          # 卡片可变外观（背景 + 文字基色 + 遮罩）
├── WidgetManagerPanel.kt    # 管理面板：开关 / 上下移 / 恢复默认 / ⟳ 重扫
└── external/                # 第三方组件宿主
    ├── ExternalWidgetHost.kt    # 发现、绑定、取内容、发事件（含缓存）
    ├── ExternalWidgetBody.kt    # 内容块 → Compose，交互与错误态
    ├── ExternalWidgetSpec.kt    # 第三方描述 → WatchWidget 适配
    ├── WidgetArtworkLoader.kt   # 图标/背景描述符解析（color/gradient/res/raw）
    └── SvgRasterizer.kt         # SVG 子集栅格化
```

已删除：`cards/`（时间/电量/天气/计时器/快捷操作）与 `WidgetData.kt`（页面级时钟/电量/天气总线）
——没有内置组件后，页面不再需要秒级 ticker。

---

## 4. 分层与数据流

```
页面层   WidgetPage
         ├─ 发现：ExternalWidgetHost.discover()  → 组件描述
         ├─ 合并：WidgetRegistry.all（空） + 发现结果
         ├─ 偏好：WidgetPreferences.enabledIds(known)
         └─ WidgetPager（VerticalPager + 指示点）
组件层   WatchWidget.body → ExternalWidgetBody（绑定/刷新/交互/错误隔离）
持久化   SharedPreferences(widget_prefs)：enabled_ids / known_ids
```

进入页面时：

```
右滑 → BackHandler(表盘) → onOpenWidgets()
  └─ LauncherRoot: screen = WIDGETS
       └─ AnimatedVisibility 从左侧滑入 WidgetPage
            ├─ discover()（IO，3s 超时/提供方）
            ├─ enabledIds(known)
            └─ WidgetPager 渲染当前页 + 指示点
```

卡片内容由第三方进程提供：先读内存缓存（32 条），再按提供方声明的
`refreshSeconds`（15–600s）轮询；离开页面即停止绑定。

---

## 5. 卡片形状与内容预算

卡片**固定尺寸**，不随内容变化：

| 项 | 值 |
| --- | --- |
| 卡片 | 188 × 140dp，26dp 圆角，1dp 描边 |
| 内边距 | 左右 14dp、上下 9dp |
| 标题栏 | 12dp 图标 + 10sp 标题 + 3dp 间距 |
| 内容区 | 约 **100dp** 高（超出会被裁切，不会滚动） |

内容块高度参考（间距 2dp）：

| 块 | 高度 |
| --- | --- |
| `stat` | 26dp（有 `label` 时 +11dp） |
| `text` | 13dp |
| `progress` | 5dp（有 `label` 时 +10dp） |
| `chips` | 20dp |
| `rows` | 每行 22dp |
| `divider` | 1dp |

常见组合：`stat(有 label) + text + row` ≈ 84dp；`stat + progress + chips` ≈ 66dp；
`stat + divider + 2 行` ≈ 91dp。超过 100dp 的内容会被裁切，提供方应在自己侧收敛
（详见 [widget-extension.md](widget-extension.md) 的「内容预算」）。

---

## 6. 持久化

SharedPreferences `widget_prefs`：

| key | 含义 |
| --- | --- |
| `enabled_ids` | 当前启用的小组件 id，逗号分隔，**顺序即翻页顺序** |
| `known_ids` | 上次保存时"已知"的全部 id（发现结果），用于识别新出现的组件 |

规则：

1. **首次安装**（没有存储，或只落过一次空的 known）→ 启用列表为空，把当前 known 落盘；
2. 之后发现到 `known_ids` 里没有的 id（新装应用的组件）→ 追加到末尾；
3. 用户主动关掉的组件在 `known_ids` 里，不会被规则 2 重新加回来；
4. 已卸载/不再提供的 id 自动过滤。

---

## 7. 管理面板

- **独立一屏**（不是浮层）：`WidgetManagerScreen` 用 Wear 官方 `AppScaffold`（顶部 TimeText）+ `ScalingLazyColumn`；
  「开关」段用 `SwitchButton`，「顺序」段用 `CompactButton` 上下移，底部 `Button`（完成）/ `TextButton`（恢复默认）；
- 「恢复默认」= 全部启用（按当前已知顺序）；
- 右上角 ⟳ = 重新扫描提供方；
- 「完成」关闭面板；返回键先关面板。

面板尺寸约束：宽度内缩 48dp、`heightIn(max = 196dp)`、行列表可滚动，
保证在 240dp 圆屏里不被裁角。

---

## 8. 性能约定

1. **非表盘界面停帧**：`WatchFaceHomeScreen` 的 `faceVisible = active && lifecycle ≥ RESUMED`
   会让 Watchmaker 渲染器 `cancelTicks()`；实测表盘 19–27fps → 小组件页/应用列表/熄屏 0fps；
2. **控制中心不卸载表盘**：只冻结，关闭立即恢复，不重建；
3. **翻页只组合相邻页**：`VerticalPager` 默认只保留少量页面；
4. **第三方内容有缓存**：`ExternalWidgetCache` 32 条，重进页面先显示旧内容；
5. **图标/背景有缓存**：`WidgetArtworkLoader` LRU 32 条，按「包名 + 描述符」键；
6. **无内置 ticker**：删掉 `WidgetData` 后，页面不再有秒级状态更新。

---

## 9. 已知限制

1. 横向滑动由系统接管（见第 2 节），跟手横滑无法实现；
2. 卡片形状固定，内容超 100dp 会被裁切，不支持卡片内滚动；
3. 第三方组件只能填白名单内容块（不支持自绘）；
4. 无内置组件；页面完全依赖外部应用接入；
5. 分享/截图类工具读到的卡片内容由第三方提供，宿主只做渲染。

---

## 10. 验证清单（本机实测）

设备：Xiaomi Watch 5（480×480 / density 320），包名 `com.exefuer.wearlauncher`。

| 场景 | 操作 | 结果 |
| --- | --- | --- |
| 首次安装 | 清空 `widget_prefs` 后进页面 | 空状态「还没有小组件」，`enabled_ids` 为空 |
| 管理面板 | 长按 → 翻到「管理小组件」→ 点它 | 列出 6 个已发现组件 |
| 启用一个 | 打开「喝水」→ 完成 | 页面出现固定尺寸卡片 |
| 多页 | 再开 3 个 | 一次只翻一页（`PagerSnapDistance.atMost(1)`） |
| 翻页 | 上滑一次 | 切到第 2 张；拖动过程中两张卡都按距离缩小、变淡 |
| 固定形状 | 对比不同组件 | 卡片尺寸一致（内容少也不缩） |
| × 只在编辑态 | 进入页面 | 卡片右上角没有 × |
| 长按出现 × | 长按 1s | 右上角出现 ×，5 秒后自动收起 |
| × 移除 | 编辑态点 × | 该页消失、自动落到相邻页 |
| 表冠 | 转动 | 官方 snapBehavior：吸附翻页 + 震动 |
| 左滑退出 | 手指从右往左 300px | 回表盘，页面向左滑出 |
| 返回 | 返回键 | 回表盘 |
| 降帧 | 表盘/小组件页帧计数 | 19fps → 0fps |

---

## 11. 故障排查

| 现象 | 排查 |
| --- | --- |
| 页面一直是空状态 | 没装任何组件应用，或组件应用未声明 `WIDGET_PROVIDER`；点「管理 → ⟳」重扫 |
| 组件出现在管理面板但页面没有 | 没打开开关（首次安装默认全关） |
| 卡片底部被裁 | 提供方内容超过 100dp；让其精简内容块 |
| 翻页一次跳多张 | 确认 `PagerSnapDistance.atMost(1)` 还在 |
| 首张卡被裁角 | 卡片固定 188×140、起点 50dp；改尺寸要同步圆屏安全区 |
| 滑不动 / 退不出去 | 左滑需要横向 >52dp；右滑走系统返回，由 `BackHandler` 承接；确认页面没被面板覆盖 |
| 组件内容不刷新 | 看 logcat `ExternalWidgetHost`；提供方 `refreshSeconds` 是否合理 |
