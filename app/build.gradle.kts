plugins {
    id("com.android.application") version "8.9.2"
    id("org.jetbrains.kotlin.android") version "2.1.21"
    id("org.jlleitschuh.gradle.ktlint") version "14.2.0"
}
ktlint {
    version.set("1.8.0")
}
android {
    namespace = "pt.radiodopai"
    compileSdk = 35
    defaultConfig {
        applicationId = "pt.radiodopai"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "0.3"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
