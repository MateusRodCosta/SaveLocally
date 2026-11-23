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

package com.mateusrodcosta.apps.share2storage.service

import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.DocumentsContract
import android.text.format.Formatter
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.net.toUri
import com.mateusrodcosta.apps.share2storage.DetailsActivity
import com.mateusrodcosta.apps.share2storage.R
import com.mateusrodcosta.apps.share2storage.domain.exception.InsufficientStorageException
import com.mateusrodcosta.apps.share2storage.domain.usecases.CreateTargetUriUseCase
import com.mateusrodcosta.apps.share2storage.domain.usecases.SaveFileUseCase
import com.mateusrodcosta.apps.share2storage.domain.usecases.SaveZippedFilesUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

class SaveLocallyService : Service(), KoinComponent {

    private val saveFileUseCase: SaveFileUseCase by inject()
    private val saveZippedFilesUseCase: SaveZippedFilesUseCase by inject()
    private val createTargetUriUseCase: CreateTargetUriUseCase by inject()

    companion object {

        private const val TAG = "SaveLocallyService"

        private const val OLD_PROGRESS_CHANNEL_ID = "save_locally_in_progress_channel"
        private const val PROGRESS_CHANNEL_ID = "save_locally_in_progress_channel_v2"
        private const val RESULT_CHANNEL_ID = "save_locally_finished_channel"
        private const val PRIMARY_FOREGROUND_ID = 1000

        const val ACTION_SAVE_TEXT = "ACTION_SAVE_TEXT"
        const val ACTION_SAVE_FILE = "ACTION_SAVE_FILE"
        const val ACTION_SAVE_MULTIPLE_FILES = "ACTION_SAVE_MULTIPLE_FILES"
        const val ACTION_SAVE_ZIPPED_FILES = "ACTION_SAVE_ZIPPED_FILES"
        const val ACTION_CANCEL_SAVE = "ACTION_CANCEL_SAVE"
        const val ACTION_GRANT_URI = "ACTION_GRANT_URI"

        const val EXTRA_TEXT = "text"
        const val EXTRA_SOURCE_URI = "sourceUri"
        const val EXTRA_SOURCE_URIS = "sourceUris"
        const val EXTRA_TARGET_URI = "targetUri"
        const val EXTRA_TARGET_URIS = "targetUris"
        const val EXTRA_LOCATION_URI = "locationUri"

        const val EXTRA_FILE_NAME = "fileName"
        const val EXTRA_FILE_NAMES = "fileNames"
        const val EXTRA_FILE_SIZE = "fileSize"
        const val EXTRA_FILE_SIZES = "fileSizes"
        const val EXTRA_MIME_TYPE = "mimeType"
        const val EXTRA_MIME_TYPES = "mimeTypes"
        const val EXTRA_NOTIFICATION_ID = "notificationId"
    }

    private data class OperationResult(
        val result: Result<Unit>,
        val destinationUri: Uri?,
        val displayTitle: String,
    )

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobsCount = AtomicInteger(0)
    private val activeJobsMap = ConcurrentHashMap<Int, Job>()
    private val activeJobNotificationsMap = ConcurrentHashMap<Int, Notification>()
    private val notificationIdCounter = AtomicInteger(PRIMARY_FOREGROUND_ID)

    private fun createNotificationChannels() {
        val notificationManager = getSystemService(NotificationManager::class.java) ?: return

        runCatching {
            notificationManager.deleteNotificationChannel(OLD_PROGRESS_CHANNEL_ID)
        }

        val progressChannel = NotificationChannel(
            PROGRESS_CHANNEL_ID,
            getString(RResources.string.notification_channel_name_in_progress),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(RResources.string.notification_channel_description_in_progress)
            setShowBadge(false)
        }

        val resultChannel = NotificationChannel(
            RESULT_CHANNEL_ID,
            getString(RResources.string.notification_channel_name_finished),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = getString(RResources.string.notification_channel_description_finished)
        }

        notificationManager.createNotificationChannels(listOf(progressChannel, resultChannel))
    }

