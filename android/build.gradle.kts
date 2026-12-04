plugins {
    id("com.android.application") version "8.7.3"
}

android {
    namespace = "dev.elitejar.android"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.elitejar.android"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "0.1.0"
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

dependencies {
    implementation(project(":core"))
}
