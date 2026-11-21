package com.example.goalpreceptor

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import com.example.goalpreceptor.cube.Cube

internal data class TaskDrag(val id: String, val y: Float, val horizontalTravel: Float = 0f)

internal const val TaskCalendarKey = "task-calendar"

internal fun TaskDrag.isOverCalendar(layout: LazyListLayoutInfo, dropBand: Float): Boolean =
    y in layout.viewportStartOffset.toFloat()..(layout.viewportStartOffset + dropBand) ||
        layout.visibleItemsInfo.any { it.key == TaskCalendarKey && y >= it.offset && y < it.offset + it.size }

internal enum class DropPlacement { Before, Inside, After }

internal data class TaskDrop(val targetId: String, val parentId: String?, val placement: DropPlacement)

internal fun TaskDrag.dropTarget(
    layout: LazyListLayoutInfo,
    cubes: Map<String, Cube>,
    indentStep: Float,
    rowHeight: Float,
    branchHeaderId: String?,
): TaskDrop? {
    val item = layout.visibleItemsInfo.firstOrNull {
        val relativeY = y - it.offset
        val key = it.key as? String
        relativeY >= 0 && relativeY <= it.size &&
            (key == TaskHeaderKey || (key != null && key in cubes))
    } ?: return null
    if (item.key == TaskHeaderKey) {
        val branch = branchHeaderId?.let(cubes::get) ?: return null
        return TaskDrop(branch.id, branch.parentId, DropPlacement.After)
    }
    val hovered = (item.key as? String)?.let(cubes::get) ?: return null
    var ancestor: Cube? = hovered
    while (ancestor != null) {
        if (ancestor.id == id) return null
        ancestor = ancestor.parentId?.let(cubes::get)
    }

    val fraction = (y - item.offset) / minOf(item.size.toFloat(), rowHeight)
    val outdent = (-horizontalTravel / indentStep).toInt().coerceAtLeast(0)
    var anchor = hovered
    repeat(outdent) {
        val parent = anchor.parentId?.let(cubes::get) ?: return@repeat
        anchor = parent
    }
    return when {
        anchor.id != hovered.id -> TaskDrop(anchor.id, anchor.parentId, DropPlacement.After)
        fraction < 0.27f -> TaskDrop(hovered.id, hovered.parentId, DropPlacement.Before)
        fraction > 0.73f || outdent > 0 -> TaskDrop(hovered.id, hovered.parentId, DropPlacement.After)
        else -> TaskDrop(hovered.id, hovered.id, DropPlacement.Inside)
    }
}

internal suspend fun PointerInputScope.detectTaskPress(
    onTap: () -> Unit,
    onHold: () -> Unit,
    onDragStart: (Float) -> Unit,
    onDrag: (Offset) -> Unit,
    onFinish: (dragged: Boolean, commit: Boolean) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown()
    down.consume()
    val tapped = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        val up = waitForUpOrCancellation()
        up?.consume()
        up != null
    }
    if (tapped != null) {
        if (tapped) onTap()
        return@awaitEachGesture
    }

    onHold()
    var moved = false
    var finished = false
    var travel = Offset.Zero
    try {
        finished = drag(down.id) { change ->
            val delta = change.positionChange()
            change.consume()
            if (moved) {
                onDrag(delta)
            } else {
                travel += delta
                if (travel.getDistance() >= viewConfiguration.touchSlop) {
                    moved = true
                    onDragStart(down.position.y)
                    onDrag(travel)
                }
            }
        }
    } finally {
        if (moved) onFinish(true, finished)
    }
    if (!moved && finished) onFinish(false, true)
}
