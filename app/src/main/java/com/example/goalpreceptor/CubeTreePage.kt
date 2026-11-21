package com.example.goalpreceptor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.Cube
import com.example.goalpreceptor.cube.CubeTree
import com.example.goalpreceptor.cube.CubeTreeNode
import com.example.goalpreceptor.cube.displayLabel
import com.example.goalpreceptor.cube.layoutCubeTree
import kotlin.math.roundToInt

@Composable
internal fun CubeTreePage(
    cubes: List<Cube>,
    selectedId: String,
    onBack: () -> Unit,
    onRename: (Cube) -> Unit,
    onArchive: (Cube) -> Unit,
    onOpenCube: (Cube) -> Unit,
    swapId: String?,
    onSelectSwap: (Cube) -> Unit,
    onCopy: (Cube) -> Unit,
    onAddChild: (Cube) -> Unit,
) {
    val tree = remember(cubes, selectedId) { layoutCubeTree(cubes, selectedId) }
    Column(Modifier.fillMaxSize()) {
        CubePageHeader(stringResource(R.string.cube_tree), onBack)
        if (tree == null) {
            Text(stringResource(R.string.cube_unavailable), Modifier.padding(20.dp))
        } else {
            Text(
                stringResource(R.string.pan_cube_tree),
                Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (swapId != null) {
                TextButton(onClick = {
                    tree.nodes.firstOrNull { it.cube.id == swapId }?.let { onSelectSwap(it.cube) }
                }) { Text(stringResource(R.string.cancel_cube_swap)) }
            }
            CubeTreeDiagram(tree, selectedId, onRename, onArchive, onOpenCube, swapId, onSelectSwap, onCopy, onAddChild)
        }
    }
}

@Composable
private fun CubeTreeDiagram(
    tree: CubeTree,
    selectedId: String,
    onRename: (Cube) -> Unit,
    onArchive: (Cube) -> Unit,
    onOpenCube: (Cube) -> Unit,
    swapId: String?,
    onSelectSwap: (Cube) -> Unit,
    onCopy: (Cube) -> Unit,
    onAddChild: (Cube) -> Unit,
) {
    val byId = remember(tree) { tree.nodes.associateBy { it.cube.id } }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val fontScale = density.fontScale.coerceAtLeast(1f)
    val boxWidth = 172.dp * fontScale
    val boxHeight = 100.dp * fontScale
    val width = with(density) { boxWidth.toPx() }
    val height = with(density) { boxHeight.toPx() }
    val columnSpacing = with(density) { 28.dp.toPx() }
    val levelSpacing = with(density) { 64.dp.toPx() }
    val addSize = 44.dp
    val addHeight = with(density) { addSize.toPx() }
    val inset = with(density) { 16.dp.toPx() }
    val treeWidth = tree.columns * (width + columnSpacing) - columnSpacing + 2 * inset
    val treeHeight = tree.levels * (height + levelSpacing) - levelSpacing + 2 * inset + addHeight
    var offsetX by rememberSaveable(selectedId) { mutableFloatStateOf(Float.NaN) }
    var offsetY by rememberSaveable(selectedId) { mutableFloatStateOf(Float.NaN) }
    var zoom by rememberSaveable(selectedId) { mutableFloatStateOf(1f) }

    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val viewWidth = constraints.maxWidth.toFloat()
        val viewHeight = constraints.maxHeight.toFloat()
        val selectedNode = byId.getValue(selectedId)
        fun nodeX(node: CubeTreeNode) = inset + node.column * (width + columnSpacing)
        fun nodeY(node: CubeTreeNode) = inset + node.level * (height + levelSpacing)
        fun origin(offset: Float, view: Float, extent: Float, focus: Float, scale: Float): Float {
            val remaining = view - extent * scale
            if (remaining >= 0f) return remaining / 2
            return (if (offset.isNaN()) view / 2 - focus * scale else offset).coerceIn(remaining, 0f)
        }
        fun originX() = origin(offsetX, viewWidth, treeWidth, nodeX(selectedNode) + width / 2, zoom)
        fun originY() = origin(offsetY, viewHeight, treeHeight, nodeY(selectedNode) + height / 2, zoom)
        fun left(node: CubeTreeNode) = originX() + nodeX(node) * zoom
        fun top(node: CubeTreeNode) = originY() + nodeY(node) * zoom

        Box(Modifier.fillMaxSize().pointerInput(viewWidth, viewHeight, treeWidth, treeHeight, selectedId) {
            detectTransformGestures { centroid, pan, scaleChange, _ ->
                val next = (zoom * scaleChange).coerceIn(0.25f, 3f)
                val ratio = next / zoom
                val x = centroid.x + pan.x + (originX() - centroid.x) * ratio
                val y = centroid.y + pan.y + (originY() - centroid.y) * ratio
                offsetX = origin(x, viewWidth, treeWidth, 0f, next)
                offsetY = origin(y, viewHeight, treeHeight, 0f, next)
                zoom = next
            }
        }) {
            Canvas(Modifier.matchParentSize()) {
                val lineWidth = (1.5.dp.toPx() * zoom).coerceAtLeast(1f)
                for (node in tree.nodes) {
                    val parent = node.cube.parentId?.let(byId::get) ?: continue
                    val connectorOffset = if (swapId == null) addHeight else 0f
                    val start = Offset(left(parent) + width * zoom / 2, top(parent) + (height + connectorOffset) * zoom)
                    val end = Offset(left(node) + width * zoom / 2, top(node))
                    if (start.y > size.height || end.y < 0f) continue
                    val bendY = (start.y + end.y) / 2
                    val firstBend = Offset(start.x, bendY)
                    val secondBend = Offset(end.x, bendY)
                    drawLine(colors.outline, start, firstBend, strokeWidth = lineWidth)
                    drawLine(colors.outline, firstBend, secondBend, strokeWidth = lineWidth)
                    drawLine(colors.outline, secondBend, end, strokeWidth = lineWidth)
                }
            }
            for (node in tree.nodes) {
                val x = left(node)
                val y = top(node)
                if (x >= viewWidth || x + width * zoom <= 0f || y >= viewHeight || y + (height + addHeight) * zoom <= 0f) continue
                key(node.cube.id) {
                    val isSelected = node.cube.id == (swapId ?: selectedId)
                    var showActions by remember { mutableStateOf(false) }
                    Surface(
                        modifier = Modifier.align(AbsoluteAlignment.TopLeft)
                            .absoluteOffset { IntOffset(x.roundToInt(), y.roundToInt()) }
                            .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                            .size(boxWidth * zoom, boxHeight * zoom)
                            .combinedClickable(
                                onClickLabel = stringResource(if (swapId == null) R.string.edit_title else R.string.select_cube_swap),
                                onClick = {
                                    if (swapId == null) onRename(node.cube) else onSelectSwap(node.cube)
                                },
                                onLongClickLabel = stringResource(R.string.show_cube_actions),
                                onLongClick = { showActions = true },
                            )
                            .semantics(mergeDescendants = true) { this.selected = isSelected },
                        shape = MaterialTheme.shapes.medium,
                        color = if (isSelected) colors.primaryContainer else colors.surfaceContainer,
                        border = BorderStroke(1.dp, if (isSelected) colors.primary else colors.outlineVariant),
                    ) {
                        CompositionLocalProvider(LocalDensity provides Density(density.density * zoom, density.fontScale)) {
                            Column(
                                Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        node.cube.details.title,
                                        Modifier.weight(1f, fill = false),
                                        style = MaterialTheme.typography.titleSmall,
                                        textAlign = TextAlign.Center,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (node.cube.details.done) CompletionBadge()
                                }
                                Text(
                                    node.cube.displayLabel(),
                                    color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showActions,
                            onDismissRequest = { showActions = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.edit_title)) },
                                leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                                onClick = {
                                    showActions = false
                                    onRename(node.cube)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.go_to_cube)) },
                                leadingIcon = { Icon(painterResource(R.drawable.ic_cube), contentDescription = null) },
                                onClick = {
                                    showActions = false
                                    onOpenCube(node.cube)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.select_cube_swap)) },
                                onClick = {
                                    showActions = false
                                    onSelectSwap(node.cube)
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.copy_cube_branch)) },
                                onClick = {
                                    showActions = false
                                    onCopy(node.cube)
                                },
                            )
                            if (!node.cube.details.archived) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.archive_cube)) },
                                    leadingIcon = { Icon(painterResource(R.drawable.ic_archive), contentDescription = null) },
                                    onClick = {
                                        showActions = false
                                        onArchive(node.cube)
                                    },
                                )
                            }
                        }
                    }
                    if (swapId == null) {
                        val addWidth = addHeight * zoom
                        Surface(
                            onClick = { onAddChild(node.cube) },
                            modifier = Modifier.align(AbsoluteAlignment.TopLeft)
                                .absoluteOffset {
                                    IntOffset((x + (width * zoom - addWidth) / 2).roundToInt(), (y + height * zoom).roundToInt())
                                }.size(addSize * zoom),
                            shape = MaterialTheme.shapes.extraLarge,
                            color = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.Add, stringResource(R.string.add_child_cube), Modifier.size(20.dp * zoom))
                            }
                        }
                    }
                }
            }
        }
    }
}
