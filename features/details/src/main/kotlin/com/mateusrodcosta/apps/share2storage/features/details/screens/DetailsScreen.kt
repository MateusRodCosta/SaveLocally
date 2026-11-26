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

package com.mateusrodcosta.apps.share2storage.features.details.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.mateusrodcosta.apps.share2storage.core.TestTags
import com.mateusrodcosta.apps.share2storage.core.ui.theme.SaveLocallyTheme
import com.mateusrodcosta.apps.share2storage.core.ui.utils.shouldShowLandscape
import com.mateusrodcosta.apps.share2storage.domain.entity.UriData
import com.mateusrodcosta.apps.share2storage.features.details.model.SampleUriDataProvider
import com.mateusrodcosta.apps.share2storage.features.details.screens.shared.FileInfo
import com.mateusrodcosta.apps.share2storage.features.details.screens.shared.FilePreview
import com.mateusrodcosta.apps.share2storage.features.details.screens.shared.TextPreview
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

@Preview(apiLevel = 36, showSystemUi = true, showBackground = true)
@Composable
fun DetailsScreenPreview(@PreviewParameter(SampleUriDataProvider::class) uriData: UriData?) {
    DetailsScreen(uriData = uriData)
}

@Preview(apiLevel = 36, device = Devices.PIXEL_TABLET, showSystemUi = true, showBackground = true)
@Composable
fun DetailsScreenPreviewLandscape(@PreviewParameter(SampleUriDataProvider::class) uriData: UriData?) {
    DetailsScreen(uriData = uriData)
}

