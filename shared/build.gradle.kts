import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
}

group = "io.github.josephmichaud"
version = "0.0.1-SNAPSHOT"

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(25)
    jvm {
        compilerOptions {
            // Used by the server (Java 25) and the Android app (Java 17), so build for the lower one
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
}
