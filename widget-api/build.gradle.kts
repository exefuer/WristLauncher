// 第三方小组件协议库：只依赖 Android 框架（AndroidX 也不依赖），
// 其他应用把它作为 implementation 依赖即可实现并发布小组件。
//
// Maven 坐标：com.exefuer.wearlauncher:widget-api:1
// 本地验证：./gradlew :widget-api:publishToMavenLocal
//   → ~/.m2/repository/com/exefuer/wearlauncher/widget-api/1/
plugins {
    alias(libs.plugins.android.library)
    id("maven-publish")
}

// Maven 坐标（groupId:artifactId:version）
group = "com.exefuer.wearlauncher"
version = "1"

android {
    namespace = "com.exefuer.wearlauncher.widgetapi"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 29
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        // IWatchWidgetService.aidl
        aidl = true
    }

    publishing {
        // 只发布 release 变体，并附带 sources，方便第三方调试
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.exefuer.wearlauncher"
                artifactId = "widget-api"
                version = "1"
                pom {
                    name.set("腕启小组件协议库")
                    description.set("第三方应用接入腕启小组件页的协议：AIDL 接口、数据模型、Kotlin DSL 与提供方基类")
                }
            }
        }
    }
}
