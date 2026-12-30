plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.sipscoop.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.sipscoop.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 26
        versionName = "3.0.0"
    }

    // A fixed personal key, so every new build installs over the old one
    // and your logged data is kept.
    signingConfigs {
        create("personal") {
            storeFile = file("personal.keystore")
            storePassword = "sipscoop"
            keyAlias = "sipscoop"
            keyPassword = "sipscoop"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("personal")
        }
        debug {
            signingConfig = signingConfigs.getByName("personal")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    // The phone's own step record (Recording API). On-device, no Google account needed.
    implementation("com.google.android.gms:play-services-fitness:21.2.0")
}
