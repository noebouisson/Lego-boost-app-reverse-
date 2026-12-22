pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
        google()
    }
    plugins {
        val kotlin = "2.1.0"
        kotlin("jvm") version kotlin
        kotlin("android") version kotlin
        kotlin("plugin.serialization") version kotlin
        kotlin("plugin.compose") version kotlin
        id("com.android.application") version "8.7.3"
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        google()
    }
}

rootProject.name = "Blockwork"
include(":core")
// « -PcoreOnly » : tester le moteur sans les outils Android.
if (!providers.gradleProperty("coreOnly").isPresent) include(":app")
