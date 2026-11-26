package com.mateusrodcosta.apps.share2storage.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project

class JvmLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("org.jetbrains.kotlin.jvm")
            pluginManager.apply("com.autonomousapps.dependency-analysis")

            configureKotlinJvm()
        }
    }
}
