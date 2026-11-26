package com.mateusrodcosta.apps.share2storage.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.jetbrains.kotlin.gradle.dsl.HasConfigurableKotlinCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

internal object BuildVersions {
    const val COMPILE_SDK = 37
    const val COMPILE_SDK_MINOR = 2
    const val MIN_SDK = 28
    const val TARGET_SDK = 37
    const val JVM_TOOLCHAIN = 21
    val JAVA_VERSION = JavaVersion.VERSION_21
    val JVM_TARGET = JvmTarget.JVM_21
    val KOTLIN_VERSION = KotlinVersion.KOTLIN_2_4
}

internal fun Project.configureKotlinAndroid(
    commonExtension: CommonExtension,
) {
    commonExtension.apply {
        compileSdk {
            version = release(BuildVersions.COMPILE_SDK) {
                minorApiLevel = BuildVersions.COMPILE_SDK_MINOR
            }
        }

        defaultConfig.minSdk = BuildVersions.MIN_SDK

        compileOptions.apply {
            sourceCompatibility = BuildVersions.JAVA_VERSION
            targetCompatibility = BuildVersions.JAVA_VERSION
        }
    }

    configureKotlin<KotlinAndroidExtension>()
}

internal fun Project.configureKotlinJvm() {
    extensions.configure(JavaPluginExtension::class.java) { java ->
        java.sourceCompatibility = BuildVersions.JAVA_VERSION
        java.targetCompatibility = BuildVersions.JAVA_VERSION
    }

    configureKotlin<KotlinJvmExtension>()
}

private inline fun <reified T> Project.configureKotlin()
    where T : KotlinBaseExtension, T : HasConfigurableKotlinCompilerOptions<KotlinJvmCompilerOptions> {
    extensions.configure(T::class.java) { kotlin ->
        kotlin.jvmToolchain(BuildVersions.JVM_TOOLCHAIN)
        kotlin.compilerOptions {
            languageVersion.set(BuildVersions.KOTLIN_VERSION)
            jvmTarget.set(BuildVersions.JVM_TARGET)
        }
    }
}
