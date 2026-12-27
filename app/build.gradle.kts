plugins {
    alias(libs.plugins.android.application.compose.convention)
    alias(libs.plugins.android.application)
    alias(libs.plugins.android.hilt)
}

val keystorePath: String? = System.getenv("KTV_KEYSTORE")

android {
    namespace = "com.example.transpose"

    defaultConfig {
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("ktv") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KTV_KEYSTORE_PASS")
                keyAlias = "ktv"
                keyPassword = System.getenv("KTV_KEYSTORE_PASS")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.findByName("ktv")
            isMinifyEnabled = true
            isShrinkResources = true
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:domain"))
    implementation(project(":media"))
    implementation(project(":audio-effect"))
    implementation(project(":core:ui"))
    implementation(project(":core:utils"))
    implementation(project(":feature:main"))
    implementation(project(":feature:ktv"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.coil)
    implementation(libs.coil.compose)
}