    private fun buildCancelPendingIntent(notificationId: Int): PendingIntent {
        val cancelIntent = Intent(this, SaveLocallyService::class.java).apply {
            action = ACTION_CANCEL_SAVE
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        return PendingIntent.getService(
            this,
            notificationId,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        Log.w(TAG, "Foreground service timed out for startId=$startId, fgsType=$fgsType")
        activeJobsMap.values.forEach { it.cancel() }
        activeJobsMap.clear()
        activeJobNotificationsMap.clear()
        activeJobsCount.set(0)

        val notificationManager = getSystemService(NotificationManager::class.java)
        val timeoutNotification = NotificationCompat.Builder(this, RESULT_CHANNEL_ID)
            .setContentTitle(getString(RResources.string.app_name))
            .setContentText(getString(RResources.string.message_saved_file_failure))
            .setSmallIcon(R.drawable.ic_notification)
            .setAutoCancel(true)
            .build()
        notificationManager?.notify(PRIMARY_FOREGROUND_ID + 99999, timeoutNotification)

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_GRANT_URI) {
            val progressNotification = NotificationCompat.Builder(this, PROGRESS_CHANNEL_ID)
                .setContentTitle(getString(RResources.string.app_name))
                .setContentText(getString(RResources.string.saving_file))
                .setSmallIcon(R.drawable.ic_notification)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setOngoing(true)
                .build()
            try {
                ServiceCompat.startForeground(
                    this,
                    PRIMARY_FOREGROUND_ID,
                    progressNotification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else 0,
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to start foreground on ACTION_GRANT_URI", e)
            }
            return START_NOT_STICKY
        }

        val notificationManager = getSystemService(NotificationManager::class.java)

        if (intent?.action == ACTION_CANCEL_SAVE) {
            val notificationIdToCancel = intent.getIntExtra(EXTRA_NOTIFICATION_ID, -1)
            if (notificationIdToCancel != -1) {
                val jobToCancel = activeJobsMap.remove(notificationIdToCancel)
                activeJobNotificationsMap.remove(notificationIdToCancel)
                jobToCancel?.cancel()
                notificationManager?.cancel(notificationIdToCancel)
                Toast.makeText(applicationContext, RResources.string.message_save_cancelled, Toast.LENGTH_SHORT).show()

                if (notificationIdToCancel == PRIMARY_FOREGROUND_ID) {
                    val nextActive = activeJobNotificationsMap.entries.firstOrNull()
                    if (nextActive != null) {
                        try {
                            ServiceCompat.startForeground(
                                this,
                                PRIMARY_FOREGROUND_ID,
                                nextActive.value,
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                                } else 0,
                            )
                            notificationManager?.cancel(nextActive.key)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to promote secondary job notification", e)
                        }
                    }
                }
            }

            if (activeJobsMap.isEmpty() && activeJobsCount.get() <= 0) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                notificationManager?.cancel(PRIMARY_FOREGROUND_ID)
                stopSelf()
            }
            return START_NOT_STICKY
        }

        Log.d(TAG, "onStartCommand: action=${intent?.action}, targetUri=${intent?.getStringExtra(EXTRA_TARGET_URI)}")

        val activeJobs = activeJobsCount.incrementAndGet()
        val notificationId = if (activeJobs == 1) PRIMARY_FOREGROUND_ID else notificationIdCounter.incrementAndGet()

        val initialFileName = intent?.getStringExtra(EXTRA_FILE_NAME) ?: getString(RResources.string.app_name)
        val cancelPendingIntent = buildCancelPendingIntent(notificationId)

        val progressNotification = NotificationCompat.Builder(this, PROGRESS_CHANNEL_ID)
            .setContentTitle(initialFileName)
            .setContentText(getString(RResources.string.saving_file))
            .setSmallIcon(R.drawable.ic_notification)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(
                R.drawable.ic_notification,
                getString(RResources.string.cancel_button),
                cancelPendingIntent,
            )
            .setOngoing(true)
            .build()

        activeJobNotificationsMap[notificationId] = progressNotification

        if (activeJobs == 1) {
            try {
                ServiceCompat.startForeground(
                    this,
                    PRIMARY_FOREGROUND_ID,
                    progressNotification,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                    } else 0,
                )
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start foreground service", e)
                activeJobsCount.decrementAndGet()
                activeJobNotificationsMap.remove(notificationId)
                stopSelf()
                return START_NOT_STICKY
            }
        } else {
            notificationManager?.notify(notificationId, progressNotification)
        }

