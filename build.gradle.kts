// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    // 小组件协议库 / 示例应用用到的 library 插件，必须在根项目声明版本
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
}