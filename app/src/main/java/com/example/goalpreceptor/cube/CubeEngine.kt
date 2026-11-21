package com.example.goalpreceptor.cube

import java.time.LocalDate
import java.util.Collections
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface CubeEngine {
    /** Current snapshot in display order, including archived cubes. */
    val cubes: StateFlow<List<Cube>>

    fun findCube(id: String): Cube? = cubes.value.find { it.id == id }
    fun childrenOf(parentId: String?): List<Cube> = cubes.value.filter { it.parentId == parentId }

    /** Case-insensitive label search. A blank query returns every cube. */
    fun searchByLabel(query: String): List<Cube> =
        cubes.value.filter { it.details.label.contains(query.trim(), ignoreCase = true) }

    /** Pass an empty label to assign the next available numeric label. */
    suspend fun createCube(details: CubeDetails, parentId: String? = null): Cube

    suspend fun copyBranch(id: String): CubeClipboard
    suspend fun pasteBranch(clipboard: CubeClipboard, parentId: String, resolveDeadlines: Boolean = false): Cube
    suspend fun swapBranches(firstId: String, secondId: String, resolveDeadlines: Boolean = false)
    suspend fun setDeadline(id: String, deadline: CubeDeadline?, resolveDeadlines: Boolean = false): Cube

    suspend fun loadContent(ref: CubeContentRef?): List<CubeContent>
    suspend fun saveContent(id: String, content: List<CubeContent>)

    /** Updates the latest details atomically. The transform should only compute new details. */
    suspend fun updateCube(id: String, transform: (CubeDetails) -> CubeDetails): Cube
    /** Completes the branch and returns the unfinished parent if all its children are done. */
    suspend fun completeCube(id: String, requireCompletedChildren: Boolean = false): String?

    suspend fun setBranchStatus(id: String, done: Boolean? = null, archived: Boolean? = null)
    suspend fun hideCompletedTasks(ids: Set<String>)
    suspend fun rollForwardTasks(today: LocalDate)
    suspend fun scheduleBranch(id: String, date: LocalDate, keepParents: Boolean)

    /** Places the branch before or after a sibling when one is supplied. */
    suspend fun moveCube(id: String, parentId: String?, siblingId: String? = null, after: Boolean = false, resolveDeadlines: Boolean = false): Cube

    /** Removes the cube and all descendants. Returns null if the cube is already absent. */
    suspend fun deleteBranch(id: String): DeletedCubeBranch?

    /** Removes only this cube and reparents its direct children to its parent, or to roots. */
    suspend fun deleteCubeAndKeepChildren(id: String): Boolean

    /** Returns false if the branch can no longer be restored under its original parent. */
    suspend fun restoreBranch(branch: DeletedCubeBranch): Boolean
}

class DeadlineConflict : IllegalArgumentException("A child deadline exceeds its parent's deadline")

class CubeClipboard internal constructor(internal val entries: List<Entry>) {
    internal data class Entry(val parentIndex: Int?, val details: CubeDetails, val content: List<CubeContent>)
}

class DeletedCubeBranch internal constructor(internal val entries: List<IndexedValue<Cube>>)

internal interface CubeStorage {
    fun load(): List<Cube>
    fun save(cubes: List<Cube>)
    fun readContent(ref: CubeContentRef): List<CubeContent>
    fun writeContent(content: List<CubeContent>): CubeContentRef
}

internal class PersistentCubeEngine(private val storage: CubeStorage) : CubeEngine {
    private val mutex = Mutex()
    private val state = MutableStateFlow(loadSnapshot(storage))
    override val cubes: StateFlow<List<Cube>> = state.asStateFlow()
    private var nextLabel = 1L

    override suspend fun createCube(details: CubeDetails, parentId: String?): Cube = write {
        requireParent(parentId)
        val byId = state.value.associateBy(Cube::id)
        val usedLabels = state.value.mapTo(mutableSetOf()) { it.details.label }
        val label = if (details.label.isEmpty()) generateLabel(usedLabels) else checkedLabel(details.label, usedLabels)
        val scheduled = if (details.type == CubeType.Task && details.scheduledDate == null) {
            details.copy(scheduledDate = LocalDate.now())
        } else details
        val cube = Cube(UUID.randomUUID().toString(), scheduled.copy(label = label), parentId)
        require(deadlinesFit(cube.details.deadline, parentId, byId)) { "Deadline exceeds an ancestor's deadline" }
        publish(state.value + cube)
        requireCube(cube.id)
    }

