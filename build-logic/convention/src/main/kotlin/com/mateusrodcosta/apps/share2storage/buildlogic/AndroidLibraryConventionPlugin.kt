package com.mateusrodcosta.apps.share2storage.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")
            pluginManager.apply("com.autonomousapps.dependency-analysis")

            extensions.configure(LibraryExtension::class.java) { extension ->
                configureKotlinAndroid(extension)
                if (file("consumer-proguard-rules.pro").exists()) {
                    extension.defaultConfig.consumerProguardFiles("consumer-proguard-rules.pro")
                }
            }
        }
    }
}
