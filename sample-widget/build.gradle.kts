// 演示用第三方应用：只依赖 :widget-api，不依赖腕启本体。
plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.exefuer.wearlauncher.samplewidget"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.exefuer.wearlauncher.samplewidget"
        minSdk = 29
        // 第三方应用走正常 targetSdk（腕启本体因为要传统存储才压到 29）
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // 侧载自用：release 用默认 debug 签名，install 即可
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(project(":widget-api"))
}