    override suspend fun copyBranch(id: String): CubeClipboard = write {
        val branch = branchCubes(requireCube(id), state.value.associateBy(Cube::id))
        val positions = branch.mapIndexed { index, cube -> cube.id to index }.toMap()
        CubeClipboard(branch.map { cube ->
            CubeClipboard.Entry(
                cube.parentId?.let(positions::get),
                cube.details.copy(contentRef = null),
                cube.details.contentRef?.let(storage::readContent).orEmpty(),
            )
        })
    }

    override suspend fun pasteBranch(clipboard: CubeClipboard, parentId: String, resolveDeadlines: Boolean): Cube = write {
        requireParent(parentId)
        val labels = state.value.mapTo(mutableSetOf()) { it.details.label }
        val ids = clipboard.entries.map { UUID.randomUUID().toString() }
        val nodes = clipboard.entries.mapIndexed { index, entry ->
            val label = generateLabel(labels)
            labels.add(label)
            Cube(ids[index], entry.details.copy(label = label, hiddenFromTasks = false),
                entry.parentIndex?.let(ids::get) ?: parentId)
        }
        val adjusted = enforceDeadlines(state.value + nodes, resolveDeadlines)
        val contentRefs = ids.zip(clipboard.entries.map { entry ->
            entry.content.takeIf { it.isNotEmpty() }?.let(storage::writeContent)
        }).toMap()
        publish(adjusted.map { cube ->
            if (cube.id in contentRefs) cube.copy(details = cube.details.copy(contentRef = contentRefs[cube.id]))
            else cube
        })
        requireCube(ids.first())
    }

    override suspend fun swapBranches(firstId: String, secondId: String, resolveDeadlines: Boolean): Unit = write {
        if (firstId == secondId) return@write
        val byId = state.value.associateBy(Cube::id)
        val first = requireCube(firstId)
        val second = requireCube(secondId)
        val sameLineage = ancestorPath(first, byId).any { it.id == secondId } ||
            ancestorPath(second, byId).any { it.id == firstId }

        // In the same lineage, swap the occupants of the two positions and their incident links.
        fun parentAtPosition(parentId: String?): String? = if (sameLineage) {
            when (parentId) {
                firstId -> secondId
                secondId -> firstId
                else -> parentId
            }
        } else parentId

        val swapped = state.value.map { position ->
            val occupant = when (position.id) {
                firstId -> second
                secondId -> first
                else -> position
            }
            val parentId = parentAtPosition(position.parentId)
            if (occupant.parentId == parentId) occupant else occupant.copy(parentId = parentId)
        }
        publish(enforceDeadlines(swapped, resolveDeadlines))
    }

    override suspend fun setDeadline(id: String, deadline: CubeDeadline?, resolveDeadlines: Boolean): Cube = write {
        requireCube(id)
        publish(enforceDeadlines(state.value.map { cube ->
            if (cube.id == id) cube.copy(details = cube.details.copy(deadline = deadline, timeOnlyDeadlineDay = null)) else cube
        }, resolveDeadlines))
        requireCube(id)
    }

    override suspend fun loadContent(ref: CubeContentRef?): List<CubeContent> = withContext(Dispatchers.IO) {
        ref?.let(storage::readContent).orEmpty()
    }

    override suspend fun saveContent(id: String, content: List<CubeContent>): Unit = write {
        val cube = requireCube(id)
        val ref = content.takeIf { it.isNotEmpty() }?.let(storage::writeContent)
        replace(cube.copy(details = cube.details.copy(contentRef = ref)))
    }

    override suspend fun updateCube(id: String, transform: (CubeDetails) -> CubeDetails): Cube = write {
        val cube = requireCube(id)
        val transformed = transform(cube.details)
        val updated = if (transformed.deadline == cube.details.deadline) transformed
            else transformed.copy(timeOnlyDeadlineDay = null)
        val details = if (updated.type == CubeType.Task && updated.scheduledDate == null) {
            updated.copy(scheduledDate = LocalDate.now())
        } else updated
        if (details.label != cube.details.label) {
            checkedLabel(details.label, state.value.mapTo(mutableSetOf()) { it.details.label })
        }
        if (details.deadline != cube.details.deadline && details.deadline != null) {
            val byId = state.value.associateBy(Cube::id)
            require(deadlinesFit(details.deadline, cube.parentId, byId)) { "Deadline exceeds an ancestor's deadline" }
            require(branchCubes(cube, byId).drop(1).none { descendant ->
                descendant.details.deadline?.isAfter(details.deadline) == true
            }) { "Deadline precedes a descendant's deadline" }
        }
        replace(cube.copy(details = details))
    }

