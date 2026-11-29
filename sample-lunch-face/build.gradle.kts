// Lunch 表盘示例：第三方 APK 形式，装到手表后腕启的表盘选择器里会出现
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.exefuer.lunchface"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.exefuer.lunchface"
        minSdk = 29
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    // 纯 Java View 表盘，不需要额外依赖
}
