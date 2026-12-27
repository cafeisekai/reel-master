import java.io.File
import java.util.Properties
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.OutputDirectory

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

fun envValue(name: String): String? =
    providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }

val releaseKeystore = envValue("KARCHIVER_KEYSTORE")
val ephemeralDebugKeystore = envValue("KARCHIVER_DEBUG_KEYSTORE")
// This flag controls a read-only estimate, not extraction or beta mode.
val bridgeSpaceCheck = providers.gradleProperty("karchiver.bridgeSpaceCheck")
    .map { it.toBooleanStrict() }.orElse(true)
// Satu sumber versi: berkas `versi` di akar repo (x.y.z). Kode = utama*10000 + minor*100 + tambalan.
val versiNama = rootProject.file("versi").readText().trim()
val versiKode = versiNama.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }
// Pra-rilis: satu nomor di bawah versi stabilnya, supaya versi stabil nanti ditawarkan sebagai pembaruan.
val praRilis = System.getenv("REEL_PRARILIS") == "1"
// -Preel.abi=x86_64 mempercepat build emulator; bawaannya keduanya.
val abiAktif = providers.gradleProperty("reel.abi").orNull?.split(",") ?: listOf("arm64-v8a", "x86_64")
val generatedJniLibsDir = layout.buildDirectory.dir("generated/jniLibs")

android {
    namespace = "com.kerneldroid.karchiver"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    signingConfigs {
        if (releaseKeystore != null) {
            val storePass = envValue("KARCHIVER_STORE_PASSWORD")
            val keyAliasVal = envValue("KARCHIVER_KEY_ALIAS")
            val keyPass = envValue("KARCHIVER_KEY_PASSWORD")
            require(!storePass.isNullOrBlank() && !keyAliasVal.isNullOrBlank() && !keyPass.isNullOrBlank()) {
                "KARCHIVER_KEYSTORE is set, but KARCHIVER_STORE_PASSWORD, KARCHIVER_KEY_ALIAS, and KARCHIVER_KEY_PASSWORD must all be non-blank."
            }
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = storePass
                keyAlias = keyAliasVal
                keyPassword = keyPass
            }
        }
        if (ephemeralDebugKeystore != null) {
            create("debugEphemeral") {
                storeFile = file(ephemeralDebugKeystore)
                storePassword = envValue("KARCHIVER_DEBUG_STORE_PASSWORD")
                keyAlias = envValue("KARCHIVER_DEBUG_KEY_ALIAS")
                keyPassword = envValue("KARCHIVER_DEBUG_KEY_PASSWORD")
            }
        }
    }

    defaultConfig {
        applicationId = "io.github.cafeisekai.reelmaster"
        minSdk = 26
        // Tetap 36: mulai target 37 Android 17 memblokir loopback antaraplikasi (tab Termux).
        targetSdk = 36
        versionCode = if (praRilis) versiKode - 1 else versiKode
        versionName = if (praRilis) "$versiNama-uji" else versiNama
        buildConfigField("boolean", "BRIDGE_SPACE_CHECK", bridgeSpaceCheck.get().toString())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            ndk { abiFilters += "arm64-v8a" }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        debug {
            ndk { abiFilters += abiAktif }
            isMinifyEnabled = false
            isShrinkResources = false
            (signingConfigs.findByName("debugEphemeral") ?: signingConfigs.getByName("debug"))
                .let { signingConfig = it }
        }
    }
    buildTypes {
        // Dipadatkan R8 seperti rilis, tetapi untuk emulator dan bisa diarahkan ke server tiruan. Tidak pernah diterbitkan.
        create("rilisuji") {
            initWith(getByName("release"))
            ndk { abiFilters.clear(); abiFilters += "x86_64" }
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }
    sourceSets.getByName("rilisuji") {
        kotlin.srcDir("src/debug/java")
        res.srcDir("src/debug/res")
        manifest.srcFile("src/debug/AndroidManifest.xml")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true // mesin Firefox 156 MB; dipadatkan supaya APK tetap sekitar 110 MB
        }
        resources.excludes += setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md", "META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/DEPENDENCIES")
    }
    androidResources { noCompress += "ja" }
    ndkVersion = "28.2.13676358"
    lint {
        abortOnError = true
        checkReleaseBuilds = false
        disable += setOf(
            "LocalContextGetResourceValueCall",
            "NonObservableLocale",
            "ImpliedQuantity",
            "NotificationPermission",
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":karchiver-text"))
    implementation(project(":reel"))
    releaseImplementation(libs.geckoview.arm64)
    debugImplementation(libs.geckoview.x86)
    "rilisujiImplementation"(libs.geckoview.x86)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.material)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.adaptive)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.material.kolor)
    implementation(libs.coil.compose)
    implementation(libs.coil.svg)
    implementation(libs.coil.video)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.nightzuku.api)
    implementation(libs.nightzuku.provider)

    testImplementation(libs.junit)
    testImplementation("org.json:json:20240303")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:${libs.versions.coroutines.get()}")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

abstract class CargoBuildTask : Exec() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty
}

val cargoBuildTask = tasks.register<CargoBuildTask>("cargoBuild") {
    val rustDir = layout.projectDirectory.dir("../rust")
    val abiFiltersList = abiAktif
    val localPropsText: String? = providers
        .fileContents(rootProject.layout.projectDirectory.file("local.properties"))
        .asText
        .orNull
    val localPropsSdkDir: String? = localPropsText
        ?.let { text -> Properties().apply { load(text.reader()) }.getProperty("sdk.dir") }
        ?.takeIf { it.isNotBlank() }
    val sdkDir: String? = envValue("ANDROID_SDK_ROOT")
        ?: envValue("ANDROID_HOME")
        ?: localPropsSdkDir
    val pinnedNdkDir: File? = sdkDir?.let { File(it, "ndk/${android.ndkVersion}") }
    val pinnedNdkPresent: Boolean = pinnedNdkDir != null && providers
        .fileContents(layout.projectDirectory.file(File(pinnedNdkDir, "source.properties").absolutePath))
        .asText
        .orNull != null
    val explicitNdkPath: String? = envValue("ANDROID_NDK_HOME")
        ?: envValue("ANDROID_NDK_ROOT")
    val resolvedNdkPath: String? = explicitNdkPath
        ?: pinnedNdkDir?.takeIf { pinnedNdkPresent }?.absolutePath

    workingDir = rustDir.asFile
    inputs.dir(rustDir.dir("src")).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.files(
        rustDir.file("Cargo.toml"),
        rustDir.file("Cargo.lock"),
        rustDir.file("rust-toolchain.toml"),
        rustDir.file(".cargo/config.toml"),
    ).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.property("abiFilters", abiFiltersList)
    inputs.property("ndkVersion", android.ndkVersion)
    inputs.property("androidNdkHome", resolvedNdkPath.orEmpty())
    outputDir.set(generatedJniLibsDir)
    if (resolvedNdkPath != null) {
        environment("ANDROID_NDK_HOME", resolvedNdkPath)
    }
    doFirst {
        val outDir = outputDir.get().asFile
        if (outDir.isDirectory) {
            outDir.walkBottomUp().filter { it.isFile && it.extension == "so" }.forEach { it.delete() }
        }
    }
    executable = "cargo"
    argumentProviders.add(
        CommandLineArgumentProvider {
            listOf("ndk") + abiFiltersList.flatMap { listOf("-t", it) } + listOf(
                "--platform", "26",
                "-o", outputDir.get().asFile.absolutePath,
                "build", "--release", "--lib", "--locked",
            )
        }
    )
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(
            cargoBuildTask,
            CargoBuildTask::outputDir,
        )
    }
}
