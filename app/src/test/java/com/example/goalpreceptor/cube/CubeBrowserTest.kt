package com.example.goalpreceptor.cube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CubeBrowserTest {
    @Test
    fun searchCombinesTitleTermsAndLabelsAcrossCubeTypes() {
        val cubes = listOf(
            cube("a", "Review launch checklist", "Release Ops", type = CubeType.Goal),
            cube("b", "Review invoice", "#finance", type = CubeType.Evaluation),
            cube("c", "Prepare launch checklist", "release ops", type = CubeType.Execution),
            cube("d", "Release notes", "editorial", type = CubeType.Task),
        )

        assertEquals(listOf("a", "b"), matchingCubes(cubes, "rEViEW").map(Cube::id))
        assertEquals(listOf("a", "c"), matchingCubes(cubes, "#release").map(Cube::id))
        assertEquals(listOf("a", "c"), matchingCubes(cubes, "#release ops").map(Cube::id))
        assertEquals(listOf("a"), matchingCubes(cubes, "review #\"release ops\"").map(Cube::id))
        assertEquals(listOf("c"), matchingCubes(cubes, "\"prepare launch\" #ops").map(Cube::id))
        assertEquals(listOf("b"), matchingCubes(cubes, "#finance").map(Cube::id))
        assertEquals(emptyList<Cube>(), matchingCubes(cubes, "invoice #release"))
        assertEquals(cubes, matchingCubes(cubes, " "))
    }

    @Test
    fun selectedDescendantShowsItsWholeTreeWithCenteredParents() {
        val root = cube("root", "Root", "root")
        val left = cube("left", "Left", "left", root.id)
        val right = cube("right", "Right", "right", root.id)
        val first = cube("first", "First", "first", left.id)
        val second = cube("second", "Second", "second", left.id)
        val unrelated = cube("other", "Other", "other")
        val cubes = listOf(root, left, right, first, second, unrelated)

        val tree = requireNotNull(layoutCubeTree(cubes, second.id))
        assertEquals(listOf(root, left, first, second, right), tree.nodes.map(CubeTreeNode::cube))
        assertEquals(listOf(0, 1, 2, 2, 1), tree.nodes.map(CubeTreeNode::level))
        assertEquals(listOf(1.25f, 0.5f, 0f, 1f, 2f), tree.nodes.map(CubeTreeNode::column))
        assertEquals(3, tree.levels)
        assertEquals(3, tree.columns)
        assertNull(layoutCubeTree(cubes, "missing"))
    }

    private fun cube(
        id: String,
        title: String,
        label: String,
        parentId: String? = null,
        type: CubeType = CubeType.Task,
    ): Cube = Cube(id, CubeDetails(label, title, type), parentId)
}
