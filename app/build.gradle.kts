plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.barsil.studio"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.barsil.studio"
        minSdk = 29
        targetSdk = 35
        versionCode = 2
        versionName = "0.2.0"
    }
    signingConfigs {
        // Kunci uji tetap, agar update APK tidak perlu uninstall
        getByName("debug") {
            val key = rootProject.file("test.keystore")
            if (key.exists()) {
                storeFile = key; storePassword = "android"
                keyAlias = "androiddebugkey"; keyPassword = "android"
            }
        }
    }
    buildTypes { release { signingConfig = signingConfigs.getByName("debug") } }
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    testImplementation("junit:junit:4.13.2")
}
