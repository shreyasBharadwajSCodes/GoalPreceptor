package com.example.goalpreceptor

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeEngine
import com.example.goalpreceptor.cube.LocalCubeEngine
import com.example.goalpreceptor.cube.displayLabel
import com.example.goalpreceptor.cube.matchingCubes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class FocusClockPanel : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(FocusClockWidget.ID, -1)
        val parentId = intent.getStringExtra(FocusClockWidget.TASK)
            .takeIf { intent.action == FocusClockWidget.PARENT }
        val themeName = getSharedPreferences("appearance", MODE_PRIVATE).getString("theme", null)
        val theme = GoalTheme.entries.find { it.name == themeName } ?: GoalTheme.Dark
        setContent {
            MaterialTheme(colorScheme = theme.colors) {
                Surface(Modifier.fillMaxSize()) {
                    val scope = rememberCoroutineScope()
                    var engine by remember { mutableStateOf<CubeEngine?>(null) }
                    var error by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(Unit) {
                        try {
                            engine = LocalCubeEngine.open(applicationContext)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = "Could not load tasks"
                        }
                    }
                    Column(Modifier.safeDrawingPadding().imePadding().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        val loaded = engine
                        if (loaded != null) {
                            val cubes by loaded.cubes.collectAsState()
                            val tasks = remember(cubes) { FocusTasks(cubes) }
                            val parent = tasks.unfinished(parentId)
                            fun select(task: Cube) {
                                FocusClockWidget.choose(this@FocusClockPanel, id, task)
                                FocusClockWidget.renderAll(this@FocusClockPanel, loaded.cubes.value)
                                finish()
                            }
                            if (parent != null) {
                                var saving by remember { mutableStateOf(false) }
                                Text(parent.details.title, style = MaterialTheme.typography.headlineSmall)
                                Button(enabled = !saving, onClick = {
                                    saving = true
                                    scope.launch {
                                        try {
                                            FocusClockWidget.complete(this@FocusClockPanel, id, parent.id, loaded)
                                            finish()
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            error = "Could not complete task"
                                            saving = false
                                        }
                                    }
                                }) { Text("Complete parent") }
                                TextButton(onClick = { select(parent) }) { Text(getString(R.string.focus_keep)) }
                                val sibling = tasks.sibling(parent)
                                val ancestor = tasks.parent(parent)
                                sibling?.let { TextButton(onClick = { select(it) }) { Text("Focus sibling · " + it.details.title) } }
                                ancestor?.let { TextButton(onClick = { select(it) }) { Text("Focus parent · " + it.details.title) } }
                                if (sibling == null && ancestor == null) {
                                    tasks.otherTree(parent)?.let {
                                        TextButton(onClick = { select(it) }) { Text("Switch tree · " + it.details.title) }
                                    }
                                }
                            } else {
                                var query by rememberSaveable { mutableStateOf("") }
                                Text(getString(R.string.focus_choose), style = MaterialTheme.typography.headlineSmall)
                                OutlinedTextField(query, { query = it }, singleLine = true,
                                    label = { Text("Search by name or #label") }, modifier = Modifier.fillMaxWidth())
                                val matches = remember(tasks, query) { matchingCubes(tasks.available, query) }
                                if (matches.isEmpty()) Text("No matching tasks")
                                LazyColumn {
                                    items(matches, key = Cube::id) { task ->
                                        ListItem(headlineContent = { Text(task.details.title) },
                                            supportingContent = { Text(task.displayLabel()) },
                                            modifier = Modifier.clickable { select(task) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
