package com.mateusrodcosta.apps.share2storage.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.Action
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.AppliedPlugin

class AndroidComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            val configureCompose = Action<AppliedPlugin> {
                pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

                extensions.configure(CommonExtension::class.java) { extension ->
                    extension.buildFeatures.compose = true
                }

                val bom = libs.findLibrary("compose-bom").get()
                dependencies.add("implementation", dependencies.platform(bom))
                dependencies.add("androidTestImplementation", dependencies.platform(bom))
                dependencies.add("debugImplementation", libs.findLibrary("compose-ui-tooling").get())
            }

            pluginManager.withPlugin("com.android.application", configureCompose)
            pluginManager.withPlugin("com.android.library", configureCompose)
        }
    }
}
