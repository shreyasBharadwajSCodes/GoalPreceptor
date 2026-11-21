package com.example.goalpreceptor.cube

internal data class CubeTreeNode(val cube: Cube, val column: Float, val level: Int)

internal data class CubeTree(val nodes: List<CubeTreeNode>, val columns: Int, val levels: Int)

/** Lays out the connected tree from its root, keeping children in display order. */
internal fun layoutCubeTree(cubes: List<Cube>, selectedId: String): CubeTree? {
    val byId = cubes.associateBy(Cube::id)
    var root = byId[selectedId] ?: return null
    while (true) {
        root = root.parentId?.let(byId::get) ?: break
    }

    val children = cubes.groupBy(Cube::parentId)
    val pending = ArrayDeque(listOf(root to 0))
    val ordered = mutableListOf<Pair<Cube, Int>>()
    val columns = mutableMapOf<String, Float>()
    var leafCount = 0
    var maxLevel = 0
    while (pending.isNotEmpty()) {
        val (cube, level) = pending.removeLast()
        ordered.add(cube to level)
        maxLevel = maxOf(maxLevel, level)
        val childCubes = children[cube.id].orEmpty()
        if (childCubes.isEmpty()) {
            columns[cube.id] = leafCount++.toFloat()
        } else {
            childCubes.asReversed().forEach { pending.addLast(it to level + 1) }
        }
    }
    for ((cube, _) in ordered.asReversed()) {
        val childCubes = children[cube.id].orEmpty()
        if (childCubes.isNotEmpty()) {
            val first = columns.getValue(childCubes.first().id)
            val last = columns.getValue(childCubes.last().id)
            columns[cube.id] = (first + last) / 2
        }
    }
    return CubeTree(
        ordered.map { (cube, level) -> CubeTreeNode(cube, columns.getValue(cube.id), level) },
        leafCount,
        maxLevel + 1,
    )
}
