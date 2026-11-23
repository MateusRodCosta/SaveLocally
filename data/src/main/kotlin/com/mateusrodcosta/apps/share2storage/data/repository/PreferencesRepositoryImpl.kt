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

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import com.mateusrodcosta.apps.share2storage.core.AppConstants
import com.mateusrodcosta.apps.share2storage.data.utils.SharedPreferenceUtils
import com.mateusrodcosta.apps.share2storage.data.utils.getTypedValue
import com.mateusrodcosta.apps.share2storage.domain.repository.PreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Single

@Single
class PreferencesRepositoryImpl(private val context: Context) : PreferencesRepository {

    private val packageManager: PackageManager = context.packageManager
    private val packageName: String = context.packageName
    private val contentResolver: ContentResolver = context.contentResolver
    private val sharedPreferences: SharedPreferences by lazy {
        SharedPreferenceUtils.getDefaultSharedPreferences(context)
    }

    private companion object SharedPreferenceKeys {
        const val DEFAULT_SAVE_LOCATION_KEY: String = "default_save_location"
        const val SKIP_FILE_PICKER_KEY: String = "skip_file_picker"
        const val SKIP_FILE_DETAILS_KEY: String = "skip_file_details"
        const val SHOW_FILE_PREVIEW_KEY: String = "show_file_preview"
        const val INTERCEPT_ACTION_VIEW_INTENTS_KEY: String = "intercept_action_view_intents"
    }

    override val defaultSaveLocation: Flow<String?> =
        preferenceFlow<String?>(DEFAULT_SAVE_LOCATION_KEY, null).map { locationString ->
            if (locationString == null || locationString == AppConstants.MEDIASTORE_DOWNLOADS_URI) {
                locationString
            } else {
                val uri = runCatching { android.net.Uri.parse(locationString) }.getOrNull()
                if (uri != null && uri.scheme == ContentResolver.SCHEME_CONTENT) {
                    val hasPersistedPermission = contentResolver.persistedUriPermissions.any {
                        it.uri == uri && it.isWritePermission
                    }
                    if (hasPersistedPermission) {
                        locationString
                    } else {
                        Log.w("PreferencesRepositoryImpl", "Persisted URI permission missing for $locationString; clearing.")
                        withContext(Dispatchers.IO) {
                            sharedPreferences.edit { remove(DEFAULT_SAVE_LOCATION_KEY) }
                        }
                        null
                    }
                } else {
                    locationString
                }
            }
        }.flowOn(Dispatchers.IO)

    override val skipFileDetails: Flow<Boolean> =
        preferenceFlow(
            SKIP_FILE_DETAILS_KEY,
            PreferencesRepository.SKIP_FILE_DETAILS_DEFAULT,
        )

    override val showFilePreview: Flow<Boolean> =
        preferenceFlow(
            SHOW_FILE_PREVIEW_KEY,
            PreferencesRepository.SHOW_FILE_PREVIEW_DEFAULT,
        )

    override val interceptActionViewIntents: Flow<Boolean> =
        preferenceFlow(
            INTERCEPT_ACTION_VIEW_INTENTS_KEY,
            PreferencesRepository.INTERCEPT_ACTION_VIEW_INTENTS_DEFAULT,
        )

    override val skipFilePicker: Flow<Boolean> =
        preferenceFlow(
            SKIP_FILE_PICKER_KEY,
            PreferencesRepository.SKIP_FILE_PICKER_DEFAULT,
        )

    private fun <T> preferenceFlow(key: String, defaultValue: T): Flow<T> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, changedKey ->
            if (key == changedKey) {
                trySend(prefs.getTypedValue(key, defaultValue))
            }
        }
        sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
        awaitClose { sharedPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.onStart {
        emit(sharedPreferences.getTypedValue(key, defaultValue))
    }.flowOn(Dispatchers.IO)

    override suspend fun setDefaultSaveLocation(saveLocation: String?) {
        withContext(Dispatchers.IO) {
            val currentSaveLocationString = sharedPreferences.getString(DEFAULT_SAVE_LOCATION_KEY, null)
            val currentSaveLocation = currentSaveLocationString?.let {
                runCatching { it.toUri() }.getOrNull()
            }

            val saveLocationUri = saveLocation?.let {
                runCatching { it.toUri() }.getOrNull()
            }

            if (currentSaveLocation != saveLocationUri) {
                if (saveLocationUri != null &&
                    saveLocationUri.scheme == ContentResolver.SCHEME_CONTENT &&
                    saveLocationUri.toString() != AppConstants.MEDIASTORE_DOWNLOADS_URI
                ) {
                    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    val alreadyPersisted = contentResolver.persistedUriPermissions.any {
                        it.uri == saveLocationUri && it.isWritePermission
                    }
                    if (!alreadyPersisted) {
                        val takeResult = runCatching {
                            contentResolver.takePersistableUriPermission(saveLocationUri, flags)
                        }
                        if (takeResult.isFailure) {
                            Log.e(
                                "PreferencesRepositoryImpl",
                                "Failed to take persistable URI permission for $saveLocationUri",
                                takeResult.exceptionOrNull(),
                            )
                            return@withContext
                        }
                    }
                }

                currentSaveLocation?.let { oldUri ->
                    if (oldUri.scheme == ContentResolver.SCHEME_CONTENT &&
                        oldUri.toString() != AppConstants.MEDIASTORE_DOWNLOADS_URI
                    ) {
                        contentResolver.persistedUriPermissions.find { it.uri == oldUri }?.let { permission ->
                            val flags = (if (permission.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or
                                (if (permission.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)

                            runCatching {
                                contentResolver.releasePersistableUriPermission(oldUri, flags)
                            }
                        }
                    }
                }
            }

            sharedPreferences.edit {
                if (saveLocation != null) putString(DEFAULT_SAVE_LOCATION_KEY, saveLocation)
                else remove(DEFAULT_SAVE_LOCATION_KEY)
            }
        }
    }

    override suspend fun setSkipFileDetails(skipDetails: Boolean) {
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putBoolean(SKIP_FILE_DETAILS_KEY, skipDetails)
            }
        }
    }

    override suspend fun setShowFilePreview(showPreview: Boolean) {
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putBoolean(SHOW_FILE_PREVIEW_KEY, showPreview)
            }
        }
    }

    override suspend fun setInterceptActionViewIntents(interceptIntents: Boolean) {
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putBoolean(INTERCEPT_ACTION_VIEW_INTENTS_KEY, interceptIntents)
            }

            runCatching {
                val component = ComponentName(
                    packageName,
                    "com.mateusrodcosta.apps.share2storage.DetailsActivityActionViewIntentInterceptor",
                )
                packageManager.setComponentEnabledSetting(
                    component,
                    if (interceptIntents) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }.onFailure { e ->
                Log.e("PreferencesRepositoryImpl", "updateInterceptActionViewIntents error", e)
            }
        }
    }

    override suspend fun setSkipFilePicker(skipPicker: Boolean) {
        withContext(Dispatchers.IO) {
            sharedPreferences.edit {
                putBoolean(SKIP_FILE_PICKER_KEY, skipPicker)
            }
        }
    }
}
