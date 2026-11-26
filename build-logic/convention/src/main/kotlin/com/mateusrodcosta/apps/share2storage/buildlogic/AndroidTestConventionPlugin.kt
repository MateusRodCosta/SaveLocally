package com.mateusrodcosta.apps.share2storage.buildlogic

import com.android.build.api.dsl.TestExtension
import org.gradle.api.Plugin
import org.gradle.api.Project

class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.test")
            pluginManager.apply("com.autonomousapps.dependency-analysis")

            extensions.configure(TestExtension::class.java) { extension ->
                configureKotlinAndroid(extension)
                extension.defaultConfig.targetSdk = BuildVersions.TARGET_SDK
            }
        }
    }
}
