/*
 *     Copyright (C) 2024 - 2026 Mateus Rodrigues Costa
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

package com.mateusrodcosta.apps.share2storage.features.settings.components.dialogs

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Card
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import com.mateusrodcosta.apps.share2storage.core.TestTags
import com.mateusrodcosta.apps.share2storage.core.ui.theme.SaveLocallyTheme
import com.mateusrodcosta.apps.share2storage.core.resources.R as RResources

@Preview(apiLevel = 36)
@Composable
fun DefaultFolderDialogContentPreview() {
    DefaultFolderDialogContent()
}

@Composable
fun DefaultFolderDialog(
    onDismissRequest: () -> Unit,
    clearDefaultSaveLocation: () -> Unit = {},
    selectDownloadsFolder: () -> Unit = {},
    launchFilePicker: () -> Unit = {}
) {
    Dialog(onDismissRequest = onDismissRequest) {
        DefaultFolderDialogContent(
            onDismissRequest = onDismissRequest,
            clearDefaultSaveLocation = clearDefaultSaveLocation,
            selectDownloadsFolder = selectDownloadsFolder,
            launchFilePicker = launchFilePicker
        )
    }
}

@Composable
fun DefaultFolderDialogContent(
    onDismissRequest: () -> Unit = {},
    clearDefaultSaveLocation: () -> Unit = {},
    selectDownloadsFolder: () -> Unit = {},
    launchFilePicker: () -> Unit = {}
) {
    val lastUsed = stringResource(RResources.string.settings_default_save_location_last_used)
    val downloads = stringResource(RResources.string.settings_default_save_location_downloads)
    val selectFolder = stringResource(RResources.string.settings_default_save_location_select_folder)

    SaveLocallyTheme {
        Card(
            modifier = Modifier
                .semantics { testTagsAsResourceId = true }
                .testTag(TestTags.DEFAULT_FOLDER_DIALOG),
        ) {
            Column {
                ListItem(
                    modifier = Modifier
                        .testTag(TestTags.DEFAULT_FOLDER_LAST_USED)
                        .clickable {
                            clearDefaultSaveLocation()
                            onDismissRequest()
                        }
                ) {
                    Text(lastUsed)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ListItem(
                        modifier = Modifier
                            .testTag(TestTags.DEFAULT_FOLDER_DOWNLOADS)
                            .clickable {
                                selectDownloadsFolder()
                                onDismissRequest()
                            }
                    ) {
                        Text(downloads)
                    }
                }
                ListItem(
                    modifier = Modifier
                        .testTag(TestTags.DEFAULT_FOLDER_SELECT_CUSTOM)
                        .clickable {
                            launchFilePicker()
                            onDismissRequest()
                        }
                ) {
                    Text(selectFolder)
                }
            }
        }
    }
}
