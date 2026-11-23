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

package com.mateusrodcosta.apps.share2storage.data.repository

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.system.Os
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.mateusrodcosta.apps.share2storage.core.AppConstants
import com.mateusrodcosta.apps.share2storage.domain.entity.UriData
import com.mateusrodcosta.apps.share2storage.domain.exception.InsufficientStorageException
import com.mateusrodcosta.apps.share2storage.domain.repository.FileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream

@Single
class FileRepositoryImpl(private val context: Context) : FileRepository {

    private val contentResolver: ContentResolver = context.contentResolver

    companion object {
        private const val TAG = "FileRepositoryImpl"

        private const val BUFFER_SIZE = 65536 // 64 KB
    }

    override suspend fun saveFile(
        sourceUriString: String,
        targetUriString: String,
        totalBytes: Long,
        onProgress: ((bytesCopied: Long, totalBytes: Long) -> Unit)?
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            val sourceUri = runCatching { sourceUriString.toUri() }.getOrNull()
            val targetUri = targetUriString.toUri()
            var outputStreamOpened = false

            runCatching {
                val size = totalBytes.takeIf { it >= 0L } ?: -1L
                if (size > 0L) {
                    val availableFreeBytes = getAvailableFreeBytes(targetUri)
                    if (availableFreeBytes in 0..<size) {
                        throw InsufficientStorageException(requiredBytes = size, availableBytes = availableFreeBytes)
                    }
                }

                val actualSourceUri = sourceUri
                    ?: throw IllegalArgumentException("Invalid sourceUri: $sourceUriString")

                val inputStream = if (isVirtualFile(actualSourceUri)) {
                    getInputStreamForVirtualFile(actualSourceUri)
                } else {
                    contentResolver.openInputStream(actualSourceUri)
                }

                contentResolver.openOutputStream(targetUri, "wt")?.use { outputStream ->
                    outputStreamOpened = true
                    inputStream?.use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        var bytesCopied = 0L
                        var bytesRead: Int
                        while (input.read(buffer).also { bytesRead = it } >= 0) {
                            coroutineContext.ensureActive()
                            outputStream.write(buffer, 0, bytesRead)
                            bytesCopied += bytesRead
                            onProgress?.invoke(bytesCopied, size)
                        }
                    } ?: throw IOException("Could not open input stream: $sourceUriString")
                } ?: throw IOException("Could not open target output stream for URI: $targetUri")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isMediaStoreUri(targetUri)) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    runCatching { contentResolver.update(targetUri, values, null, null) }
                }
                Unit
            }.onFailure { e ->
                if (outputStreamOpened || isMediaStoreUri(targetUri)) {
                    deleteFile(targetUri, sourceUri)
                }
                if (e is CancellationException) throw e
            }
        }

    override suspend fun saveText(text: String, targetUriString: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val targetUri = targetUriString.toUri()
            var outputStreamOpened = false

            runCatching {
                contentResolver.openOutputStream(targetUri, "wt")?.use { outputStream ->
                    outputStreamOpened = true
                    outputStream.write(text.toByteArray(Charsets.UTF_8))
                } ?: throw IOException("Could not open target output stream for URI: $targetUri")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isMediaStoreUri(targetUri)) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    runCatching { contentResolver.update(targetUri, values, null, null) }
                }
                Unit
            }.onFailure { e ->
                if (outputStreamOpened || isMediaStoreUri(targetUri)) {
                    deleteFile(targetUri)
                }
                if (e is CancellationException) throw e
            }
        }

    override suspend fun saveZippedFiles(
        files: List<Pair<String, String>>,
        targetZipUriString: String,
        onProgress: ((bytesCopied: Long, totalBytes: Long, currentFileName: String) -> Unit)?
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            val targetZipUri = targetZipUriString.toUri()
            var outputStreamOpened = false

            runCatching {
                val totalInputBytes = files.sumOf { (sourceUriString, _) ->
                    getFileMetadata(sourceUriString).getOrNull()?.size?.coerceAtLeast(0L) ?: 0L
                }
                if (totalInputBytes > 0L) {
                    val availableFreeBytes = getAvailableFreeBytes(targetZipUri)
                    if (availableFreeBytes in 0..<totalInputBytes) {
                        throw InsufficientStorageException(requiredBytes = totalInputBytes, availableBytes = availableFreeBytes)
                    }
                }

                val outputStream = contentResolver.openOutputStream(targetZipUri, "wt")
                    ?: throw IOException("Could not open target output stream for ZIP URI: $targetZipUri")
                outputStreamOpened = true

                var totalBytesWritten = 0L
                val buffer = ByteArray(BUFFER_SIZE)
                val usedEntryNames = mutableSetOf<String>()

                val bufferedOut = java.io.BufferedOutputStream(outputStream)
                val zipOut = java.util.zip.ZipOutputStream(bufferedOut)

                try {
                    files.forEach { (sourceUriString, rawFileName) ->
                        coroutineContext.ensureActive()
                        val sourceUri = sourceUriString.toUri()
                        val inputStream = if (isVirtualFile(sourceUri)) {
                            getInputStreamForVirtualFile(sourceUri)
                        } else {
                            contentResolver.openInputStream(sourceUri)
                        } ?: throw IOException("Could not open input stream for: $sourceUriString")

                        inputStream.use { input ->
                            val sanitizedName = rawFileName
                                .replace('/', '_')
                                .replace('\\', '_')
                                .replace(Regex("[\\p{Cntrl}]"), "_")
                                .trim()
                                .let { if (it == "." || it == ".." || it.isBlank()) "file" else it }

                            val uniqueName = getUniqueZipEntryName(sanitizedName, usedEntryNames)
                            usedEntryNames.add(uniqueName)

                            val zipEntry = java.util.zip.ZipEntry(uniqueName).apply {
                                time = System.currentTimeMillis()
                            }
                            zipOut.putNextEntry(zipEntry)

                            var bytesRead: Int
                            while (input.read(buffer).also { bytesRead = it } >= 0) {
                                coroutineContext.ensureActive()
                                zipOut.write(buffer, 0, bytesRead)
                                totalBytesWritten += bytesRead
                                onProgress?.invoke(totalBytesWritten, totalInputBytes, uniqueName)
                            }
                            zipOut.closeEntry()
                        }
                    }
                    zipOut.finish()
                    zipOut.flush()
                    bufferedOut.flush()
                } finally {
                    runCatching { zipOut.close() }
                    runCatching { bufferedOut.close() }
                    runCatching { outputStream.close() }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isMediaStoreUri(targetZipUri)) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    runCatching { contentResolver.update(targetZipUri, values, null, null) }
                }
                Unit
            }.onFailure { e ->
                if (outputStreamOpened || isMediaStoreUri(targetZipUri)) {
                    deleteFile(targetZipUri)
                }
                if (e is CancellationException) throw e
            }
        }

    private fun isMediaStoreUri(uri: Uri): Boolean {
        return uri.authority == MediaStore.AUTHORITY
    }

    private fun deleteFile(targetUri: Uri, sourceUri: Uri? = null) {
        if (sourceUri != null && targetUri == sourceUri) {
            Log.w(TAG, "Skipping delete: targetUri is identical to sourceUri ($targetUri)")
            return
        }

        runCatching {
            var deleted = false
            if (DocumentsContract.isDocumentUri(context, targetUri) || DocumentsContract.isTreeUri(targetUri)) {
                runCatching {
                    deleted = DocumentsContract.deleteDocument(contentResolver, targetUri)
                }
            }

            if (!deleted) {
                runCatching {
                    contentResolver.delete(targetUri, null, null)
                }
            }
        }.onFailure { e ->
            Log.w(TAG, "Could not delete partially written file: $targetUri", e)
        }
    }

    private fun getUniqueZipEntryName(fileName: String, usedNames: Set<String>): String {
        if (!usedNames.contains(fileName)) return fileName

        val dotIndex = fileName.lastIndexOf('.')
        val nameWithoutExtension = if (dotIndex != -1) fileName.substring(0, dotIndex) else fileName
        val extension = if (dotIndex != -1) fileName.substring(dotIndex) else ""

        var counter = 1
        var candidateName: String
        do {
            candidateName = "$nameWithoutExtension ($counter)$extension"
            counter++
        } while (usedNames.contains(candidateName))

        return candidateName
    }

    override suspend fun createTargetUri(
        locationUriString: String,
        displayName: String,
        mimeType: String
    ): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolvedMimeType = if (mimeType.isBlank() || mimeType == "*/*") {
                    val ext = displayName.substringAfterLast('.', "").lowercase()
                    if (ext.isNotEmpty()) {
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                    } else {
                        "application/octet-stream"
                    }
                } else {
                    mimeType
                }

                if (locationUriString == AppConstants.MEDIASTORE_DOWNLOADS_URI && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                        put(MediaStore.MediaColumns.MIME_TYPE, resolvedMimeType)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val insertedUri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IOException("Could not insert entry into MediaStore Downloads for $displayName")
                    insertedUri.toString()
                } else {
                    val locationUri = locationUriString.toUri()
                    val dir = DocumentFile.fromTreeUri(context, locationUri)
                        ?: throw IOException("Could not resolve document tree for URI: $locationUriString")

                    val targetDisplayName = if (displayName.contains('.')) {
                        val nameExt = displayName.substringAfterLast('.').lowercase()
                        val defaultExt = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolvedMimeType)?.lowercase()
                        if (defaultExt != null && nameExt != defaultExt && MimeTypeMap.getSingleton().getMimeTypeFromExtension(nameExt) == resolvedMimeType) {
                            displayName.substringBeforeLast('.') + "." + defaultExt
                        } else {
                            displayName
                        }
                    } else {
                        displayName
                    }

                    val createdFile = dir.createFile(resolvedMimeType, targetDisplayName)
                        ?: throw IOException("Could not create file $targetDisplayName in tree $locationUriString")
                    createdFile.uri.toString()
                }
            }
        }

    override suspend fun getFileMetadata(uriString: String): Result<UriData> =
        withContext(Dispatchers.IO) {
            runCatching {
                val uri = uriString.toUri()

                if (uri.scheme == ContentResolver.SCHEME_FILE) {
                    val file = uri.path?.let { File(it) }
                    val displayName = file?.name?.takeIf { it.isNotBlank() }
                        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
                        ?: "file"
                    val extension = displayName.substringAfterLast('.', "").lowercase()
                    val mimeType = extension.takeIf { it.isNotEmpty() }
                        ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
                        ?: "*/*"
                    val size = if (file != null && file.exists()) file.length() else -1L
                    return@runCatching UriData(uriString, displayName, mimeType, size)
                }

                val type = runCatching { contentResolver.getType(uri) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "*/*"

                val fallbackName = uri.lastPathSegment
                    ?.substringAfterLast('/')
                    ?.takeIf { it.isNotBlank() }
                    ?: "file"

                val projection = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
                val cursor = try {
                    contentResolver.query(uri, projection, null, null, null)
                } catch (e: SecurityException) {
                    throw e
                } catch (_: Exception) {
                    null
                }

                val (displayName, size) = cursor?.use {
                    if (!it.moveToFirst()) {
                        fallbackName to -1L
                    } else {
                        val nameIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = it.getColumnIndex(OpenableColumns.SIZE)
                        val name = if (nameIndex != -1 && !it.isNull(nameIndex)) {
                            it.getString(nameIndex)?.takeIf { s -> s.isNotBlank() } ?: fallbackName
                        } else {
                            fallbackName
                        }
                        val s = if (sizeIndex != -1 && !it.isNull(sizeIndex)) {
                            it.getLong(sizeIndex)
                        } else {
                            -1L
                        }
                        name to s
                    }
                } ?: (fallbackName to -1L)

                UriData(uriString, displayName, type, size)
            }
        }

    private fun isVirtualFile(uri: Uri): Boolean {
        if (!DocumentsContract.isDocumentUri(context, uri)) return false

        val cursor: Cursor = contentResolver.query(
            uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null
        ) ?: return false

        val flags = cursor.use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        return flags and DocumentsContract.Document.FLAG_VIRTUAL_DOCUMENT != 0
    }

    private fun getAvailableFreeBytes(uri: Uri): Long {
        val safBytes = runCatching {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val stats = Os.fstatvfs(pfd.fileDescriptor)
                stats.f_bavail * stats.f_frsize
            }
        }.getOrNull()

        if (safBytes != null && safBytes >= 0L) {
            return safBytes
        }

        val isPrimaryStorage = (uri.authority == "com.android.externalstorage.documents" &&
                (uri.path?.contains("primary", ignoreCase = true) == true ||
                runCatching { DocumentsContract.getDocumentId(uri).startsWith("primary:", ignoreCase = true) }.getOrDefault(false))) ||
                (uri.authority == MediaStore.AUTHORITY) ||
                (uri.authority == "com.android.providers.downloads.documents")

        if (isPrimaryStorage) {
            return runCatching {
                val statFs = StatFs(Environment.getExternalStorageDirectory().path)
                statFs.availableBytes
            }.getOrDefault(-1L)
        }

        return -1L
    }

    @Throws(IOException::class)
    private fun getInputStreamForVirtualFile(
        uri: Uri,
    ): InputStream? {
        val openableMimeTypes = contentResolver.getStreamTypes(uri, "*/*")
        if (openableMimeTypes.isNullOrEmpty()) throw FileNotFoundException("No stream types found for virtual file: $uri")

        return contentResolver.openTypedAssetFileDescriptor(uri, openableMimeTypes[0], null)
            ?.createInputStream()
    }
}
