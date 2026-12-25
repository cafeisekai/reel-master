@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class
)

package com.kerneldroid.karchiver.presentation.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.kerneldroid.karchiver.R
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FloatingActionButton
import androidx.compose.ui.unit.dp
import io.github.cafeisekai.reelmaster.R as ReelR
import io.github.cafeisekai.reelmaster.ui.Ikon

enum class CreateKind { FOLDER, FILE }

/** Tombol + hanya membuat folder baru. */
@Composable
fun TombolFolderBaru(saatKlik: () -> Unit, modifier: Modifier = Modifier) = FloatingActionButton(
    onClick = saatKlik,
    modifier = modifier.padding(end = 16.dp, bottom = 16.dp)
) { Ikon(ReelR.drawable.lucide_folder_plus, stringResource(R.string.browser_new_folder)) }

@Composable
fun CreateNameDialog(
    kind: CreateKind,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val defaultFolderName = stringResource(R.string.browser_new_folder)
    val defaultFileName = stringResource(R.string.browser_new_file_name)
    var name by rememberSaveable(kind) {
        mutableStateOf(if (kind == CreateKind.FOLDER) defaultFolderName else defaultFileName)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                if (kind == CreateKind.FOLDER) AppSymbols.CreateNewFolder else AppSymbols.NoteAdd,
                null
            )
        },
        title = {
            Text(
                stringResource(
                    if (kind == CreateKind.FOLDER) R.string.browser_new_folder else R.string.browser_new_file
                )
            )
        },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.word_name)) },
                singleLine = true
            )
        },
        confirmButton = {
            Button(onClick = { onConfirm(name) }) {
                Text(stringResource(R.string.browser_create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
