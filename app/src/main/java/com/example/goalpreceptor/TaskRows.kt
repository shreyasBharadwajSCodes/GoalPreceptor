package com.example.goalpreceptor

import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeDeadline
import com.example.goalpreceptor.cube.CubeType
import java.time.LocalDate
import java.time.ZoneId

internal data class TaskRow(
    val task: Cube,
    val depth: Int,
    val hasMore: Boolean,
    val hasVisibleChildren: Boolean,
    val hasChildren: Boolean,
    val collapsed: Boolean,
    val hasNextSibling: Boolean,
    val continuingAncestorDepths: List<Int>,
)

internal fun visibleTaskRows(
    tasks: List<Cube>,
    parentId: String?,
    collapsedIds: List<String> = emptyList(),
    dragExpandedIds: Set<String> = emptySet(),
): List<TaskRow> {
    val children = tasks.filterNot { it.details.archived }.groupBy(Cube::parentId)
    val collapsed = collapsedIds.toHashSet()
    return buildList {
        fun appendChildren(id: String?, depth: Int, continuingAncestorDepths: List<Int>) {
            val siblings = children[id].orEmpty()
            siblings.forEachIndexed { index, task ->
                val hasChildren = task.id in children
                val hasNextSibling = index < siblings.lastIndex
                val isCollapsed = task.id in collapsed && task.id !in dragExpandedIds
                val hasVisibleChildren = hasChildren && !isCollapsed && (depth < 2 || task.id in dragExpandedIds)
                add(
                    TaskRow(
                        task = task,
                        depth = depth,
                        hasMore = hasChildren && !isCollapsed && !hasVisibleChildren,
                        hasChildren = hasChildren,
                        collapsed = isCollapsed,
                        hasVisibleChildren = hasVisibleChildren,
                        hasNextSibling = hasNextSibling,
                        continuingAncestorDepths = continuingAncestorDepths,
                    ),
                )
                if (hasVisibleChildren) {
                    val nextDepths = if (depth > 0 && hasNextSibling) {
                        continuingAncestorDepths + (depth - 1)
                    } else {
                        continuingAncestorDepths
                    }
                    appendChildren(task.id, (depth + 1).coerceAtMost(3), nextDepths.filter { it < depth })
                }
            }
        }
        appendChildren(parentId, 0, emptyList())
    }
}

/** Keep ancestors of matching tasks so each result retains its hierarchy. */
internal fun tasksOnDate(
    cubes: List<Cube>,
    date: LocalDate,
    today: LocalDate,
    zone: ZoneId,
): List<Cube> {
    val children = cubes.groupBy(Cube::parentId)
    val pending = ArrayDeque<Pair<Cube, String?>>()
    children[null].orEmpty().forEach { pending.addLast(it to null) }
    val byId = mutableMapOf<String, Cube>()
    while (pending.isNotEmpty()) {
        val (cube, taskParent) = pending.removeFirst()
        if (cube.details.archived) continue
        val isTask = cube.details.type == CubeType.Task && !(cube.details.done && cube.details.hiddenFromTasks)
        if (isTask) byId[cube.id] = cube.copy(parentId = taskParent)
        val nextParent = if (isTask) cube.id else taskParent
        children[cube.id].orEmpty().forEach { pending.addLast(it to nextParent) }
    }
    val included = mutableSetOf<String>()
    for (task in byId.values) {
        val dueDate = when (val deadline = task.details.deadline) {
            is CubeDeadline.Date -> deadline.value
            is CubeDeadline.DateTime -> deadline.value.withZoneSameInstant(zone).toLocalDate()
            else -> null
        }
        if ((task.details.scheduledDate ?: dueDate ?: today) != date) continue
        var ancestor: Cube? = task
        while (ancestor != null && included.add(ancestor.id)) {
            ancestor = ancestor.parentId?.let(byId::get)
        }
    }
    return cubes.mapNotNull { if (it.id in included) byId.getValue(it.id) else null }
}


/** Archived branches are excluded from the main task, search and tree views. */
internal fun activeCubeBranches(cubes: List<Cube>): List<Cube> {
    val children = cubes.groupBy(Cube::parentId)
    val pending = ArrayDeque(children[null].orEmpty())
    val visibleIds = mutableSetOf<String>()
    while (pending.isNotEmpty()) {
        val cube = pending.removeFirst()
        if (!cube.details.archived) {
            visibleIds.add(cube.id)
            pending.addAll(children[cube.id].orEmpty())
        }
    }
    return cubes.filter { it.id in visibleIds }
}

/** Includes completed tasks inside collapsed sections of the current page. */
internal fun completedTaskIds(tasks: List<Cube>, branchId: String?): Set<String> {
    if (branchId == null) return tasks.filter { it.details.done }.mapTo(mutableSetOf(), Cube::id)
    val children = tasks.groupBy(Cube::parentId)
    val branch = tasks.find { it.id == branchId } ?: return emptySet()
    val pending = ArrayDeque(listOf(branch))
    return buildSet {
        while (pending.isNotEmpty()) {
            val task = pending.removeFirst()
            if (task.details.done) add(task.id)
            pending.addAll(children[task.id].orEmpty())
        }
    }
}

/** Keeps recent task-page projections for the current immutable cube snapshot. */
internal class TaskPageCache {
    private var snapshot: List<Cube>? = null
    private val pages = LinkedHashMap<Triple<LocalDate, LocalDate, ZoneId>, List<Cube>>(8, 0.75f, true)

    @Synchronized
    fun get(cubes: List<Cube>, date: LocalDate, today: LocalDate, zone: ZoneId): List<Cube>? =
        if (snapshot === cubes) pages[Triple(date, today, zone)] else null

    fun load(cubes: List<Cube>, date: LocalDate, today: LocalDate, zone: ZoneId): List<Cube> {
        get(cubes, date, today, zone)?.let { return it }
        val result = tasksOnDate(cubes, date, today, zone)
        synchronized(this) {
            if (snapshot !== cubes) {
                snapshot = cubes
                pages.clear()
            }
            pages[Triple(date, today, zone)] = result
            if (pages.size > 7) pages.remove(pages.keys.first())
        }
        return result
    }
}
