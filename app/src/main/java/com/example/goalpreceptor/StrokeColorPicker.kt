package com.example.goalpreceptor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun StrokeColorPicker(initial: Color, onDismiss: () -> Unit, onSelect: (Color) -> Unit) {
    val hsv = remember(initial) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initial.toArgb(), it) }
    }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    var saturation by remember { mutableFloatStateOf(hsv[1]) }
    var brightness by remember { mutableFloatStateOf(hsv[2]) }
    val selected = Color.hsv(hue, saturation, brightness)
    val hueLabel = stringResource(R.string.color_hue)
    val saturationLabel = stringResource(R.string.color_saturation)
    val brightnessLabel = stringResource(R.string.color_brightness)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stroke_color)) },
        text = {
            Column {
                Canvas(
                    Modifier.fillMaxWidth().height(132.dp).clip(RoundedCornerShape(8.dp))
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                fun choose(point: Offset) {
                                    saturation = (point.x / size.width).coerceIn(0f, 1f)
                                    brightness = 1f - (point.y / size.height).coerceIn(0f, 1f)
                                }
                                choose(down.position)
                                down.consume()
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val point = event.changes.firstOrNull { it.id == down.id } ?: break
                                    point.consume()
                                    if (!point.pressed) break
                                    choose(point.position)
                                }
                            }
                        },
                ) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val marker = Offset(saturation * size.width, (1f - brightness) * size.height)
                    drawCircle(Color.Black, 8.dp.toPx(), marker)
                    drawCircle(Color.White, 6.dp.toPx(), marker)
                    drawCircle(selected, 4.dp.toPx(), marker)
                }
                Slider(
                    value = hue,
                    onValueChange = { hue = it },
                    valueRange = 0f..360f,
                    modifier = Modifier.semantics { contentDescription = hueLabel },
                    colors = SliderDefaults.colors(thumbColor = Color.hsv(hue, 1f, 1f)),
                )
                Slider(saturation, { saturation = it }, Modifier.semantics { contentDescription = saturationLabel })
                Slider(brightness, { brightness = it }, Modifier.semantics { contentDescription = brightnessLabel })
                Canvas(Modifier.fillMaxWidth().padding(top = 4.dp).height(12.dp).clip(RoundedCornerShape(6.dp))
                    .background(selected)) {}
            }
        },
        confirmButton = {
            TextButton(onClick = { onSelect(selected) }) { Text(stringResource(R.string.apply_stroke_color)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
