package com.exefuer.launcher

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * 每次回到前台（ON_RESUME）自增的计数器。
 *
 * 用法：把「吃表冠」的节点包在 `key(resumeTick) { ... }` 里。
 * 这样每次从外部应用返回时，那层节点会被重新创建一次，`requestFocusOnHierarchyActive()`
 * 随之重新执行 —— 表冠不会再出现「有概率没反应」。
 *
 * 背景：`requestFocusOnHierarchyActive()` 只在节点进入组合时申请一次焦点。从应用列表
 * 启动第三方应用再返回时，窗口焦点由系统重新分配，Compose 不保证把焦点还给那个容器，
 * 于是表冠事件没有接收者。滚动状态（remember 在外层）不会因此丢失。
 */
@Composable
internal fun rememberResumeTick(): Int {
    val lifecycleOwner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) tick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return tick
}
