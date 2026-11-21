package com.example.goalpreceptor

import android.os.Bundle
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeDetails
import com.example.goalpreceptor.cube.CubeClipboard
import com.example.goalpreceptor.cube.DeadlineConflict
import com.example.goalpreceptor.cube.CubeEngine
import com.example.goalpreceptor.cube.CubeType
import com.example.goalpreceptor.cube.LocalCubeEngine
import java.io.IOException
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val TaskHeaderKey = "tasks-header"
private val TaskIndent = 18.dp
private val TaskControlSize = 48.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("appearance", MODE_PRIVATE)
        val savedTheme = GoalTheme.entries.find { it.name == preferences.getString("theme", null) } ?: GoalTheme.Dark
        setContent {
            var theme by remember { mutableStateOf(savedTheme) }
            SideEffect {
                val transparent = android.graphics.Color.TRANSPARENT
                val barStyle = if (theme.isLight) SystemBarStyle.light(transparent, transparent)
                    else SystemBarStyle.dark(transparent)
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            MaterialTheme(colorScheme = theme.colors) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    var engine by remember { mutableStateOf<CubeEngine?>(null) }
                    var loadFailed by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        try {
                            engine = LocalCubeEngine.open(applicationContext)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            loadFailed = true
                        }
                    }
                    val loaded = engine
                    if (loaded != null) {
                        GoalPreceptor(loaded, theme) { selectedTheme ->
                            theme = selectedTheme
                            preferences.edit().putString("theme", selectedTheme.name).apply()
                        }
                    } else {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (loadFailed) Text(stringResource(R.string.cubes_load_failed))
                            else CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalPreceptor(engine: CubeEngine, theme: GoalTheme, onThemeChange: (GoalTheme) -> Unit) {
    val pager = rememberPagerState(initialPage = 0, pageCount = { 4 })
    val pageState = rememberSaveableStateHolder()
    val taskPageCache = remember { TaskPageCache() }
    val clipboardContext = LocalContext.current.applicationContext
    val zone = ZoneId.systemDefault()
    val today = rememberToday(zone)
    var query by rememberSaveable { mutableStateOf("") }
    var sectionQuery by rememberSaveable { mutableStateOf("") }
    var cubePath by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val selectedCubeId = cubePath.lastOrNull()
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var scheduleField by rememberSaveable { mutableStateOf<ScheduleField?>(null) }
    var showTree by rememberSaveable { mutableStateOf(false) }
    var destination by rememberSaveable { mutableStateOf<MenuDestination?>(null) }
    var homeSection by rememberSaveable { mutableStateOf<HomeSection?>(null) }
    var pendingParents by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val deletedMessage = stringResource(R.string.cube_deleted)
    val archivedMessage = stringResource(R.string.cube_archived_message)
    val completedMessage = stringResource(R.string.cube_completed_message)
    val cubes by engine.cubes.collectAsState()
    val activeCubes = remember(cubes) { activeCubeBranches(cubes) }
    val overdueIds by overdueTaskIds(activeCubes, zone)
    val visibleCubes = remember(homeSection, cubes, activeCubes) {
        when (homeSection) {
            HomeSection.Archive -> cubes
            HomeSection.Completed -> cubes.filter { it.details.done || !it.details.archived }
            else -> activeCubes
        }
    }
    val visibleIds = remember(visibleCubes) { visibleCubes.mapTo(mutableSetOf(), Cube::id) }
    LaunchedEffect(visibleIds) {
        val hiddenIndex = cubePath.indexOfFirst { it !in visibleIds }
        if (hiddenIndex >= 0) {
            cubePath = cubePath.take(hiddenIndex)
            showTree = false
            scheduleField = null
        }
    }
    var removalId by rememberSaveable { mutableStateOf<String?>(null) }
    var choosingDeleteMode by rememberSaveable { mutableStateOf(false) }
    val removalCube = cubes.find { it.id == removalId }
    val undo = stringResource(R.string.undo)
    val saveError = stringResource(R.string.cubes_save_failed)

    var clipboard by remember { mutableStateOf<CubeClipboard?>(null) }
    var swapId by rememberSaveable(selectedCubeId, showTree) { mutableStateOf<String?>(null) }
    var addChildId by rememberSaveable { mutableStateOf<String?>(null) }
    var deadlineRetry by remember { mutableStateOf<(suspend (Boolean) -> Unit)?>(null) }
    val copiedMessage = stringResource(R.string.cube_copied)

    fun runDeadlineChange(operation: suspend (Boolean) -> Unit) {
        scope.launch {
            try {
                operation(false)
            } catch (_: DeadlineConflict) {
                deadlineRetry = operation
            } catch (_: IOException) {
                snackbar.showSnackbar(saveError)
            } catch (_: IllegalArgumentException) {
                snackbar.showSnackbar(saveError)
            }
        }
    }

    deadlineRetry?.let { retry ->
        AlertDialog(
            onDismissRequest = { deadlineRetry = null },
            title = { Text(stringResource(R.string.deadline_conflict_title)) },
            text = { Text(stringResource(R.string.deadline_keep_earliest)) },
            confirmButton = {
                TextButton(onClick = {
                    deadlineRetry = null
                    scope.launch { cubeChange({ scope.launch { snackbar.showSnackbar(saveError) } }) { retry(true) } }
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { deadlineRetry = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    fun showSaveError() {
        scope.launch { snackbar.showSnackbar(saveError) }
    }

    LaunchedEffect(engine, today) {
        cubeChange(::showSaveError) { engine.rollForwardTasks(today) }
    }

    val parentForNewCube = cubes.find { it.id == addChildId }
    if (parentForNewCube != null) {
        AddChildCubeDialog(
            canPaste = clipboard != null,
            onDismiss = { addChildId = null },
            onCreate = { title, type ->
                addChildId = null
                scope.launch {
                    cubeChange(::showSaveError) {
                        engine.createCube(CubeDetails(title = title, type = type, scheduledDate = parentForNewCube.details.scheduledDate),
                            parentForNewCube.id)
                    }
                }
            },
            onPaste = {
                val copied = clipboard
                addChildId = null
                if (copied != null) runDeadlineChange { resolve -> engine.pasteBranch(copied, parentForNewCube.id, resolve) }
            },
        )
    }

    fun complete(cube: Cube, requireCompletedChildren: Boolean = false) {
        scope.launch {
            cubeChange(::showSaveError) {
                val parent = engine.completeCube(cube.id, requireCompletedChildren)
                if (parent != null && parent !in pendingParents) pendingParents = pendingParents + parent
                if (engine.findCube(cube.id)?.details?.done == true) {
                    snackbar.currentSnackbarData?.dismiss()
                    snackbar.showSnackbar(completedMessage)
                }
            }
        }
    }

    val completionCandidate = remember(cubes, pendingParents) {
        val byId = cubes.associateBy(Cube::id)
        pendingParents.asSequence().mapNotNull(byId::get).firstOrNull { cube ->
            val children = cube.childIds.orEmpty()
            !cube.details.done && children.isNotEmpty() && children.all { byId[it]?.details?.done == true }
        }
    }
    if (completionCandidate != null) {
        val dismiss = { pendingParents = pendingParents - completionCandidate.id }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(stringResource(R.string.complete_parent_title)) },
            text = { Text(stringResource(R.string.complete_parent_prompt, completionCandidate.details.title)) },
            confirmButton = {
                TextButton(onClick = {
                    dismiss()
                    complete(completionCandidate, requireCompletedChildren = true)
                }) { Text(stringResource(R.string.mark_complete)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) { Text(stringResource(R.string.not_now)) }
            },
        )
    }

    fun backFromCube() {
        if (showTree) showTree = false else cubePath = cubePath.dropLast(1)
    }

    fun requestRemoval(cube: Cube) {
        removalId = cube.id
        choosingDeleteMode = false
    }

    fun remove(cube: Cube, archive: Boolean = false, keepChildren: Boolean = false) {
        removalId = null
        scope.launch {
            cubeChange(::showSaveError) change@{
                val deleted = when {
                    archive -> {
                        engine.updateCube(cube.id) { it.copy(archived = true) }
                        null
                    }
                    keepChildren -> {
                        if (!engine.deleteCubeAndKeepChildren(cube.id)) return@change
                        null
                    }
                    else -> engine.deleteBranch(cube.id) ?: return@change
                }
                if (!archive && cubePath.lastOrNull() == cube.id) backFromCube()
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar(
                    if (archive) archivedMessage else deletedMessage,
                    actionLabel = if (deleted != null) undo else null,
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed && deleted != null && !engine.restoreBranch(deleted)) {
                    showSaveError()
                }
            }
        }
    }

    if (removalCube != null) {
        CubeRemovalDialog(
            cube = removalCube,
            choosingDeleteMode = choosingDeleteMode,
            onDismiss = { removalId = null },
            onArchive = { remove(removalCube, archive = true) },
            onDelete = {
                if (removalCube.childIds.isNullOrEmpty()) remove(removalCube)
                else choosingDeleteMode = true
            },
            onDeleteBranch = { remove(removalCube) },
            onKeepChildren = { remove(removalCube, keepChildren = true) },
        )
    }

    val renameCube = cubes.find { it.id == renameId }
    if (renameCube != null) {
        RenameCubeDialog(renameCube, onDismiss = { renameId = null }) { title ->
            scope.launch {
                cubeChange(::showSaveError) {
                    engine.updateCube(renameCube.id) { it.copy(title = title) }
                    renameId = null
                }
            }
        }
    }

    fun openCube(cube: Cube) {
        if (cube.id !in visibleIds) return
        val previous = cubePath.indexOf(cube.id)
        cubePath = if (previous >= 0) cubePath.take(previous + 1) else cubePath + cube.id
    }

    val openCubeId = selectedCubeId
    val scheduleCube = visibleCubes.find { it.id == openCubeId }
    val reminderSettings = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) {
        scope.launch(Dispatchers.IO) { CubeReminderManager.refresh(clipboardContext, engine, reset = true) }
    }
    fun requestExactAlarmAccess() {
        if (!CubeReminderManager.exactAlarmsAllowed(clipboardContext)) {
            try {
                reminderSettings.launch(exactAlarmSettings(clipboardContext))
            } catch (_: android.content.ActivityNotFoundException) {
                showSaveError()
            }
        }
    }
    val deadlineNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            requestExactAlarmAccess()
            scope.launch(Dispatchers.IO) { CubeReminderManager.refresh(clipboardContext, engine) }
        }
    }

    val field = scheduleField
    if (scheduleCube != null && field != null) {
        CubeScheduleEditor(scheduleCube.details, field, onDismiss = { scheduleField = null }) { transform ->
            scheduleField = null
            if (field == ScheduleField.Deadline) {
                val deadline = transform(scheduleCube.details).deadline
                runDeadlineChange { resolve ->
                    val updated = engine.setDeadline(scheduleCube.id, deadline, resolve)
                    if (updated.details.deadlineMorning(zone)?.isAfter(Instant.now()) == true) {
                        val permission = android.Manifest.permission.POST_NOTIFICATIONS
                        if (clipboardContext.checkSelfPermission(permission) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            deadlineNotifications.launch(permission)
                        } else if (CubeReminderManager.notificationsAllowed(clipboardContext)) {
                            requestExactAlarmAccess()
                        }
                    }
                }
            } else {
                scope.launch {
                    cubeChange(::showSaveError) {
                        val updated = engine.updateCube(scheduleCube.id, transform)
                        if (updated.details.reminder != null) requestExactAlarmAccess()
                    }
                }
            }
        }
    }
    BackHandler(enabled = openCubeId != null, onBack = ::backFromCube)
    val screen = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding()
    if (openCubeId != null) {
        Box(screen) {
            if (showTree) {
                CubeTreePage(
                    visibleCubes,
                    openCubeId,
                    onBack = ::backFromCube,
                    onRename = { renameId = it.id },
                    onArchive = { remove(it, archive = true) },
                    onOpenCube = {
                        showTree = false
                        openCube(it)
                    },
                    swapId = swapId,
                    onSelectSwap = { cube ->
                        val first = swapId
                        swapId = if (first == null) cube.id else null
                        if (first != null && first != cube.id) {
                            runDeadlineChange { resolve -> engine.swapBranches(first, cube.id, resolve) }
                        }
                    },
                    onCopy = { cube ->
                        scope.launch {
                            cubeChange(::showSaveError) {
                                clipboard = copyClipboardMedia(clipboardContext, engine.copyBranch(cube.id))
                                snackbar.currentSnackbarData?.dismiss()
                                snackbar.showSnackbar(copiedMessage)
                            }
                        }
                    },
                    onAddChild = { addChildId = it.id },
                )
            } else {
                key(openCubeId) {
                    CubeDetailsPage(
                        scheduleCube,
                        visibleCubes,
                        overdue = openCubeId in overdueIds,
                        onBack = ::backFromCube,
                        onViewTree = { showTree = true },
                        onDelete = ::requestRemoval,
                        onRename = { renameId = it.id },
                        onOpenRelated = ::openCube,
                        onToggleCompleted = { cube ->
                            if (cube.details.done) {
                                scope.launch { cubeChange(::showSaveError) { engine.setBranchStatus(cube.id, done = false) } }
                            } else complete(cube)
                        },
                        onToggleArchived = { cube ->
                            if (cube.details.archived) {
                                scope.launch { cubeChange(::showSaveError) { engine.setBranchStatus(cube.id, archived = false) } }
                            } else remove(cube, archive = true)
                        },
                        onEditSchedule = { scheduleField = it },
                        onReminderChange = { transform ->
                            scope.launch { cubeChange(::showSaveError) { engine.updateCube(openCubeId, transform) } }
                        },
                        onTypeChange = { type ->
                            scope.launch {
                                cubeChange(::showSaveError) {
                                    engine.updateCube(openCubeId) { it.copy(type = type) }
                                }
                            }
                        },
                        engine = engine,
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp))
        }
        return
    }

    val section = homeSection
    if (section != null) {
        val closeSection = {
            homeSection = null
            sectionQuery = ""
        }
        BackHandler(onBack = closeSection)
        Box(screen) {
            HomeSectionPage(
                section,
                when (section) {
                    HomeSection.Archive -> cubes.filter { it.details.archived }
                    HomeSection.Completed -> cubes.filter { it.details.done }
                    HomeSection.Profile -> emptyList()
                },
                onBack = closeSection,
                onOpenCube = ::openCube,
                query = sectionQuery,
                onQueryChange = { sectionQuery = it },
            )
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp))
        }
        return
    }

    val currentDestination = destination
    if (currentDestination != null) {
        val back = { destination = null }
        BackHandler(onBack = back)
        Column(screen) {
            CubePageHeader(stringResource(currentDestination.label), back)
            MenuDestinationPage(currentDestination, activeCubes, overdueIds, ::openCube)
        }
        return
    }

    pageState.SaveableStateProvider("main-pages") {
        Column(screen) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                HorizontalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
                    if (page == 0) {
                        MainMenuPage({ destination = it }, { homeSection = it }, theme, onThemeChange)
                    } else if (page == 1) {
                        TodayPage(
                            engine,
                            activeCubes,
                            taskPageCache,
                            overdueIds,
                            today,
                            zone,
                            isActive = pager.currentPage == 1,
                            onSaveError = ::showSaveError,
                            onDeadlineChange = ::runDeadlineChange,
                            onDelete = ::requestRemoval,
                            onComplete = { cube ->
                                if (cube.details.done) {
                                    scope.launch { cubeChange(::showSaveError) { engine.setBranchStatus(cube.id, done = false) } }
                                } else complete(cube)
                            },
                            onRename = { renameId = it.id },
                            onOpenCube = ::openCube,
                        )
                    } else if (page == 2) {
                        CubeSearchPage(
                            activeCubes,
                            query,
                            isActive = pager.currentPage == 2,
                            onQueryChange = { query = it },
                            onOpen = ::openCube,
                            onRename = { renameId = it.id },
                        )
                    } else {
                        AntiScrollPage()
                    }
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                repeat(pager.pageCount) { page ->
                    val isSelected = page == pager.currentPage
                    val description = stringResource(when (page) {
                        0 -> R.string.main_menu_title
                        1 -> R.string.today_page
                        2 -> R.string.search_cubes
                        else -> R.string.widgets_page
                    })
                    IconButton(
                        onClick = { scope.launch { pager.animateScrollToPage(page) } },
                        modifier = Modifier.semantics {
                            contentDescription = description
                            selected = isSelected
                        },
                    ) {
                        Box(
                            Modifier.size(if (isSelected) 9.dp else 7.dp).background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                CircleShape,
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayPage(
    engine: CubeEngine,
    cubes: List<Cube>,
    cache: TaskPageCache,
    overdueIds: Set<String>,
    today: LocalDate,
    zone: ZoneId,
    isActive: Boolean,
    onSaveError: () -> Unit,
    onDeadlineChange: (suspend (Boolean) -> Unit) -> Unit,
    onDelete: (Cube) -> Unit,
    onComplete: (Cube) -> Unit,
    onRename: (Cube) -> Unit,
    onOpenCube: (Cube) -> Unit,
) {
    var branchPath by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val branchId = branchPath.lastOrNull()
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("task_view", android.content.Context.MODE_PRIVATE) }
    var collapsedIds by remember { mutableStateOf(preferences.getStringSet("collapsed_cubes", emptySet()).orEmpty().toList()) }
    fun saveCollapsed(ids: List<String>) {
        collapsedIds = ids
        preferences.edit().putStringSet("collapsed_cubes", ids.toSet()).apply()
    }
    var selectedEpochDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedDate = selectedEpochDay?.let(LocalDate::ofEpochDay) ?: today
    var cachedTasks by remember(cubes, selectedDate, today, zone) {
        mutableStateOf(cache.get(cubes, selectedDate, today, zone))
    }
    LaunchedEffect(cubes, selectedDate, today, zone) {
        if (cachedTasks == null) {
            cachedTasks = withContext(Dispatchers.Default) { cache.load(cubes, selectedDate, today, zone) }
        }
    }
    val tasks = cachedTasks.orEmpty()
    val branch = tasks.find { it.id == branchId }
    val completedIds = remember(tasks, branchId) { completedTaskIds(tasks, branchId) }
    val locale = LocalConfiguration.current.locales[0]
    val dateFormatter = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    var editingKey by rememberSaveable { mutableStateOf<String?>(null) }
    var draft by rememberSaveable { mutableStateOf("") }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var addedTaskId by remember { mutableStateOf<String?>(null) }
    var savingTask by remember { mutableStateOf(false) }
    var movingId by rememberSaveable { mutableStateOf<String?>(null) }
    var destinationDay by rememberSaveable { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    fun openEditor(key: String) {
        deleteId = null
        saveCollapsed(collapsedIds - key)
        if (editingKey != key) {
            draft = ""
            editingKey = key
        }
    }

    fun closeEditor() {
        keyboard?.hide()
        editingKey = null
    }

    fun addTask(parentId: String?) {
        val title = draft.trim()
        if (title.isEmpty() || savingTask) return
        val currentEditor = editingKey
        savingTask = true
        scope.launch {
            try {
                cubeChange(onSaveError) {
                    val cube = engine.createCube(
                        CubeDetails(title = title, type = CubeType.Task, scheduledDate = selectedDate),
                        parentId,
                    )
                    addedTaskId = cube.id
                    if (editingKey == currentEditor) {
                        closeEditor()
                        draft = ""
                    }
                }
            } finally {
                savingTask = false
            }
        }
    }

    fun goBack() {
        if (editingKey != null) closeEditor()
        deleteId = null
        branchPath = branchPath.dropLast(1)
    }

    LaunchedEffect(isActive) {
        if (!isActive) {
            if (editingKey != null) closeEditor()
            deleteId = null
        }
    }

    LaunchedEffect(branchId, branch, cachedTasks) {
        if (cachedTasks != null && branchId != null && branch == null) goBack()
    }

    BackHandler(enabled = isActive && (branchId != null || editingKey != null || deleteId != null)) {
        when {
            deleteId != null -> deleteId = null
            editingKey != null -> closeEditor()
            else -> goBack()
        }
    }

    Column(Modifier.fillMaxSize()) {
        key(branchId) {
            val listState = rememberLazyListState()
            val byId = remember(cubes) { cubes.associateBy(Cube::id) }
            val density = LocalDensity.current
            val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
            val indentStep = with(density) { 32.dp.toPx() }
            val rowHeight = with(density) { TaskControlSize.toPx() }
            val edge = with(density) { 56.dp.toPx() }
            var drag by remember { mutableStateOf<TaskDrag?>(null) }
            var dragExpandedIds by remember { mutableStateOf(emptySet<String>()) }
            val rows = remember(tasks, branchId, collapsedIds, dragExpandedIds) {
                visibleTaskRows(tasks, branchId, collapsedIds, dragExpandedIds)
            }
            val calendarBand = with(density) { 38.dp.toPx() }
            val overCalendar = drag?.let { it.isOverCalendar(listState.layoutInfo, calendarBand) } == true
            val drop = if (overCalendar) null else drag?.dropTarget(listState.layoutInfo, byId, indentStep, rowHeight, branchId)
            val hover = drop?.takeIf { it.placement == DropPlacement.Inside }?.targetId
            LaunchedEffect(hover) {
                val row = rows.find { it.task.id == hover }
                if (row != null && (row.hasMore || row.collapsed)) {
                    delay(500)
                    dragExpandedIds = dragExpandedIds + row.task.id
                }
            }
            LaunchedEffect(drag?.id) {
                if (drag != null) {
                    while (true) {
                        withFrameNanos { }
                        val y = drag?.y ?: break
                        val layout = listState.layoutInfo
                        val nearTop = (y - layout.viewportStartOffset) / edge
                        val nearBottom = (layout.viewportEndOffset - y) / edge
                        val speed = (1f - nearBottom).coerceIn(0f, 1f) -
                            (1f - nearTop).coerceIn(0f, 1f)
                        if (speed != 0f) listState.scrollBy(speed * edge / 4)
                    }
                }
            }
            LaunchedEffect(addedTaskId, rows) {
                val id = addedTaskId ?: return@LaunchedEffect
                if (tasks.none { it.id == id }) return@LaunchedEffect
                val index = rows.indexOfFirst { it.task.id == id }
                if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.key == id }) {
                    val headerCount = if (branchId == null) 2 else 1
                    listState.animateScrollToItem(headerCount + index)
                }
                addedTaskId = null
            }
            Box(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    if (branchId == null) {
                        item(key = TaskCalendarKey) {
                            ClockAndCalendar(today, selectedDate) { day ->
                                if (editingKey != null) closeEditor()
                                deleteId = null
                                selectedEpochDay = day.takeUnless { it == today }?.toEpochDay()
                            }
                            HorizontalDivider()
                        }
                    }
                    item(key = TaskHeaderKey) {
                        val headerDropColor = MaterialTheme.colorScheme.primary
                        Row(
                            Modifier.fillMaxWidth().drawBehind {
                                if (branchId != null && drop?.targetId == branchId) {
                                    drawLine(headerDropColor, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx())
                                }
                            }.padding(top = 10.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (branch != null) {
                                IconButton(onClick = ::goBack) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = stringResource(R.string.back_to_tasks),
                                    )
                                }
                            }
                            Text(
                                branch?.details?.title ?: if (selectedDate == today) {
                                    stringResource(R.string.tasks_today)
                                } else {
                                    stringResource(R.string.tasks_for_date, selectedDate.format(dateFormatter))
                                },
                                Modifier.weight(1f).then(
                                    if (branch == null) Modifier else Modifier.clickable(
                                        onClickLabel = stringResource(R.string.edit_title),
                                    ) { onRename(branch) },
                                ).semantics { heading() },
                                style = MaterialTheme.typography.headlineSmall,
                                color = if (branchId != null && branchId in overdueIds) MaterialTheme.colorScheme.error else Color.Unspecified,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (branch?.details?.done == true) CompletionBadge()
                            TaskIconFrame(
                                onClick = {
                                    scope.launch {
                                        cubeChange(onSaveError) { engine.hideCompletedTasks(completedIds) }
                                    }
                                },
                                enabled = completedIds.isNotEmpty(),
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_clear_completed),
                                    contentDescription = stringResource(R.string.clear_completed_tasks),
                                    modifier = Modifier.size(16.dp),
                                    tint = if (completedIds.isNotEmpty()) MaterialTheme.colorScheme.onSurface
                                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                )
                            }
                            TaskIconButton(
                                Icons.Default.Add,
                                stringResource(if (branch == null) R.string.add_task else R.string.add_subtask),
                                onClick = { openEditor(TaskHeaderKey) },
                            )
                        }
                        InlineTaskEditor(
                            visible = editingKey == TaskHeaderKey,
                            isSubtask = branch != null,
                            draft = draft,
                            onDraftChange = { draft = it },
                            onAdd = { addTask(branchId) },
                            onCancel = ::closeEditor,
                        )
                    }
                    if (cachedTasks == null) {
                        item(key = "loading-tasks") { CircularProgressIndicator(Modifier.padding(20.dp)) }
                    } else if (rows.isEmpty() && editingKey == null) {
                        item(key = "empty-tasks") {
                            Text(
                                stringResource(R.string.empty_tasks),
                                Modifier.padding(top = 12.dp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                    items(rows, key = { it.task.id }) { row ->
                        val task = row.task
                        val colors = MaterialTheme.colorScheme
                        val placement = drop?.takeIf { it.targetId == task.id }?.placement
                        Column(
                            Modifier.animateItem().drawBehind {
                                when (placement) {
                                    DropPlacement.Inside -> drawRect(colors.primaryContainer)
                                    DropPlacement.Before -> drawLine(colors.primary, Offset.Zero, Offset(size.width, 0f), 2.dp.toPx())
                                    DropPlacement.After -> drawLine(colors.primary, Offset(0f, size.height), Offset(size.width, size.height), 2.dp.toPx())
                                    null -> if (drag?.id == task.id) drawRect(colors.surfaceContainerHighest) else Unit
                                }
                            }.taskBranchLines(row, MaterialTheme.colorScheme.outlineVariant)
                                .padding(start = TaskIndent * row.depth),
                        ) {
                            val openBranch = {
                                if (editingKey != null) closeEditor()
                                deleteId = null
                                branchPath = branchPath + task.id
                            }
                            TaskItem(
                                row,
                                overdue = task.id in overdueIds,
                                showDelete = deleteId == task.id,
                                onToggle = {
                                    deleteId = null
                                    if (editingKey != null) closeEditor()
                                    onComplete(task)
                                },
                                onLongPress = {
                                    if (editingKey != null) closeEditor()
                                    deleteId = task.id
                                },
                                onOpen = openBranch,
                                onOpenCube = {
                                    if (editingKey != null) closeEditor()
                                    deleteId = null
                                    onOpenCube(task)
                                },
                                onDragStart = { y ->
                                    val item = listState.layoutInfo.visibleItemsInfo.find { it.key == task.id }
                                    if (item != null) {
                                        drag = TaskDrag(task.id, item.offset + y)
                                        deleteId = null
                                    }
                                },
                                onDrag = { delta ->
                                    drag = drag?.let {
                                        it.copy(y = it.y + delta.y, horizontalTravel = it.horizontalTravel + delta.x * direction)
                                    }
                                },
                                onDragFinish = { commit ->
                                    val layout = listState.layoutInfo
                                    val calendarDrop = drag?.isOverCalendar(layout, calendarBand) == true
                                    val target = if (calendarDrop) null else drag?.dropTarget(layout, byId, indentStep, rowHeight, branchId)
                                    drag = null
                                    dragExpandedIds = emptySet()
                                    if (commit && calendarDrop) {
                                        destinationDay = null
                                        movingId = task.id
                                    } else if (commit && target != null) {
                                        onDeadlineChange { resolve ->
                                            engine.moveCube(
                                                task.id,
                                                target.parentId,
                                                siblingId = target.targetId.takeUnless { target.placement == DropPlacement.Inside },
                                                after = target.placement == DropPlacement.After,
                                                resolveDeadlines = resolve,
                                            )
                                            if (target.placement == DropPlacement.Inside) {
                                                saveCollapsed(collapsedIds - target.targetId)
                                            }
                                        }
                                    }
                                },
                                onRename = {
                                    if (editingKey != null) closeEditor()
                                    deleteId = null
                                    onRename(task)
                                },
                                onAdd = { openEditor(task.id) },
                                onCollapse = {
                                    if (editingKey != null) closeEditor()
                                    deleteId = null
                                    saveCollapsed(if (row.collapsed) collapsedIds - task.id else collapsedIds + task.id)
                                },
                                onDelete = {
                                    deleteId = null
                                    onDelete(task)
                                },
                                onReadMore = openBranch,
                            )
                            InlineTaskEditor(
                                visible = editingKey == task.id,
                                isSubtask = true,
                                draft = draft,
                                onDraftChange = { draft = it },
                                onAdd = { addTask(task.id) },
                                onCancel = ::closeEditor,
                                modifier = Modifier.padding(start = 24.dp),
                            )
                        }
                    }
                    item(key = "list-bottom") { Spacer(Modifier.height(12.dp)) }
                }
                val dragging = drag
                val draggedCube = dragging?.id?.let(byId::get)
                if (dragging != null && draggedCube != null) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter),
                        color = if (overCalendar) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Row(
                            Modifier.height(38.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.drop_on_calendar), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Surface(
                        modifier = Modifier.align(Alignment.TopEnd).offset {
                            IntOffset(0, (dragging.y + 10.dp.toPx()).roundToInt().coerceAtLeast(0))
                        },
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        shape = MaterialTheme.shapes.small,
                        shadowElevation = 4.dp,
                    ) {
                        Text(
                            draggedCube.details.title,
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    val moving = cubes.find { it.id == movingId }
    if (moving != null) {
        fun cancelMove() {
            movingId = null
            destinationDay = null
        }
        fun moveTo(date: LocalDate, keepParents: Boolean) {
            cancelMove()
            scope.launch {
                cubeChange(onSaveError) {
                    engine.scheduleBranch(moving.id, date, keepParents)
                    branchPath = emptyList()
                    selectedEpochDay = date.takeUnless { it == today }?.toEpochDay()
                }
            }
        }
        val day = destinationDay?.let(LocalDate::ofEpochDay)
        if (day == null) {
            TaskDatePicker(selectedDate, onDismiss = ::cancelMove, title = stringResource(R.string.move_to_date)) { date ->
                if (moving.parentId == null) moveTo(date, keepParents = false)
                else destinationDay = date.toEpochDay()
            }
        } else {
            AlertDialog(
                onDismissRequest = ::cancelMove,
                title = { Text(stringResource(R.string.move_task_branch)) },
                text = { Text(stringResource(R.string.move_branch_prompt)) },
                confirmButton = {
                    TextButton(onClick = { moveTo(day, keepParents = true) }) { Text(stringResource(R.string.keep_parent_path)) }
                },
                dismissButton = {
                    TextButton(onClick = { moveTo(day, keepParents = false) }) { Text(stringResource(R.string.move_only_branch)) }
                },
            )
        }
    }

}

@Composable
private fun MainMenuPage(
    onDestination: (MenuDestination) -> Unit,
    onSection: (HomeSection) -> Unit,
    theme: GoalTheme,
    onThemeChange: (GoalTheme) -> Unit,
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            HomeMenu(onSection)
            Text(
                stringResource(R.string.main_menu_title),
                Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            TaskIconButton(Icons.Default.Settings, stringResource(R.string.settings), onClick = { showSettings = true })
        }
        MenuCards(onDestination)
    }
    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text(stringResource(R.string.settings)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    Text(stringResource(R.string.theme), style = MaterialTheme.typography.titleSmall)
                    GoalTheme.entries.forEach { option ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = TaskControlSize).selectable(
                                selected = option == theme,
                                onClick = { onThemeChange(option) },
                                role = Role.RadioButton,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = option == theme, onClick = null)
                            Text(stringResource(option.label))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

@Composable
private fun TaskItem(
    row: TaskRow,
    overdue: Boolean,
    showDelete: Boolean,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
    onOpen: () -> Unit,
    onOpenCube: () -> Unit,
    onDragStart: (Float) -> Unit,
    onDrag: (Offset) -> Unit,
    onDragFinish: (Boolean) -> Unit,
    onRename: () -> Unit,
    onAdd: () -> Unit,
    onDelete: () -> Unit,
    onReadMore: () -> Unit,
    onCollapse: () -> Unit,
) {
    val task = row.task.details
    val colors = MaterialTheme.colorScheme
    val tilt = remember { Animatable(0f) }
    LaunchedEffect(showDelete) {
        tilt.snapTo(0f)
        if (showDelete) {
            tilt.animateTo(0f, keyframes {
                durationMillis = 440
                -1.8f at 65
                1.8f at 140
                -1.4f at 215
                1.1f at 285
                -0.6f at 355
            })
        }
    }

    val openDelete by rememberUpdatedState(onLongPress)
    val openTask by rememberUpdatedState(onOpen)
    val startDrag by rememberUpdatedState(onDragStart)
    val moveDrag by rememberUpdatedState(onDrag)
    val finishDrag by rememberUpdatedState(onDragFinish)
    val container = LocalPinnableContainer.current
    val haptics = LocalHapticFeedback.current
    val actionsLabel = stringResource(R.string.show_task_actions)
    val openLabel = stringResource(R.string.open_task_branch, task.title)
    val overdueLabel = stringResource(R.string.task_overdue)
    val completionLabel = stringResource(R.string.task_completion, task.title)

    Row(Modifier.fillMaxWidth().graphicsLayer { rotationZ = tilt.value }) {
        Box(
            Modifier.size(TaskControlSize)
                .toggleable(value = task.done, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = completionLabel },
            contentAlignment = Alignment.Center,
        ) {
            Checkbox(checked = task.done, onCheckedChange = null, modifier = Modifier.scale(0.85f))
        }
        Text(
            task.title,
            Modifier.weight(1f)
                .heightIn(min = TaskControlSize)
                .pointerInput(haptics, container) {
                    var pin: androidx.compose.ui.layout.PinnableContainer.PinnedHandle? = null
                    try {
                        detectTaskPress(
                            onTap = { openTask() },
                            onHold = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                            onDragStart = { y ->
                                pin = container?.pin()
                                startDrag(y)
                            },
                            onDrag = { moveDrag(it) },
                            onFinish = { dragged, commit ->
                                if (dragged) finishDrag(commit) else if (commit) openDelete()
                                pin?.release()
                                pin = null
                            },
                        )
                    } finally {
                        pin?.release()
                    }
                }
                .semantics {
                    if (overdue) stateDescription = overdueLabel
                    onClick(label = openLabel) {
                        openTask()
                        true
                    }
                    onLongClick(label = actionsLabel) {
                        openDelete()
                        true
                    }
                }
                .padding(vertical = 12.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = when {
                overdue -> colors.error
                task.done -> colors.onSurfaceVariant
                else -> colors.onBackground
            },
            textDecoration = if (task.done) TextDecoration.LineThrough else TextDecoration.None,
        )
        if (task.done) CompletionBadge()
        if (row.hasChildren) {
            TaskIconButton(
                if (row.collapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                stringResource(if (row.collapsed) R.string.expand_task else R.string.collapse_task, task.title),
                onClick = onCollapse,
            )
        }
        TaskIconButton(
            if (showDelete) Icons.Default.Delete else Icons.Default.Edit,
            stringResource(if (showDelete) R.string.delete_task else R.string.rename_cube, task.title),
            onClick = if (showDelete) onDelete else onRename,
        )
        if (showDelete) {
            TaskIconFrame(onClick = onOpenCube) {
                Icon(
                    painterResource(R.drawable.ic_cube),
                    contentDescription = stringResource(R.string.open_cube, task.title),
                    modifier = Modifier.size(16.dp),
                    tint = colors.onSurface,
                )
            }
        } else {
            TaskIconButton(Icons.Default.Add, stringResource(R.string.add_subtask_to, task.title), onClick = onAdd)
        }
    }

    if (row.hasMore) {
        val description = stringResource(R.string.read_more_for, task.title)
        TextButton(
            onClick = onReadMore,
            modifier = Modifier.padding(start = TaskControlSize)
                .semantics { contentDescription = description },
        ) {
            Text(stringResource(R.string.read_more))
        }
    }
}

@Composable
internal fun TaskIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TaskIconFrame(onClick, enabled) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun TaskIconFrame(
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(TaskControlSize)) {
        Box(
            Modifier.size(28.dp).background(colors.surfaceContainerHighest, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

private fun Modifier.taskBranchLines(row: TaskRow, color: Color): Modifier = drawBehind {
    val anchorY = (TaskControlSize / 2).toPx()
    val isRtl = layoutDirection == LayoutDirection.Rtl
    fun fromStart(distance: Float): Float = if (isRtl) size.width - distance else distance
    fun trunk(depth: Int): Float = ((TaskControlSize / 2) + TaskIndent * depth).toPx()
    fun vertical(depth: Int, startY: Float, endY: Float) {
        val x = fromStart(trunk(depth))
        drawLine(color, Offset(x, startY), Offset(x, endY), strokeWidth = 1.dp.toPx())
    }

    row.continuingAncestorDepths.forEach { vertical(it, 0f, size.height) }
    if (row.depth > 0) {
        vertical(row.depth - 1, 0f, if (row.hasNextSibling) size.height else anchorY)
        drawLine(
            color,
            Offset(fromStart(trunk(row.depth - 1)), anchorY),
            Offset(fromStart(trunk(row.depth) - 9.dp.toPx()), anchorY),
            strokeWidth = 1.dp.toPx(),
        )
    }
    if (row.hasVisibleChildren) vertical(row.depth, anchorY + 9.dp.toPx(), size.height)
}

private suspend fun cubeChange(onError: () -> Unit, change: suspend () -> Unit) {
    try {
        change()
    } catch (failure: IOException) {
        onError()
    } catch (failure: IllegalArgumentException) {
        onError()
    }
}

@Composable
private fun InlineTaskEditor(
    visible: Boolean,
    isSubtask: Boolean,
    draft: String,
    onDraftChange: (String) -> Unit,
    onAdd: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current

        Row(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = draft,
                onValueChange = { if (visible) onDraftChange(it) },
                modifier = Modifier.weight(1f).focusRequester(focus),
                label = {
                    Text(stringResource(if (isSubtask) R.string.subtask_name else R.string.task_name))
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (visible) onAdd() }),
            )
            TextButton(onClick = onAdd, enabled = visible && draft.isNotBlank()) {
                Text(stringResource(R.string.add))
            }
            IconButton(onClick = onCancel, enabled = visible) {
                Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel))
            }
        }
        LaunchedEffect(visible) {
            if (visible) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
    }
}
