package com.exefuer.launcher.watchface.vela

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.asImageBitmap
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.WatchFaceType
import java.io.File

/**
 * 小米 Vela 表盘（`.bin`）的导入与展示。
 *
 * 第一阶段只做到「解析容器 + 取出预览图」：导入时把 bin 复制进 `files/vela_faces/<id>/`，
 * 并把预览图存成 `preview.png`；表盘页先按**静态图**渲染（预览图铺满圆屏）。
 * 真正按 wfDef 的图层（图片/文字/指针）实时渲染还需要移植 Mi8WfBinTool 的元素解析，见
 * `docs/vela-faces.md`。
 */
object VelaFaceStore {

    private const val DIR = "vela_faces"

    fun dir(context: Context): File = File(context.filesDir, DIR).apply { mkdirs() }

    /**
     * 免存储权限的投放目录：`/sdcard/Android/data/<包名>/files/vela/`。
     * 用户把 `.bin` 丢进来，下次扫表盘时自动导入（不需要 READ_EXTERNAL_STORAGE）。
     */
    fun inbox(context: Context): File? =
        context.getExternalFilesDir("vela")?.apply { mkdirs() }

    /** 把投放目录里的 .bin 全部导入（已导入过的按同名目录跳过）。 */
    private fun importInbox(context: Context) {
        val box = inbox(context) ?: return
        val bins = box.listFiles { f -> f.isFile && f.name.endsWith(".bin", ignoreCase = true) } ?: return
        for (bin in bins) {
            val target = File(dir(context), bin.nameWithoutExtension.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
            if (File(target, "face.bin").exists()) continue
            runCatching { import(context, bin) }
        }
    }

    /** 扫描已导入的 Vela 表盘。 */
    fun scan(context: Context): List<WatchFaceDescriptor> {
        importInbox(context)
        val root = dir(context)
        val faces = root.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        return faces.mapNotNull { faceDir ->
            val bin = File(faceDir, "face.bin")
            if (!bin.exists()) return@mapNotNull null
            val preview = File(faceDir, "preview.png")
            WatchFaceDescriptor(
                id = "vela:${faceDir.name}",
                type = WatchFaceType.VELA,
                displayName = faceDir.name,
                summary = "Vela 表盘（静态预览）",
                previewFilePath = preview.takeIf { it.exists() }?.absolutePath,
                sourceDirPath = bin.absolutePath,
            )
        }
    }

    /** 导入一个 `.bin`；返回导入后的描述符。 */
    fun import(context: Context, file: File): WatchFaceDescriptor? {
        if (!VelaBinReader.isVelaBin(file)) return null
        val info = VelaBinReader.read(file) ?: return null

        // 显示名：bin 里的名字如果是「我的表盘」这类通用占位，就用文件名（用户看到的名字）
        val genericNames = setOf("我的表盘", "表盘", "watchface", "WatchFace", "watch face", "未命名")
        val rawName = info.name.trim()
        val displayName = if (rawName.isBlank() || rawName in genericNames) {
            file.nameWithoutExtension
        } else {
            rawName
        }
        val safeName = displayName.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { info.id }
        val target = File(dir(context), safeName).apply { mkdirs() }
        file.copyTo(File(target, "face.bin"), overwrite = true)
        // 结构快照：给后续元素渲染核对用
        runCatching {
            File(target, "sections.txt").writeText(VelaBinReader.dumpSections(file))
            File(target, "elements.txt").writeText(VelaDefReader.describe(file))
        }
        info.preview?.let { bitmap ->
            runCatching {
                java.io.FileOutputStream(File(target, "preview.png")).use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }

        return WatchFaceDescriptor(
            id = "vela:$safeName",
            type = WatchFaceType.VELA,
            displayName = info.name,
            summary = "Vela 表盘（静态预览）",
            previewFilePath = File(target, "preview.png").takeIf { it.exists() }?.absolutePath,
            sourceDirPath = File(target, "face.bin").absolutePath,
        )
    }

    fun delete(context: Context, descriptor: WatchFaceDescriptor): Boolean {
        val name = descriptor.id.removePrefix("vela:")
        if (name.isBlank()) return false
        val target = File(dir(context), name)
        return runCatching { target.deleteRecursively() }.getOrDefault(false)
    }

    fun previewOf(descriptor: WatchFaceDescriptor): Bitmap? {
        val path = descriptor.previewFilePath ?: return null
        return runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
    }
}

/**
 * 静态渲染：把预览图铺满圆屏（`ContentScale.Crop`），黑底兜底。
 * 等元素解析移植完成后，这里会换成按 wfDef 逐层绘制的实现。
 */
@Composable
fun VelaWatchFaceHost(
    descriptor: WatchFaceDescriptor,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap = remember(descriptor.id) { VelaFaceStore.previewOf(descriptor) }
    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = descriptor.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
