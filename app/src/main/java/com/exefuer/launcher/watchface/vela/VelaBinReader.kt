package com.exefuer.launcher.watchface.vela

import android.graphics.Bitmap
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 小米 Vela（手环 8/9/10、手表 3/4/5 等）表盘 `.bin` 的**只读**解析。
 *
 * 格式来自社区工具 [Mi8WfBinTool](https://github.com/zhy8388608/Mi8WfBinTool) 的文档：
 * - 主头 0xA8 字节，magic `5A A5 34 12`；
 * - `0x1C` faceCount、`0x20` 全局预览图偏移、`0x28` 9 字节 id、`0x68` 60 字节名称（UTF-8）；
 * - 预览/图片块：`sign`(u8) + 保留 3 字节 + `w`(u16) + `h`(u16) + `len`(u32) + 像素数据；
 * - 像素可能是 raw（RGB888 / RGBA8888 / RGB565 / 调色板 / 灰度）或 RLE 压缩（magic `E0 21 A5 5A`）。
 *
 * 目前只做到「读出名称/ID/预览图」，用于在选择器里展示与作为静态表盘渲染。
 */
object VelaBinReader {

    private const val MAGIC = 0x1234A55A.toInt() // 字节序 5A A5 34 12
    private const val HEADER_SIZE = 0xA8

    data class Info(val id: String, val name: String, val faceCount: Int, val preview: Bitmap?)

    fun isVelaBin(file: File): Boolean {
        if (!file.isFile || file.length() < HEADER_SIZE) return false
        return runCatching {
            val head = ByteArray(4)
            file.inputStream().use { it.read(head) }
            u32(head, 0) == MAGIC
        }.getOrDefault(false)
    }

    fun read(file: File): Info? = runCatching {
        val data = file.readBytes()
        if (data.size < HEADER_SIZE || u32(data, 0) != MAGIC) return@runCatching null

        val id = ascii(data, 0x28, 9).trim()
        val name = utf8(data, 0x68, 60).trim()
        val faceCount = i16(data, 0x1C).coerceAtLeast(1)
        val previewOffset = i32(data, 0x20)
        val preview = if (previewOffset in 0 until data.size) decodeImageBlock(data, previewOffset) else null

        Info(
            id = id.ifBlank { name.ifBlank { file.nameWithoutExtension } },
            name = name.ifBlank { id.ifBlank { file.nameWithoutExtension } },
            faceCount = faceCount,
            preview = preview,
        )
    }.getOrNull()

    /**
     * 把表盘头里的各段（元素 / 单图 / 图组 / 动画 / JS / 控件属性）的
     * 数量与偏移整理成文本，用于确认结构、给后续元素渲染做依据。
     */
    fun dumpSections(file: File): String = runCatching {
        val data = file.readBytes()
        if (data.size < HEADER_SIZE) return@runCatching "too small"
        val faceCount = i16(data, 0x1C).coerceAtLeast(1)
        val sb = StringBuilder()
        sb.appendLine("size=${data.size} faceCount=$faceCount styleCount=${i16(data, 0x1E)}")
        // 命名表盘：每个表盘头 0x58 + 名字块 0x48
        val named = faceCount > 1 && 0xA8 + 0x58 + 0x48 + 0x58 <= data.size &&
            u8(data, 0xA8 + 0x58 + 0x48 + 3) == 0x80
        sb.appendLine("namedFaces=$named")
        for (i in 0 until minOf(faceCount, 3)) {
            val h = 0xA8 + i * 0x58 + (if (named) i * 0x48 else 0)
            if (h + 0x58 > data.size) break
            sb.append("face[$i] header=").append(Integer.toHexString(h))
            for ((label, off) in listOf(
                "elements" to 0x08, "images" to 0x18, "lists" to 0x20,
                "anim" to 0x28, "js" to 0x30, "prop7" to 0x40,
            )) {
                val count = i32(data, h + off)
                val ptr = i32(data, h + off + 4)
                sb.append(" | ").append(label).append("=").append(count)
                    .append("@").append(Integer.toHexString(ptr))
            }
            sb.appendLine()
        }
        sb.toString()
    }.getOrDefault("dump failed")

    // ---------------------------------------------------------------- 图片块

    internal fun decodeBlock(b: ByteArray, off: Int): Bitmap? = decodeImageBlock(b, off)

    private fun decodeImageBlock(b: ByteArray, off: Int): Bitmap? {
        if (off + 12 > b.size) return null
        val sign = u8(b, off)
        val w = i16(b, off + 4)
        val h = i16(b, off + 6)
        val len = i32(b, off + 8)
        if (w <= 0 || h <= 0 || len <= 0) return null
        val start = off + 12
        if (start >= b.size) return null

        return decodePixels(b, start, len.coerceAtMost(b.size - start), w, h, sign)
    }

    internal fun decodePixels(b: ByteArray, off: Int, len: Int, w: Int, h: Int, sign: Int): Bitmap? {
        var pixels: ByteArray
        var bpp: Int
        val rle = len >= 8 && u8(b, off) == 0xE0 && u8(b, off + 1) == 0x21 &&
            u8(b, off + 2) == 0xA5 && u8(b, off + 3) == 0x5A

        if (rle) {
            val info = i32(b, off + 4)
            bpp = info and 15
            val rawLen = info ushr 4
            val enc = b.copyOfRange(off + 8, off + len)
            pixels = if (sign == 0x10 || bpp == 1) decV20(enc, rawLen) else decV10(enc, rawLen, bpp)
        } else {
            pixels = b.copyOfRange(off, off + len)
            bpp = when {
                sign == 6 -> 3
                sign == 9 -> 1
                sign == 14 -> 1
                sign == 10 || sign == 0x10 -> 1
                else -> 4
            }
        }

        val out = IntArray(w * h)
        val total = w * h
        when {
            // 16 色调色板（前 64 字节是调色板，之后每字节两个像素）
            sign == 9 -> {
                if (pixels.size < 64) return null
                val pal = IntArray(16)
                for (i in 0 until 16) {
                    val q = i * 4
                    pal[i] = argb(pixels[q + 2].int255, pixels[q + 1].int255, pixels[q].int255, pixels[q + 3].int255)
                }
                var p = 64
                for (i in 0 until total) {
                    if (p >= pixels.size) break
                    val v = pixels[p].toInt() and 0xFF
                    out[i] = pal[(if (i % 2 == 0) v ushr 4 else v and 0xF)]
                    if (i % 2 == 1) p++
                }
            }
            // 256 色调色板
            sign == 10 || sign == 0x10 || bpp == 1 -> {
                if (pixels.size < 1024) return null
                val pal = IntArray(256)
                for (i in 0 until 256) {
                    val q = i * 4
                    pal[i] = argb(pixels[q + 2].int255, pixels[q + 1].int255, pixels[q].int255, pixels[q + 3].int255)
                }
                for (i in 0 until total) {
                    if (1024 + i >= pixels.size) break
                    out[i] = pal[pixels[1024 + i].toInt() and 0xFF]
                }
            }
            // 灰度
            sign == 14 -> {
                for (i in 0 until total) {
                    if (i >= pixels.size) break
                    val g = pixels[i].toInt() and 0xFF
                    out[i] = argb(g, g, g, 255)
                }
            }
            // RGB888
            sign == 6 -> {
                var p = 0
                for (i in 0 until total) {
                    if (p + 2 >= pixels.size) break
                    out[i] = argb(pixels[p + 2].int255, pixels[p + 1].int255, pixels[p].int255, 255)
                    p += 3
                }
            }
            // RGB565
            bpp == 2 -> {
                var p = 0
                for (i in 0 until total) {
                    if (p + 1 >= pixels.size) break
                    val v = ((pixels[p].toInt() and 0xFF) or ((pixels[p + 1].toInt() and 0xFF) shl 8))
                    val r = ((v shr 11) and 0x1F) * 255 / 31
                    val g = ((v shr 5) and 0x3F) * 255 / 63
                    val bl = (v and 0x1F) * 255 / 31
                    out[i] = argb(r, g, bl, 255)
                    p += 2
                }
            }
            // RGBA8888
            else -> {
                var p = 0
                for (i in 0 until total) {
                    if (p + 3 >= pixels.size) break
                    out[i] = argb(pixels[p + 2], pixels[p + 1], pixels[p], pixels[p + 3])
                    p += 4
                }
            }
        }

        return runCatching { Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888) }.getOrNull()
    }

    // ---------------------------------------------------------------- RLE

    private fun decV10(enc: ByteArray, len: Int, bpp: Int): ByteArray {
        val out = ByteArray(len)
        var ip = 0
        var op = 0
        while (ip < enc.size && op < out.size) {
            val c = enc[ip++].toInt() and 0xFF
            val n = c and 0x7F
            if (c and 0x80 == 0) {
                val px = ByteArray(bpp)
                for (k in 0 until bpp) px[k] = if (ip + k < enc.size) enc[ip + k] else 0
                ip += bpp
                for (j in 0 until n) {
                    if (op + bpp > out.size) break
                    System.arraycopy(px, 0, out, op, bpp)
                    op += bpp
                }
            } else {
                for (j in 0 until n) {
                    if (op + bpp > out.size || ip + bpp > enc.size) break
                    System.arraycopy(enc, ip, out, op, bpp)
                    ip += bpp
                    op += bpp
                }
            }
        }
        return out
    }

    private fun decV20(enc: ByteArray, len: Int): ByteArray {
        val out = ByteArray(len)
        var ip = 0
        var op = 0
        while (ip < enc.size && op < out.size) {
            val c = enc[ip++].toInt() and 0xFF
            val n = c and 0x7F
            if (c and 0x80 != 0) {
                for (j in 0 until n) {
                    if (op >= out.size || ip >= enc.size) break
                    out[op++] = enc[ip++]
                }
            } else {
                if (ip >= enc.size) break
                val v = enc[ip++]
                for (j in 0 until n) {
                    if (op >= out.size) break
                    out[op++] = v
                }
            }
        }
        return out
    }

    // ---------------------------------------------------------------- 小工具

    private val Byte.int255: Int get() = toInt() and 0xFF

    private fun argb(r: Byte, g: Byte, b: Byte, a: Byte): Int =
        ((a.toInt() and 0xFF) shl 24) or
            ((r.toInt() and 0xFF) shl 16) or
            ((g.toInt() and 0xFF) shl 8) or
            (b.toInt() and 0xFF)

    private fun argb(r: Int, g: Int, b: Int, a: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun u8(b: ByteArray, o: Int) = b[o].toInt() and 0xFF

    private fun i16(b: ByteArray, o: Int) =
        ByteBuffer.wrap(b, o, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt()

    private fun u32(b: ByteArray, o: Int) =
        ByteBuffer.wrap(b, o, 4).order(ByteOrder.LITTLE_ENDIAN).int

    private fun i32(b: ByteArray, o: Int) = u32(b, o)

    private fun ascii(b: ByteArray, o: Int, max: Int): String {
        val sb = StringBuilder()
        for (i in 0 until max) {
            if (o + i >= b.size) break
            val c = b[o + i].toInt() and 0xFF
            if (c == 0) break
            sb.append(c.toChar())
        }
        return sb.toString()
    }

    private fun utf8(b: ByteArray, o: Int, max: Int): String {
        var end = o
        while (end < b.size && end - o < max && b[end].toInt() != 0) end++
        return String(b, o, end - o, Charsets.UTF_8)
    }
}
