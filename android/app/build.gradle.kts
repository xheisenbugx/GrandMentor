import com.android.build.api.variant.ApplicationAndroidComponentsExtension

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val repoRoot: File = rootProject.projectDir.parentFile
val gmAbis: List<String> = providers.gradleProperty("gm.abis").get().split(',').map(String::trim).filter(String::isNotEmpty)

android {
    namespace = "io.github.xheisenbugx.grandmentor"
    // AndroidX (Compose 1.13, core 1.19) needs the Android 17 QPR2 SDK to compile against; this does
    // not change runtime behaviour (that is targetSdk).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "io.github.xheisenbugx.grandmentor"
        // Android 8.0: adaptive icons, variable fonts in Compose, java.time, and >97% of active devices.
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Only ship ABIs the Rust bridge was built for (AndroidX adds x86 etc. otherwise, which would
        // install and then crash without libgm_android.so).
        ndk { abiFilters += gmAbis }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // No release keystore is configured in this repo: sign with the debug key so the R8 build
            // can be installed and measured. A real release needs its own signing config.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs {
            // Keep the .so compressed-off and page-aligned (faster load, smaller install on modern devices).
            useLegacyPackaging = false
        }
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

// ---- Rust bridge (crates/gm-android) --------------------------------------------------------
// Built with cargo-ndk for every ABI in `gm.abis`, always in release mode (a debug engine is far
// too slow to play against). Output: build/generated/gm/jniLibs/<abi>/libgm_android.so
abstract class CargoNdkTask : DefaultTask() {
    @get:Input abstract val abis: ListProperty<String>
    @get:Input abstract val minSdk: Property<Int>
    @get:Input abstract val ndkDir: Property<String>
    @get:Internal abstract val workspaceDir: DirectoryProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations

    @TaskAction
    fun build() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val args = mutableListOf("ndk")
        abis.get().forEach { args += listOf("-t", it) }
        args += listOf("--platform", minSdk.get().toString(), "-o", out.absolutePath, "build", "--release", "--locked", "-p", "gm-android")
        exec.exec {
            workingDir = workspaceDir.get().asFile
            executable = "cargo"
            args(args)
            environment("ANDROID_NDK_HOME", ndkDir.get())
            environment("CARGO_TARGET_DIR", workspaceDir.get().asFile.resolve("target/android").absolutePath)
        }
    }
}

val cargoNdk = tasks.register<CargoNdkTask>("cargoNdkBuild") {
    abis.set(gmAbis)
    minSdk.set(26)
    ndkDir.set(androidComponents.sdkComponents.ndkDirectory.map { it.asFile.absolutePath })
    workspaceDir.set(repoRoot)
    sources.from(
        fileTree(repoRoot.resolve("crates")) { include("**/*.rs", "**/Cargo.toml") },
        repoRoot.resolve("Cargo.toml"),
        repoRoot.resolve("Cargo.lock"),
    )
    outputDir.set(layout.buildDirectory.dir("generated/gm/jniLibs"))
}

// ---- Bundled assets ------------------------------------------------------------------------
// data/ (content the Rust side loads), web/locales → i18n/<lang>.json, web/img/pieces → pieces/.
abstract class WebAssetsTask : DefaultTask() {
    @get:Internal abstract val repo: DirectoryProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @get:Inject abstract val exec: ExecOperations
    @get:Inject abstract val fs: FileSystemOperations

    @TaskAction
    fun run() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        val root = repo.get().asFile
        fs.copy {
            from(root.resolve("data")) { include("*.json", "i18n/**") }
            into(out.resolve("data"))
        }
        fs.copy {
            from(root.resolve("web/img/pieces"))
            into(out.resolve("pieces"))
        }
        exec.exec {
            workingDir = root
            executable = "node"
            args("tools/android/export-locales.mjs", out.resolve("i18n").absolutePath)
        }
    }
}

val webAssets = tasks.register<WebAssetsTask>("gmAssets") {
    repo.set(repoRoot)
    sources.from(
        fileTree(repoRoot.resolve("data")) { include("*.json", "i18n/**") },
        fileTree(repoRoot.resolve("web/locales")),
        fileTree(repoRoot.resolve("android/i18n")),
        fileTree(repoRoot.resolve("web/img/pieces")),
        repoRoot.resolve("tools/android/export-locales.mjs"),
    )
    outputDir.set(layout.buildDirectory.dir("generated/gm/assets"))
}

extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
    variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoNdk, CargoNdkTask::outputDir)
    variant.sources.assets?.addGeneratedSourceDirectory(webAssets, WebAssetsTask::outputDir)
}

// The AAR of rustls-platform-verifier must match the crate's Android shim version in Cargo.lock
// (rustls-platform-verifier-android), or the JNI calls between them break at run time.
val rustlsVerifierVersion: String = run {
    val lines = repoRoot.resolve("Cargo.lock").readLines()
    val at = lines.indexOfFirst { it.trim() == "name = \"rustls-platform-verifier-android\"" }
    check(at >= 0) { "rustls-platform-verifier-android not found in Cargo.lock" }
    lines.drop(at + 1).first { it.trimStart().startsWith("version = ") }.substringAfter('"').substringBefore('"')
}

dependencies {
    // Not in the version catalog: the version comes from Cargo.lock (above).
    //noinspection UseTomlInstead
    implementation("org.rustls:rustls-platform-verifier:$rustlsVerifierVersion")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.profileinstaller)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.window.size)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.animation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidsvg)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // Compose UI tests on the JVM (Robolectric): fast, no emulator, run in CI with the unit tests.
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.androidx.test.junit)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.espresso)
}
