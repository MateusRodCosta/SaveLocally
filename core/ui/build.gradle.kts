plugins {
    alias(libs.plugins.savelocally.android.library)
    alias(libs.plugins.savelocally.android.compose)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.core.ui"
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    api(libs.androidx.window.core)

    implementation(libs.compose.foundation)
    api(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    api(libs.compose.material3)

    api(libs.coil.core)
}
