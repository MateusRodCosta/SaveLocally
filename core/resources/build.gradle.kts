plugins {
    alias(libs.plugins.savelocally.android.library)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.core.resources"
}

dependencies {
    implementation(libs.androidx.core.ktx)

    runtimeOnly(libs.coroutines.android)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
