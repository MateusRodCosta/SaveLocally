plugins {
    alias(libs.plugins.savelocally.android.library)
    alias(libs.plugins.savelocally.koin)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.data"
}

dependencies {
    implementation(libs.androidx.core)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.documentfile)

    api(libs.coroutines.core)
    runtimeOnly(libs.coroutines.android)

    api(libs.koin.core)
    api(libs.koin.annotations)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)

    implementation(projects.core)
    api(projects.domain)
}
