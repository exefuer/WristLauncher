package com.exefuer.launcher.watchface.vela

import android.graphics.Bitmap
import java.io.File

/** Vela 表盘的一个元素。 */
data class VelaElement(
    val index: Int,
    val type: Int,          // 2=图片, 7=控件, 8=可编辑
    val x: Int,
    val y: Int,
    val imageRef: Int,      // type=2：单图索引
    val widgetRef: Int,     // type=7：控件索引
    val src: Int,           // 第二个 dataSrc 字节：0x11 时间 / 0x12 日期 / 0x41 电量
    val sub: Int,           // 第一个 dataSrc 字节：时间 08=时 10=分 18=秒；日期 10=月 18=日 20=星期
    val showCount: Int = 1,
    val spacing: Int = 0,
    val showZero: Boolean = true,
    val align: Int = 0,
    val widgetKind: Int = 0, // 7 号元素的控件类型（0x10 数字 / 0x20 图组 / 0x30 指针）
    val listRef: Int = 0,   // 指向图组
    val imageIndexList: List<Int> = emptyList(),
    // 指针控件（widgetKind = 0x30）
    val maxValue: Int = 0,
    val allAngle: Int = 0,     // 总角度，单位 1/100 度（3600 = 360°）
    val pivotX: Int = 0,
    val pivotY: Int = 0,
)

data class VelaImage(val index: Int, val bitmap: Bitmap?)
data class VelaImageList(val index: Int, val images: List<Bitmap?>)

data class VelaFaceDef(
    val elements: List<VelaElement>,
    val images: List<VelaImage>,
    val imageLists: List<VelaImageList>,
    val designWidth: Int,
    val designHeight: Int,
)

/**
 * Vela `.bin` 的元素/图片/图组读取。
 *
 * 结构（与社区工具 Mi8WfBinTool 一致）：
 * - 每个段是一组 16 字节的 def：`idx(i16) + type(u8) + off(i32@8) + len(i32@12)`；
 * - 元素 def 指向的记录：`ref(i24) + rt(u8) + x(i16) + y(i16)`；
 * - 控件（rt=7）记录：`dataSrc(3 字节) + 类型(u8 p+3 高 4 位)`。
 */
object VelaDefReader {

    fun readFace(file: File, faceIndex: Int = 0): VelaFaceDef? = runCatching {
        val d = file.readBytes()
        if (d.size < 0xA8) return@runCatching null
        val faceCount = i16(d, 0x1C).coerceAtLeast(1)
        val named = faceCount > 1 && 0xA8 + 0x58 + 0x48 + 4 <= d.size &&
            (d[0xA8 + 0x58 + 0x48 + 3].toInt() and 0xFF) == 0x80
        val h = 0xA8 + faceIndex * 0x58 + (if (named) faceIndex * 0x48 else 0)
        if (h + 0x58 > d.size) return@runCatching null

        val elementDefs = defs(d, i32(d, h + 0x0C), i32(d, h + 0x08))
        val imageDefs = defs(d, i32(d, h + 0x1C), i32(d, h + 0x18))
        val listDefs = defs(d, i32(d, h + 0x24), i32(d, h + 0x20))
        val widgetDefs = defs(d, i32(d, h + 0x44), i32(d, h + 0x40)).associateBy { it.idx }

        val images = imageDefs.map { VelaImage(it.idx, VelaBinReader.decodeBlock(d, it.off)) }
        val lists = listDefs.map { def -> VelaImageList(def.idx, readImageList(d, def.off)) }

        val elements = elementDefs.map { def ->
            val p = def.off
            val ref = i24(d, p)
            val rt = d[p + 3].toInt() and 0xFF
            val x = i16(d, p + 4)
            val y = i16(d, p + 6)
            var showCount = 1
            var spacing = 0
            var showZero = true
            var align = 0
            var listRef = 0
            var widgetKind = 0
            var maxValue = 0
            var allAngle = 0
            var pivotX = 0
            var pivotY = 0
            var imageIndexList = emptyList<Int>()
            var src = d[p + 1].toInt() and 0xFF
            var sub = d[p].toInt() and 0xFF
            if (rt == 7) {
                val wd = widgetDefs[ref]
                if (wd != null && wd.off + 20 < d.size) {
                    val q = wd.off
                    src = d[q + 1].toInt() and 0xFF
                    sub = d[q].toInt() and 0xFF
                    val wt = (d[q + 3].toInt() and 0xFF) and 0xF0
                    widgetKind = wt
                    when (wt) {
                        0x10 -> {
                            showCount = d[q + 2].toInt() and 0xFF
                            showZero = ((d[q + 3].toInt() ushr 2) and 1) == 1
                            align = d[q + 3].toInt() and 3
                            spacing = d[q + 13].toByte().toInt()
                            if ((d[q + 11].toInt() and 0xFF) == 3) listRef = i24(d, q + 8)
                        }
                        0x30 -> {
                            // 指针：单图 + 旋转中心 + 总角度
                            if ((d[q + 11].toInt() and 0xFF) == 2) listRef = i24(d, q + 8)
                            maxValue = d[q + 17].toInt() and 0xFF
                            pivotX = i16(d, q + 20)
                            pivotY = i16(d, q + 22)
                            allAngle = i16(d, q + 26)
                        }
                        0x20 -> {
                            if ((d[q + 11].toInt() and 0xFF) == 3) listRef = i24(d, q + 8)
                            val idx = ArrayList<Int>()
                            var r = q + 16
                            while (r + 1 < q + wd.len) {
                                idx.add(i16(d, r))
                                r += 4
                            }
                            imageIndexList = idx
                        }
                    }
                }
            }
            VelaElement(
                index = def.idx,
                type = rt,
                x = x,
                y = y,
                imageRef = ref,
                widgetRef = if (rt == 7) ref else 0,
                src = src,
                sub = sub,
                showCount = showCount,
                spacing = spacing,
                showZero = showZero,
                align = align,
                widgetKind = widgetKind,
                listRef = listRef,
                imageIndexList = imageIndexList,
                maxValue = maxValue,
                allAngle = allAngle,
                pivotX = pivotX,
                pivotY = pivotY,
            )
        }

        val designWidth = images.mapNotNull { it.bitmap?.width }.maxOrNull() ?: 432
        val designHeight = images.mapNotNull { it.bitmap?.height }.maxOrNull() ?: 514
        VelaFaceDef(elements, images, lists, designWidth, designHeight)
    }.getOrNull()

