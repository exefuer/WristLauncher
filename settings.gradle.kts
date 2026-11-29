pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "腕启"
include(":app")
// 第三方小组件接入用的协议库：其他应用依赖它实现并发布自己的小组件
include(":widget-api")
// 演示第三方接入的示例应用（独立 APK，装到手表上就能在腕启的小组件页里看到）
include(":sample-widget")
// Lunch 表盘示例（第三方 APK 形式）：装到手表上，腕启的表盘选择器里就能看到
include(":sample-lunch-face")
