package com.mateusrodcosta.apps.share2storage.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.application")
            pluginManager.apply("com.autonomousapps.dependency-analysis")

            extensions.configure(ApplicationExtension::class.java) { extension ->
                configureKotlinAndroid(extension)
                extension.defaultConfig.targetSdk = BuildVersions.TARGET_SDK
            }
        }
    }
}
