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
// Development runs (`run`, and `hotRun` for Compose Hot Reload) talk to the local or the hosted
// server: -Pbuffer.server (the run configurations set it), else buffer.server in local.properties,
// else local
val devServer: String = providers.gradleProperty("buffer.server").orNull
    ?: localProperties.getProperty("buffer.server") ?: "local"
require(devServer == "local" || devServer == "hosted") {
    "buffer.server must be local or hosted, not \"$devServer\""
}
val devJvmArgs: List<String> =
    if (devServer == "hosted") listOfNotNull(
        "-Dbuffer.apiBaseUrl=$releaseApiBaseUrl",
        releaseApiToken.takeIf { it.isNotBlank() }?.let { "-Dbuffer.apiToken=$it" },
    )
    // ApiClient's default address is the local server
    else listOfNotNull(apiToken.takeIf { it.isNotBlank() }?.let { "-Dbuffer.apiToken=$it" })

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

        nativeDistributions {
            packageName = "Buffer"   // the folder and Buffer.exe, rather than the module's name
            // The trimmed-down Java runtime bundled with the app leaves out modules it doesn't know
            // are used; these are the ones `suggestRuntimeModules` found
            modules("java.instrument", "jdk.unsupported")
        }
    }
}

// Copies the packaged app to a fixed folder outside the repo, which the desktop shortcut opens
// (install-desktop.cmd runs this and makes the shortcut). Rebuilding the repo doesn't touch it, so
// half-finished code only reaches it when installed.
val installFolder: String = "${System.getenv("LOCALAPPDATA")}/Programs/Buffer"
tasks.register<Sync>("installDesktop") {
    group = "distribution"
    description = "Installs the packaged app to $installFolder"
    from(tasks.named("createDistributable").map { it.outputs.files.singleFile.resolve("Buffer") })
    into(installFolder)
}

// Development runs get the development settings instead. Compose only adds these tasks after this
// script, hence the match.
tasks.withType<JavaExec>().matching { it.name == "run" || it.name.startsWith("hotRun") }.configureEach {
    val args = devJvmArgs
    if (name == "run") {
        // `run` inherits the packaged app's settings, which Compose sets late, so replace them just
        // before it starts
        doFirst {
            jvmArgs = jvmArgs.orEmpty().filterNot { it.startsWith("-Dbuffer.") } + args
        }
    } else {
        // Hot reload gets none of the app's settings, and writes its arguments to a file before the
        // task itself starts, so they have to be in place from the beginning
        jvmArgs(args)
    }
}
