package com.example.ui.components

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private val PRESET_ACCENTS = listOf(
    0xFF7C4DFF.toInt(), // Default Violet
    0xFF1E5AA8.toInt(), // Moroccan Blue
    0xFF00BFA5.toInt(), // Teal / Emerald
    0xFFE91E63.toInt(), // Rose
    0xFFFF6D00.toInt(), // Amber Orange
    0xFF2979FF.toInt(), // Electric Blue
    0xFF00C853.toInt(), // Vivid Green
    0xFFFFB300.toInt()  // Gold
)

@Composable
fun ThemeColorPickerDialog(
    currentAccentArgb: Int?,
    onApply: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val initialArgb = currentAccentArgb ?: PRESET_ACCENTS.first()
    val initHsv = remember(initialArgb) {
        FloatArray(3).also { AndroidColor.colorToHSV(initialArgb, it) }
    }
    var hue by remember(initialArgb) { mutableFloatStateOf(initHsv[0].coerceIn(0f, 360f)) }
    var saturation by remember(initialArgb) { mutableFloatStateOf(initHsv[1].coerceIn(0f, 1f)) }
    var value by remember(initialArgb) { mutableFloatStateOf(initHsv[2].coerceIn(0.18f, 1f)) }

    val selectedColor = remember(hue, saturation, value) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, saturation, value)))
    }
    val pureHueColor = remember(hue) {
        Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    }
    val hexLabel = remember(selectedColor) {
        String.format(Locale.US, "#%06X", selectedColor.toArgb() and 0xFFFFFF)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Theme Color", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(hexLabel, style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(selectedColor)
                            .border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // Big Hue/Saturation Color Wheel + Intensity Square side-by-side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ColorWheelCircle(
                        hue = hue,
                        saturation = saturation,
                        onPick = { newH, newS ->
                            hue = newH
                            saturation = newS
                        },
                        modifier = Modifier
                            .weight(1.3f)
                            .height(176.dp)
                            .testTag("theme_color_wheel")
                    )
                    IntensitySquarePicker(
                        pureHueColor = pureHueColor,
                        saturation = saturation,
                        value = value,
                        onPick = { newS, newV ->
                            saturation = newS
                            value = newV
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(176.dp)
                            .testTag("theme_intensity_square")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Wheel: Color & Tone",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Square: Intensity",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Quick Preset Swatches
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    PRESET_ACCENTS.forEach { presetArgb ->
                        val isMatch = (selectedColor.toArgb() and 0xFFFFFF) == (presetArgb and 0xFFFFFF)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(presetArgb))
                                .border(
                                    width = if (isMatch) 3.dp else 1.dp,
                                    color = if (isMatch) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable {
                                    val hsv = FloatArray(3)
                                    AndroidColor.colorToHSV(presetArgb, hsv)
                                    hue = hsv[0]
                                    saturation = hsv[1]
                                    value = hsv[2].coerceAtLeast(0.2f)
                                }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApply(selectedColor.toArgb()) },
                modifier = Modifier.testTag("theme_apply_color_button")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = { onApply(null) },
                    modifier = Modifier.testTag("theme_reset_color_button")
                ) {
                    Text("Default")
                }
                Spacer(Modifier.width(4.dp))
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
private fun ColorWheelCircle(
    hue: Float,
    saturation: Float,
    onPick: (hue: Float, sat: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val hueSweep = remember {
        listOf(
            Color.Red,
            Color.Yellow,
            Color.Green,
            Color.Cyan,
            Color.Blue,
            Color.Magenta,
            Color.Red
        )
    }

    fun updateFromOffset(pos: Offset, width: Float, height: Float) {
        val cx = width / 2f
        val cy = height / 2f
        val radius = (minOf(width, height) / 2f).coerceAtLeast(1f)
        val dx = pos.x - cx
        val dy = pos.y - cy
        val dist = hypot(dx, dy).coerceIn(0f, radius)
        var angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        if (angleDeg < 0f) angleDeg += 360f
        onPick(angleDeg.coerceIn(0f, 360f), (dist / radius).coerceIn(0f, 1f))
    }

    Canvas(
        modifier = modifier
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    updateFromOffset(offset, size.width.toFloat(), size.height.toFloat())
                }
            }
            .pointerInput(Unit) {
                detectDragGestures { change, _ ->
                    change.consume()
                    updateFromOffset(change.position, size.width.toFloat(), size.height.toFloat())
                }
            }
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val radius = (minOf(size.width, size.height) / 2f) - 4.dp.toPx()
        val center = Offset(cx, cy)

        drawCircle(
            brush = Brush.sweepGradient(hueSweep, center = center),
            radius = radius,
            center = center
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.White, Color.Transparent),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.25f),
            radius = radius,
            center = center,
            style = Stroke(width = 1.5.dp.toPx())
        )

        val rad = Math.toRadians(hue.toDouble())
        val thumbR = saturation * radius
        val tx = cx + (cos(rad) * thumbR).toFloat()
        val ty = cy + (sin(rad) * thumbR).toFloat()
        drawCircle(color = Color.Black.copy(alpha = 0.45f), radius = 10.dp.toPx(), center = Offset(tx, ty))
        drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(tx, ty), style = Stroke(width = 2.5.dp.toPx()))
    }
}

@Composable
private fun IntensitySquarePicker(
    pureHueColor: Color,
    saturation: Float,
    value: Float,
    onPick: (sat: Float, value: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    fun updateFromOffset(pos: Offset, width: Float, height: Float) {
        val s = (pos.x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val v = (1f - (pos.y / height.coerceAtLeast(1f))).coerceIn(0.18f, 1f)
        onPick(s, v)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        updateFromOffset(offset, size.width.toFloat(), size.height.toFloat())
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        updateFromOffset(change.position, size.width.toFloat(), size.height.toFloat())
                    }
                }
        ) {
            // Horizontal: White -> Pure Hue (Saturation / Intensity)
            drawRect(
                brush = Brush.horizontalGradient(
                    colors = listOf(Color.White, pureHueColor)
                )
            )
            // Vertical: Transparent -> Black (Brightness / Shade)
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black)
                )
            )
            val tx = (saturation.coerceIn(0f, 1f) * size.width)
            val ty = ((1f - value.coerceIn(0f, 1f)) * size.height)
            drawCircle(color = Color.Black.copy(alpha = 0.5f), radius = 9.dp.toPx(), center = Offset(tx, ty))
            drawCircle(color = Color.White, radius = 7.dp.toPx(), center = Offset(tx, ty), style = Stroke(width = 2.5.dp.toPx()))
        }
    }
}
