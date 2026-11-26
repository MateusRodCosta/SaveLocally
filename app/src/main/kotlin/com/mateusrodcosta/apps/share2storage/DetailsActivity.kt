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
import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.ReportDrawnWhen
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import com.mateusrodcosta.apps.share2storage.core.AppConstants
import com.mateusrodcosta.apps.share2storage.domain.entity.UriData
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsContentState
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsPreferencesState
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsScreen
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsScreenSavingFileFeedback
import com.mateusrodcosta.apps.share2storage.features.details.screens.DetailsViewModel
import com.mateusrodcosta.apps.share2storage.features.details.screens.MultiDetailsScreen
import com.mateusrodcosta.apps.share2storage.features.details.screens.PendingSingleTarget
import com.mateusrodcosta.apps.share2storage.features.details.utils.result.CreateDocumentWithInitialUri
import com.mateusrodcosta.apps.share2storage.service.SaveLocallyService
import org.koin.androidx.viewmodel.ext.android.viewModel
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

class DetailsActivity : ComponentActivity() {

    companion object {
        private const val TAG = "DetailsActivity"

        private const val KEY_HAS_AUTO_LAUNCHED = "has_auto_launched"
        private const val KEY_SELECTED_URIS = "selected_uris"

        private const val KEY_PENDING_SINGLE_URI = "pending_single_uri"
        private const val KEY_PENDING_SINGLE_NAME = "pending_single_name"
        private const val KEY_PENDING_SINGLE_MIME = "pending_single_mime"
        private const val KEY_PENDING_SINGLE_SIZE = "pending_single_size"
        private const val KEY_PENDING_SINGLE_FINISH = "pending_single_finish"

        private const val KEY_PENDING_MULTI_URIS = "pending_multi_uris"
        private const val KEY_PENDING_MULTI_NAMES = "pending_multi_names"
        private const val KEY_PENDING_MULTI_MIMES = "pending_multi_mimes"
        private const val KEY_PENDING_MULTI_SIZES = "pending_multi_sizes"
    }

    private val viewModel: DetailsViewModel by viewModel()

    private fun buildClipData(label: String, uris: List<Uri>): ClipData {
        val clip = ClipData.newRawUri(label, uris.first())
        for (i in 1 until uris.size) {
            clip.addItem(ClipData.Item(uris[i]))
        }
        return clip
    }