@Composable
fun DetailsScreen(
    detailsViewModel: DetailsViewModel? = null,
    uriData: UriData? = null,
    sharedText: String? = null,
    isLoading: Boolean = false,
    showFilePreview: Boolean = true,
    windowSizeClass: WindowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass,
    launchFilePicker: () -> Unit = {},
) {
    val contentState by detailsViewModel?.contentState?.collectAsState() ?: remember(uriData, sharedText, isLoading) {
        val previewState = when {
            isLoading -> DetailsContentState.Loading
            (sharedText != null) && (uriData != null) -> DetailsContentState.SharedText(sharedText, uriData)
            uriData != null -> DetailsContentState.SingleFile(uriData)
            else -> DetailsContentState.Empty
        }
        mutableStateOf(previewState)
    }
    val preferencesState by detailsViewModel?.preferencesState?.collectAsState()
        ?: remember(showFilePreview) {
            mutableStateOf(
                DetailsPreferencesState(
                    defaultSaveLocation = null,
                    skipFilePicker = false,
                    skipFileDetails = false,
                    showFilePreview = showFilePreview,
                ),
            )
        }

    val collectedShowFilePreview = preferencesState?.showFilePreview == true
    val canSave = contentState is DetailsContentState.SingleFile || contentState is DetailsContentState.SharedText

    val useLandscapeLayout = shouldShowLandscape(windowSizeClass)
    val fileDetailsLabel = stringResource(RResources.string.file_details)
    val saveButtonLabel = stringResource(RResources.string.save_button)
    val noFileFoundLabel = stringResource(RResources.string.no_file_found)

    SaveLocallyTheme {
        Scaffold(
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(TestTags.DETAILS_SCREEN),
            topBar = {
                TopAppBar(
                    title = { Text(fileDetailsLabel) },
                )
            },
            floatingActionButton = {
                if (canSave) {
                    FloatingActionButton(
                        modifier = Modifier
                            .testTag(TestTags.DETAILS_SAVE_FAB)
                            .windowInsetsPadding(
                                WindowInsets.systemBars.only(
                                    WindowInsetsSides.Horizontal
                                )
                            ),
                        onClick = { launchFilePicker() },
                        content = {
                            Icon(
                                Icons.Rounded.Download,
                                contentDescription = saveButtonLabel
                            )
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            },
        ) { paddingValues ->
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                when (val state = contentState) {
                    is DetailsContentState.Idle,
                    is DetailsContentState.Loading -> {
                        CircularProgressIndicator(
                            modifier = Modifier.testTag(TestTags.DETAILS_LOADING_INDICATOR),
                        )
                    }

                    is DetailsContentState.SingleFile -> {
                        if (useLandscapeLayout) {
                            FileDetailsLandscape(state.uriData, collectedShowFilePreview)
                        } else {
                            FileDetailsPortrait(state.uriData, collectedShowFilePreview)
                        }
                    }

                    is DetailsContentState.SharedText -> {
                        if (useLandscapeLayout) {
                            TextDetailsLandscape(state.text, state.uriData)
                        } else {
                            TextDetailsPortrait(state.text, state.uriData)
                        }
                    }

                    is DetailsContentState.Empty,
                    is DetailsContentState.MultipleFiles -> {
                        Text(
                            noFileFoundLabel,
                            style = MaterialTheme.typography.headlineMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FileDetailsPortrait(
    uriData: UriData,
    showFilePreview: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.DETAILS_SINGLE_FILE_CONTENT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1.0f)
        ) {
            FilePreview(
                uriData,
                showFilePreview = showFilePreview,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Box {
            FileInfo(uriData)
        }
    }
}

@Composable
fun FileDetailsLandscape(
    uriData: UriData,
    showFilePreview: Boolean
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.DETAILS_SINGLE_FILE_CONTENT),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1.0f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            FilePreview(
                uriData,
                showFilePreview = showFilePreview,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Box(modifier = Modifier.weight(1.0f)) {
            FileInfo(uriData)
        }
    }
}

@Composable
fun TextDetailsPortrait(
    text: String,
    uriData: UriData,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.DETAILS_SHARED_TEXT_CONTENT),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1.0f),
            contentAlignment = Alignment.Center,
        ) {
            TextPreview(text = text)
        }
        Box {
            FileInfo(uriData)
        }
    }
}

@Composable
fun TextDetailsLandscape(
    text: String,
    uriData: UriData,
) {
    Row(
        modifier = Modifier
            .fillMaxSize()
            .testTag(TestTags.DETAILS_SHARED_TEXT_CONTENT),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.weight(1.0f),
            contentAlignment = Alignment.Center,
        ) {
            TextPreview(text = text)
        }
        Box(modifier = Modifier.weight(1.0f)) {
            FileInfo(uriData)
        }
    }
}

@Preview(apiLevel = 36, showSystemUi = true, showBackground = true)
@Composable
fun DetailsScreenSavingFileFeedbackPreview() {
    DetailsScreenSavingFileFeedback()
}

@Preview(apiLevel = 36, device = Devices.PIXEL_TABLET, showSystemUi = true, showBackground = true)
@Composable
fun DetailsScreenSavingFileFeedbackPreviewLandscape() {
    DetailsScreenSavingFileFeedback()
}

@Composable
fun DetailsScreenSavingFileFeedback(
    windowSizeClass: WindowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
) {
    val useLandscapeLayout = shouldShowLandscape(windowSizeClass)
    val fileDetailsLabel = stringResource(RResources.string.file_details)
    val savingFileLabel = stringResource(RResources.string.saving_file)

    SaveLocallyTheme {
        Scaffold(
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(TestTags.DETAILS_SAVING_FEEDBACK_SCREEN),
            topBar = {
                TopAppBar(
                    title = { Text(fileDetailsLabel) },
                )
            },
        ) { paddingValues ->
            if(useLandscapeLayout) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(paddingValues),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.width(32.dp))
                    Text(
                        savingFileLabel,
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(paddingValues),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(64.dp))
                    Spacer(modifier = Modifier.height(32.dp))
                    Text(
                        savingFileLabel,
                        style = MaterialTheme.typography.headlineMedium
                    )
                }
            }
        }
    }
}
