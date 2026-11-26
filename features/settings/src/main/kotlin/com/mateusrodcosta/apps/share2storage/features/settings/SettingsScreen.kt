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

package com.mateusrodcosta.apps.share2storage.features.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.mateusrodcosta.apps.share2storage.core.AppConstants
import com.mateusrodcosta.apps.share2storage.core.TestTags
import com.mateusrodcosta.apps.share2storage.core.ui.components.SectionHeader
import com.mateusrodcosta.apps.share2storage.core.ui.utils.Utils
import com.mateusrodcosta.apps.share2storage.domain.repository.PreferencesRepository
import com.mateusrodcosta.apps.share2storage.features.settings.components.dialogs.DefaultFolderDialog
import kotlinx.coroutines.flow.MutableStateFlow
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

@Preview(apiLevel = 36, showSystemUi = true, showBackground = true)
@Composable
fun SettingsScreenPreview() {
    SettingsScreenContent()
}

@Preview(apiLevel = 36, device = Devices.PIXEL_TABLET, showSystemUi = true, showBackground = true)
@Composable
fun SettingsScreenPreviewLandscape() {
    SettingsScreenContent()
}

@Composable
fun SettingsScreen(
    settingsViewModel: SettingsViewModel? = null,
    onNavigateToAbout: () -> Unit = {},
    onBackClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val selectFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
            settingsViewModel?.updateDefaultSaveLocation(uri)
        }
    }

    val defaultSaveLocation by (settingsViewModel?.defaultSaveLocation ?: remember { MutableStateFlow(null) }).collectAsState()
    val skipFilePicker by (settingsViewModel?.skipFilePicker ?: remember { MutableStateFlow(null) }).collectAsState()
    val skipFileDetails by (settingsViewModel?.skipFileDetails ?: remember { MutableStateFlow(null) }).collectAsState()
    val showFilePreview by (settingsViewModel?.showFilePreview ?: remember { MutableStateFlow(null) }).collectAsState()
    val interceptActionViewIntents by (settingsViewModel?.interceptActionViewIntents ?: remember { MutableStateFlow(null) }).collectAsState()

    val listItemColors = ListItemDefaults.colors(
        containerColor = Color.Transparent,
        leadingIconColor = MaterialTheme.colorScheme.primary
    )

    SettingsScreenContent(
        defaultSaveLocation = defaultSaveLocation,
        skipFilePicker = skipFilePicker ?: PreferencesRepository.SKIP_FILE_PICKER_DEFAULT,
        skipFileDetails = skipFileDetails ?: PreferencesRepository.SKIP_FILE_DETAILS_DEFAULT,
        showFilePreview = showFilePreview ?: PreferencesRepository.SHOW_FILE_PREVIEW_DEFAULT,
        interceptActionViewIntents = interceptActionViewIntents ?: PreferencesRepository.INTERCEPT_ACTION_VIEW_INTENTS_DEFAULT,
        onNavigateToAbout = onNavigateToAbout,
        onBackClick = onBackClick,
        launchFilePicker = { selectFolderLauncher.launch(null) },
        clearDefaultSaveLocation = { settingsViewModel?.clearDefaultSaveLocation() },
        selectDownloadsFolder = { settingsViewModel?.updateDefaultSaveLocationDownloads() },
        updateSkipFilePicker = { value -> settingsViewModel?.updateSkipFilePicker(value) },
        updateSkipFileDetails = { value -> settingsViewModel?.updateSkipFileDetails(value) },
        updateInterceptActionViewIntents = { value -> settingsViewModel?.updateInterceptActionViewIntents(value) },
        updateShowFilePreview = { value -> settingsViewModel?.updateShowFilePreview(value) },
        listItemColors = listItemColors
    )
}

