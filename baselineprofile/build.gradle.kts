import com.android.build.api.dsl.ManagedVirtualDevice

plugins {
    alias(libs.plugins.savelocally.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.mateusrodcosta.apps.share2storage.baselineprofile"

    defaultConfig {
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    val hostAbi = when (System.getProperty("os.arch")) {
        "aarch64", "arm64" -> "arm64-v8a"
        else -> "x86_64"
    }

    @Suppress("UnstableApiUsage")
    testOptions.managedDevices.allDevices {
        create<ManagedVirtualDevice>("pixel10aApi37") {
            device = "Pixel 10a"
            sdkVersion = 37
            systemImageSource = "google"
            testedAbi = hostAbi
            pageAlignment = ManagedVirtualDevice.PageAlignment.FORCE_16KB_PAGES
        }
        create<ManagedVirtualDevice>("pixelTabletApi36") {
            device = "Pixel Tablet"
            sdkVersion = 36
            systemImageSource = "aosp-atd"
            testedAbi = hostAbi
        }
    }
}

baselineProfile {
    managedDevices += listOf("pixel10aApi37", "pixelTabletApi36")
    useConnectedDevices = false
}

dependencies {
    implementation(projects.core)
    implementation(libs.androidx.core)
    implementation(libs.junit)
    implementation(libs.ext.junit)
    implementation(libs.test.monitor)
    implementation(libs.androidx.uiautomator)
    implementation(libs.androidx.benchmark.macro)
    implementation(libs.androidx.benchmark.macro.junit4)
    runtimeOnly(libs.test.runner)
}
