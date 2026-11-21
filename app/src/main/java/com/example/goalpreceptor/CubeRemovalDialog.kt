package com.example.goalpreceptor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube

@Composable
internal fun CubeRemovalDialog(
    cube: Cube,
    choosingDeleteMode: Boolean,
    onDismiss: () -> Unit,
    onArchive: () -> Unit,
    onDelete: () -> Unit,
    onDeleteBranch: () -> Unit,
    onKeepChildren: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_cube, cube.details.title)) },
        text = {
            if (choosingDeleteMode) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(
                        if (cube.parentId == null) R.string.keep_children_roots else R.string.keep_children_parent,
                    ))
                    TextButton(onClick = onKeepChildren, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.delete_keep_children))
                    }
                    TextButton(onClick = onDeleteBranch, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.delete_with_children), color = MaterialTheme.colorScheme.error)
                    }
                }
            } else {
                Text(stringResource(if (cube.details.archived) R.string.delete_archived_prompt else R.string.archive_or_delete))
            }
        },
        confirmButton = {
            if (!choosingDeleteMode) {
                TextButton(onClick = onDelete) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            if (!choosingDeleteMode && !cube.details.archived) {
                TextButton(onClick = onArchive) { Text(stringResource(R.string.archive)) }
            }
        },
    )
}
