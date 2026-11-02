import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Code shared by the server, the Android app and the desktop app. All three run on the JVM,
// so this is a plain Kotlin/JVM library.
plugins {
    kotlin("jvm")
}

group = "io.github.josephmichaud"
version = "0.0.1-SNAPSHOT"

repositories {
    mavenCentral()
}

// Built for Java 17, the lowest of its users: the server and desktop app run on 25, Android on 17
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
