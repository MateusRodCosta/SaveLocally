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

import android.content.Context
import android.os.Build
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.mateusrodcosta.apps.share2storage.core.TestTags
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() {
        val testContext = InstrumentationRegistry.getInstrumentation().context
        val pngFile = TestShareFixtures.getOrCreateSamplePng(testContext)
        val pdfFile = TestShareFixtures.getOrCreateSamplePdf(testContext)
        val multiFiles = TestShareFixtures.getOrCreateMultiShareFiles(testContext, count = 6)

        // includeInStartupProfile = false ensures R8 does not emit startup-prof.txt or split
        // classes.dex into classes2.dex, keeping the release APK strictly Single-DEX while
        // still capturing all startup + hot runtime paths in baseline-prof.txt.
        rule.collect(
            packageName = TestShareFixtures.TARGET_PACKAGE,
            maxIterations = 6,
            stableIterations = 2,
            includeInStartupProfile = false,
        ) {
            TestShareFixtures.prepareEnvironment(this)
            val canTestDirectDownloadsSave = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

            // 1. Cold Main Launcher -> Settings -> enable Details & Previews -> About (AboutLibraries)
            startActivityAndWait()
            openSettingsFromMain()

            if (canTestDirectDownloadsSave) {
                selectDefaultFolderOption(TestTags.DEFAULT_FOLDER_DOWNLOADS)
            }
            ensureSwitchChecked(TestTags.SETTINGS_SKIP_FILE_DETAILS, desiredChecked = false)
            ensureSwitchChecked(TestTags.SETTINGS_SHOW_FILE_PREVIEW, desiredChecked = true)

            scrollSettingsUntilVisible(TestTags.SETTINGS_ABOUT_ITEM)
            device.wait(Until.findObject(By.res(TestTags.SETTINGS_ABOUT_ITEM)), TIMEOUT_MS)?.click()
            if (device.wait(Until.hasObject(By.res(TestTags.ABOUT_LIBRARIES_LIST)), TIMEOUT_MS)) {
                scrollVerticalByTag(TestTags.ABOUT_LIBRARIES_LIST)
            }

            // Flush MainActivity profile rules and kill process so DetailsActivity also cold-starts
            killProcess()
            pressHome()

            // 2. Cold Share: Single Image (DetailsActivity + Coil Bitmap/EXIF thumbnail + SaveService)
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
            if (canTestDirectDownloadsSave) {
                clickSaveFab()
                device.wait(Until.gone(By.pkg(packageName).depth(0)), TIMEOUT_MS)
            } else {
                dismissDetailsScreen()
            }

            // 3. Share: Single PDF (DetailsActivity + PdfRenderer thumbnail)
            TestShareFixtures.launchShareIntentAndWait(
                scope = this,
                testContext = testContext,
                intent = TestShareFixtures.buildSingleFileShareIntent(
                    context = testContext,
                    targetPackage = packageName,
                    file = pdfFile,
                    mimeType = "application/pdf",
                ),
                expectedCondition = Until.hasObject(By.res(TestTags.DETAILS_SINGLE_FILE_CONTENT)),
            )
            dismissDetailsScreen()

            // 4. Share: Plain Text (DetailsActivity + TextPreview + SaveService text save)
            TestShareFixtures.launchShareIntentAndWait(
                scope = this,
                testContext = testContext,
                intent = TestShareFixtures.buildSharedTextIntent(
                    targetPackage = packageName,
                    text = "Baseline Profile shared text sample for Save Locally",
                ),
                expectedCondition = Until.hasObject(By.res(TestTags.DETAILS_SHARED_TEXT_CONTENT)),
            )
            if (canTestDirectDownloadsSave) {
                clickSaveFab()
                device.wait(Until.gone(By.pkg(packageName).depth(0)), TIMEOUT_MS)
            } else {
                dismissDetailsScreen()
            }

            // 5. Share: Multiple Files + LazyColumn/LazyRow scrolling, selection & ZIP archive save
            val expectedSelectionHeader = "${multiFiles.size} / ${multiFiles.size}"
            TestShareFixtures.launchShareIntentAndWait(
                scope = this,
                testContext = testContext,
                intent = TestShareFixtures.buildMultiFileShareIntent(
                    context = testContext,
                    targetPackage = packageName,
                    files = multiFiles,
                ),
                expectedCondition = Until.hasObject(By.res(TestTags.MULTI_DETAILS_LIST)),
            )
            scrollMultiDetailsContainer(testContext)

            device.findObject(By.res(TestTags.MULTI_DETAILS_SELECT_ALL_BUTTON))?.click()
            device.wait(
                Until.hasObject(
                    By.res(TestTags.MULTI_DETAILS_SELECTION_COUNT).text("0 / ${multiFiles.size}"),
                ),
                TIMEOUT_MS,
            )
            device.findObject(By.res(TestTags.MULTI_DETAILS_SELECT_ALL_BUTTON))?.click()
            device.wait(
                Until.hasObject(
                    By.res(TestTags.MULTI_DETAILS_SELECTION_COUNT).text(expectedSelectionHeader),
                ),
                TIMEOUT_MS,
            )

            clickSaveFab()
            check(
                device.wait(
                    Until.hasObject(By.res(TestTags.MULTI_DETAILS_SAVE_ZIP_BUTTON)),
                    TIMEOUT_MS,
                ),
            ) {
                "Timed out waiting for '${TestTags.MULTI_DETAILS_SAVE_ZIP_BUTTON}' FAB menu item"
            }
            if (canTestDirectDownloadsSave) {
                device.findObject(By.res(TestTags.MULTI_DETAILS_SAVE_ZIP_BUTTON))?.click()
                device.wait(Until.gone(By.pkg(packageName).depth(0)), TIMEOUT_MS)
            } else {
                device.pressBack()
                device.wait(
                    Until.gone(By.res(TestTags.MULTI_DETAILS_SAVE_ZIP_BUTTON)),
                    TIMEOUT_MS,
                )
                dismissDetailsScreen()
            }

            // 6. Default Quick-Save Mode (skipFileDetails = true + DetailsScreenSavingFileFeedback)
            //    and restore clean default preferences
            startActivityAndWait()
            openSettingsFromMain()
            ensureSwitchChecked(TestTags.SETTINGS_SHOW_FILE_PREVIEW, desiredChecked = false)
            ensureSwitchChecked(TestTags.SETTINGS_SKIP_FILE_DETAILS, desiredChecked = true)

            if (canTestDirectDownloadsSave) {
                pressHome()
                ShareTrampolineActivity.prepareLaunch(
                    TestShareFixtures.buildSingleFileShareIntent(
                        context = testContext,
                        targetPackage = packageName,
                        file = pngFile,
                        mimeType = "image/png",
                    ),
                )
                val trampolineComponent =
                    "${testContext.packageName}/${ShareTrampolineActivity::class.java.name}"
                device.executeShellCommand(
                    "am start -W -f 0x10008000 --activity-no-animation -n $trampolineComponent",
                )
                device.wait(Until.gone(By.pkg(packageName).depth(0)), TIMEOUT_MS)

                startActivityAndWait()
                openSettingsFromMain()
                selectDefaultFolderOption(TestTags.DEFAULT_FOLDER_LAST_USED)

                device.executeShellCommand(
                    "rm -f /sdcard/Download/bp_sample_photo* /sdcard/Download/text*.txt /sdcard/Download/Archive*.zip",
                )
            }
        }
    }

    private fun MacrobenchmarkScope.openSettingsFromMain() {
        check(device.wait(Until.hasObject(By.res(TestTags.MAIN_SETTINGS_BUTTON)), TIMEOUT_MS)) {
            "Timed out waiting for '${TestTags.MAIN_SETTINGS_BUTTON}' on MainScreen"
        }
        device.findObject(By.res(TestTags.MAIN_SETTINGS_BUTTON))?.click()
        check(device.wait(Until.hasObject(By.res(TestTags.SETTINGS_SCREEN)), TIMEOUT_MS)) {
            "Timed out waiting for '${TestTags.SETTINGS_SCREEN}'"
        }
    }

    private fun MacrobenchmarkScope.selectDefaultFolderOption(optionTag: String) {
        scrollSettingsUntilVisible(TestTags.SETTINGS_DEFAULT_SAVE_LOCATION)
        device.findObject(By.res(TestTags.SETTINGS_DEFAULT_SAVE_LOCATION))?.click()
        check(device.wait(Until.hasObject(By.res(TestTags.DEFAULT_FOLDER_DIALOG)), TIMEOUT_MS)) {
            "Timed out waiting for '${TestTags.DEFAULT_FOLDER_DIALOG}'"
        }
        device.findObject(By.res(optionTag))?.click()
        device.wait(Until.gone(By.res(TestTags.DEFAULT_FOLDER_DIALOG)), TIMEOUT_MS)
    }

    private fun MacrobenchmarkScope.scrollSettingsUntilVisible(tag: String) {
        if (device.hasObject(By.res(tag))) {
            return
        }
        device.findObject(By.res(TestTags.SETTINGS_LIST))?.apply {
            setGestureMargin(device.displayWidth / 5)
            scroll(Direction.DOWN, 0.8f)
        }
    }

    private fun MacrobenchmarkScope.findSwitchNodeByTag(tag: String): UiObject2? {
        val settingNode = device.findObject(By.res(tag)) ?: return null
        if (settingNode.isCheckable) return settingNode
        return settingNode.findObject(By.checkable(true))
    }

    private fun MacrobenchmarkScope.ensureSwitchChecked(tag: String, desiredChecked: Boolean) {
        scrollSettingsUntilVisible(tag)
        check(device.wait(Until.hasObject(By.res(tag)), TIMEOUT_MS)) {
            "Timed out waiting for setting '$tag'"
        }
        val switchNode = checkNotNull(findSwitchNodeByTag(tag)) {
            "Could not find checkable switch node for '$tag'"
        }
        if (switchNode.isChecked != desiredChecked) {
            switchNode.click()
            device.waitForIdle()
        }
    }

    private fun MacrobenchmarkScope.clickSaveFab() {
        val fab = checkNotNull(device.findObject(By.res(TestTags.DETAILS_SAVE_FAB))) {
            "Could not find '${TestTags.DETAILS_SAVE_FAB}'"
        }
        fab.click()
    }

    private fun MacrobenchmarkScope.dismissDetailsScreen() {
        device.pressBack()
        pressHome()
        device.wait(Until.gone(By.pkg(packageName).depth(0)), TIMEOUT_MS)
    }

    private fun MacrobenchmarkScope.scrollMultiDetailsContainer(testContext: Context) {
        val density = testContext.resources.displayMetrics.density.coerceAtLeast(1f)
        val widthDp = device.displayWidth / density
        val heightDp = device.displayHeight / density
        val usesHorizontalLazyRow = (heightDp < 480f) || (widthDp >= 840f)

        device.findObject(By.res(TestTags.MULTI_DETAILS_LIST))?.apply {
            setGestureMargins(
                device.displayWidth / 5,
                device.displayHeight / 5,
                device.displayWidth / 5,
                device.displayHeight / 5,
            )
            if (usesHorizontalLazyRow) {
                fling(Direction.RIGHT)
                fling(Direction.LEFT)
            } else {
                fling(Direction.DOWN)
                fling(Direction.UP)
            }
        }
    }

    private fun MacrobenchmarkScope.scrollVerticalByTag(tag: String) {
        device.findObject(By.res(tag))?.apply {
            setGestureMargins(
                device.displayWidth / 5,
                device.displayHeight / 5,
                device.displayWidth / 5,
                device.displayHeight / 5,
            )
            fling(Direction.DOWN)
            fling(Direction.UP)
        }
    }

    private companion object {
        const val TIMEOUT_MS = TestShareFixtures.DEFAULT_TIMEOUT_MS
    }
}
