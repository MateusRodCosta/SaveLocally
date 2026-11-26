plugins {
    alias(libs.plugins.savelocally.android.library)
    alias(libs.plugins.savelocally.android.compose)
    alias(libs.plugins.savelocally.koin)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.features.settings"
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity)

    api(libs.coroutines.core)

    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    api(libs.compose.material3)
    implementation(libs.compose.material.icons.core)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.activity.compose)

    api(libs.koin.annotations)

    implementation(projects.core)
    implementation(projects.core.ui)
    implementation(projects.core.resources)
    api(projects.domain)
}
