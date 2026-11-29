package com.exefuer.launcher.store

import android.content.Context
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.standard.WatchmakerWatchFaceStorage
import com.flue.launcher.watchface.store.WatchStoreRepository
import java.io.File

/**
 * 表盘商店的进程级入口：共享一个 [WatchStoreRepository]（其中含预览图内存/磁盘缓存），
 * 以及「下载完成后安装成普通 .watch 表盘」的那一步。
 */
object WatchStore {

    @Volatile
    private var repository: WatchStoreRepository? = null

    fun repository(context: Context): WatchStoreRepository {
        repository?.let { return it }
        return synchronized(this) {
            repository ?: WatchStoreRepository(context.applicationContext).also { repository = it }
        }
    }

    /** 把商店下载下来的 `.watch` 装进 `files/watchmaker_faces/`，返回安装后的表盘。 */
    fun install(context: Context, archive: File): WatchFaceDescriptor =
        WatchmakerWatchFaceStorage.importArchiveFile(context, archive)
}
