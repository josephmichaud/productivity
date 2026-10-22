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
    jvm()
    // androidTarget() — added with the Android module
}