    fun describe(file: File, faceIndex: Int = 0): String = runCatching {
        val face = readFace(file, faceIndex) ?: return@runCatching "no face"
        val sb = StringBuilder(
            "face[$faceIndex] elements=${face.elements.size} images=${face.images.size} lists=${face.imageLists.size}\n",
        )
        face.elements.forEach { e ->
            sb.append("  idx=%d rt=%d at(%d,%d)".format(e.index, e.type, e.x, e.y))
            if (e.type == 7) {
                sb.append(" kind=%02X src=%02X%02X count=%d spacing=%d list=%d idx=%d".format(
                    e.widgetKind, e.sub, e.src, e.showCount, e.spacing, e.listRef,
                    e.imageIndexList.size,
                ))
            }
            sb.appendLine()
        }
        sb.toString()
    }.getOrDefault("describe failed")

    private fun readImageList(d: ByteArray, off: Int): List<Bitmap?> {
        if (off <= 0 || off + 12 > d.size) return emptyList()
        val sign = d[off].toInt() and 0xFF
        val count = d[off + 1].toInt() and 0xFF
        val w = i16(d, off + 4)
        val h = i16(d, off + 6)
        val compressed = (d[off + 2].toInt() and 0xFF) == 4 || (d[off + 2].toInt() and 0xFF) == 8
        val total = i32(d, off + 8)
        var data = off + 12 + (if (compressed) count * 4 else 0)
        val out = ArrayList<Bitmap?>(count)
        for (i in 0 until count) {
            val len = if (compressed) i32(d, off + 12 + i * 4) else total / maxOf(1, count)
            out.add(VelaBinReader.decodePixels(d, data, len, w, h, sign))
            data += len
        }
        return out
    }

    private data class Def(val idx: Int, val type: Int, val off: Int, val len: Int)

    private fun defs(b: ByteArray, off: Int, count: Int): List<Def> {
        if (off <= 0 || count <= 0) return emptyList()
        val out = ArrayList<Def>(count)
        for (i in 0 until count) {
            val p = off + i * 16
            if (p + 16 > b.size) break
            out.add(Def(i16(b, p), b[p + 3].toInt() and 0xFF, i32(b, p + 8), i32(b, p + 12)))
        }
        return out
    }

    private fun i16(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun i24(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or ((b[o + 2].toInt() and 0xFF) shl 16)

    private fun i32(b: ByteArray, o: Int) =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
}
