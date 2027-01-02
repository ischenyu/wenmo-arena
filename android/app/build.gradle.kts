plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "top.wenmo.arena"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "top.wenmo.arena"
        minSdk = 26
        targetSdk = 37
        versionCode = 11
        versionName = "0.9.0"
        ndk {
            // 只保留 arm64-v8a：剔除 x86_64/AMD64、x86 与 armeabi-v7a/arm32 原生库（WebRTC 库带入），大幅减小包体
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("keystore/wenmo-release.jks")
            storePassword = "wenmo-arena-2027"
            keyAlias = "wenmo"
            keyPassword = "wenmo-arena-2027"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    flavorDimensions += "environment"
    productFlavors {
        create("dev") {
            dimension = "environment"
            buildConfigField("String", "API_BASE_URL", "\"https://game.alistnas.top\"")
            resValue("string", "app_name", "语文大比拼 dev")
        }
        create("prod") {
            dimension = "environment"
            buildConfigField("String", "API_BASE_URL", "\"https://game.alistnas.top\"")
            resValue("string", "app_name", "语文大比拼")
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
        resValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Miuix 组件库
    implementation(libs.miuix.ui)
    implementation(libs.miuix.preference)
    // 液态玻璃底栏
    implementation(libs.backdrop)
    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    // AndroidX
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    // 网络
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    // 存储
    implementation(libs.datastore.preferences)
    // 图片
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    // 语音（M4 启用）
    implementation(libs.stream.webrtc.android)
    // 测试
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
