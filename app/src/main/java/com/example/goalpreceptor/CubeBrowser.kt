package com.example.goalpreceptor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeContent
import com.example.goalpreceptor.cube.CubeDetails
import com.example.goalpreceptor.cube.CubeDeadline
import com.example.goalpreceptor.cube.CubeType
import com.example.goalpreceptor.cube.CubeEngine
import com.example.goalpreceptor.cube.displayLabel
import com.example.goalpreceptor.cube.matchingCubes
import java.io.IOException
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun CubeSearchPage(
    cubes: List<Cube>,
    query: String,
    isActive: Boolean,
    onQueryChange: (String) -> Unit,
    onOpen: (Cube) -> Unit,
    onRename: ((Cube) -> Unit)? = null,
    showHeading: Boolean = true,
    emptyLabel: Int = R.string.no_cubes,
) {
    val results = remember(cubes, query) { matchingCubes(cubes, query) }
    val focus = LocalFocusManager.current
    var searchFocused by remember { mutableStateOf(false) }
    LaunchedEffect(isActive) {
        if (!isActive && searchFocused) focus.clearFocus()
    }
    Column(Modifier.fillMaxSize()) {
        if (showHeading) {
            Text(
                stringResource(R.string.search_cubes),
                Modifier.padding(start = 20.dp, top = 12.dp).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)
                .onFocusChanged { searchFocused = it.hasFocus },
            label = { Text(stringResource(R.string.search_cube_query)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = if (query.isEmpty()) null else {
                {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear_search))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            shape = MaterialTheme.shapes.large,
        )
        if (results.isEmpty()) {
            Text(
                stringResource(if (cubes.isEmpty()) emptyLabel else R.string.no_cube_matches),
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            items(results, key = Cube::id) { cube ->
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(
                            Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.open_cube, cube.details.title)) {
                                focus.clearFocus()
                                onOpen(cube)
                            }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(cube.details.title, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium)
                            if (cube.details.done) CompletionBadge()
                        }
                        Text(
                            cube.displayLabel(),
                            Modifier.fillMaxWidth().clickable {
                                focus.clearFocus()
                                onOpen(cube)
                            }.padding(bottom = 8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    if (onRename != null) {
                        IconButton(onClick = {
                            focus.clearFocus()
                            onRename(cube)
                        }) {
                            Icon(Icons.Default.Edit, stringResource(R.string.edit_title))
                        }
                    }
                    IconButton(onClick = {
                        focus.clearFocus()
                        onOpen(cube)
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.open_cube, cube.details.title))
                    }
                }
            }
        }
    }
}

@Composable
internal fun CubePageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.go_back))
        }
        Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
    }
    HorizontalDivider()
}

