// Dari termux-app (Apache-2.0), commit e61a5be. Bagian yang menjalankan proses lokal (JNI) dibuang.
plugins { alias(libs.plugins.android.library) }

android {
    namespace = "com.termux.emulator"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
    testImplementation(libs.junit)
}
