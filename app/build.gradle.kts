plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "id.barsil.streamstudio"
    compileSdk = 34
    defaultConfig {
        applicationId = "id.barsil.streamstudio"
        minSdk = 26; targetSdk = 34; versionCode = 1; versionName = "0.1.0"
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.navigation:navigation-compose:2.7.7")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.core:core-ktx:1.13.1")
    // Tahap 2+ (aktifkan saat engine dibuat): CameraX & RTMP
    // implementation("androidx.camera:camera-camera2:1.3.4")
    // implementation("com.github.pedroSG94.RootEncoder:library:2.5.5") // verifikasi versi terbaru
}