@Composable
internal fun CubeDetailsPage(
    cube: Cube?,
    cubes: List<Cube>,
    overdue: Boolean,
    onBack: () -> Unit,
    onViewTree: () -> Unit,
    onDelete: (Cube) -> Unit,
    onRename: (Cube) -> Unit,
    onOpenRelated: (Cube) -> Unit,
    onToggleCompleted: (Cube) -> Unit,
    onToggleArchived: (Cube) -> Unit,
    onEditSchedule: (ScheduleField) -> Unit,
    onReminderChange: ((CubeDetails) -> CubeDetails) -> Unit,
    onTypeChange: (CubeType) -> Unit,
    engine: CubeEngine,
) {
    Column(Modifier.fillMaxSize()) {
        CubePageHeader(stringResource(R.string.cube_details), onBack)
        if (cube == null) {
            Text(stringResource(R.string.cube_unavailable), Modifier.padding(20.dp))
            return@Column
        }

        val details = cube.details
        val content by produceState<ContentLoad>(ContentLoad.Loading, details.contentRef) {
            value = ContentLoad.Loading
            value = try {
                ContentLoad.Ready(engine.loadContent(details.contentRef))
            } catch (_: IOException) {
                ContentLoad.Failed
            }
        }
        var editingContent by remember { mutableStateOf<List<CubeContent>?>(null) }
        val blocks = (content as? ContentLoad.Ready)?.blocks
        editingContent?.let { initial ->
            CubeContentEditor(initial, onDismiss = { editingContent = null }) { updated ->
                engine.saveContent(cube.id, updated)
            }
        }
        val byId = remember(cubes) { cubes.associateBy(Cube::id) }
        val children = cube.childIds.orEmpty().mapNotNull(byId::get)
        val none = stringResource(R.string.cube_none)
        val locale = LocalConfiguration.current.locales[0]
        val date = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
        val time = remember(locale) { DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale) }
        val dateTime = remember(locale) {
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withLocale(locale)
        }
        val deadline = when (val due = details.deadline) {
            is CubeDeadline.Date -> date.format(due.value)
            is CubeDeadline.Time -> details.timeOnlyDeadlineDay?.let { dateTime.format(it.atTime(due.value)) }
                ?: time.format(due.value)
            is CubeDeadline.DateTime -> "${dateTime.format(due.value)} · ${due.value.zone.id}"
            null -> none
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            details.title,
                            Modifier.weight(1f, fill = false)
                                .clickable(onClickLabel = stringResource(R.string.edit_title)) { onRename(cube) }
                                .semantics { heading() },
                            style = MaterialTheme.typography.headlineMedium,
                            color = if (overdue) MaterialTheme.colorScheme.error else Color.Unspecified,
                        )
                        if (details.done) CompletionBadge()
                    }
                    Text(cube.displayLabel(), color = MaterialTheme.colorScheme.primary)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(onClick = onViewTree) { Text(stringResource(R.string.view_cube_tree)) }
                        IconButton(onClick = { onDelete(cube) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete_task, details.title))
                        }
                    }
                }
            }
            item { CubeTypeMenu(details.type, onTypeChange) }
            item { CubeField(stringResource(R.string.cube_id), cube.id) }
            details.scheduledDate?.let { scheduled ->
                item { CubeField(stringResource(R.string.scheduled_date), date.format(scheduled)) }
            }
            item {
                Column(Modifier.fillMaxWidth().clickable { onEditSchedule(ScheduleField.Deadline) }) {
                    CubeField(stringResource(R.string.cube_deadline), deadline)
                    if (overdue) {
                        Text(stringResource(R.string.task_overdue), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            item {
                val reminder = details.reminder?.atZone(ZoneId.systemDefault())
                Column(Modifier.fillMaxWidth().clickable { onEditSchedule(ScheduleField.Reminder) }) {
                    CubeField(
                        stringResource(R.string.cube_reminder),
                        reminder?.let { "${dateTime.format(it)} · ${it.zone.id}" } ?: none,
                    )
                }
            }
            item { CubeReminderOptions(details, engine, onReminderChange) }
            item {
                CubeStatusField(stringResource(R.string.cube_completed), details.done) { onToggleCompleted(cube) }
            }
            item {
                CubeStatusField(stringResource(R.string.cube_archived), details.archived) { onToggleArchived(cube) }
            }
            item {
                val parent = cube.parentId?.let(byId::get)
                val label = stringResource(R.string.cube_parent)
                if (parent == null) {
                    CubeField(label, none)
                } else {
                    Column {
                        Text(label, style = MaterialTheme.typography.labelLarge)
                        RelatedCubeLink(parent, onOpenRelated)
                    }
                }
            }
            item {
                if (children.isEmpty()) {
                    CubeField(stringResource(R.string.cube_children), none)
                } else {
                    Text(stringResource(R.string.cube_children), style = MaterialTheme.typography.titleMedium)
                }
            }
            items(children, key = { child -> "child-${child.id}" }) { child ->
                RelatedCubeLink(child, onOpenRelated)
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.cube_content),
                        Modifier.weight(1f).semantics { heading() },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(enabled = blocks != null, onClick = { editingContent = blocks }) {
                        Text(stringResource(R.string.edit_cube_content))
                    }
                }
                when (content) {
                    ContentLoad.Loading -> Text(stringResource(R.string.loading_cube_content))
                    ContentLoad.Failed -> Text(stringResource(R.string.cube_content_load_failed))
                    is ContentLoad.Ready -> if (blocks.isNullOrEmpty()) Text(none) else Unit
                }
            }
            items(blocks.orEmpty()) { block ->
                when (block) {
                    is CubeContent.Text -> CubeTextBlock(block)
                    is CubeContent.Image -> CubeImage(block)
                    is CubeContent.Attachment -> CubeAttachment(block)
                    is CubeContent.Link -> CubeLink(block)
                    is CubeContent.Table -> CubeTable(block)
                    is CubeContent.Custom -> CubeField(block.type, block.payload)
                }
            }
        }
    }
}

private sealed interface ContentLoad {
    data object Loading : ContentLoad
    data object Failed : ContentLoad
    data class Ready(val blocks: List<CubeContent>) : ContentLoad
}

@Composable
internal fun CubeTypeMenu(type: CubeType, onChange: (CubeType) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(stringResource(R.string.cube_type), style = MaterialTheme.typography.labelLarge)
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(type.name)
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                CubeType.entries.forEach { option ->
                    DropdownMenuItem(text = { Text(option.name) }, onClick = {
                        expanded = false
                        if (option != type) onChange(option)
                    })
                }
            }
        }
    }
}

@Composable
private fun CubeStatusField(label: String, value: Boolean, onToggle: () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        TextButton(onClick = onToggle) {
            Text(stringResource(if (value) R.string.cube_yes else R.string.cube_no))
        }
    }
}

@Composable
private fun RelatedCubeLink(cube: Cube, onOpen: (Cube) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onOpen(cube) }.heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("${cube.details.title} · ${cube.displayLabel()}", Modifier.weight(1f))
        if (cube.details.done) CompletionBadge()
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
    }
}

@Composable
private fun CubeField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(value, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
internal fun CubeTable(block: CubeContent.Table) {
    val columns = block.rows.maxOfOrNull { it.size } ?: 0
    if (columns == 0) {
        CubeField(stringResource(R.string.cube_table), stringResource(R.string.cube_none))
        return
    }
    SelectionContainer {
        Column(Modifier.horizontalScroll(rememberScrollState()).width(132.dp * columns)) {
            block.rows.forEach { row ->
                Row {
                    row.forEach { cell ->
                        Text(cell, Modifier.width(132.dp).padding(8.dp))
                    }
                }
                HorizontalDivider()
            }
        }
    }
}
