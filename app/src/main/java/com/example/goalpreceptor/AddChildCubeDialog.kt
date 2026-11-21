package com.example.goalpreceptor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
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
import com.example.goalpreceptor.cube.CubeType

@Composable
internal fun AddChildCubeDialog(
    canPaste: Boolean,
    onDismiss: () -> Unit,
    onCreate: (String, CubeType) -> Unit,
    onPaste: () -> Unit,
) {
    var title by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(CubeType.Task) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_child_cube)) },
        text = {
            Column {
                OutlinedTextField(
                    title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.task_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                CubeTypeMenu(type, onChange = { type = it })
                if (canPaste) {
                    TextButton(onClick = onPaste) { Text(stringResource(R.string.paste_cube_branch)) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onCreate(title.trim(), type) }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
