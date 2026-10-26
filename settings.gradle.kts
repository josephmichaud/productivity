pluginManagement {
    repositories {
        google()            // Android Gradle Plugin
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "productivity"
include("server", "shared", "android", "desktop")
