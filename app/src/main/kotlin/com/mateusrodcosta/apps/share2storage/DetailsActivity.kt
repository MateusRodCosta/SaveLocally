/*
 *     Copyright (C) 2022 - 2026 Mateus Rodrigues Costa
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

package com.mateusrodcosta.apps.share2storage

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import com.mateusrodcosta.apps.share2storage.core.AppConstants
import com.mateusrodcosta.apps.share2storage.domain.entity.UriData
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsScreen
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsScreenSavingFileFeedback
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsViewModel
import com.mateusrodcosta.apps.share2storage.features.details.screens.MultiDetailsScreen
import com.mateusrodcosta.apps.share2storage.features.details.utils.result.CreateDocumentWithInitialUri
import com.mateusrodcosta.apps.share2storage.service.SaveLocallyService
import org.koin.androidx.viewmodel.ext.android.viewModel
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

class DetailsActivity : ComponentActivity() {

    private val viewModel: DetailsViewModel by viewModel()

    private var sharedContent: CharSequence? = null
    private var sourceFileUri: Uri? = null
    private var sourceFileUriList: List<Uri>? = null

    private fun startSaveService(
        action: String,
        setup: Intent.() -> Unit = {},
    ) {
        val intent = Intent(this, SaveLocallyService::class.java).apply {
            this.action = action
            setup()
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (e: Exception) {
            Log.e("DetailsActivity", "Failed to start foreground service", e)
            Toast.makeText(
                this,
                RResources.string.message_saved_file_failure,
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private val createFileLauncher: ActivityResultLauncher<CreateDocumentWithInitialUri.Input> =
        registerForActivityResult(CreateDocumentWithInitialUri()) { uri ->
            try {
                uri?.let { targetUri ->
                    if (sharedContent != null) {
                        startSaveService(SaveLocallyService.ACTION_SAVE_TEXT) {
                            putExtra(SaveLocallyService.EXTRA_TEXT, sharedContent.toString())
                            putExtra(SaveLocallyService.EXTRA_TARGET_URI, targetUri.toString())
                        }
                        finish()
                    } else {
                        val sourceUri = sourceFileUri
                        val data = viewModel.uriData.value
                            ?: viewModel.uriDataList.value?.firstOrNull()
                            ?: sourceUri?.let { UriData(uri = it.toString(), displayName = it.lastPathSegment ?: "file", size = 0L, mimeType = contentResolver.getType(it) ?: "*/*") }
                            ?: UriData(uri = "", displayName = "file", size = 0L, mimeType = "*/*")

                        startSaveService(SaveLocallyService.ACTION_SAVE_FILE) {
                            putExtra(SaveLocallyService.EXTRA_SOURCE_URI, sourceUri.toString())
                            putExtra(SaveLocallyService.EXTRA_TARGET_URI, targetUri.toString())
                            putExtra(SaveLocallyService.EXTRA_FILE_NAME, data.displayName)
                            putExtra(SaveLocallyService.EXTRA_FILE_SIZE, data.size)
                            putExtra(SaveLocallyService.EXTRA_MIME_TYPE, data.mimeType)
                        }
                        finish()
                    }
                } ?: run {
                    if (viewModel.skipFileDetails.value == true) finish()
                }
            } catch (e: Exception) {
                Log.e("DetailsActivity", "Error handling createFileLauncher result", e)
                if (viewModel.skipFileDetails.value == true) finish()
            }
        }

    private var pendingSelectedUriDataList: List<UriData>? = null

    private val createZipFileLauncher: ActivityResultLauncher<CreateDocumentWithInitialUri.Input> =
        registerForActivityResult(CreateDocumentWithInitialUri()) { zipUri ->
            try {
                zipUri?.let { targetZipUri ->
                    val uriDataList = pendingSelectedUriDataList ?: viewModel.uriDataList.value
                    if (!uriDataList.isNullOrEmpty()) {
                        saveZippedFiles(targetZipUri, uriDataList)
                    } else {
                        val fallbackList = sourceFileUriList?.map { uri ->
                            UriData(
                                uri = uri.toString(),
                                displayName = uri.lastPathSegment ?: "file",
                                size = 0L,
                                mimeType = contentResolver.getType(uri) ?: "*/*"
                            )
                        } ?: emptyList()
                        if (fallbackList.isNotEmpty()) {
                            saveZippedFiles(targetZipUri, fallbackList)
                        } else {
                            if (viewModel.skipFileDetails.value == true) finish()
                        }
                    }
                } ?: run {
                    if (viewModel.skipFileDetails.value == true) finish()
                }
            } catch (e: Exception) {
                Log.e("DetailsActivity", "Error handling createZipFileLauncher result", e)
                if (viewModel.skipFileDetails.value == true) finish()
            }
        }

    private val openFolderLauncher: ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
            try {
                treeUri?.let { folderUri ->
                    val uriDataList = pendingSelectedUriDataList ?: viewModel.uriDataList.value
                    if (!uriDataList.isNullOrEmpty()) {
                        saveMultipleFiles(folderUri.toString(), uriDataList)
                    } else {
                        val fallbackList = sourceFileUriList?.map { uri ->
                            UriData(
                                uri = uri.toString(),
                                displayName = uri.lastPathSegment ?: "file",
                                size = 0L,
                                mimeType = contentResolver.getType(uri) ?: "*/*"
                            )
                        } ?: emptyList()
                        if (fallbackList.isNotEmpty()) {
                            saveMultipleFiles(folderUri.toString(), fallbackList)
                        } else {
                            if (viewModel.skipFileDetails.value == true) finish()
                        }
                    }
                } ?: run {
                    if (viewModel.skipFileDetails.value == true) finish()
                }
            } catch (e: Exception) {
                Log.e("DetailsActivity", "Error handling openFolderLauncher result", e)
                if (viewModel.skipFileDetails.value == true) finish()
            }
        }

    private fun saveMultipleFiles(locationUriString: String, uriDataList: List<UriData>) {
        val sourceUris = ArrayList(uriDataList.map { it.uri })
        val fileNames = ArrayList(uriDataList.map { it.displayName })
        val fileSizes = uriDataList.map { it.size }.toLongArray()
        val mimeTypes = ArrayList(uriDataList.map { it.mimeType })

        if (sourceUris.isNotEmpty()) {
            startSaveService(SaveLocallyService.ACTION_SAVE_MULTIPLE_FILES) {
                putExtra(SaveLocallyService.EXTRA_LOCATION_URI, locationUriString)
                putStringArrayListExtra(SaveLocallyService.EXTRA_SOURCE_URIS, sourceUris)
                putStringArrayListExtra(SaveLocallyService.EXTRA_FILE_NAMES, fileNames)
                putExtra(SaveLocallyService.EXTRA_FILE_SIZES, fileSizes)
                putStringArrayListExtra(SaveLocallyService.EXTRA_MIME_TYPES, mimeTypes)
            }
            finish()
        } else {
            finish()
        }
    }

    private fun saveZippedFiles(targetZipUri: Uri, uriDataList: List<UriData>) {
        val sourceUris = uriDataList.map { it.uri }
        val fileNames = uriDataList.map { it.displayName }
        val defaultZipName = getString(RResources.string.save_as_zip_default_filename) + ".zip"

        startSaveService(SaveLocallyService.ACTION_SAVE_ZIPPED_FILES) {
            putStringArrayListExtra(SaveLocallyService.EXTRA_SOURCE_URIS, ArrayList(sourceUris))
            putStringArrayListExtra(SaveLocallyService.EXTRA_FILE_NAMES, ArrayList(fileNames))
            putExtra(SaveLocallyService.EXTRA_TARGET_URI, targetZipUri.toString())
            putExtra(SaveLocallyService.EXTRA_FILE_NAME, defaultZipName)
        }
        finish()
    }

    private fun checkNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                Toast.makeText(
                    this,
                    RResources.string.message_notification_permission_check_denied,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        checkNotificationPermission()
        handleIntent(intent)

        setContent {
            val uriData by viewModel.uriData.collectAsState()
            val uriDataList by viewModel.uriDataList.collectAsState()
            val skipDetails by viewModel.skipFileDetails.collectAsState()
            val skipPicker by viewModel.skipFilePicker.collectAsState()
            val defaultLocation by viewModel.defaultSaveLocation.collectAsState()

            val launchFilePicker = { selectedItems: List<UriData>?, asZip: Boolean ->
                val data = uriData
                val dataList = selectedItems ?: uriDataList
                val initialUri = defaultLocation?.takeIf { it != AppConstants.MEDIASTORE_DOWNLOADS_URI }?.toUri()
                val zipDefaultName = getString(RResources.string.save_as_zip_default_filename) + ".zip"

                when {
                    sharedContent != null -> createFileLauncher.launch(
                        CreateDocumentWithInitialUri.Input(
                            "text.txt",
                            "text/plain",
                            initialUri
                        )
                    )

                    !dataList.isNullOrEmpty() && dataList.size > 1 -> {
                        pendingSelectedUriDataList = dataList
                        if (asZip) {
                            val location = defaultLocation
                            if (skipPicker == true && location != null) {
                                startSaveService(SaveLocallyService.ACTION_SAVE_ZIPPED_FILES) {
                                    putExtra(SaveLocallyService.EXTRA_LOCATION_URI, location)
                                    putStringArrayListExtra(SaveLocallyService.EXTRA_SOURCE_URIS, ArrayList(dataList.map { it.uri }))
                                    putStringArrayListExtra(SaveLocallyService.EXTRA_FILE_NAMES, ArrayList(dataList.map { it.displayName }))
                                    putExtra(SaveLocallyService.EXTRA_FILE_NAME, zipDefaultName)
                                }
                                finish()
                            } else {
                                createZipFileLauncher.launch(
                                    CreateDocumentWithInitialUri.Input(
                                        zipDefaultName,
                                        "application/zip",
                                        initialUri
                                    )
                                )
                            }
                        } else {
                            if (skipPicker == true && defaultLocation != null) {
                                saveMultipleFiles(defaultLocation!!, dataList)
                            } else {
                                openFolderLauncher.launch(initialUri)
                            }
                        }
                    }

                    data != null -> {
                        if (skipPicker == true && defaultLocation != null) {
                            startSaveService(SaveLocallyService.ACTION_SAVE_FILE) {
                                putExtra(SaveLocallyService.EXTRA_SOURCE_URI, sourceFileUri.toString())
                                putExtra(SaveLocallyService.EXTRA_LOCATION_URI, defaultLocation)
                                putExtra(SaveLocallyService.EXTRA_FILE_NAME, data.displayName)
                                putExtra(SaveLocallyService.EXTRA_FILE_SIZE, data.size)
                                putExtra(SaveLocallyService.EXTRA_MIME_TYPE, data.mimeType)
                            }
                            finish()
                        } else {
                            createFileLauncher.launch(
                                CreateDocumentWithInitialUri.Input(
                                    data.displayName,
                                    data.mimeType,
                                    initialUri
                                )
                            )
                        }
                    }
                }
            }

            // Wait for skipDetails to be loaded from preferences
            if (skipDetails != null) {
                if (skipDetails == true) {
                    LaunchedEffect(uriData, uriDataList, sharedContent, skipPicker, defaultLocation) {
                        if ((uriData != null || uriDataList != null || sharedContent != null) && skipPicker != null) {
                            launchFilePicker(null, false)
                        }
                    }
                    DetailsScreenSavingFileFeedback()
                } else {
                    if (!uriDataList.isNullOrEmpty() && uriDataList!!.size > 1) {
                        MultiDetailsScreen(
                            detailsViewModel = viewModel,
                            launchFilePicker = { selectedList, asZip -> launchFilePicker(selectedList, asZip) }
                        )
                    } else {
                        DetailsScreen(
                            detailsViewModel = viewModel,
                            launchFilePicker = { launchFilePicker(null, false) }
                        )
                    }
                }
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        val intent = intent ?: return
        val action = intent.action
        val type = intent.type

        val extraText = if (action == Intent.ACTION_SEND && type == "text/plain") {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
        } else null

        if (extraText != null) {
            sharedContent = extraText
        } else {
            if (action == Intent.ACTION_SEND_MULTIPLE) {
                val streamUris = IntentCompat.getParcelableArrayListExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java
                )
                if (!streamUris.isNullOrEmpty()) {
                    sourceFileUriList = streamUris
                    sourceFileUri = streamUris.firstOrNull()
                    viewModel.loadMetadataList(streamUris.map { it.toString() })
                }
            } else {
                sourceFileUri = when (action) {
                    Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
                        intent,
                        Intent.EXTRA_STREAM,
                        Uri::class.java
                    )

                    Intent.ACTION_VIEW -> intent.data
                    else -> null
                }

                sourceFileUri?.let { uri ->
                    sourceFileUriList = listOf(uri)
                    viewModel.loadMetadata(uri.toString())
                }
            }
        }
    }
}
