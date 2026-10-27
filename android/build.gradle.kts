import java.util.Properties

plugins {
    id("com.android.application")        // AGP 9 compiles Kotlin itself; no separate kotlin-android plugin
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val apiBaseUrl: String = localProperties.getProperty("buffer.apiBaseUrl") ?: "http://localhost:8080/"
// The server's API token, from the git-ignored local.properties. Built into the app, which is fine
// for an app only installed on my own phone.
val apiToken: String = localProperties.getProperty("buffer.apiToken") ?: ""

android {
    namespace = "io.github.josephmichaud.productivity.android"
    // Written with the minor version so the requested platform is "android-37.0", the name the
    // Android 17 package is installed under; IntelliJ's Android plugin looks for that exact name
    compileSdk {
        version = release(37) { minorApiLevel = 0 }
    }

    defaultConfig {
        applicationId = "io.github.josephmichaud.productivity.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.0.1"

        // Default: the PC's server through `adb reverse tcp:8080 tcp:8080`, which works for a phone
        // and an emulator alike. Override with buffer.apiBaseUrl in local.properties.
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "API_TOKEN", "\"$apiToken\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

repositories {
    google()
    mavenCentral()
}

dependencies {
    implementation(project(":shared"))

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8") // no longer bundled with material3
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")

    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:3.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")

    testImplementation(kotlin("test-junit")) // kotlin.test on JUnit 4, which Android unit tests run on
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0") // same version the app resolves
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0") // same version as the app's OkHttp
}
