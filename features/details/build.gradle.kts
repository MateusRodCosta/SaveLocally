plugins {
    alias(libs.plugins.savelocally.android.library)
    alias(libs.plugins.savelocally.android.compose)
    alias(libs.plugins.savelocally.koin)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.features.details"
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.window.core)
    api(libs.androidx.activity)

    api(libs.coroutines.core)

    implementation(libs.compose.foundation)
    api(libs.compose.ui)
    api(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.activity.compose)

    api(libs.koin.annotations)

    implementation(libs.coil.compose)
    implementation(libs.coil.compose.core)

    implementation(projects.core)
    implementation(projects.core.ui)
    implementation(projects.core.resources)
    api(projects.domain)
}
