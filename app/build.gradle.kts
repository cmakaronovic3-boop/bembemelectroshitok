plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.chaquo.python")
}
android {
    signingConfigs {
        getByName("debug") {
            System.getenv("KEYSTORE_FILE")?.let {
                storeFile = file(it); storeType = "pkcs12"; keyAlias = "app"
                storePassword = System.getenv("KEYSTORE_PASSWORD"); keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }
    namespace = "com.school.helper"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.school.helper"
        minSdk = 26
        targetSdk = 34
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toInt() ?: 1
        versionName = "1.0"
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
    }
    flavorDimensions += "role"
    productFlavors {
        create("user") { dimension = "role" }
        create("admin") {
            dimension = "role"
            applicationIdSuffix = ".admin"
            versionNameSuffix = "-admin"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
    implementation("androidx.core:core-ktx:1.13.1")
}
chaquopy {
    defaultConfig {
        version = "3.11"
        pip { install("pillow") }
    }
}
