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

package com.mateusrodcosta.apps.share2storage.core.ui.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.exifinterface.media.ExifInterface
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.mateusrodcosta.apps.share2storage.core.ui.model.MediaThumbnail

class ThumbnailFetcher(
    private val context: Context,
    private val data: MediaThumbnail
) : Fetcher {

    override suspend fun fetch(): FetchResult? {
        return try {
            val resolvedMimeType = runCatching {
                context.contentResolver.getType(data.uri)
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: data.mimeType

            val primaryType = resolvedMimeType.substringBefore('/')

            val bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                runCatching {
                    context.contentResolver.loadThumbnail(data.uri, data.size, null)
                }.getOrNull() ?: fetchFallbackBitmap(resolvedMimeType, primaryType)
            } else {
                fetchFallbackBitmap(resolvedMimeType, primaryType)
            }

            bitmap?.let {
                ImageFetchResult(
                    image = it.asImage(),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFallbackBitmap(mimeType: String, primaryType: String): Bitmap? {
        return when {
            primaryType == "video" -> {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        context.contentResolver.openFileDescriptor(data.uri, "r")?.use { pfd ->
                            retriever.setDataSource(pfd.fileDescriptor)
                            retriever.getScaledFrameAtTime(
                                -1L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                data.size.width,
                                data.size.height
                            ) ?: retriever.frameAtTime
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrNull()
            }

            primaryType == "audio" -> {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        context.contentResolver.openFileDescriptor(data.uri, "r")?.use { pfd ->
                            retriever.setDataSource(pfd.fileDescriptor)
                            val picture = retriever.embeddedPicture
                            picture?.let { bytes ->
                                val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOptions)
                                val sampleSize = ThumbnailUtils.calculateInSampleSize(
                                    boundsOptions, data.size.width, data.size.height
                                )
                                val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
                            }
                        }
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrNull()
            }

            mimeType == "application/pdf" -> {
                runCatching {
                    context.contentResolver.openFileDescriptor(data.uri, "r")?.use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            if (renderer.pageCount > 0) {
                                renderer.openPage(0).use { page ->
                                    val pageWidth = page.width.toFloat()
                                    val pageHeight = page.height.toFloat()
                                    if (pageWidth <= 0f || pageHeight <= 0f) return@use null
                                    val scale = minOf(
                                        data.size.width.toFloat() / pageWidth,
                                        data.size.height.toFloat() / pageHeight,
                                        1f
                                    )
                                    val targetWidth = (pageWidth * scale).toInt().coerceAtLeast(1)
                                    val targetHeight = (pageHeight * scale).toInt().coerceAtLeast(1)
                                    createBitmap(targetWidth, targetHeight).also { bitmap ->
                                        bitmap.eraseColor(android.graphics.Color.WHITE)
                                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    }
                                }
                            } else null
                        }
                    }
                }.getOrNull()
            }

            else -> {
                if (primaryType != "image" && mimeType != "application/octet-stream" && mimeType != "*/*") {
                    return null
                }
                runCatching {
                    val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(data.uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, boundsOptions)
                    }

                    if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
                        return null
                    }

                    val sampleSize = ThumbnailUtils.calculateInSampleSize(
                        boundsOptions, data.size.width, data.size.height
                    )

                    val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val decodedBitmap = context.contentResolver.openInputStream(data.uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOptions)
                    }

                    decodedBitmap?.let { bitmap ->
                        val (matrix, needsTransform) = context.contentResolver.openInputStream(data.uri)?.use { stream ->
                            val exif = ExifInterface(stream)
                            val matrix = android.graphics.Matrix()
                            var transform = true
                            when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                                ExifInterface.ORIENTATION_TRANSPOSE -> {
                                    matrix.postRotate(90f)
                                    matrix.postScale(-1f, 1f)
                                }
                                ExifInterface.ORIENTATION_TRANSVERSE -> {
                                    matrix.postRotate(270f)
                                    matrix.postScale(-1f, 1f)
                                }
                                else -> transform = false
                            }
                            matrix to transform
                        } ?: (android.graphics.Matrix() to false)

                        if (needsTransform) {
                            val transformed = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                            if (transformed != bitmap) {
                                bitmap.recycle()
                            }
                            transformed
                        } else {
                            bitmap
                        }
                    }
                }.getOrNull()
            }
        }
    }

    class Factory(private val context: Context) : Fetcher.Factory<MediaThumbnail> {
        override fun create(
            data: MediaThumbnail,
            options: Options,
            imageLoader: ImageLoader
        ): Fetcher {
            return ThumbnailFetcher(context, data)
        }
    }
}

class MediaThumbnailKeyer : Keyer<MediaThumbnail> {
    override fun key(data: MediaThumbnail, options: Options): String {
        return "${data.uri}_${data.size.width}x${data.size.height}"
    }
}
