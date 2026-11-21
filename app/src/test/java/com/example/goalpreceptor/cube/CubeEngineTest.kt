package com.example.goalpreceptor.cube

import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CubeEngineTest {
    @Test
    fun createSearchUpdateAndMoveUseOneHierarchy() {
        runBlocking {
            val storage = MemoryStorage()
            val engine = PersistentCubeEngine(storage)
            val goal = engine.createCube(CubeDetails("#134", "Ship app", CubeType.Goal))
            val subgoal = engine.createCube(CubeDetails("#1341", "UI", CubeType.Subgoal), goal.id)
            val task = engine.createCube(CubeDetails("#147", "Design", CubeType.Task), subgoal.id)
            val reminder = Instant.parse("2027-01-08T10:00:00Z")
            engine.saveContent(task.id, listOf(CubeContent.Text("Task notes"), CubeContent.Image("content://image/1")))
            val updated = engine.updateCube(task.id) {
                it.copy(
                    deadline = CubeDeadline.Date(LocalDate.of(2027, 1, 9)),
                    reminder = reminder,
                    done = true,
                )
            }

            assertEquals(listOf(goal.id, subgoal.id), engine.searchByLabel(" #134 ").map(Cube::id))
            assertEquals(listOf(task.id), engine.findCube(subgoal.id)?.childIds)
            assertEquals(reminder, updated.details.reminder)
            assertEquals(updated, PersistentCubeEngine(storage).findCube(task.id))
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { engine.moveCube(goal.id, task.id) }
            }
            assertThrows(IllegalArgumentException::class.java) {
                runBlocking { engine.createCube(updated.details, "missing-parent") }
            }

            engine.moveCube(task.id, goal.id)
            assertNull(engine.findCube(subgoal.id)?.childIds)
            assertEquals(listOf(subgoal.id, task.id), engine.childrenOf(goal.id).map(Cube::id))
        }
    }

    @Test
    fun deleteAndRestoreIncludeHiddenDescendantsAtAnyDepth() {
        runBlocking {
            val engine = PersistentCubeEngine(MemoryStorage())
            val details = CubeDetails(title = "Test cube", type = CubeType.Execution)
            val root = engine.createCube(details)
            val branch = engine.createCube(details, root.id)
            val sibling = engine.createCube(details, root.id)
            var parentId = branch.id
            repeat(9) { level ->
                parentId = engine.createCube(details.copy(archived = level == 4), parentId).id
            }

            val original = engine.cubes.value
            val deleted = requireNotNull(engine.deleteBranch(branch.id))
            assertEquals(listOf(root.id, sibling.id), engine.cubes.value.map(Cube::id))
            assertTrue(engine.restoreBranch(deleted))
            assertEquals(original, engine.cubes.value)
            assertFalse(engine.restoreBranch(deleted))

            val removedAgain = requireNotNull(engine.deleteBranch(branch.id))
            engine.deleteBranch(root.id)
            assertFalse(engine.restoreBranch(removedAgain))
            assertTrue(engine.cubes.value.isEmpty())
        }
    }

    @Test
    fun failedWriteKeepsLastSavedSnapshot() {
        runBlocking {
            val storage = MemoryStorage()
            val engine = PersistentCubeEngine(storage)
            val cube = engine.createCube(CubeDetails("#147", "Review", CubeType.Evaluation))
            storage.failWrites = true
            assertThrows(IOException::class.java) {
                runBlocking { engine.updateCube(cube.id) { it.copy(title = "Updated") } }
            }
            assertEquals(cube, engine.findCube(cube.id))
            assertEquals(cube, storage.load().single())
        }
    }

    @Test
    fun legacyLabelsMigrateWithoutChangingTitlesOrExistingNumericLabels() = runBlocking {
        val storage = MemoryStorage()
        val legacy = Cube("legacy", CubeDetails("old label", "Legacy", CubeType.Task))
        val numeric = Cube("numeric", CubeDetails("#1", "Numeric", CubeType.Task))
        storage.save(listOf(legacy, numeric))
        val engine = PersistentCubeEngine(storage)
        assertEquals("#2", engine.findCube(legacy.id)?.details?.label)
        assertEquals("Legacy", engine.findCube(legacy.id)?.details?.title)
        assertEquals(numeric, engine.findCube(numeric.id))
        assertEquals(engine.cubes.value, storage.load())
        val created = engine.createCube(CubeDetails(title = "New", type = CubeType.Task))
        assertEquals("#3", created.details.label)
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.updateCube(created.id) { it.copy(label = "#abc") } }
        }
        assertEquals(created, engine.findCube(created.id))
    }

    @Test
    fun deadlinesAreCheckedOnCreateUpdateMoveAndRestore() = runBlocking {
        val engine = PersistentCubeEngine(MemoryStorage())
        val details = CubeDetails(title = "Cube", type = CubeType.Task)
        val early = CubeDeadline.Date(LocalDate.parse("2027-01-08"))
        val late = CubeDeadline.Date(LocalDate.parse("2027-01-09"))
        val parent = engine.createCube(details.copy(deadline = early))
        val bridge = engine.createCube(details, parent.id)
        val child = engine.createCube(details.copy(deadline = early), bridge.id)
        val loose = engine.createCube(details.copy(deadline = late))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.createCube(details.copy(deadline = late), bridge.id) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.updateCube(child.id) { it.copy(deadline = late) } }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.moveCube(loose.id, bridge.id) }
        }
        val earlier = CubeDeadline.Date(LocalDate.parse("2027-01-07"))
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { engine.updateCube(parent.id) { it.copy(deadline = earlier) } }
        }
        val deleted = requireNotNull(engine.deleteBranch(bridge.id))
        engine.updateCube(parent.id) { it.copy(deadline = earlier) }
        assertFalse(engine.restoreBranch(deleted))
        assertNull(engine.findCube(child.id))
    }

    @Test
    fun deletingOnlyOneCubePromotesItsChildrenAndKeepsTheirSubtrees() = runBlocking {
        val storage = MemoryStorage()
        val engine = PersistentCubeEngine(storage)
        val details = CubeDetails(title = "Cube", type = CubeType.Task)
        val root = engine.createCube(details)
        val branch = engine.createCube(details, root.id)
        val child = engine.createCube(details, branch.id)
        val otherChild = engine.createCube(details, branch.id)
        val grandchild = engine.createCube(details, child.id)
        engine.updateCube(branch.id) { it.copy(archived = true) }
        assertEquals(branch.id, engine.findCube(child.id)?.parentId)
        assertTrue(engine.deleteCubeAndKeepChildren(branch.id))
        assertEquals(listOf(child.id, otherChild.id), engine.childrenOf(root.id).map(Cube::id))
        assertEquals(listOf(grandchild.id), engine.childrenOf(child.id).map(Cube::id))
        assertTrue(engine.deleteCubeAndKeepChildren(root.id))
        assertEquals(listOf(child.id, otherChild.id), engine.childrenOf(null).map(Cube::id))
        assertEquals(engine.cubes.value, PersistentCubeEngine(storage).cubes.value)
    }

    private class MemoryStorage : CubeStorage {
        private var cubes = emptyList<Cube>()
        var failWrites = false
        private val content = mutableMapOf<CubeContentRef, List<CubeContent>>()

        override fun readContent(ref: CubeContentRef): List<CubeContent> = content.getValue(ref)
        override fun writeContent(content: List<CubeContent>): CubeContentRef =
            CubeContentRef(java.util.UUID.randomUUID().toString()).also { this.content[it] = content.toList() }


        override fun load(): List<Cube> = cubes
        override fun save(cubes: List<Cube>) {
            if (failWrites) throw IOException("Disk is unavailable")
            this.cubes = cubes
        }
    }
}