    override suspend fun completeCube(id: String, requireCompletedChildren: Boolean): String? = write {
        val cube = findCube(id) ?: return@write null
        if (cube.details.done) return@write null
        val byId = state.value.associateBy(Cube::id)
        if (requireCompletedChildren && !childrenAreDone(cube, byId)) return@write null
        replace(cube.copy(details = cube.details.copy(done = true)))
        val updated = state.value.associateBy(Cube::id)
        val parent = cube.parentId?.let(updated::get) ?: return@write null
        parent.id.takeIf { !parent.details.done && childrenAreDone(parent, updated) }
    }

    override suspend fun setBranchStatus(id: String, done: Boolean?, archived: Boolean?) = write {
        val cube = requireCube(id)
        val byId = state.value.associateBy(Cube::id)
        val branch = branchCubes(cube, byId).mapTo(mutableSetOf(), Cube::id)
        val ancestors = ancestorPath(cube, byId).mapTo(mutableSetOf(), Cube::id)
        val today = LocalDate.now()
        publish(state.value.map { node ->
            val inBranch = node.id in branch
            val inAncestors = node.id in ancestors
            val details = node.details
            val nextDone = if (inBranch || (inAncestors && done == false)) done ?: details.done else details.done
            val nextArchived = if (inBranch || (inAncestors && archived == false)) archived ?: details.archived else details.archived
            val becameActive = !nextDone && !nextArchived && (details.done || details.archived)
            node.copy(details = details.copy(
                done = nextDone,
                archived = nextArchived,
                scheduledDate = if (becameActive && details.type == CubeType.Task) {
                    maxOf(details.scheduledDate ?: today, today)
                } else details.scheduledDate,
                hiddenFromTasks = if (done == false && (inBranch || inAncestors)) false else details.hiddenFromTasks,
            ))
        })
    }

    override suspend fun hideCompletedTasks(ids: Set<String>) = write {
        val updated = state.value.map { cube ->
            if (cube.id in ids && cube.details.done && !cube.details.hiddenFromTasks) {
                cube.copy(details = cube.details.copy(hiddenFromTasks = true))
            } else cube
        }
        if (updated != state.value) publish(updated)
    }

    override suspend fun rollForwardTasks(today: LocalDate) = write {
        val updated = state.value.map { cube ->
            val details = cube.details
            val date = details.scheduledDate
            if (details.type == CubeType.Task && (date == null || (!details.done && !details.archived && date < today))) {
                cube.copy(details = details.copy(scheduledDate = today))
            } else cube
        }
        if (updated != state.value) publish(updated)
    }

    override suspend fun scheduleBranch(id: String, date: LocalDate, keepParents: Boolean) = write {
        val cube = requireCube(id)
        val byId = state.value.associateBy(Cube::id)
        val branch = branchCubes(cube, byId).mapTo(mutableSetOf(), Cube::id)
        val usedLabels = state.value.mapTo(mutableSetOf()) { it.details.label }
        var copiedParentId: String? = null
        val copies = if (keepParents && cube.details.scheduledDate != date) {
            ancestorPath(cube, byId).asReversed().map { ancestor ->
                val label = generateLabel(usedLabels)
                usedLabels.add(label)
                Cube(
                    UUID.randomUUID().toString(),
                    ancestor.details.copy(label = label, scheduledDate = date, hiddenFromTasks = false),
                    copiedParentId,
                ).also { copiedParentId = it.id }
            }
        } else emptyList()
        val parentId = if (!keepParents || copies.isNotEmpty()) copiedParentId else cube.parentId
        val moved = state.value.map { node ->
            if (node.id !in branch) node else node.copy(
                parentId = if (node.id == id) parentId else node.parentId,
                details = node.details.copy(scheduledDate = date, hiddenFromTasks = false),
            )
        }
        publish(moved + copies)
    }

