package com.example.goalpreceptor

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeType

internal enum class MenuDestination(@StringRes val label: Int) {
    Statistics(R.string.overview_statistics),
    Focus(R.string.overview_focus),
    Awareness(R.string.overview_awareness),
    Vent(R.string.overview_vent),
}

@Composable
internal fun MenuCards(onOpen: (MenuDestination) -> Unit) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(MenuDestination.entries) { destination ->
            Card(onClick = { onOpen(destination) }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(destination.label),
                    Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
internal fun MenuDestinationPage(
    destination: MenuDestination,
    cubes: List<Cube>,
    overdueIds: Set<String>,
    onOpen: (Cube) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (destination) {
            MenuDestination.Statistics -> item {
                val tasks = remember(cubes) { cubes.filter { it.details.type == CubeType.Task } }
                val completed = tasks.count { it.details.done }
                Text(stringResource(R.string.overview_counts, tasks.size - completed, completed))
            }
            MenuDestination.Focus -> item {
                val task = remember(cubes) { FocusTasks(cubes).first }
                if (task == null) Text(stringResource(R.string.overview_no_focus))
                else TextButton(onClick = { onOpen(task) }) { Text(task.details.title) }
            }
            MenuDestination.Awareness -> {
                val overdue = cubes.filter { it.id in overdueIds }
                item {
                    Text(if (overdue.isEmpty()) stringResource(R.string.overview_no_overdue)
                        else pluralStringResource(R.plurals.overview_overdue, overdue.size, overdue.size))
                }
                items(overdue, key = Cube::id) { task ->
                    TextButton(onClick = { onOpen(task) }) { Text(task.details.title) }
                }
            }
            MenuDestination.Vent -> item { Text(stringResource(R.string.overview_vent_status)) }
        }
    }
}
