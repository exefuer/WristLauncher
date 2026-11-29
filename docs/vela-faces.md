# 小米 Vela 表盘（`.bin`）适配

Vela 是小米手环 8/9/10、Watch S3/S4/S5 等设备用的系统，表盘是打包好的 **`.bin`** 文件。
社区工具 [Mi8WfBinTool](https://github.com/zhy8388608/Mi8WfBinTool) 的文档把容器结构写得很清楚，腕启按这份说明实现了**只读解析**。

## 容器结构（已实现的部分）

| 位置 | 字段 |
| --- | --- |
| `0x00` | magic `5A A5 34 12` |
| `0x1C` | `faceCount`（子表盘数） |
| `0x20` | 全局预览图偏移 |
| `0x28` | 9 字节 ASCII 表盘 ID |
| `0x68` | 60 字节 UTF-8 表盘名称 |

预览/图片块：`sign`(u8) + 保留 3 字节 + `width`(u16) + `height`(u16) + `len`(u32) + 像素数据，像素可能是：

- raw：RGB888（sign 6）、RGBA8888、RGB565、16/256 色调色板、灰度；
- RLE 压缩（magic `E0 21 A5 5A`，v1.0 / v2.0）。

实现文件：

| 文件 | 作用 |
| --- | --- |
| `app/.../watchface/vela/VelaBinReader.kt` | 校验 magic、读 ID/名称、解码预览图块（含 RLE） |
| `app/.../watchface/vela/VelaFaceStore.kt` | 导入（复制 bin + 导出 `preview.png`）、扫描、删除；`VelaWatchFaceHost` 静态渲染 |

## 使用

1. 表盘页长按 →「更多」→「导入表盘」；
2. 文件选择器现在同时列出 `.watch`（Watchmaker）和 `.bin`（Vela）；
3. 选 `.bin` 后：腕启把它复制到 `files/vela_faces/<名称>/face.bin`，并把预览图导出成 `preview.png`；
4. 选择器里出现该表盘，选中后**按预览图静态渲染**（铺满圆屏）。

## 元素渲染（进行中）

已能解析并绘制：

- **图片层**（`rt=2`）：`ref` 指向单图，坐标基于 432×514 设计稿，按屏宽等比缩放 —— 背景立绘已正确铺满；
- **数字控件**（`rt=7`，`widge_dignum`）：按 `showCount` 拆位、用图组里的 0-9 逐位贴图；
- **图组控件**（`widge_imagelist`）：按值取 `imageIndexList` 里的图。

`dataSrc` 映射（用这块崩铁表盘的预览图 + wfDef 对照反推）：

| dataSrc | 含义 |
| --- | --- |
| `11/08` | 时 |
| `11/10` | 分 |
| `11/18` | 秒 |
| `12/10` | 月 |
| `12/18` | 日 |
| `12/20` | 星期（图组） |
| `41/**` | 电量 |

已修：`spacing` 按有符号字节解释、`widge_imagelist` 无 `imageIndexList` 时按值直接取图、数字逐位按自身图宽推进、按设计稿等比居中缩放。

还差：EdgeUI 这类多风格表盘只渲染 face[0]（预览图对应的是另一种风格，所以三组数字看起来错位）、`widge_pointer` 指针、AOD。

实测两块表盘：

- `EdgeUI-崩铁.bin`：背景 + 时/分/秒 + 电量数字已出（见下方截图）；
- `S4太空人.bin`：完整还原（背景、宇航员、温度、时间、STEP/心率面板、外圈刻度），见 `images/vela-s4-face.png`。

## 现状

- ✅ 容器识别、名称/ID、预览图解码（raw + RLE v1.0/v2.0）、导入/删除、选择器展示；
- ⚠️ **渲染目前是静态预览图**：真正的逐层渲染（图片层按坐标、文字层按 `@时间`/`@日期` 标签、指针旋转、AOD 样式）需要继续移植 Mi8WfBinTool 的 `readFace`（元素解析）+ 每帧绘制；
- ⏳ Vela bin 里的 `wfDef` 元素结构尚未移植，`faceCount > 1` 的样式切换也还没做；
- 🧪 **尚未在真机/模拟器上验证**（开发时设备掉线，且手上没有真实 `.bin` 样本）。第一次实测时如果预览为空，先看 logcat 里 `VelaBinReader` 的解码分支。

## 下一步（需要样本）

把任意一块真实 Vela 表盘 `.bin` 放到手表 `/sdcard/Download/`，导入后：

1. 如果能出预览图 → 说明容器/预览解码正确，接着移植元素渲染；
2. 如果预览空白 → 需要该 bin 的 `sign` 与像素格式（可在 logcat 里加打印），据此补分支。
