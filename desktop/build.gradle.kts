import java.util.Properties

plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")   // Compose for Desktop: dependencies, `run` and packaging tasks
}

// The server's API token, from the git-ignored local.properties (shared with the Android app)
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val apiToken: String = localProperties.getProperty("buffer.apiToken") ?: ""
// The packaged app talks to the hosted server instead, with its own token
val releaseApiBaseUrl: String = providers.gradleProperty("buffer.release.apiBaseUrl").get()
val releaseApiToken: String = localProperties.getProperty("buffer.release.apiToken") ?: ""
// `run` talks to the local server, or to the hosted one with buffer.server=hosted in local.properties
val devServer: String = localProperties.getProperty("buffer.server") ?: "local"
require(devServer == "local" || devServer == "hosted") {
    "buffer.server in local.properties must be local or hosted, not \"$devServer\""
}

kotlin {
    jvmToolchain(25)
}

repositories {
    mavenCentral()
    google()
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.compose.material3:material3:1.9.0")
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3") // not bundled with material3
    implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    // Dispatchers.Main for desktop (the Swing UI thread), which ViewModels update state on
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:3.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.12.0")

    testImplementation(kotlin("test"))
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0") // same version as the app's OkHttp
}

tasks.test {
    useJUnitPlatform()
}

compose.desktop {
    application {
        mainClass = "io.github.josephmichaud.productivity.desktop.MainKt"
        // Run (and later package) with the same JDK 25 the code is compiled with,
        // not whatever Java happens to be on the PATH
        javaHome = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
            .get().metadata.installationPath.asFile.absolutePath
        // Points the packaged app at the hosted server (read in ApiClient). The token is built into
        // the package, which is fine for an app only installed on my own PC.
        jvmArgs("-Dbuffer.apiBaseUrl=$releaseApiBaseUrl")
        if (releaseApiToken.isNotBlank()) jvmArgs("-Dbuffer.apiToken=$releaseApiToken")
    }
}

// On the local server, `run` swaps the hosted settings for the local server (ApiClient's default
// address) and the local token. Compose only adds `run` after this script, hence the match.
if (devServer == "local") {
    tasks.withType<JavaExec>().matching { it.name == "run" }.configureEach {
        val devJvmArgs = if (apiToken.isNotBlank()) listOf("-Dbuffer.apiToken=$apiToken") else emptyList()
        doFirst {
            jvmArgs = jvmArgs.orEmpty().filterNot { it.startsWith("-Dbuffer.") } + devJvmArgs
        }
    }
}
