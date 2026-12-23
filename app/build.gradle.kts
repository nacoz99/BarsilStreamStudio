plugins {
id("com.google.gms.google-services")
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val vCode = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1

android {
    namespace = "id.barsil.streamstudio"
    compileSdk = 35
    defaultConfig {
        applicationId = "id.barsil.streamstudio"
        minSdk = 26; targetSdk = 34; versionCode = vCode; versionName = "1.${vCode / 100}.${vCode % 100}"
        // API key Euler Stream (chat TikTok) diambil dari GitHub Secret EULER_API_KEY saat build.
        val eulerKey = (System.getenv("EULER_API_KEY") ?: "").replace("\"", "").trim()
        buildConfigField("String", "EULER_API_KEY", "\"$eulerKey\"")
    }
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore"); storePassword = "android"
            keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    // APK yang dipasang pengguna tidak perlu debuggable. Mode debuggable membuat ART mengoptimalkan kode jauh lebih sedikit,
    // dan itu terasa lambat pada Compose. Tanda tangan tetap sama, jadi pembaruan otomatis tidak terganggu.
    buildTypes { debug { isDebuggable = false } }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
implementation("com.google.firebase:firebase-auth")
implementation("com.google.android.gms:play-services-auth:21.3.0")
implementation("com.google.firebase:firebase-firestore")
    val bom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")   // memasang profil baseline Compose agar layar cepat dibuka
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.core:core-ktx:1.13.1")
    // Tahap 2+ (aktifkan saat engine dibuat): CameraX & RTMP
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("com.github.pedroSG94.RootEncoder:library:2.5.5")
    implementation("com.github.pedroSG94.RootEncoder:extra-sources:2.5.5")   // webcam USB (OTG)
    implementation("com.herohan:UVCAndroid:1.0.7")   // pratinjau webcam USB (versi sama dengan yang dipakai extra-sources)
    implementation("com.google.guava:guava:33.2.1-android")   // ListenableFuture untuk CameraX (tidak lagi ikut dari CameraX baru)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")   // chat TikTok native (WebSocket)
}