    private fun startSaveService(
        action: String,
        sourceGrantUris: List<Uri> = emptyList(),
        targetGrantUris: List<Uri> = emptyList(),
        setup: Intent.() -> Unit = {},
    ) {
        val sourceContentUris = sourceGrantUris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }
        val targetContentUris = targetGrantUris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }

        targetContentUris.forEach { uri ->
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                contentResolver.takePersistableUriPermission(uri, flags)
            }.onFailure { e ->
                Log.w(TAG, "takePersistableUriPermission failed for $uri", e)
            }
            runCatching {
                grantUriPermission(packageName, uri, flags)
            }.onFailure { e ->
                Log.w(TAG, "grantUriPermission failed for $uri", e)
            }
        }

        sourceContentUris.forEach { uri ->
            runCatching {
                grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.onFailure { e ->
                Log.w(TAG, "grantUriPermission for source failed for $uri", e)
            }
        }

        if (targetContentUris.isNotEmpty()) {
            val grantIntent = Intent(this, SaveLocallyService::class.java).apply {
                this.action = SaveLocallyService.ACTION_GRANT_URI
                clipData = buildClipData("targetUris", targetContentUris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            try {
                ContextCompat.startForegroundService(this, grantIntent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to send target URI grantIntent", e)
            }
        }

        val intent = Intent(this, SaveLocallyService::class.java).apply {
            this.action = action
            setup()

            if (sourceContentUris.isNotEmpty()) {
                clipData = buildClipData("sourceUris", sourceContentUris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else if (targetContentUris.isNotEmpty()) {
                clipData = buildClipData("targetUris", targetContentUris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        try {
            ContextCompat.startForegroundService(this, intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start foreground service", e)
            Toast.makeText(
                this,
                RResources.string.message_saved_file_failure,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    private val createFileLauncher: ActivityResultLauncher<CreateDocumentWithInitialUri.Input> =
        registerForActivityResult(CreateDocumentWithInitialUri()) { uri ->
            val pendingTarget = viewModel.consumePendingSingleTarget()
            val shouldFinishOnCancel = viewModel.preferencesState.value?.skipFileDetails == true

            try {
                if (uri == null) {
                    if (shouldFinishOnCancel) finish()
                    return@registerForActivityResult
                }

                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, flags)
                }
                runCatching {
                    grantUriPermission(packageName, uri, flags)
                }

                val content = viewModel.contentState.value
                if (content is DetailsContentState.SharedText) {
                    startSaveService(
                        action = SaveLocallyService.ACTION_SAVE_TEXT,
                        targetGrantUris = listOf(uri),
                    ) {
                        putExtra(SaveLocallyService.EXTRA_TEXT, content.text)
                        putExtra(SaveLocallyService.EXTRA_TARGET_URI, uri.toString())
                        putExtra(SaveLocallyService.EXTRA_FILE_NAME, content.uriData.displayName)
                    }
                    finish()
                } else {
                    val data = pendingTarget?.uriData
                        ?: (content as? DetailsContentState.SingleFile)?.uriData
                        ?: (content as? DetailsContentState.MultipleFiles)?.uriDataList?.firstOrNull()
                    val finishAfterSave = pendingTarget?.finishAfterSave
                        ?: (content !is DetailsContentState.MultipleFiles)

                    if (data != null && data.uri.isNotBlank()) {
                        startSaveService(
                            action = SaveLocallyService.ACTION_SAVE_FILE,
                            sourceGrantUris = listOf(data.uri.toUri()),
                            targetGrantUris = listOf(uri),
                        ) {
                            putExtra(SaveLocallyService.EXTRA_SOURCE_URI, data.uri)
                            putExtra(SaveLocallyService.EXTRA_TARGET_URI, uri.toString())
                            putExtra(SaveLocallyService.EXTRA_FILE_NAME, data.displayName)
                            putExtra(SaveLocallyService.EXTRA_FILE_SIZE, data.size)
                            putExtra(SaveLocallyService.EXTRA_MIME_TYPE, data.mimeType)
                        }
                        if (finishAfterSave) {
                            finish()
                        }
                    } else if (shouldFinishOnCancel) {
                        finish()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling createFileLauncher result", e)
                if (shouldFinishOnCancel) finish()
            }
        }

    private val createZipFileLauncher: ActivityResultLauncher<CreateDocumentWithInitialUri.Input> =
        registerForActivityResult(CreateDocumentWithInitialUri()) { zipUri ->
            val pendingList = viewModel.consumePendingMultiTarget()
            val shouldFinishOnCancel = viewModel.preferencesState.value?.skipFileDetails == true

            try {
                if (zipUri == null) {
                    if (shouldFinishOnCancel) finish()
                    return@registerForActivityResult
                }

                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatching {
                    contentResolver.takePersistableUriPermission(zipUri, flags)
                }
                runCatching {
                    grantUriPermission(packageName, zipUri, flags)
                }

                val uriDataList = pendingList
                    ?: (viewModel.contentState.value as? DetailsContentState.MultipleFiles)?.uriDataList
                    ?: emptyList()

                if (uriDataList.isNotEmpty()) {
                    saveZippedFiles(zipUri, uriDataList)
                } else if (shouldFinishOnCancel) {
                    finish()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling createZipFileLauncher result", e)
                if (shouldFinishOnCancel) finish()
            }
        }

    private val openFolderLauncher: ActivityResultLauncher<Uri?> =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { treeUri ->
            val pendingList = viewModel.consumePendingMultiTarget()
            val shouldFinishOnCancel = viewModel.preferencesState.value?.skipFileDetails == true

            try {
                if (treeUri == null) {
                    if (shouldFinishOnCancel) finish()
                    return@registerForActivityResult
                }

                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                runCatching {
                    contentResolver.takePersistableUriPermission(treeUri, flags)
                }
                runCatching {
                    grantUriPermission(packageName, treeUri, flags)
                }

                val uriDataList = pendingList
                    ?: (viewModel.contentState.value as? DetailsContentState.MultipleFiles)?.uriDataList
                    ?: emptyList()

                if (uriDataList.isNotEmpty()) {
                    saveMultipleFiles(
                        locationUriString = treeUri.toString(),
                        uriDataList = uriDataList,
                        targetGrantUri = treeUri,
                    )
                } else if (shouldFinishOnCancel) {
                    finish()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling openFolderLauncher result", e)
                if (shouldFinishOnCancel) finish()
            }
        }

    private fun saveSingleFileDirectly(
        locationUriString: String,
        data: UriData,
        finishAfterSave: Boolean = true,
    ) {
        val targetUri = locationUriString.takeIf { it != AppConstants.MEDIASTORE_DOWNLOADS_URI }?.toUri()
        startSaveService(
            action = SaveLocallyService.ACTION_SAVE_FILE,
            sourceGrantUris = listOf(data.uri.toUri()),
            targetGrantUris = listOfNotNull(targetUri),
        ) {
            putExtra(SaveLocallyService.EXTRA_SOURCE_URI, data.uri)
            putExtra(SaveLocallyService.EXTRA_LOCATION_URI, locationUriString)
            putExtra(SaveLocallyService.EXTRA_FILE_NAME, data.displayName)
            putExtra(SaveLocallyService.EXTRA_FILE_SIZE, data.size)
            putExtra(SaveLocallyService.EXTRA_MIME_TYPE, data.mimeType)
        }
        if (finishAfterSave) {
            finish()
        }
    }

    private fun saveMultipleFiles(
        locationUriString: String,
        uriDataList: List<UriData>,
        targetGrantUri: Uri? = null,
    ) {
        val sourceUris = ArrayList(uriDataList.map { it.uri })
        val fileNames = ArrayList(uriDataList.map { it.displayName })
        val fileSizes = uriDataList.map { it.size }.toLongArray()
        val mimeTypes = ArrayList(uriDataList.map { it.mimeType })
        val resolvedTargetUri = targetGrantUri
            ?: locationUriString.takeIf { it != AppConstants.MEDIASTORE_DOWNLOADS_URI }?.toUri()

        if (sourceUris.isNotEmpty()) {
            startSaveService(
                action = SaveLocallyService.ACTION_SAVE_MULTIPLE_FILES,
                sourceGrantUris = uriDataList.map { it.uri.toUri() },
                targetGrantUris = listOfNotNull(resolvedTargetUri),
            ) {
                putExtra(SaveLocallyService.EXTRA_LOCATION_URI, locationUriString)
                putStringArrayListExtra(SaveLocallyService.EXTRA_SOURCE_URIS, sourceUris)
                putStringArrayListExtra(SaveLocallyService.EXTRA_FILE_NAMES, fileNames)
                putExtra(SaveLocallyService.EXTRA_FILE_SIZES, fileSizes)
                putStringArrayListExtra(SaveLocallyService.EXTRA_MIME_TYPES, mimeTypes)
            }
        }
        finish()
    }

    private fun saveZippedFiles(targetZipUri: Uri, uriDataList: List<UriData>) {
        val sourceUris = uriDataList.map { it.uri }
        val fileNames = uriDataList.map { it.displayName }
        val defaultZipName = getString(RResources.string.save_as_zip_default_filename) + ".zip"

        startSaveService(
            action = SaveLocallyService.ACTION_SAVE_ZIPPED_FILES,
            sourceGrantUris = uriDataList.map { it.uri.toUri() },
            targetGrantUris = listOf(targetZipUri),
        ) {
            putStringArrayListExtra(SaveLocallyService.EXTRA_SOURCE_URIS, ArrayList(sourceUris))
            putStringArrayListExtra(SaveLocallyService.EXTRA_FILE_NAMES, ArrayList(fileNames))
            putExtra(SaveLocallyService.EXTRA_TARGET_URI, targetZipUri.toString())
            putExtra(SaveLocallyService.EXTRA_FILE_NAME, defaultZipName)
        }
        finish()
    }

    private fun launchSaveAction(
        selectedItems: List<UriData>?,
        asZip: Boolean,
        preferences: DetailsPreferencesState,
    ) {
        val content = viewModel.contentState.value
        val defaultLocation = preferences.defaultSaveLocation
        val skipPicker = preferences.skipFilePicker
        val initialUri = defaultLocation
            ?.takeIf { it != AppConstants.MEDIASTORE_DOWNLOADS_URI }
            ?.toUri()
        val zipDefaultName = getString(RResources.string.save_as_zip_default_filename) + ".zip"

        if (content is DetailsContentState.SharedText) {
            if (skipPicker && defaultLocation != null) {
                val targetUri = defaultLocation.takeIf { it != AppConstants.MEDIASTORE_DOWNLOADS_URI }?.toUri()
                startSaveService(
                    action = SaveLocallyService.ACTION_SAVE_TEXT,
                    targetGrantUris = listOfNotNull(targetUri),
                ) {
                    putExtra(SaveLocallyService.EXTRA_TEXT, content.text)
                    putExtra(SaveLocallyService.EXTRA_LOCATION_URI, defaultLocation)
                    putExtra(SaveLocallyService.EXTRA_FILE_NAME, content.uriData.displayName)
                }
                finish()
            } else {
                createFileLauncher.launch(
                    CreateDocumentWithInitialUri.Input(
                        content.uriData.displayName,
                        content.uriData.mimeType,
                        initialUri,
                    )
                )
            }
            return
        }

        if (selectedItems != null && selectedItems.size == 1) {
            val singleItem = selectedItems.first()
            val finishAfterSave = content !is DetailsContentState.MultipleFiles
            if (skipPicker && defaultLocation != null) {
                saveSingleFileDirectly(
                    locationUriString = defaultLocation,
                    data = singleItem,
                    finishAfterSave = finishAfterSave,
                )
            } else {
                viewModel.setPendingSingleTarget(
                    target = singleItem,
                    finishAfterSave = finishAfterSave,
                )
                createFileLauncher.launch(
                    CreateDocumentWithInitialUri.Input(
                        singleItem.displayName,
                        singleItem.mimeType,
                        initialUri,
                    )
                )
            }
            return
        }

        val multiList = selectedItems
            ?: (content as? DetailsContentState.MultipleFiles)?.uriDataList

        if (!multiList.isNullOrEmpty() && multiList.size > 1) {
            if (asZip) {
                if (skipPicker && defaultLocation != null) {
                    val targetUri = defaultLocation.takeIf { it != AppConstants.MEDIASTORE_DOWNLOADS_URI }?.toUri()
                    startSaveService(
                        action = SaveLocallyService.ACTION_SAVE_ZIPPED_FILES,
                        sourceGrantUris = multiList.map { it.uri.toUri() },
                        targetGrantUris = listOfNotNull(targetUri),
                    ) {
                        putExtra(SaveLocallyService.EXTRA_LOCATION_URI, defaultLocation)
                        putStringArrayListExtra(SaveLocallyService.EXTRA_SOURCE_URIS, ArrayList(multiList.map { it.uri }))
                        putStringArrayListExtra(SaveLocallyService.EXTRA_FILE_NAMES, ArrayList(multiList.map { it.displayName }))
                        putExtra(SaveLocallyService.EXTRA_FILE_NAME, zipDefaultName)
                    }
                    finish()
                } else {
                    viewModel.setPendingMultiTarget(multiList)
                    createZipFileLauncher.launch(
                        CreateDocumentWithInitialUri.Input(
                            zipDefaultName,
                            "application/zip",
                            initialUri,
                        )
                    )
                }
            } else {
                if (skipPicker && defaultLocation != null) {
                    saveMultipleFiles(defaultLocation, multiList)
                } else {
                    viewModel.setPendingMultiTarget(multiList)
                    openFolderLauncher.launch(initialUri)
                }
            }
            return
        }

        if (content is DetailsContentState.SingleFile) {
            val singleItem = content.uriData
            if (skipPicker && defaultLocation != null) {
                saveSingleFileDirectly(defaultLocation, singleItem)
            } else {
                viewModel.setPendingSingleTarget(singleItem)
                createFileLauncher.launch(
                    CreateDocumentWithInitialUri.Input(
                        singleItem.displayName,
                        singleItem.mimeType,
                        initialUri,
                    )
                )
            }
        }
    }


    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_HAS_AUTO_LAUNCHED, viewModel.hasAutoLaunched)

        if (viewModel.contentState.value is DetailsContentState.MultipleFiles) {
            outState.putStringArrayList(KEY_SELECTED_URIS, ArrayList(viewModel.selectedUris.value))
        }

        viewModel.pendingSingleTarget?.let { pending ->
            val target = pending.uriData
            outState.putString(KEY_PENDING_SINGLE_URI, target.uri)
            outState.putString(KEY_PENDING_SINGLE_NAME, target.displayName)
            outState.putString(KEY_PENDING_SINGLE_MIME, target.mimeType)
            outState.putLong(KEY_PENDING_SINGLE_SIZE, target.size)
            outState.putBoolean(KEY_PENDING_SINGLE_FINISH, pending.finishAfterSave)
        }

        viewModel.pendingMultiTarget?.let { targets ->
            outState.putStringArrayList(KEY_PENDING_MULTI_URIS, ArrayList(targets.map { it.uri }))
            outState.putStringArrayList(KEY_PENDING_MULTI_NAMES, ArrayList(targets.map { it.displayName }))
            outState.putStringArrayList(KEY_PENDING_MULTI_MIMES, ArrayList(targets.map { it.mimeType }))
            outState.putLongArray(KEY_PENDING_MULTI_SIZES, targets.map { it.size }.toLongArray())
        }
    }

    private fun restoreViewModelState(savedInstanceState: Bundle) {
        val hasAutoLaunched = savedInstanceState.getBoolean(KEY_HAS_AUTO_LAUNCHED, false)
        val selectedUris = savedInstanceState.getStringArrayList(KEY_SELECTED_URIS)?.toSet()

        val pendingSingleUri = savedInstanceState.getString(KEY_PENDING_SINGLE_URI)
        val pendingSingle = if (pendingSingleUri != null) {
            PendingSingleTarget(
                uriData = UriData(
                    uri = pendingSingleUri,
                    displayName = savedInstanceState.getString(KEY_PENDING_SINGLE_NAME) ?: "file",
                    mimeType = savedInstanceState.getString(KEY_PENDING_SINGLE_MIME) ?: "*/*",
                    size = savedInstanceState.getLong(KEY_PENDING_SINGLE_SIZE, -1L),
                ),
                finishAfterSave = savedInstanceState.getBoolean(KEY_PENDING_SINGLE_FINISH, true),
            )
        } else null

        val multiUris = savedInstanceState.getStringArrayList(KEY_PENDING_MULTI_URIS)
        val multiNames = savedInstanceState.getStringArrayList(KEY_PENDING_MULTI_NAMES)
        val multiMimes = savedInstanceState.getStringArrayList(KEY_PENDING_MULTI_MIMES)
        val multiSizes = savedInstanceState.getLongArray(KEY_PENDING_MULTI_SIZES)
        val pendingMulti = if (
            multiUris != null &&
            multiNames != null &&
            multiMimes != null &&
            multiSizes != null &&
            multiUris.size == multiNames.size &&
            multiUris.size == multiMimes.size &&
            multiUris.size == multiSizes.size
        ) {
            multiUris.indices.map { i ->
                UriData(
                    uri = multiUris[i],
                    displayName = multiNames[i],
                    mimeType = multiMimes[i],
                    size = multiSizes[i],
                )
            }
        } else null

        viewModel.restoreSavedState(
            hasAutoLaunched = hasAutoLaunched,
            selectedUris = selectedUris,
            pendingSingleTarget = pendingSingle,
            pendingMultiTarget = pendingMulti,
        )
    }

    private fun checkNotificationPermission() {
        val notificationsEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED && NotificationManagerCompat.from(this).areNotificationsEnabled()
        } else {
            NotificationManagerCompat.from(this).areNotificationsEnabled()
        }

        if (!notificationsEnabled) {
            Toast.makeText(
                applicationContext,
                RResources.string.message_notification_permission_check_denied,
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (savedInstanceState == null) {
            checkNotificationPermission()
            if (viewModel.contentState.value is DetailsContentState.Idle) {
                handleIntent(intent)
            }
        } else if (viewModel.contentState.value is DetailsContentState.Idle) {
            restoreViewModelState(savedInstanceState)
            handleIntent(intent)
        }

        setContent {
            val preferences by viewModel.preferencesState.collectAsState()
            val contentState by viewModel.contentState.collectAsState()

            ReportDrawnWhen {
                preferences != null &&
                    contentState !is DetailsContentState.Idle &&
                    contentState !is DetailsContentState.Loading
            }

            val loadedPreferences = preferences
            if (loadedPreferences != null) {
                if (loadedPreferences.skipFileDetails) {
                    LaunchedEffect(loadedPreferences, contentState) {
                        when (contentState) {
                            is DetailsContentState.SingleFile,
                            is DetailsContentState.MultipleFiles,
                            is DetailsContentState.SharedText -> {
                                if (!viewModel.hasAutoLaunched) {
                                    viewModel.markAutoLaunched()
                                    launchSaveAction(null, false, loadedPreferences)
                                }
                            }

                            is DetailsContentState.Empty -> {
                                Toast.makeText(
                                    this@DetailsActivity,
                                    RResources.string.no_file_found,
                                    Toast.LENGTH_LONG,
                                ).show()
                                finish()
                            }

                            is DetailsContentState.Idle,
                            is DetailsContentState.Loading -> Unit
                        }
                    }
                    DetailsScreenSavingFileFeedback()
                } else {
                    if (contentState is DetailsContentState.MultipleFiles) {
                        MultiDetailsScreen(
                            detailsViewModel = viewModel,
                            launchFilePicker = { selectedList, asZip ->
                                launchSaveAction(selectedList, asZip, loadedPreferences)
                            },
                        )
                    } else {
                        DetailsScreen(
                            detailsViewModel = viewModel,
                            launchFilePicker = {
                                launchSaveAction(null, false, loadedPreferences)
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        checkNotificationPermission()
        viewModel.resetForNewIntent()
        handleIntent(intent)
    }

    private fun extractClipDataUris(intent: Intent): List<Uri> {
        val clipData = intent.clipData ?: return emptyList()
        return buildList {
            for (i in 0 until clipData.itemCount) {
                clipData.getItemAt(i)?.uri?.let { add(it) }
            }
        }
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) {
            viewModel.setEmptyContent()
            return
        }

        val action = intent.action
        val type = intent.type

        when (action) {
            Intent.ACTION_SEND_MULTIPLE -> {
                val streamUris = IntentCompat.getParcelableArrayListExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java,
                )?.takeIf { it.isNotEmpty() } ?: extractClipDataUris(intent)

                if (streamUris.isNotEmpty()) {
                    viewModel.loadMetadataList(streamUris.map { it.toString() })
                } else {
                    viewModel.setEmptyContent()
                }
            }

            Intent.ACTION_SEND -> {
                val streamUri = IntentCompat.getParcelableExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java,
                )

                if (streamUri != null) {
                    viewModel.loadMetadata(streamUri.toString())
                } else if (type?.startsWith("text/plain", ignoreCase = true) == true) {
                    val extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
                    if (extraText != null) {
                        viewModel.setSharedText(extraText)
                    } else {
                        val fallbackUri = extractClipDataUris(intent).firstOrNull()
                        if (fallbackUri != null) {
                            viewModel.loadMetadata(fallbackUri.toString())
                        } else {
                            viewModel.setEmptyContent()
                        }
                    }
                } else {
                    val fallbackUri = extractClipDataUris(intent).firstOrNull()
                    if (fallbackUri != null) {
                        viewModel.loadMetadata(fallbackUri.toString())
                    } else {
                        viewModel.setEmptyContent()
                    }
                }
            }

            Intent.ACTION_VIEW -> {
                val viewUri = intent.data ?: extractClipDataUris(intent).firstOrNull()
                if (viewUri != null) {
                    viewModel.loadMetadata(viewUri.toString())
                } else {
                    viewModel.setEmptyContent()
                }
            }

            else -> viewModel.setEmptyContent()
        }
    }
}