@Composable
fun SettingsScreenContent(
    defaultSaveLocation: String? = null,
    skipFilePicker: Boolean = PreferencesRepository.SKIP_FILE_PICKER_DEFAULT,
    skipFileDetails: Boolean = PreferencesRepository.SKIP_FILE_DETAILS_DEFAULT,
    showFilePreview: Boolean = PreferencesRepository.SHOW_FILE_PREVIEW_DEFAULT,
    interceptActionViewIntents: Boolean = PreferencesRepository.INTERCEPT_ACTION_VIEW_INTENTS_DEFAULT,
    onNavigateToAbout: () -> Unit = {},
    onBackClick: () -> Unit = {},
    launchFilePicker: () -> Unit = {},
    clearDefaultSaveLocation: () -> Unit = {},
    selectDownloadsFolder: () -> Unit = {},
    updateSkipFilePicker: (Boolean) -> Unit = {},
    updateSkipFileDetails: (Boolean) -> Unit = {},
    updateInterceptActionViewIntents: (Boolean) -> Unit = {},
    updateShowFilePreview: (Boolean) -> Unit = {},
    listItemColors: ListItemColors = ListItemDefaults.colors()
) {
    val settingsTitle = stringResource(RResources.string.settings_title)
    val backArrow = stringResource(RResources.string.back_arrow)
    val categoryFilePicker = stringResource(RResources.string.settings_category_file_picker)
    val categoryFileDetails = stringResource(RResources.string.settings_category_file_details)
    val categoryIntents = stringResource(RResources.string.settings_category_intents)
    val categoryAbout = stringResource(RResources.string.settings_category_about)
    val aboutTitle = stringResource(RResources.string.settings_about)

    Scaffold(
        modifier = Modifier
            .semantics { testTagsAsResourceId = true }
            .testTag(TestTags.SETTINGS_SCREEN),
        topBar = {
            TopAppBar(
                title = { Text(settingsTitle) },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick,
                        modifier = Modifier.testTag(TestTags.SETTINGS_BACK_BUTTON),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            backArrow,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent
                )
            )
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .testTag(TestTags.SETTINGS_LIST)
                    .widthIn(max = 800.dp)
                    .verticalScroll(rememberScrollState())
                    .fillMaxWidth()
            ) {
                SectionHeader(categoryFilePicker)
                DefaultSaveLocationSetting(
                    defaultSaveLocation = defaultSaveLocation,
                    launchFilePicker = launchFilePicker,
                    clearDefaultSaveLocation = clearDefaultSaveLocation,
                    selectDownloadsFolder = selectDownloadsFolder,
                    listItemColors = listItemColors
                )
                SkipFilePickerSetting(
                    defaultSaveLocation = defaultSaveLocation,
                    skipFilePicker = skipFilePicker,
                    updateSkipFilePicker = updateSkipFilePicker,
                    listItemColors = listItemColors
                )
                SectionHeader(categoryFileDetails)
                SkipFileDetailsSetting(
                    skipFileDetails = skipFileDetails,
                    updateSkipFileDetails = updateSkipFileDetails,
                    listItemColors = listItemColors
                )
                ShowFilePreviewSetting(
                    skipFileDetails = skipFileDetails,
                    showFilePreview = showFilePreview,
                    updateShowFilePreview = updateShowFilePreview,
                    listItemColors = listItemColors
                )
                SectionHeader(categoryIntents)
                InterceptActionViewIntentsSetting(
                    interceptActionViewIntents = interceptActionViewIntents,
                    updateInterceptActionViewIntents = updateInterceptActionViewIntents,
                    listItemColors = listItemColors
                )
                SectionHeader(categoryAbout)
                ListItem(
                    leadingContent = {
                        Icon(
                            Icons.AutoMirrored.Filled.HelpOutline,
                            contentDescription = aboutTitle
                        )
                    },
                    colors = listItemColors,
                    modifier = Modifier
                        .testTag(TestTags.SETTINGS_ABOUT_ITEM)
                        .clickable(onClick = onNavigateToAbout)
                ) {
                    Text(aboutTitle)
                }
            }
        }
    }
}

fun formatStoragePath(uriString: String?): String? {
    if (uriString == null) return null
    val uri = runCatching { uriString.toUri() }.getOrNull() ?: return uriString
    val path = uri.path ?: return uriString
    val decoded = runCatching { Uri.decode(path) }.getOrDefault(path)
    val treeMatch = Regex("""/tree/[^:]*:(.*)""").find(decoded)
    if (treeMatch != null) {
        val relPath = treeMatch.groupValues[1]
        return if (relPath.isNotBlank()) relPath else "Root"
    }
    if (uri.scheme == "file") {
        return uri.path
    }
    return uri.lastPathSegment ?: uriString
}

@Composable
fun DefaultSaveLocationSetting(
    defaultSaveLocation: String?,
    launchFilePicker: () -> Unit,
    clearDefaultSaveLocation: () -> Unit,
    selectDownloadsFolder: () -> Unit = {},
    listItemColors: ListItemColors = ListItemDefaults.colors()
) {
    val openDefaultFolderDialog = remember { mutableStateOf(false) }

    val defaultSaveLocationLabel = stringResource(RResources.string.settings_default_save_location)
    val lastUsedLabel = stringResource(RResources.string.settings_default_save_location_last_used)
    val downloadsLabel = stringResource(RResources.string.settings_default_save_location_downloads)

    if (openDefaultFolderDialog.value) {
        DefaultFolderDialog(
            onDismissRequest = {
                openDefaultFolderDialog.value = false
            },
            clearDefaultSaveLocation = clearDefaultSaveLocation,
            selectDownloadsFolder = selectDownloadsFolder,
            launchFilePicker = launchFilePicker
        )
    }

    ListItem(
        modifier = Modifier
            .testTag(TestTags.SETTINGS_DEFAULT_SAVE_LOCATION)
            .clickable { openDefaultFolderDialog.value = true },
        supportingContent = {
            val text = when (defaultSaveLocation) {
                null -> lastUsedLabel
                AppConstants.MEDIASTORE_DOWNLOADS_URI -> downloadsLabel
                else -> formatStoragePath(defaultSaveLocation) ?: lastUsedLabel
            }
            Text(text)
        },
        leadingContent = {
            Icon(Icons.Default.Folder, null)
        },
        colors = listItemColors,
    ) {
        Text(defaultSaveLocationLabel)
    }
}

