plugins {
    alias(libs.plugins.savelocally.android.library)
    alias(libs.plugins.savelocally.android.compose)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.features.main"
}

dependencies {
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.window.core)

    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material.icons.core)

    implementation(projects.core)
    implementation(projects.core.ui)
    implementation(projects.core.resources)
}
