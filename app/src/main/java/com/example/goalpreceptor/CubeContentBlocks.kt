package com.example.goalpreceptor

import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.goalpreceptor.cube.CubeContent
import com.example.goalpreceptor.cube.ImagePoint
import com.example.goalpreceptor.cube.ImageStroke
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val inlineMarkup = Regex("""\*\*([^*]+)\*\*|\*([^*]+)\*|`([^`]+)`|~~([^~]+)~~|~([^~]+)~""")
private val listMarkup = Regex("""^[-*]\s+""")
private val headingMarkup = Regex("""^(#{1,6})\s+(.*)$""")

@Composable
internal fun CubeTextBlock(block: CubeContent.Text) {
    if (block.format != "text/markdown") {
        Text(block.text, style = MaterialTheme.typography.bodyLarge)
        return
    }
    val title = MaterialTheme.typography.titleLarge
    val body = MaterialTheme.typography.bodyLarge
    val styled = remember(block.text, title) {
        buildAnnotatedString {
            block.text.lines().forEachIndexed { index, line ->
                if (index > 0) append('\n')
                val heading = headingMarkup.matchEntire(line)
                val text = heading?.groupValues?.get(2) ?: line.replaceFirst(listMarkup, "• ")
                val headingStyle = if (heading == null) SpanStyle() else title.toSpanStyle()
                withStyle(headingStyle) {
                    var offset = 0
                    inlineMarkup.findAll(text).forEach { match ->
                        append(text.substring(offset, match.range.first))
                        val (value, style) = when {
                            match.groups[1] != null -> match.groupValues[1] to SpanStyle(fontWeight = FontWeight.Bold)
                            match.groups[2] != null -> match.groupValues[2] to SpanStyle(fontStyle = FontStyle.Italic)
                            match.groups[3] != null -> match.groupValues[3] to SpanStyle(fontFamily = FontFamily.Monospace)
                            else -> (match.groups[4]?.value ?: match.groupValues[5]) to
                                SpanStyle(textDecoration = TextDecoration.LineThrough)
                        }
                        withStyle(style) { append(value) }
                        offset = match.range.last + 1
                    }
                    append(text.substring(offset))
                }
            }
        }
    }
    Text(styled, style = body)
}

@Composable
internal fun CubeImage(
    block: CubeContent.Image,
    onStrokeChange: ((List<ImageStroke>) -> Unit)? = null,
) {
    val resolver = LocalContext.current.contentResolver
    val preview by produceState<ImageBitmap?>(null, block.uri, resolver) {
        value = withContext(Dispatchers.IO) {
            val uri = Uri.parse(block.uri)
            try {
                val source = if (uri.scheme == "file") {
                    ImageDecoder.createSource(java.io.File(requireNotNull(uri.path)))
                } else {
                    ImageDecoder.createSource(resolver, uri)
                }
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val scale = 1200f / maxOf(info.size.width, info.size.height, 1200)
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }.asImageBitmap()
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
    val bitmap = preview
    if (bitmap == null) {
        Text(block.description ?: stringResource(R.string.cube_image), style = MaterialTheme.typography.bodyMedium)
        return
    }
    val currentStrokes by rememberUpdatedState(block.strokes)
    val submit by rememberUpdatedState(onStrokeChange)
    var drawing by remember(block.uri) { mutableStateOf(false) }
    val pending = remember(block.uri) { mutableStateListOf<ImagePoint>() }
    val enabled = drawing && onStrokeChange != null
    val legacyInk = MaterialTheme.colorScheme.error
    var ink by remember(block.uri) { mutableStateOf(block.strokes.lastOrNull()?.argb?.let { Color(it) } ?: legacyInk) }
    val selectedInk by rememberUpdatedState(ink)
    var strokeInk by remember(block.uri) { mutableStateOf(ink) }
    var picking by remember(block.uri) { mutableStateOf(false) }
    if (picking && enabled) {
        StrokeColorPicker(ink, onDismiss = { picking = false }, onSelect = {
            ink = it
            picking = false
        })
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (onStrokeChange != null) {
            Row {
                TextButton(onClick = { drawing = !drawing }) {
                    Text(stringResource(if (drawing) R.string.finish_drawing else R.string.draw_on_image))
                }
                TextButton(enabled = block.strokes.isNotEmpty(), onClick = { onStrokeChange(block.strokes.dropLast(1)) }) {
                    Text(stringResource(R.string.undo_image_stroke))
                }
            }
        }
        if (enabled) {
            TextButton(onClick = { picking = true }) {
                Box(Modifier.size(18.dp).background(ink, CircleShape))
                Text(stringResource(R.string.stroke_color), Modifier.padding(start = 8.dp))
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val ratio = bitmap.width.toFloat() / bitmap.height
            val width = minOf(maxWidth, 380.dp * ratio)
            Box(Modifier.size(width, width / ratio).clipToBounds()) {
                Image(
                    bitmap = bitmap,
                    contentDescription = block.description ?: stringResource(R.string.cube_image),
                    modifier = Modifier.matchParentSize(),
                )
                Canvas(
                    Modifier.matchParentSize().then(if (!enabled) Modifier else Modifier.pointerInput(block.uri) {
                        fun Offset.normalized() = ImagePoint(
                            (x / size.width).coerceIn(0f, 1f),
                            (y / size.height).coerceIn(0f, 1f),
                        )
                        detectDragGestures(
                            onDragStart = {
                                strokeInk = selectedInk
                                pending.clear()
                                pending.add(it.normalized())
                            },
                            onDragEnd = {
                                if (pending.isNotEmpty()) submit?.invoke(currentStrokes + ImageStroke(pending.toList(), strokeInk.toArgb()))
                                pending.clear()
                            },
                            onDragCancel = { pending.clear() },
                        ) { change, _ ->
                            change.consume()
                            pending.add(change.position.normalized())
                        }
                    }),
                ) {
                    val thickness = size.minDimension * 0.012f
                    fun ImagePoint.offset() = Offset(x * size.width, y * size.height)
                    fun paint(stroke: List<ImagePoint>, ink: Color) {
                        if (stroke.size == 1) drawCircle(ink, thickness / 2, stroke.first().offset())
                        for (i in 1 until stroke.size) {
                            drawLine(ink, stroke[i - 1].offset(), stroke[i].offset(), thickness, cap = StrokeCap.Round)
                        }
                    }
                    block.strokes.forEach { stroke ->
                        paint(stroke.points, stroke.argb?.let { Color(it) } ?: legacyInk)
                    }
                    paint(pending, strokeInk)
                }
            }
        }
    }
}
