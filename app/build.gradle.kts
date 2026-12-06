plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.tvlink"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.tvlink"
        minSdk = 23 // Android 6.0 —— 覆盖老电视/盒子
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        vectorDrawables.useSupportLibrary = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    // 辅助输入法 APK（input-bridge 模块产物）打包进 assets，供一键静默部署到电视端。
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/bridgeAssets"))
}

val syncBridgeApk = tasks.register<Copy>("syncBridgeApk") {
    dependsOn(":input-bridge:assembleDebug", ":input-bridge:assembleRelease")
    duplicatesStrategy = org.gradle.api.file.DuplicatesStrategy.INCLUDE // debug 后放覆盖 release
    val bridgeBuild = project(":input-bridge").layout.buildDirectory.get().asFile
    // release 先放、debug 后放：未签名 release 覆盖安装会失败，优先取 debug 产物。
    from(fileTree(bridgeBuild.resolve("outputs/apk/release")) { include("*.apk") })
    from(fileTree(bridgeBuild.resolve("outputs/apk/debug")) { include("*.apk") })
    into(layout.buildDirectory.dir("generated/bridgeAssets"))
    rename { "tvlink-ime.apk" }
}
tasks.named("preBuild") { dependsOn(syncBridgeApk) }

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")

    implementation("androidx.datastore:datastore-preferences:1.1.1")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // 局域网 HTTP 共享服务（Mode A，免 Root）
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    // 二维码生成（共享页地址）
    implementation("com.google.zxing:core:3.5.3")

    debugImplementation("androidx.compose.ui:ui-tooling")
}