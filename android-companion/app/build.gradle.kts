plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.amazfit.navcompanion"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.amazfit.navcompanion"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "5.2.5"
    }

    signingConfigs {
        getByName("debug") {
            storeFile = file("dev-signing.jks")
            storePassword = "amazfitnav2026"
            keyAlias = "amazfitnav"
            keyPassword = "amazfitnav2026"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    applicationVariants.all {
        outputs.all {
            val outputImpl = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            outputImpl.outputFileName = "amazfit-balance2-nav.apk"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    implementation("com.huawei.hms:wearengine:5.0.3.303")
}