    private fun generateLabel(usedLabels: Set<String>): String {
        var generated: String
        do {
            generated = "#${nextLabel++}"
        } while (generated in usedLabels)
        return generated
    }

    override suspend fun moveCube(id: String, parentId: String?, siblingId: String?, after: Boolean, resolveDeadlines: Boolean): Cube = write {
        val cube = requireCube(id)
        val byId = state.value.associateBy(Cube::id)
        requireParent(parentId)
        var ancestor = parentId
        while (ancestor != null) {
            require(ancestor != id) { "A cube cannot be its own ancestor" }
            ancestor = byId.getValue(ancestor).parentId
        }
        if (siblingId == null && cube.parentId == parentId) return@write cube
        val reordered = state.value.filterNot { it.id == id }.toMutableList()
        val index = if (siblingId == null) {
            reordered.size
        } else {
            require(siblingId != id && requireCube(siblingId).parentId == parentId) { "Invalid sibling" }
            reordered.indexOfFirst { it.id == siblingId } + if (after) 1 else 0
        }
        reordered.add(index, cube.copy(parentId = parentId))
        publish(enforceDeadlines(reordered, resolveDeadlines))
        requireCube(id)
    }

    override suspend fun deleteBranch(id: String): DeletedCubeBranch? = write {
        val root = findCube(id) ?: return@write null
        val byId = state.value.associateBy(Cube::id)
        val branchIds = branchCubes(root, byId).mapTo(mutableSetOf(), Cube::id)
        val (deleted, kept) = state.value.withIndex().partition { it.value.id in branchIds }
        publish(kept.map { it.value })
        DeletedCubeBranch(deleted)
    }

    override suspend fun deleteCubeAndKeepChildren(id: String): Boolean = write {
        val cube = findCube(id) ?: return@write false
        val updated = state.value.filterNot { it.id == id }.map {
            if (it.parentId == id) it.copy(parentId = cube.parentId) else it
        }
        publish(updated)
        true
    }

    override suspend fun restoreBranch(branch: DeletedCubeBranch): Boolean = write {
        val restored = state.value.toMutableList()
        val existing = restored.associateBy(Cube::id)
        val usedLabels = restored.mapTo(mutableSetOf()) { it.details.label }
        val branchIds = branch.entries.mapTo(mutableSetOf()) { it.value.id }
        if (branch.entries.any { (_, cube) ->
            cube.id in existing || cube.details.label in usedLabels ||
                (cube.parentId != null && cube.parentId !in existing && cube.parentId !in branchIds)
        }) return@write false

        val branchRoot = branch.entries.firstOrNull { it.value.parentId !in branchIds }?.value
            ?: return@write false
        if (branch.entries.any { !deadlinesFit(it.value.details.deadline, branchRoot.parentId, existing) }) {
            return@write false
        }
        branch.entries.forEach { (index, cube) -> restored.add(index.coerceAtMost(restored.size), cube) }
        publish(restored)
        true
    }

    private suspend fun <T> write(action: () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock { action() }
    }

    private fun requireCube(id: String): Cube = requireNotNull(findCube(id)) { "Unknown cube: $id" }

    private fun requireParent(id: String?) {
        if (id != null) requireCube(id)
    }

    private fun replace(cube: Cube): Cube {
        publish(state.value.map { if (it.id == cube.id) cube else it })
        return requireCube(cube.id)
    }

    private fun publish(updated: List<Cube>) {
        val snapshot = snapshot(updated)
        storage.save(snapshot)
        state.value = snapshot
    }
}

private val numericLabel = Regex("#[0-9]+")

private fun checkedLabel(label: String, usedLabels: Set<String>): String {
    require(numericLabel.matches(label)) { "Cube labels must be # followed by digits" }
    require(label !in usedLabels) { "Cube label is already in use" }
    return label
}

private fun branchCubes(root: Cube, byId: Map<String, Cube>): List<Cube> = buildList {
    val pending = ArrayDeque(listOf(root))
    while (pending.isNotEmpty()) {
        val cube = pending.removeFirst()
        add(cube)
        cube.childIds.orEmpty().forEach { pending.addLast(byId.getValue(it)) }
    }
}

