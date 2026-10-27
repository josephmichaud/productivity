plugins {
    kotlin("jvm")
    kotlin("plugin.compose")
    kotlin("plugin.serialization")
    id("org.jetbrains.compose")   // Compose for Desktop: dependencies, `run` and packaging tasks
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
    }
}
