plugins {
    alias(libs.plugins.android.library.compose.convention)
    alias(libs.plugins.android.presentation.ui.convention)
    alias(libs.plugins.android.hilt)
    alias(libs.plugins.android.media)
    alias(libs.plugins.android.network)
}

android {
    namespace = "com.rcj811.ktv"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:utils"))
    implementation(project(":media"))
    implementation(libs.zxing.core)
}