        val job = serviceScope.launch {
            try {
                if (setOf(ACTION_SAVE_FILE, ACTION_SAVE_TEXT, ACTION_SAVE_ZIPPED_FILES, ACTION_SAVE_MULTIPLE_FILES).contains(intent?.action)) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(applicationContext, RResources.string.saving_file, Toast.LENGTH_SHORT).show()
                    }
                }

                val operationResult: OperationResult? = when (intent?.action) {
                    ACTION_SAVE_TEXT -> {
                        val text = intent.getStringExtra(EXTRA_TEXT)
                        var targetUri = intent.getStringExtra(EXTRA_TARGET_URI)
                        val locationUri = intent.getStringExtra(EXTRA_LOCATION_URI)
                        val fileName = intent.getStringExtra(EXTRA_FILE_NAME) ?: "text.txt"
                        Log.d(TAG, "Executing ACTION_SAVE_TEXT: targetUri=$targetUri, locationUri=$locationUri")

                        if (targetUri == null && locationUri != null) {
                            targetUri = createTargetUriUseCase(
                                locationUriString = locationUri,
                                displayName = fileName,
                                mimeType = "text/plain",
                            ).getOrNull()
                        }

                        val result = if (text != null && targetUri != null) {
                            saveFileUseCase.saveText(text, targetUri)
                        } else {
                            Log.e(TAG, "ACTION_SAVE_TEXT missing text or targetUri")
                            Result.failure(IllegalArgumentException("Missing text or targetUri"))
                        }

                        OperationResult(
                            result = result,
                            destinationUri = targetUri?.toUri(),
                            displayTitle = fileName,
                        )
                    }

                    ACTION_SAVE_FILE -> {
                        val sourceUri = intent.getStringExtra(EXTRA_SOURCE_URI)
                        var targetUri = intent.getStringExtra(EXTRA_TARGET_URI)
                        val locationUri = intent.getStringExtra(EXTRA_LOCATION_URI)
                        val fileName = intent.getStringExtra(EXTRA_FILE_NAME) ?: "file"
                        val fileSize = intent.getLongExtra(EXTRA_FILE_SIZE, -1L)
                        val mimeType = intent.getStringExtra(EXTRA_MIME_TYPE)

                        Log.d(TAG, "Executing ACTION_SAVE_FILE: sourceUri=$sourceUri, targetUri=$targetUri, locationUri=$locationUri, fileName=$fileName, fileSize=$fileSize, mimeType=$mimeType")

                        if (targetUri == null && locationUri != null) {
                            targetUri = createTargetUriUseCase(
                                locationUriString = locationUri,
                                displayName = fileName,
                                mimeType = mimeType ?: "*/*",
                            ).getOrNull()
                        }

                        val result = if (sourceUri != null && targetUri != null) {
                            var lastUpdateMs = 0L
                            val updateIntervalMs = 250L

                            saveFileUseCase.saveFile(sourceUri, targetUri, totalBytes = fileSize) { bytesCopied, totalBytes ->
                                val now = System.currentTimeMillis()
                                if (now - lastUpdateMs >= updateIntervalMs || (totalBytes > 0L && bytesCopied == totalBytes)) {
                                    lastUpdateMs = now

                                    val copiedStr = Formatter.formatShortFileSize(
                                        this@SaveLocallyService,
                                        bytesCopied,
                                    )
                                    val isIndeterminate = totalBytes <= 0L
                                    val progressText = if (isIndeterminate) {
                                        copiedStr
                                    } else {
                                        val totalStr = Formatter.formatShortFileSize(
                                            this@SaveLocallyService,
                                            totalBytes,
                                        )
                                        "$copiedStr / $totalStr"
                                    }

                                    val percent = if (totalBytes > 0L) {
                                        ((bytesCopied * 100) / totalBytes).toInt().coerceIn(0, 100)
                                    } else 0

                                    val updatedNotification =
                                        NotificationCompat.Builder(this@SaveLocallyService, PROGRESS_CHANNEL_ID)
                                            .setContentTitle(fileName)
                                            .setContentText(progressText)
                                            .setSmallIcon(R.drawable.ic_notification)
                                            .setPriority(NotificationCompat.PRIORITY_LOW)
                                            .setOnlyAlertOnce(true)
                                            .setSilent(true)
                                            .setProgress(if (isIndeterminate) 0 else 100, percent, isIndeterminate)
                                            .addAction(
                                                R.drawable.ic_notification,
                                                getString(RResources.string.cancel_button),
                                                cancelPendingIntent,
                                            )
                                            .setOngoing(true)
                                            .build()

                                    activeJobNotificationsMap[notificationId] = updatedNotification
                                    notificationManager?.notify(notificationId, updatedNotification)
                                }
                            }
                        } else {
                            Result.failure(IllegalArgumentException("Missing required EXTRA_SOURCE_URI or target location"))
                        }

                        OperationResult(
                            result = result,
                            destinationUri = targetUri?.toUri(),
                            displayTitle = fileName,
                        )
                    }

                    ACTION_SAVE_MULTIPLE_FILES -> {
                        val sourceUris = intent.getStringArrayListExtra(EXTRA_SOURCE_URIS)
                        val targetUris = intent.getStringArrayListExtra(EXTRA_TARGET_URIS)
                        val locationUri = intent.getStringExtra(EXTRA_LOCATION_URI)
                        val fileNames = intent.getStringArrayListExtra(EXTRA_FILE_NAMES)
                        val fileSizes = intent.getLongArrayExtra(EXTRA_FILE_SIZES)
                        val mimeTypes = intent.getStringArrayListExtra(EXTRA_MIME_TYPES)

                        Log.d(TAG, "Executing ACTION_SAVE_MULTIPLE_FILES: count=${sourceUris?.size}")

                        val result = if (
                            !sourceUris.isNullOrEmpty() &&
                            !fileNames.isNullOrEmpty() &&
                            fileSizes != null &&
                            sourceUris.size == fileNames.size
                        ) {
                            var overallSuccess = true
                            var firstError: Throwable? = null
                            val totalFiles = sourceUris.size
                            val savedUris = ArrayList<Uri>()

                            for (i in sourceUris.indices) {
                                coroutineContext.ensureActive()
                                val sourceUri = sourceUris[i]
                                val fileName = fileNames[i]
                                val fileSize = fileSizes.getOrNull(i) ?: -1L
                                val mime = mimeTypes?.getOrNull(i) ?: "*/*"

                                val targetUri = if (!targetUris.isNullOrEmpty() && i < targetUris.size) {
                                    targetUris[i]
                                } else if (locationUri != null) {
                                    createTargetUriUseCase(
                                        locationUriString = locationUri,
                                        displayName = fileName,
                                        mimeType = mime,
                                    ).getOrNull()
                                } else null

                                if (targetUri == null) {
                                    overallSuccess = false
                                    if (firstError == null) {
                                        firstError = IOException("Failed to create target document for $fileName")
                                    }
                                    continue
                                }

                                var lastUpdateMs = 0L
                                val updateIntervalMs = 250L

                                val saveRes = saveFileUseCase.saveFile(sourceUri, targetUri, totalBytes = fileSize) { bytesCopied, totalBytes ->
                                    val now = System.currentTimeMillis()
                                    if (now - lastUpdateMs >= updateIntervalMs || (totalBytes > 0L && bytesCopied == totalBytes)) {
                                        lastUpdateMs = now

                                        val copiedStr = Formatter.formatShortFileSize(
                                            this@SaveLocallyService,
                                            bytesCopied,
                                        )
                                        val isIndeterminate = totalBytes <= 0L
                                        val progressText = if (isIndeterminate) {
                                            "(${i + 1}/$totalFiles) $copiedStr"
                                        } else {
                                            val totalStr = Formatter.formatShortFileSize(
                                                this@SaveLocallyService,
                                                totalBytes,
                                            )
                                            "(${i + 1}/$totalFiles) $copiedStr / $totalStr"
                                        }

                                        val percent = if (totalBytes > 0L) {
                                            ((bytesCopied * 100) / totalBytes).toInt().coerceIn(0, 100)
                                        } else 0

                                        val updatedNotification =
                                            NotificationCompat.Builder(this@SaveLocallyService, PROGRESS_CHANNEL_ID)
                                                .setContentTitle(fileName)
                                                .setContentText(progressText)
                                                .setSmallIcon(R.drawable.ic_notification)
                                                .setPriority(NotificationCompat.PRIORITY_LOW)
                                                .setOnlyAlertOnce(true)
                                                .setSilent(true)
                                                .setProgress(if (isIndeterminate) 0 else 100, percent, isIndeterminate)
                                                .addAction(
                                                    R.drawable.ic_notification,
                                                    getString(RResources.string.cancel_button),
                                                    cancelPendingIntent,
                                                )
                                                .setOngoing(true)
                                                .build()

                                        activeJobNotificationsMap[notificationId] = updatedNotification
                                        notificationManager?.notify(notificationId, updatedNotification)
                                    }
                                }

                                if (saveRes.isSuccess) {
                                    savedUris.add(targetUri.toUri())
                                } else {
                                    overallSuccess = false
                                    if (firstError == null) {
                                        firstError = saveRes.exceptionOrNull()
                                    }
                                    val error = saveRes.exceptionOrNull()
                                    if (error is InsufficientStorageException || error is CancellationException) {
                                        break
                                    }
                                }
                            }

                            if (overallSuccess) {
                                Result.success(Unit)
                            } else {
                                Result.failure(firstError ?: Exception("Save files failed"))
                            }
                        } else {
                            Result.failure(IllegalArgumentException("Missing required params for multiple file saving"))
                        }

                        val summaryTitle = if (fileNames?.size == 1) {
                            fileNames.first()
                        } else if (!fileNames.isNullOrEmpty()) {
                            "${fileNames.size} files"
                        } else {
                            initialFileName
                        }

                        OperationResult(
                            result = result,
                            destinationUri = locationUri?.toUri() ?: targetUris?.firstOrNull()?.toUri(),
                            displayTitle = summaryTitle,
                        )
                    }

                    ACTION_SAVE_ZIPPED_FILES -> {
                        val sourceUris = intent.getStringArrayListExtra(EXTRA_SOURCE_URIS)
                        val fileNames = intent.getStringArrayListExtra(EXTRA_FILE_NAMES)
                        var targetUri = intent.getStringExtra(EXTRA_TARGET_URI)
                        val locationUri = intent.getStringExtra(EXTRA_LOCATION_URI)
                        val defaultZipName = intent.getStringExtra(EXTRA_FILE_NAME)
                            ?: (getString(RResources.string.save_as_zip_default_filename) + ".zip")

                        if (targetUri == null && locationUri != null) {
                            targetUri = createTargetUriUseCase(
                                locationUriString = locationUri,
                                displayName = defaultZipName,
                                mimeType = "application/zip",
                            ).getOrNull()
                        }

                        val result = if (!sourceUris.isNullOrEmpty() && !fileNames.isNullOrEmpty() && targetUri != null && sourceUris.size == fileNames.size) {
                            val files = sourceUris.zip(fileNames)
                            var lastUpdateMs = 0L
                            val updateIntervalMs = 250L

                            saveZippedFilesUseCase(files, targetUri) { bytesCopied, totalBytes, currentFileName ->
                                val now = System.currentTimeMillis()
                                if (now - lastUpdateMs >= updateIntervalMs || (totalBytes > 0L && bytesCopied == totalBytes)) {
                                    lastUpdateMs = now

                                    val copiedStr = Formatter.formatShortFileSize(
                                        this@SaveLocallyService,
                                        bytesCopied,
                                    )

                                    val progressText = if (totalBytes > 0L) {
                                        val totalStr = Formatter.formatShortFileSize(
                                            this@SaveLocallyService,
                                            totalBytes,
                                        )
                                        "$copiedStr / $totalStr — $currentFileName"
                                    } else {
                                        "$copiedStr — $currentFileName"
                                    }

                                    val percent = if (totalBytes > 0L) {
                                        ((bytesCopied * 100) / totalBytes).toInt().coerceIn(0, 100)
                                    } else 0

                                    val updatedNotification =
                                        NotificationCompat.Builder(this@SaveLocallyService, PROGRESS_CHANNEL_ID)
                                            .setContentTitle(initialFileName)
                                            .setContentText(progressText)
                                            .setSmallIcon(R.drawable.ic_notification)
                                            .setPriority(NotificationCompat.PRIORITY_LOW)
                                            .setOnlyAlertOnce(true)
                                            .setSilent(true)
                                            .setProgress(if (totalBytes > 0L) 100 else 0, percent, totalBytes <= 0L)
                                            .addAction(
                                                R.drawable.ic_notification,
                                                getString(RResources.string.cancel_button),
                                                cancelPendingIntent,
                                            )
                                            .setOngoing(true)
                                            .build()

                                    activeJobNotificationsMap[notificationId] = updatedNotification
                                    notificationManager?.notify(notificationId, updatedNotification)
                                }
                            }
                        } else {
                            Result.failure(IllegalArgumentException("Missing required params for zipping"))
                        }

                        OperationResult(
                            result = result,
                            destinationUri = targetUri?.toUri(),
                            displayTitle = defaultZipName,
                        )
                    }

                    else -> null
                }

