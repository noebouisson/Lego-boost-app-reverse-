plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

android {
    namespace = "fr.blockwork.ui"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.blockwork"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.gradleProperty("buildNumber").orElse("1").get().toInt()
        versionName = "1.0.$versionCode"
    }

    signingConfigs {
        // Clé publique, comme une clé de développement : elle permet seulement d'installer
        // une nouvelle version par-dessus l'ancienne. Ne pas s'en servir pour un magasin d'applications.
        create("partagee") {
            storeFile = file("blockwork.keystore")
            storePassword = "blockwork"
            keyAlias = "blockwork"
            keyPassword = "blockwork"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs["partagee"]
        }
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
}
