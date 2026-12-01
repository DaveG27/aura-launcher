plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val buildNumber = (System.getenv("VERSION_CODE") ?: "1").toInt()

android {
    namespace = "com.daveg.aura.setup"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.daveg.aura.setup"
        minSdk = 24
        targetSdk = 34
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("String", "AURA_APK", "\"https://github.com/DaveG27/aura-launcher/releases/latest/download/Aura-Launcher.apk\"")
    }

    signingConfigs {
        create("aura") {
            storeFile = file("../app/aura.jks")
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
        debug { signingConfig = signingConfigs.getByName("aura") }
    }

    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/**", "META-INF/LICENSE*", "META-INF/NOTICE*")
    }
}

dependencies {
    implementation("dev.mobile:dadb:1.2.10")
}
