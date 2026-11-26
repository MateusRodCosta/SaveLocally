plugins {
    alias(libs.plugins.savelocally.jvm.library)
    alias(libs.plugins.savelocally.koin)
}

dependencies {
    api(libs.coroutines.core)

    api(libs.koin.core)
    api(libs.koin.annotations)
}
