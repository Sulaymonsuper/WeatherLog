package ru.kurbanov.weatherlog.ui.colorpicker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * Отчуждаемый компонент выбора цвета: ничего не знает ни о наблюдениях, ни об экране
 * редактирования. Принимает текущий цвет параметром ([initialColor], ARGB-Int) и отдаёт
 * выбранный колбэком [onColorSelected] по кнопке «Готово».
 *
 * Палитра: по горизонтали — оттенок, по вертикали — насыщенность; ползунок задаёт яркость.
 * Цвет меняется непрерывно, пока палец движется по палитре.
 */
@Composable
fun ColorPicker(
    initialColor: Int,
    onColorSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Оттенок, насыщенность, яркость. Массив пересоздаётся при каждом изменении.
    var hsv by rememberSaveable(initialColor) { mutableStateOf(initialColor.toHsv()) }
    val current = Color.hsv(hsv[0], hsv[1], hsv[2])

    val onHsChange = { hue: Float, saturation: Float ->
        hsv = floatArrayOf(hue, saturation, hsv[2])
    }
    val onBrightnessChange = { value: Float ->
        hsv = floatArrayOf(hsv[0], hsv[1], value)
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        if (maxWidth > maxHeight) {
            // Альбомная ориентация: элементы управления слева, палитра справа.
            Row(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(
                    modifier = Modifier.width(240.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    CurrentColor(current)
                    BrightnessSlider(hsv[2], onBrightnessChange)
                    Spacer(Modifier.weight(1f))
                    DoneButton { onColorSelected(current.toArgb()) }
                }
                HsPalette(
                    hue = hsv[0],
                    saturation = hsv[1],
                    brightness = hsv[2],
                    current = current,
                    onChange = onHsChange,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CurrentColor(current)
                BrightnessSlider(hsv[2], onBrightnessChange)
                HsPalette(
                    hue = hsv[0],
                    saturation = hsv[1],
                    brightness = hsv[2],
                    current = current,
                    onChange = onHsChange,
                    modifier = Modifier.fillMaxWidth().weight(1f).heightIn(min = 160.dp),
                )
                DoneButton { onColorSelected(current.toArgb()) }
            }
        }
    }
}

/** Квадрат текущего цвета со скруглёнными углами и его hex-код. */
@Composable
private fun CurrentColor(color: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(
            Modifier
                .size(56.dp)
                .clip(shape)
                .background(color)
                .border(1.dp, Color.Black, shape),
        )
        Text(
            text = "#%06X".format(color.toArgb() and 0xFFFFFF),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
private fun BrightnessSlider(value: Float, onValueChange: (Float) -> Unit) {
    Column {
        Text("Яркость", style = MaterialTheme.typography.labelLarge)
        Slider(value = value, onValueChange = onValueChange, valueRange = 0f..1f)
    }
}

@Composable
private fun DoneButton(onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text("Готово") }
}

/**
 * Градиентная палитра. Три слоя: оттенки по горизонтали, затем переход к белому
 * сверху вниз (насыщенность), затем чёрная вуаль (яркость). Прицел залит текущим цветом.
 */
@Composable
private fun HsPalette(
    hue: Float,
    saturation: Float,
    brightness: Float,
    current: Color,
    onChange: (hue: Float, saturation: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var paletteSize by remember { mutableStateOf(IntSize.Zero) }
    val hueColors = remember { List(7) { Color.hsv(it * 60f, 1f, 1f) } }
    val currentOnChange by rememberUpdatedState(onChange)

    val update: (Offset) -> Unit = { point ->
        if (paletteSize.width > 0 && paletteSize.height > 0) {
            val x = point.x.coerceIn(0f, paletteSize.width.toFloat())
            val y = point.y.coerceIn(0f, paletteSize.height.toFloat())
            currentOnChange(x / paletteSize.width * 360f, 1f - y / paletteSize.height)
        }
    }

    val shape = RoundedCornerShape(12.dp)
    Canvas(
        modifier = modifier
            .clip(shape)
            .border(1.dp, Color.Black, shape)
            .onSizeChanged { paletteSize = it }
            .pointerInput(Unit) { detectTapGestures { update(it) } }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { update(it) },
                    onDrag = { change, _ ->
                        change.consume()
                        update(change.position)
                    },
                )
            },
    ) {
        drawRect(Brush.horizontalGradient(hueColors))
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.White)))
        drawRect(Color.Black.copy(alpha = 1f - brightness))

        val center = Offset(hue / 360f * size.width, (1f - saturation) * size.height)
        val radius = 14.dp.toPx()
        drawCircle(current, radius, center)
        drawCircle(Color.White, radius, center, style = Stroke(3.dp.toPx()))
        drawCircle(Color.Black, radius + 1.5.dp.toPx(), center, style = Stroke(1.dp.toPx()))
    }
}

private fun Int.toHsv(): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(this, it) }

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ColorPickerPreview() {
    ColorPicker(initialColor = 0xFF3366CC.toInt(), onColorSelected = {})
}

@Preview(showBackground = true, widthDp = 800, heightDp = 360)
@Composable
private fun ColorPickerLandscapePreview() {
    ColorPicker(initialColor = 0xFFE57373.toInt(), onColorSelected = {})
}
