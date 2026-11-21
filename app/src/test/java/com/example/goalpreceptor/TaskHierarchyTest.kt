package com.example.goalpreceptor

import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeDeadline
import com.example.goalpreceptor.cube.CubeDetails
import com.example.goalpreceptor.cube.CubeType
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskHierarchyTest {
    @Test
    fun collapsingAParentHidesItsBranchAndPreservesNestedCollapseState() {
        val tasks = listOf(
            task("parent", null, "Parent"), task("child", "parent", "Child"),
            task("deep", "child", "Deep"), task("sibling", null, "Sibling"),
        )
        val hidden = visibleTaskRows(tasks, null, listOf("parent", "child"))
        assertEquals(listOf("parent", "sibling"), hidden.map { it.task.id })
        val expanded = visibleTaskRows(tasks, null, listOf("child"))
        assertEquals(listOf("parent", "child", "sibling"), expanded.map { it.task.id })
        assertEquals(true, expanded[1].collapsed)
    }

    @Test
    fun dateFilteringRetainsAncestorsAndOmitsArchivedSubtrees() {
        val today = LocalDate.parse("2027-01-08")
        val tomorrow = today.plusDays(1)
        val parent = task("parent", null, "Parent")
        val child = Cube("child", CubeDetails("#2", "Child", CubeType.Task, scheduledDate = tomorrow), parent.id)
        val unrelated = task("unrelated", null, "Unrelated")
        val dated = Cube("dated", CubeDetails("#3", "Dated", CubeType.Task, deadline = CubeDeadline.Date(tomorrow)))
        val archived = Cube("archived", CubeDetails("#4", "Archived", CubeType.Goal, archived = true))
        val hidden = Cube("hidden", child.details, archived.id)
        val tasks = listOf(parent, child, unrelated, dated, archived, hidden)

        assertEquals(listOf(parent, unrelated), tasksOnDate(tasks, today, today, ZoneOffset.UTC))
        assertEquals(listOf(parent, child, dated), tasksOnDate(tasks, tomorrow, today, ZoneOffset.UTC))
    }

    @Test
    fun parentConnectorContinuesThroughGrandchildrenOnlyWhenAnotherSiblingFollows() {
        val parent = task("parent", null, "Parent")
        val first = task("first", parent.id, "First child")
        val last = task("last", parent.id, "Last child")
        val firstGrandchild = task("first-grandchild", first.id, "First grandchild")
        val lastGrandchild = task("last-grandchild", last.id, "Last grandchild")

        val rows = visibleTaskRows(listOf(parent, first, last, firstGrandchild, lastGrandchild), null)

        assertEquals(listOf(parent, first, firstGrandchild, last, lastGrandchild), rows.map(TaskRow::task))
        assertEquals(listOf(true, true, false, true, false), rows.map(TaskRow::hasVisibleChildren))
        assertEquals(listOf(false, true, false, false, false), rows.map(TaskRow::hasNextSibling))
        assertEquals(listOf(emptyList(), emptyList(), listOf(0), emptyList(), emptyList()),
            rows.map(TaskRow::continuingAncestorDepths))
    }

    @Test
    fun deeperBranchesCanBeOpenedRepeatedly() {
        val tasks = (1..9).map { level ->
            task(
                id = level.toString(),
                parentId = if (level == 1) null else (level - 1).toString(),
                title = "Level $level",
            )
        }

        val rootRows = visibleTaskRows(tasks, null)
        assertEquals(tasks.take(3), rootRows.map(TaskRow::task))
        assertEquals(listOf(0, 1, 2), rootRows.map(TaskRow::depth))
        assertEquals(listOf(false, false, true), rootRows.map(TaskRow::hasMore))

        val nestedRows = visibleTaskRows(tasks, rootRows.last().task.id)
        assertEquals(tasks.subList(3, 6), nestedRows.map(TaskRow::task))
        assertEquals(listOf(false, false, true), nestedRows.map(TaskRow::hasMore))

        val finalRows = visibleTaskRows(tasks, nestedRows.last().task.id)
        assertEquals(tasks.takeLast(3), finalRows.map(TaskRow::task))
        assertEquals(listOf(false, false, false), finalRows.map(TaskRow::hasMore))
    }

    @Test
    fun archivingHidesDescendantsAndRestoringKeepsTheirState() {
        val parent = task("parent", null, "Parent")
        val child = task("child", parent.id, "Child", done = true)
        val grandchild = task("grandchild", child.id, "Grandchild")
        val sibling = task("sibling", null, "Sibling")
        val archived = listOf(parent.copy(details = parent.details.copy(archived = true)), child, grandchild, sibling)

        assertEquals(listOf(sibling), visibleTaskRows(archived, null).map(TaskRow::task))
        assertEquals(
            listOf(parent, child, grandchild, sibling),
            visibleTaskRows(listOf(parent, child, grandchild, sibling), null).map(TaskRow::task),
        )
    }
}

private fun task(id: String, parentId: String?, title: String, done: Boolean = false): Cube =
    Cube(id, CubeDetails(title, title, CubeType.Task, done = done), parentId)
