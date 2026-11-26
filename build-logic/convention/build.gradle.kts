import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `java-gradle-plugin`
    alias(libs.plugins.jetbrains.kotlin.jvm)
}

group = "com.mateusrodcosta.apps.share2storage.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

dependencies {
    compileOnly(libs.android.gradleApiPlugin)
    compileOnly(libs.kotlin.gradlePlugin)
}

tasks {
    validatePlugins {
        enableStricterValidation.set(true)
        failOnWarning.set(true)
    }
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = libs.plugins.savelocally.android.application.get().pluginId
            implementationClass = "com.mateusrodcosta.apps.share2storage.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = libs.plugins.savelocally.android.library.get().pluginId
            implementationClass = "com.mateusrodcosta.apps.share2storage.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidTest") {
            id = libs.plugins.savelocally.android.test.get().pluginId
            implementationClass = "com.mateusrodcosta.apps.share2storage.buildlogic.AndroidTestConventionPlugin"
        }
        register("androidCompose") {
            id = libs.plugins.savelocally.android.compose.get().pluginId
            implementationClass = "com.mateusrodcosta.apps.share2storage.buildlogic.AndroidComposeConventionPlugin"
        }
        register("jvmLibrary") {
            id = libs.plugins.savelocally.jvm.library.get().pluginId
            implementationClass = "com.mateusrodcosta.apps.share2storage.buildlogic.JvmLibraryConventionPlugin"
        }
        register("koin") {
            id = libs.plugins.savelocally.koin.get().pluginId
            implementationClass = "com.mateusrodcosta.apps.share2storage.buildlogic.KoinConventionPlugin"
        }
    }
}
