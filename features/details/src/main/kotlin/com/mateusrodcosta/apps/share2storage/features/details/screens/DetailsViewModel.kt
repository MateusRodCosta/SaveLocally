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

package com.mateusrodcosta.apps.share2storage.features.details.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.mateusrodcosta.apps.share2storage.domain.entity.UriData
import com.mateusrodcosta.apps.share2storage.domain.repository.PreferencesRepository
import com.mateusrodcosta.apps.share2storage.domain.usecases.GetFileMetadataUseCase
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

data class DetailsPreferencesState(
    val defaultSaveLocation: String?,
    val skipFilePicker: Boolean,
    val skipFileDetails: Boolean,
    val showFilePreview: Boolean,
)

sealed interface DetailsContentState {
    data object Idle : DetailsContentState
    data object Loading : DetailsContentState
    data class SingleFile(val uriData: UriData) : DetailsContentState
    data class MultipleFiles(val uriDataList: List<UriData>) : DetailsContentState
    data class SharedText(val text: String, val uriData: UriData) : DetailsContentState
    data object Empty : DetailsContentState
}

data class PendingSingleTarget(
    val uriData: UriData,
    val finishAfterSave: Boolean = true,
)

@KoinViewModel
class DetailsViewModel(
    preferencesRepository: PreferencesRepository,
    private val getFileMetadataUseCase: GetFileMetadataUseCase,
) : ViewModel() {

    val preferencesState: StateFlow<DetailsPreferencesState?> = combine(
        preferencesRepository.defaultSaveLocation,
        preferencesRepository.skipFilePicker,
        preferencesRepository.skipFileDetails,
        preferencesRepository.showFilePreview,
    ) { defaultLocation, skipPicker, skipDetails, showPreview ->
        DetailsPreferencesState(
            defaultSaveLocation = defaultLocation,
            skipFilePicker = skipPicker,
            skipFileDetails = skipDetails,
            showFilePreview = showPreview,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _contentState = MutableStateFlow<DetailsContentState>(DetailsContentState.Idle)
    val contentState: StateFlow<DetailsContentState> = _contentState.asStateFlow()

    private val _selectedUris = MutableStateFlow<Set<String>>(emptySet())
    val selectedUris: StateFlow<Set<String>> = _selectedUris.asStateFlow()

    private var hasRestoredSelection: Boolean = false
    private var loadJob: Job? = null

    var hasAutoLaunched: Boolean = false
        private set

    var pendingSingleTarget: PendingSingleTarget? = null
        private set

    var pendingMultiTarget: List<UriData>? = null
        private set

    fun markAutoLaunched() {
        hasAutoLaunched = true
    }

    fun setPendingSingleTarget(target: UriData, finishAfterSave: Boolean = true) {
        pendingSingleTarget = PendingSingleTarget(
            uriData = target,
            finishAfterSave = finishAfterSave,
        )
    }

    fun consumePendingSingleTarget(): PendingSingleTarget? {
        val target = pendingSingleTarget
        pendingSingleTarget = null
        return target
    }

    fun setPendingMultiTarget(targets: List<UriData>?) {
        pendingMultiTarget = targets
    }

    fun consumePendingMultiTarget(): List<UriData>? {
        val targets = pendingMultiTarget
        pendingMultiTarget = null
        return targets
    }

    fun restoreSavedState(
        hasAutoLaunched: Boolean,
        selectedUris: Set<String>?,
        pendingSingleTarget: PendingSingleTarget?,
        pendingMultiTarget: List<UriData>?,
    ) {
        this.hasAutoLaunched = hasAutoLaunched
        if (selectedUris != null) {
            _selectedUris.value = selectedUris
            hasRestoredSelection = true
        }
        this.pendingSingleTarget = pendingSingleTarget
        this.pendingMultiTarget = pendingMultiTarget
    }

    fun resetForNewIntent() {
        loadJob?.cancel()
        loadJob = null
        hasAutoLaunched = false
        hasRestoredSelection = false
        pendingSingleTarget = null
        pendingMultiTarget = null
        _selectedUris.value = emptySet()
        _contentState.value = DetailsContentState.Idle
    }

    fun setSharedText(text: String, fileName: String = "text.txt") {
        loadJob?.cancel()
        val sizeBytes = text.toByteArray(Charsets.UTF_8).size.toLong()
        _contentState.value = DetailsContentState.SharedText(
            text = text,
            uriData = UriData(
                uri = "",
                displayName = fileName,
                mimeType = "text/plain",
                size = sizeBytes,
            ),
        )
    }

    fun setEmptyContent() {
        loadJob?.cancel()
        _contentState.value = DetailsContentState.Empty
    }

    fun loadMetadata(uriString: String) {
        loadJob?.cancel()
        _contentState.value = DetailsContentState.Loading
        loadJob = viewModelScope.launch {
            getFileMetadataUseCase(uriString)
                .onSuccess { data ->
                    _contentState.value = DetailsContentState.SingleFile(data)
                }
                .onFailure {
                    _contentState.value = DetailsContentState.Empty
                }
        }
    }

    fun loadMetadataList(uriStrings: List<String>) {
        loadJob?.cancel()
        if (uriStrings.isEmpty()) {
            _contentState.value = DetailsContentState.Empty
            return
        }
        if (uriStrings.size == 1) {
            loadMetadata(uriStrings.first())
            return
        }

        _contentState.value = DetailsContentState.Loading
        loadJob = viewModelScope.launch {
            val list = coroutineScope {
                uriStrings.map { uriString ->
                    async { getFileMetadataUseCase(uriString).getOrNull() }
                }.awaitAll().filterNotNull()
            }
            when {
                list.isEmpty() -> _contentState.value = DetailsContentState.Empty
                list.size == 1 -> _contentState.value = DetailsContentState.SingleFile(list.first())
                else -> {
                    val allUris = list.map { it.uri }.toSet()
                    if (hasRestoredSelection) {
                        _selectedUris.value = _selectedUris.value.intersect(allUris)
                        hasRestoredSelection = false
                    } else {
                        _selectedUris.value = allUris
                    }
                    _contentState.value = DetailsContentState.MultipleFiles(list)
                }
            }
        }
    }

    fun toggleSelection(uri: String) {
        val current = _selectedUris.value
        _selectedUris.value = if (uri in current) current - uri else current + uri
    }

    fun toggleSelectAll() {
        val list = (_contentState.value as? DetailsContentState.MultipleFiles)?.uriDataList ?: return
        val allUris = list.map { it.uri }.toSet()
        _selectedUris.value = if (_selectedUris.value.size == allUris.size) {
            emptySet()
        } else {
            allUris
        }
    }
}