@Composable
fun SkipFilePickerSetting(
    defaultSaveLocation: String?,
    skipFilePicker: Boolean,
    updateSkipFilePicker: (Boolean) -> Unit,
    listItemColors: ListItemColors = ListItemDefaults.colors()
) {
    val title = stringResource(RResources.string.settings_skip_file_picker)
    val info = stringResource(RResources.string.settings_skip_file_picker_info)

    val isDownloadsFolder = defaultSaveLocation == AppConstants.MEDIASTORE_DOWNLOADS_URI
    val isEnabled = defaultSaveLocation != null && !isDownloadsFolder
    val checked = when {
        defaultSaveLocation == null -> false
        isDownloadsFolder -> true
        else -> skipFilePicker
    }

    ListItem(
        modifier = Modifier
            .testTag(TestTags.SETTINGS_SKIP_FILE_PICKER)
            .then(
                if (isEnabled) {
                    Modifier.toggleable(
                        value = checked,
                        onValueChange = { updateSkipFilePicker(it) },
                        role = Role.Switch
                    )
                } else {
                    Modifier.alpha(Utils.CONTENT_ALPHA_DISABLED)
                }
            ),
        supportingContent = {
            Text(info)
        },
        leadingContent = {
            Icon(Icons.Default.FastForward, null)
        },
        trailingContent = {
            Switch(
                enabled = isEnabled,
                checked = checked,
                onCheckedChange = null,
            )
        },
        colors = listItemColors
    ) {
        Text(title)
    }
}

@Composable
fun SkipFileDetailsSetting(
    skipFileDetails: Boolean,
    updateSkipFileDetails: (Boolean) -> Unit,
    listItemColors: ListItemColors = ListItemDefaults.colors()
) {
    val title = stringResource(RResources.string.settings_skip_file_details_page)
    val info = stringResource(RResources.string.settings_skip_file_details_page_info)

    ListItem(
        modifier = Modifier
            .testTag(TestTags.SETTINGS_SKIP_FILE_DETAILS)
            .toggleable(
                value = skipFileDetails,
                onValueChange = { updateSkipFileDetails(it) },
                role = Role.Switch
            ),
        supportingContent = {
            Text(info)
        },
        leadingContent = {
            Icon(Icons.Default.Description, null)
        },
        trailingContent = {
            Switch(
                checked = skipFileDetails,
                onCheckedChange = null
            )
        },
        colors = listItemColors
    ) {
        Text(title)
    }
}

@Composable
fun ShowFilePreviewSetting(
    skipFileDetails: Boolean,
    showFilePreview: Boolean,
    updateShowFilePreview: (Boolean) -> Unit,
    listItemColors: ListItemColors = ListItemDefaults.colors()
) {
    val title = stringResource(RResources.string.settings_show_file_preview)
    val info = stringResource(RResources.string.settings_show_file_preview_info_all_types)

    val isEnabled = !skipFileDetails

    ListItem(
        modifier = Modifier
            .testTag(TestTags.SETTINGS_SHOW_FILE_PREVIEW)
            .then(
                if (isEnabled) {
                    Modifier.toggleable(
                        value = showFilePreview,
                        onValueChange = { updateShowFilePreview(it) },
                        role = Role.Switch
                    )
                } else {
                    Modifier.alpha(Utils.CONTENT_ALPHA_DISABLED)
                }
            ),
        supportingContent = {
            Text(info)
        },
        leadingContent = {
            Icon(Icons.Default.Image, null)
        },
        trailingContent = {
            Switch(
                enabled = isEnabled,
                checked = showFilePreview,
                onCheckedChange = null
            )
        },
        colors = listItemColors
    ) {
        Text(title)
    }
}

@Composable
fun InterceptActionViewIntentsSetting(
    interceptActionViewIntents: Boolean,
    updateInterceptActionViewIntents: (Boolean) -> Unit,
    listItemColors: ListItemColors = ListItemDefaults.colors()
) {
    val title = stringResource(RResources.string.settings_intercept_action_view_intents)
    val info = stringResource(RResources.string.settings_intercept_action_view_intents_info)

    ListItem(
        modifier = Modifier
            .testTag(TestTags.SETTINGS_INTERCEPT_ACTION_VIEW)
            .toggleable(
                value = interceptActionViewIntents,
                onValueChange = { updateInterceptActionViewIntents(it) },
                role = Role.Switch
            ),
        supportingContent = {
            Text(info)
        },
        leadingContent = {
            Icon(Icons.Default.Link, null)
        },
        trailingContent = {
            Switch(
                checked = interceptActionViewIntents,
                onCheckedChange = null
            )
        },
        colors = listItemColors
    ) {
        Text(title)
    }
}
