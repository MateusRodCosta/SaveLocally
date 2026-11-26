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

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.core.content.FileProvider
import androidx.test.uiautomator.By
import androidx.test.uiautomator.SearchCondition
import androidx.test.uiautomator.Until
import java.io.File

internal object TestShareFixtures {

    const val TARGET_PACKAGE = "com.mateusrodcosta.apps.share2storage"
    const val DEFAULT_TIMEOUT_MS = 10_000L
    private const val FILE_PROVIDER_AUTHORITY =
        "com.mateusrodcosta.apps.share2storage.baselineprofile.provider"

    fun prepareEnvironment(scope: MacrobenchmarkScope) {
        scope.device.executeShellCommand("wm dismiss-keyguard")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            scope.device.executeShellCommand(
                "pm grant ${scope.packageName} android.permission.POST_NOTIFICATIONS",
            )
        }
    }

    /**
     * Launches a share [Intent] via [ShareTrampolineActivity] instead of
     * [MacrobenchmarkScope.startActivityAndWait], which converts the [Intent] via
     * `Intent.toUri(URI_INTENT_SCHEME)` and strips [android.os.Parcelable] `EXTRA_STREAM` extras,
     * [ClipData], and private [FileProvider] URI permission grants.
     */
    fun launchShareIntentAndWait(
        scope: MacrobenchmarkScope,
        testContext: Context,
        intent: Intent,
        expectedCondition: SearchCondition<Boolean>,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    ) {
        ShareTrampolineActivity.prepareLaunch(intent)
        val trampolineComponent =
            "${testContext.packageName}/${ShareTrampolineActivity::class.java.name}"
        val amOutput = scope.device.executeShellCommand(
            "am start -W -f 0x10008000 --activity-no-animation -n $trampolineComponent",
        ).trim()

        check(scope.device.wait(Until.hasObject(By.pkg(scope.packageName).depth(0)), timeoutMs)) {
            val activePkg = scope.device.currentPackageName
            "Timed out waiting for ${scope.packageName} window after launching ${intent.action} " +
                "(currentPackage=$activePkg, invoked=${ShareTrampolineActivity.wasInvoked}, " +
                "error=${ShareTrampolineActivity.lastError}, amOutput=$amOutput)"
        }
        check(scope.device.wait(expectedCondition, timeoutMs)) {
            val nodes = scope.device.findObjects(By.pkg(scope.packageName))
            val visibleTags = nodes.asSequence()
                .mapNotNull { it.resourceName }
                .filter { it.isNotBlank() }
                .distinct()
                .toList()
            val visibleTexts = nodes.asSequence()
                .mapNotNull { it.text }
                .filter { it.isNotBlank() }
                .toList()
            "Timed out waiting for expected UI state in ${scope.packageName} for ${intent.action}; " +
                "visibleTags=$visibleTags, visibleTexts=$visibleTexts"
        }
        scope.device.waitForIdle()
    }

    private fun sharedCacheDir(context: Context): File =
        File(context.cacheDir, "shared").apply { mkdirs() }

    fun getOrCreateSamplePng(
        context: Context,
        fileName: String = "bp_sample_photo.png",
    ): File {
        val file = File(sharedCacheDir(context), fileName)
        if (file.exists() && (file.length() > 0L)) return file

        val size = 256
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    size.toFloat(),
                    size.toFloat(),
                    Color.rgb(33, 150, 243),
                    Color.rgb(0, 188, 212),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
            file.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 90, out)
            }
        } finally {
            bitmap.recycle()
        }
        return file
    }

    fun getOrCreateSamplePdf(
        context: Context,
        fileName: String = "bp_sample_document.pdf",
    ): File {
        val file = File(sharedCacheDir(context), fileName)
        if (file.exists() && (file.length() > 0L)) return file

        val document = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(300, 400, 1).create()
            val page = document.startPage(pageInfo)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.DKGRAY
                textSize = 18f
            }
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText("Save Locally Baseline Profile", 24f, 64f, paint)
            document.finishPage(page)
            file.outputStream().use { out ->
                document.writeTo(out)
            }
        } finally {
            document.close()
        }
        return file
    }

    fun getOrCreateSampleTextFile(
        context: Context,
        fileName: String = "bp_sample_note.txt",
        body: String = "Sample text content generated for Baseline Profile collection.\n".repeat(8),
    ): File {
        val file = File(sharedCacheDir(context), fileName)
        if (file.exists() && (file.length() > 0L)) return file
        file.writeText(body, Charsets.UTF_8)
        return file
    }

    fun getOrCreateMultiShareFiles(context: Context, count: Int = 12): List<File> =
        (1..count).map { index ->
            val padded = index.toString().padStart(2, '0')
            when (index % 3) {
                1 -> getOrCreateSamplePng(context, "bp_shared_item_$padded.png")
                2 -> getOrCreateSamplePdf(context, "bp_shared_item_$padded.pdf")
                else -> getOrCreateSampleTextFile(context, "bp_shared_item_$padded.txt")
            }
        }

    fun buildSingleFileShareIntent(
        context: Context,
        targetPackage: String,
        file: File,
        mimeType: String,
    ): Intent {
        val uri: Uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file)
        context.grantUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent(Intent.ACTION_SEND).apply {
            component = ComponentName(targetPackage, "$targetPackage.DetailsActivity")
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("shared_file", uri)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK,
            )
        }
    }

    fun buildSharedTextIntent(
        targetPackage: String,
        text: String,
    ): Intent =
        Intent(Intent.ACTION_SEND).apply {
            component = ComponentName(targetPackage, "$targetPackage.DetailsActivity")
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }

    fun buildMultiFileShareIntent(
        context: Context,
        targetPackage: String,
        files: List<File>,
    ): Intent {
        val uris = files.map { file ->
            FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, file).also { uri ->
                context.grantUriPermission(
                    targetPackage,
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        val clip = ClipData.newRawUri("shared_files", uris.first()).apply {
            uris.drop(1).forEach { uri -> addItem(ClipData.Item(uri)) }
        }
        return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            component = ComponentName(targetPackage, "$targetPackage.DetailsActivity")
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            clipData = clip
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TASK,
            )
        }
    }
}
