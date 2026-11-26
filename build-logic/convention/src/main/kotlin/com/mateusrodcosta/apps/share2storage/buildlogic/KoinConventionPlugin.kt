
package com.mateusrodcosta.apps.share2storage.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project

class KoinConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("io.insert-koin.compiler.plugin")

            val bom = dependencies.platform(libs.findLibrary("koin-bom").get())
            pluginManager.withPlugin("com.android.application") {
                dependencies.add("implementation", bom)
            }
            pluginManager.withPlugin("com.android.library") {
                dependencies.add("api", bom)
            }
            pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
                dependencies.add("api", bom)
            }
        }
    }
}
