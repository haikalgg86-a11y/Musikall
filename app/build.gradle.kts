import org.gradle.api.tasks.Exec

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.kapt)
}

android {
    namespace = "com.bitchord.player"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bitchord.player"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

    sourceSets["main"].jniLibs.srcDir("src/main/jniLibs")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    kapt(libs.androidx.room.compiler)
}

val rustProjectDir = rootProject.file("audio_engine")
val rustJniLibsDir = layout.projectDirectory.dir("src/main/jniLibs")
val cargoNdkBuild by tasks.registering(Exec::class) {
    group = "build"
    description = "Build the Rust audio_engine for Android ABIs using cargo-ndk."
    workingDir = rootProject.projectDir
    commandLine("cargo", "ndk", "-t", "arm64-v8a", "-t", "x86_64", "build", "--manifest-path", rustProjectDir.resolve("Cargo.toml").absolutePath, "--release")
    workingDir = rustProjectDir
    inputs.dir(rustProjectDir)
    outputs.dir(rustJniLibsDir)
}

tasks.named("preBuild").configure { dependsOn(cargoNdkBuild) }
tasks.configureEach { if (name.startsWith("configureCMake")) dependsOn(cargoNdkBuild) }
