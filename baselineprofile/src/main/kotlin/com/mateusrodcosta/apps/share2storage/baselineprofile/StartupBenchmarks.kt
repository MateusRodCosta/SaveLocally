/*
 *     Copyright (C) 2026 Mateus Rodrigues Costa
 *
 *     This program is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU Affero General Public License as
 *     published by the Free Software Foundation, either version 3 of the
 *     License, or (at your option) any later version.
 *
 *     This program is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU Affero General Public License for more details.
 *
 *     You should have received a copy of the GNU Affero General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.mateusrodcosta.apps.share2storage.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.mateusrodcosta.apps.share2storage.core.TestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StartupBenchmarks {

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun shareSingleFileStartupCompilationNone() =
        benchmarkShareSingleFileStartup(CompilationMode.None())

    @Test
    fun shareSingleFileStartupCompilationBaselineProfiles() =
        benchmarkShareSingleFileStartup(CompilationMode.Partial(BaselineProfileMode.Require))

    @Test
    fun mainLauncherStartupCompilationNone() =
        benchmarkMainLauncherStartup(CompilationMode.None())

    @Test
    fun mainLauncherStartupCompilationBaselineProfiles() =
        benchmarkMainLauncherStartup(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun benchmarkShareSingleFileStartup(compilationMode: CompilationMode) {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val pngFile = TestShareFixtures.getOrCreateSamplePng(testContext)
        var preferencesConfigured = false

        rule.measureRepeated(
            packageName = TestShareFixtures.TARGET_PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = {
                TestShareFixtures.prepareEnvironment(this)
                if (!preferencesConfigured) {
                    enableDetailsAndPreviewForBenchmark()
                    killProcess()
                    preferencesConfigured = true
                }
                pressHome()
            },
        ) {
            TestShareFixtures.launchShareIntentAndWait(
                scope = this,
                testContext = testContext,
                intent = TestShareFixtures.buildSingleFileShareIntent(
                    context = testContext,
                    targetPackage = packageName,
                    file = pngFile,
                    mimeType = "image/png",
                ),
                expectedCondition = Until.hasObject(By.res(TestTags.DETAILS_SINGLE_FILE_CONTENT)),
            )
        }
    }

    private fun benchmarkMainLauncherStartup(compilationMode: CompilationMode) {
        rule.measureRepeated(
            packageName = TestShareFixtures.TARGET_PACKAGE,
            metrics = listOf(StartupTimingMetric()),
            compilationMode = compilationMode,
            startupMode = StartupMode.COLD,
            iterations = 10,
            setupBlock = {
                pressHome()
                TestShareFixtures.prepareEnvironment(this)
            },
        ) {
            startActivityAndWait()
            device.wait(
                Until.hasObject(By.res(TestTags.MAIN_SCREEN)),
                TestShareFixtures.DEFAULT_TIMEOUT_MS,
            )
        }
    }

    private fun MacrobenchmarkScope.enableDetailsAndPreviewForBenchmark() {
        val timeout = TestShareFixtures.DEFAULT_TIMEOUT_MS
        startActivityAndWait()
        device.wait(Until.hasObject(By.res(TestTags.MAIN_SETTINGS_BUTTON)), timeout)
        device.findObject(By.res(TestTags.MAIN_SETTINGS_BUTTON))?.click()
        device.wait(Until.hasObject(By.res(TestTags.SETTINGS_SCREEN)), timeout)

        setSwitchByTag(TestTags.SETTINGS_SKIP_FILE_DETAILS, checked = false)
        setSwitchByTag(TestTags.SETTINGS_SHOW_FILE_PREVIEW, checked = true)
    }

    private fun MacrobenchmarkScope.setSwitchByTag(tag: String, checked: Boolean) {
        val settingNode = device.findObject(By.res(tag)) ?: return
        val switchNode = if (settingNode.isCheckable) {
            settingNode
        } else {
            settingNode.findObject(By.checkable(true))
        } ?: return
        if (switchNode.isChecked != checked) {
            switchNode.click()
            device.waitForIdle()
        }
    }
}
