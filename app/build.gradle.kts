plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    id("cc.star0.wear.lib.cnwearoverlay") version "1.2.2"
}

android {
    signingConfigs {
        getByName("debug") {
            storeFile =
                file("C:\\ProgramData\\Microsoft\\Windows\\Start Menu\\Programs\\Android Studio\\exefuer")
            storePassword = "exefuer"
            keyPassword = "exefuer"
            keyAlias = "key0"
        }
    }
    namespace = "com.exefuer.launcher"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // 注意：不要再改回 com.exefuer.launcher。
        // 小米手表的显示卸载（MCU 离线显示）会把「曾经当过默认桌面、且非预装」的包名固化成
        // 「hybrid app 待重装」记录，之后只要该包在息屏时处于前台，MCU 就发
        // ReInstallSysAppActivity 并主动点亮屏幕（日志：MIWEAR_HYBRID_APP_DATA=<包名>）。
        // 这条记录存在 MCU 侧，重启/换默认桌面/去掉 Wear 标记都清不掉，只能换包名规避。
        // 当前包名 com.exefuer.wearlauncher 与系统自带的 com.dudu.wearlauncher 无关，不冲突。
        applicationId = "com.exefuer.wearlauncher"
        minSdk = 29
        // 关键：targetSdk 降到 29，Wear OS 上才能走「传统存储」——
        // 授予存储权限后可以直接读写 /sdcard（下载目录），不需要 SAF 或「所有文件访问」。
        targetSdk = 29
        versionCode = 1
        versionName = "1.0"

        // 表盘商店服务地址：与 Flue 相同的社区服务，构建时可用
        // -PflueWatchStoreBaseUrl=https://host/api 覆盖。
        val watchStoreBaseUrl = providers.gradleProperty("flueWatchStoreBaseUrl")
            .getOrElse("https://jbwatchface.ai-life.xyz/api")
        buildConfigField("String", "WATCH_STORE_BASE_URL", "\"$watchStoreBaseUrl\"")
    }

    buildTypes {
        release {
            // 启用 R8：代码压缩 + 资源压缩（规则见 proguard-rules.pro）
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // 侧载自用：release 也用 debug 签名，assembleRelease 出来的包可以直接装
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    lint {
        // targetSdk 故意压到 29（Wear OS 上走传统存储，直接读写 /sdcard），
        // Play 上架才有的 targetSdk 下限检查对侧载没有意义，关掉它避免 release 构建被拦。
        disable += "ExpiredTargetSdkVersion"
        // 侧载自用，release 不做额外的致命检查
        checkReleaseBuilds = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    // useLibrary("wear-sdk") 去掉：源码没有用到它，而声明它会让小米把应用当成 Wear 混合应用
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // 第三方小组件协议：宿主侧复用它做发现、编解码与接口
    implementation(project(":widget-api"))
    implementation(libs.play.services.wearable)
    implementation(platform(libs.compose.bom))
    implementation(libs.ui)
    implementation(libs.ui.graphics)
    implementation(libs.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui.tooling)
    implementation(libs.wear.tooling.preview)
    implementation(libs.activity.compose)
    implementation(libs.core.splashscreen)
    implementation(libs.compose.animation)

    // Watchmaker 表盘宿主（移植自 Flue）：LuaJ 负责表盘的 Lua 表达式，
    // androidx.core 提供 PathParser / ContextCompat 等解析工具。
    implementation(libs.core.ktx)
    implementation(libs.luaj.jse)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.ui.test.junit4)
    debugImplementation(libs.ui.tooling)
    debugImplementation(libs.ui.test.manifest)
}