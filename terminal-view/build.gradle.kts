// Dari termux-app (Apache-2.0), commit e61a5be.
plugins { alias(libs.plugins.android.library) }

android {
    namespace = "com.termux.view"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.annotation:annotation:1.9.1")
    api(project(":terminal-emulator"))
}
