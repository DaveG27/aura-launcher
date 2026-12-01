plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// GitHub Actions passes its run number in, so every build has a higher version for the in-app updater.
val buildNumber = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "com.daveg.aura"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.daveg.aura"
        minSdk = 22
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("String", "UPDATE_REPO", "\"DaveG27/aura-launcher\"")
        buildConfigField("String", "SETUP_APK", "\"https://github.com/DaveG27/aura-launcher/releases/latest/download/Aura-Setup.apk\"")
    }

    signingConfigs {
        create("aura") {
            storeFile = file("aura.jks")
            storePassword = "aura-launcher"
            keyAlias = "aura"
            keyPassword = "aura-launcher"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("aura")
        }
        debug {
            signingConfig = signingConfigs.getByName("aura")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/**", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    // Talks to the device's own ADB service for the one-button Fire TV Home setup.
    implementation("dev.mobile:dadb:1.2.10")
    // QR code pointing phones at the Aura Setup app.
    implementation("com.google.zxing:core:3.5.3")
}
