import java.util.Properties

plugins {
    id("com.android.application")        // AGP 9 compiles Kotlin itself; no separate kotlin-android plugin
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
}

val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
// Release builds talk to the hosted server. The API tokens come from the git-ignored local.properties
// and are built into the app, which is fine for an app only installed on my own phone.
val releaseApiBaseUrl: String = providers.gradleProperty("buffer.release.apiBaseUrl").get()
val releaseApiToken: String = localProperties.getProperty("buffer.release.apiToken") ?: ""
// The PC's server, for debug builds
val localApiBaseUrl: String = localProperties.getProperty("buffer.apiBaseUrl") ?: "http://localhost:8080/"
val localApiToken: String = localProperties.getProperty("buffer.apiToken") ?: ""
// Which server debug builds use unless the run configuration picks one when launching (see
// DevServer): -Pbuffer.server, else buffer.server in local.properties, else local
val devServer: String = providers.gradleProperty("buffer.server").orNull
    ?: localProperties.getProperty("buffer.server") ?: "local"
require(devServer == "local" || devServer == "hosted") {
    "buffer.server must be local or hosted, not \"$devServer\""
}
val apiBaseUrl: String = if (devServer == "hosted") releaseApiBaseUrl else localApiBaseUrl
val apiToken: String = if (devServer == "hosted") releaseApiToken else localApiToken

// The commit a build came from, shown in the app's version (Settings > Apps > Buffer) so it's clear
// what's installed. "-dirty" means the build also had uncommitted changes.
val gitCommit: String = run {
    fun git(vararg args: String): String = providers.exec {
        commandLine("git", *args)
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()

    val commit = git("rev-parse", "--short", "HEAD")
    when {
        commit.isEmpty() -> "unknown"
        git("status", "--porcelain").isNotEmpty() -> "$commit-dirty"
        else -> commit
    }
}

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
        versionName = "0.0.1 ($gitCommit)"

        // Default: the PC's server through `adb reverse tcp:8080 tcp:8080`, which works for a phone
        // and an emulator alike. Override with buffer.apiBaseUrl in local.properties.
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "API_TOKEN", "\"$apiToken\"")
    }

    // The release signing key, from local.properties. Without it, release builds come out unsigned
    // and can't be installed.
    signingConfigs {
        localProperties.getProperty("buffer.release.storeFile")?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = localProperties.getProperty("buffer.release.storePassword")
                keyAlias = localProperties.getProperty("buffer.release.keyAlias")
                keyPassword = localProperties.getProperty("buffer.release.keyPassword")
            }
        }
    }

    buildTypes {
        // A separate app ("Buffer Dev") so it can sit next to the release build on the same phone
        debug {
            applicationIdSuffix = ".debug"
            // Both servers, so Buffer Dev can switch between them when launched (see DevServer)
            buildConfigField("String", "LOCAL_API_BASE_URL", "\"$localApiBaseUrl\"")
            buildConfigField("String", "LOCAL_API_TOKEN", "\"$localApiToken\"")
            buildConfigField("String", "HOSTED_API_BASE_URL", "\"$releaseApiBaseUrl\"")
            buildConfigField("String", "HOSTED_API_TOKEN", "\"$releaseApiToken\"")
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiBaseUrl\"")
            buildConfigField("String", "API_TOKEN", "\"$releaseApiToken\"")
            // Release builds can't switch servers, so they don't carry the local one
            listOf("LOCAL_API_BASE_URL", "LOCAL_API_TOKEN", "HOSTED_API_BASE_URL", "HOSTED_API_TOKEN").forEach {
                buildConfigField("String", it, "\"\"")
            }
            signingConfig = signingConfigs.findByName("release")
        }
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