private fun ancestorPath(cube: Cube, byId: Map<String, Cube>): List<Cube> = buildList {
    var current = cube.parentId?.let(byId::get)
    while (current != null) {
        add(current)
        current = current.parentId?.let(byId::get)
    }
}

private fun enforceDeadlines(cubes: List<Cube>, resolve: Boolean): List<Cube> {
    val children = cubes.groupBy(Cube::parentId)
    val pending = ArrayDeque<Pair<Cube, CubeDeadline?>>()
    children[null].orEmpty().forEach { pending.addLast(it to null) }
    val adjustments = mutableMapOf<String, CubeDeadline>()
    while (pending.isNotEmpty()) {
        val (cube, limit) = pending.removeFirst()
        val deadline = cube.details.deadline
        val effective = if (deadline != null && limit != null && deadline.isAfter(limit)) {
            if (!resolve) throw DeadlineConflict()
            adjustments[cube.id] = limit
            limit
        } else deadline
        children[cube.id].orEmpty().forEach { pending.addLast(it to (effective ?: limit)) }
    }
    return cubes.map { cube ->
        val adjusted = adjustments[cube.id]
        if (adjusted == null) cube else cube.copy(details = cube.details.copy(deadline = adjusted, timeOnlyDeadlineDay = null))
    }
}

private fun deadlinesFit(deadline: CubeDeadline?, parentId: String?, byId: Map<String, Cube>): Boolean {
    if (deadline == null) return true
    var ancestor = parentId?.let(byId::getValue)
    while (ancestor != null) {
        val limit = ancestor.details.deadline
        if (limit != null && deadline.isAfter(limit)) return false
        ancestor = ancestor.parentId?.let(byId::getValue)
    }
    return true
}

private fun loadSnapshot(storage: CubeStorage): List<Cube> {
    val cubes = storage.load()
    val ids = cubes.mapTo(mutableSetOf(), Cube::id)
    require(ids.size == cubes.size && ids.none { it.isBlank() }) { "Invalid cube IDs" }
    val children = cubes.groupBy(Cube::parentId)
    val pending = ArrayDeque(children[null].orEmpty())
    var reachable = 0
    while (pending.isNotEmpty()) {
        val cube = pending.removeFirst()
        reachable++
        pending.addAll(children[cube.id].orEmpty())
    }
    require(reachable == cubes.size) { "Cube storage contains an invalid hierarchy" }
    val reserved = cubes.mapTo(mutableSetOf()) { it.details.label }.filterTo(mutableSetOf(), numericLabel::matches)
    val used = mutableSetOf<String>()
    var next = 1L
    val migrated = cubes.map { cube ->
        val previous = cube.details.label
        val label = if (numericLabel.matches(previous) && used.add(previous)) previous else {
            while ("#$next" in reserved) next++
            "#${next++}"
        }
        cube.copy(details = cube.details.copy(label = label))
    }
    val result = snapshot(migrated)
    if (cubes.indices.any { cubes[it].details != result[it].details }) storage.save(result)
    return result
}

private fun childrenAreDone(cube: Cube, byId: Map<String, Cube>): Boolean {
    val children = cube.childIds.orEmpty()
    return children.isNotEmpty() && children.all { byId.getValue(it).details.done }
}

private fun snapshot(cubes: List<Cube>): List<Cube> {
    val children = cubes.groupBy(Cube::parentId)
    val pending = ArrayDeque(children[null].orEmpty())
    val byId = mutableMapOf<String, Cube>()
    while (pending.isNotEmpty()) {
        val cube = pending.removeFirst()
        val parent = cube.parentId?.let(byId::getValue)?.details
        val descendants = children[cube.id].orEmpty()
        val childIds = descendants.takeIf { it.isNotEmpty() }?.map(Cube::id)
        byId[cube.id] = cube.copy(
            details = cube.details.copy(
                done = cube.details.done || parent?.done == true,
                archived = cube.details.archived || parent?.archived == true,
                timeOnlyDeadlineDay = if (cube.details.type == CubeType.Task && cube.details.deadline is CubeDeadline.Time) {
                    cube.details.timeOnlyDeadlineDay ?: cube.details.scheduledDate ?: LocalDate.now()
                } else null,
            ),
            childIds = childIds?.let { Collections.unmodifiableList(it) },
        )
        pending.addAll(descendants)
    }
    return Collections.unmodifiableList(cubes.map { byId.getValue(it.id) })
}

