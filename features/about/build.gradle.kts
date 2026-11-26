plugins {
    alias(libs.plugins.savelocally.android.library)
    alias(libs.plugins.savelocally.android.compose)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.features.about"
}

dependencies {
    implementation(libs.androidx.core.ktx)

    implementation(libs.compose.foundation)
    api(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.core)

    implementation(libs.lazycolumnscrollbar)
    implementation(libs.aboutlibraries.core)
    implementation(libs.aboutlibraries.compose.core)
    implementation(libs.aboutlibraries.compose.m3)

    implementation(projects.core)
    implementation(projects.core.ui)
    implementation(projects.core.resources)
}