                operationResult?.let { opResult ->
                    val saveResult = opResult.result
                    val exception = saveResult.exceptionOrNull()
                    if (exception is CancellationException) {
                        Log.i(TAG, "Save operation cancelled for action=${intent?.action}")
                        notificationManager?.cancel(notificationId)
                        return@launch
                    }

                    if (saveResult.isSuccess) {
                        Log.i(TAG, "Save operation succeeded for action=${intent?.action}, destinationUri=${opResult.destinationUri}")
                    } else {
                        Log.e(TAG, "Save operation failed for action=${intent?.action}, destinationUri=${opResult.destinationUri}", exception)
                    }

                    val isNoSpaceError = exception != null && (
                        exception is InsufficientStorageException ||
                        exception.message?.contains("Insufficient storage space", ignoreCase = true) == true ||
                        exception.message?.contains("ENOSPC", ignoreCase = true) == true ||
                        exception.message?.contains("No space left", ignoreCase = true) == true
                    )

                    val messageText = when {
                        saveResult.isSuccess -> getString(RResources.string.message_saved_file_success)
                        isNoSpaceError -> getString(RResources.string.message_saved_file_no_space)
                        else -> getString(RResources.string.message_saved_file_failure)
                    }

                    val resultNotificationId = notificationId + 10000

                    val completedNotificationBuilder = NotificationCompat.Builder(this@SaveLocallyService, RESULT_CHANNEL_ID)
                        .setContentTitle(opResult.displayTitle)
                        .setContentText(messageText)
                        .setSmallIcon(R.drawable.ic_notification)
                        .setAutoCancel(true)

                    if (saveResult.isSuccess && opResult.destinationUri != null) {
                        val openFolderIntent = buildOpenFolderIntent(opResult.destinationUri)

                        val openFolderPendingIntent = PendingIntent.getActivity(
                            this@SaveLocallyService,
                            resultNotificationId,
                            openFolderIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                        )

                        completedNotificationBuilder
                            .setContentIntent(openFolderPendingIntent)
                            .addAction(
                                R.drawable.ic_notification,
                                getString(RResources.string.open_location_button),
                                openFolderPendingIntent,
                            )
                    }

                    val completedNotification = completedNotificationBuilder.build()
                    notificationManager?.notify(resultNotificationId, completedNotification)
                    notificationManager?.cancel(notificationId)
                }
            } finally {
                activeJobsMap.remove(notificationId)
                activeJobNotificationsMap.remove(notificationId)
                val remainingJobs = activeJobsCount.decrementAndGet()

                if (notificationId == PRIMARY_FOREGROUND_ID && remainingJobs > 0) {
                    val nextActive = activeJobNotificationsMap.entries.firstOrNull()
                    if (nextActive != null) {
                        try {
                            ServiceCompat.startForeground(
                                this@SaveLocallyService,
                                PRIMARY_FOREGROUND_ID,
                                nextActive.value,
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                                } else 0,
                            )
                            notificationManager?.cancel(nextActive.key)
                        } catch (e: Exception) {
                            Log.e(TAG, "Failed to promote secondary job notification", e)
                        }
                    }
                }

                if (remainingJobs <= 0) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    notificationManager?.cancel(PRIMARY_FOREGROUND_ID)
                    stopSelf()
                }
            }
        }

        activeJobsMap[notificationId] = job

        return START_NOT_STICKY
    }

    private fun buildOpenFolderIntent(targetUri: Uri): Intent {
        val intent = runCatching {
            val isTreeUri = DocumentsContract.isTreeUri(targetUri)
            val isDocUri = DocumentsContract.isDocumentUri(this, targetUri)

            if (isTreeUri) {
                val docId = DocumentsContract.getDocumentId(targetUri)
                val parentDocId = if (docId.contains('/')) {
                    docId.substringBeforeLast('/')
                } else {
                    runCatching { DocumentsContract.getTreeDocumentId(targetUri) }.getOrDefault(docId)
                }
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(targetUri, parentDocId)
                Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(parentUri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                    clipData = ClipData.newRawUri("targetUri", targetUri)
                }
            } else if (isDocUri) {
                val docId = DocumentsContract.getDocumentId(targetUri)
                val authority = targetUri.authority ?: "com.android.externalstorage.documents"

                if (authority == "com.android.providers.downloads.documents" ||
                    docId.contains("Download", ignoreCase = true) ||
                    docId.startsWith("raw:")
                ) {
                    Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                } else {
                    val parentDocId = if (docId.contains('/')) {
                        docId.substringBeforeLast('/')
                    } else if (docId.contains(':')) {
                        docId.substringBefore(':') + ":"
                    } else null

                    if (parentDocId != null) {
                        val parentUri = DocumentsContract.buildDocumentUri(authority, parentDocId)
                        Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(parentUri, DocumentsContract.Document.MIME_TYPE_DIR)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                            clipData = ClipData.newRawUri("targetUri", targetUri)
                        }
                    } else {
                        Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                    }
                }
            } else {
                Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }.getOrElse {
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        if (intent.action == Intent.ACTION_VIEW && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val excludeComponents = arrayOf(
                ComponentName(this, "com.mateusrodcosta.apps.share2storage.DetailsActivityActionViewIntentInterceptor"),
                ComponentName(this, DetailsActivity::class.java),
            )
            val chooser = Intent.createChooser(intent, null).apply {
                putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, excludeComponents)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return chooser
        }

        return intent
    }

    override fun onBind(intent: Intent): IBinder? = null
}
