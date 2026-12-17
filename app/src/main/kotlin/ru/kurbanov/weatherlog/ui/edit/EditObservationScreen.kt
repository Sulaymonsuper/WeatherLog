@file:OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
    ExperimentalFoundationApi::class,
)

package ru.kurbanov.weatherlog.ui.edit

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import ru.kurbanov.weatherlog.ui.formatDate
import ru.kurbanov.weatherlog.ui.label
import ru.kurbanov.weatherlog.ui.theme.WeatherLogTheme
import java.time.Instant

/** Предустановленные цвета метки (ARGB-Int). Первый — белый, как в модели по умолчанию. */
private val PresetColors: List<Int> = listOf(
    0xFFFFFFFF, 0xFFFFCDD2, 0xFFFFE0B2, 0xFFFFF59D, 0xFFC8E6C9, 0xFFB3E5FC, 0xFFD1C4E9,
).map { it.toInt() }

private val RainbowColors = List(7) { Color.hsv(it * 60f, 1f, 1f) }

/**
 * Экран создания/редактирования наблюдения.
 *
 * Состояние формы хранится в rememberSaveable и переживает поворот экрана и переходы
 * по навигации. [observation] задаёт только начальные значения (и uid). Экран не знает
 * ни о хранилище, ни о NavController: всё наружу уходит лямбдами.
 *
 * Выбор своего цвета: долгое нажатие на «палитру» вызывает [onOpenColorPicker] с текущим
 * цветом, а результат возвращается параметром [pickedColor]; после применения экран
 * сообщает об этом через [onPickedColorConsumed]. Значение своего цвета живёт здесь,
 * поэтому при повторном открытии ColorPicker начинается с него.
 */
@Composable
fun EditObservationScreen(
    observation: WeatherObservation,
    pickedColor: Int?,
    onPickedColorConsumed: () -> Unit,
    onOpenColorPicker: (currentColor: Int) -> Unit,
    onSave: (WeatherObservation) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by rememberSaveable { mutableStateOf(observation.text) }
    var intensity by rememberSaveable { mutableStateOf(observation.intensity) }
    var color by rememberSaveable { mutableStateOf(observation.color) }
    var customColor by rememberSaveable {
        mutableStateOf<Int?>(observation.color.takeIf { it !in PresetColors })
    }
    var nextCheckAt by rememberSaveable { mutableStateOf(observation.nextCheckAt?.epochSecond) }
    var isVerified by rememberSaveable { mutableStateOf(observation.isVerified) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    // Цвет, выбранный на экране ColorPicker, приходит сюда один раз.
    LaunchedEffect(pickedColor) {
        if (pickedColor != null) {
            customColor = pickedColor
            color = pickedColor
            onPickedColorConsumed()
        }
    }

    if (showDatePicker) {
        DeadlineDatePickerDialog(
            initialEpochSecond = nextCheckAt,
            onDateSelected = { nextCheckAt = it },
            onDismiss = { showDatePicker = false },
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Наблюдение") },
                navigationIcon = {
                    IconButton(onClick = onClose) {
                        Icon(Icons.Default.Close, contentDescription = "Закрыть")
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            onSave(
                                observation.copy(
                                    text = text,
                                    intensity = intensity,
                                    color = color,
                                    nextCheckAt = nextCheckAt?.let { Instant.ofEpochSecond(it) },
                                    isVerified = isVerified,
                                ),
                            )
                        },
                    ) { Text("Сохранить") }
                },
            )
        },
    ) { innerPadding ->
        // contentWindowInsets у Scaffold по умолчанию включает и клавиатуру (ime),
        // поэтому innerPadding уже «поднимает» контент над клавиатурой.
        EditObservationContent(
            text = text,
            onTextChange = { text = it },
            intensity = intensity,
            onIntensityChange = { intensity = it },
            color = color,
            customColor = customColor,
            onColorChange = { color = it },
            onOpenColorPicker = { onOpenColorPicker(customColor ?: color) },
            nextCheckAt = nextCheckAt,
            onPickDate = { showDatePicker = true },
            onClearDate = { nextCheckAt = null },
            isVerified = isVerified,
            onVerifiedChange = { isVerified = it },
            modifier = Modifier.padding(innerPadding),
        )
    }
}

/**
 * Stateless-содержимое формы: всё приходит параметрами, события уходят колбэками,
 * поэтому его удобно смотреть в @Preview. Контент скроллится, а форма ограничена по
 * ширине — на планшете и в альбомной ориентации она не растягивается на весь экран.
 */
@Composable
fun EditObservationContent(
    text: String,
    onTextChange: (String) -> Unit,
    intensity: Intensity,
    onIntensityChange: (Intensity) -> Unit,
    color: Int,
    customColor: Int?,
    onColorChange: (Int) -> Unit,
    onOpenColorPicker: () -> Unit,
    nextCheckAt: Long?,
    onPickDate: () -> Unit,
    onClearDate: () -> Unit,
    isVerified: Boolean,
    onVerifiedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Подтверждённое наблюдение «сереет»: фон карточки и содержимое приглушаются.
    val surface = MaterialTheme.colorScheme.surface
    val containerColor by animateColorAsState(
        if (isVerified) lerp(surface, MaterialTheme.colorScheme.onSurface, 0.18f) else surface,
        label = "container",
    )
    val contentAlpha by animateFloatAsState(if (isVerified) 0.5f else 1f, label = "alpha")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column(
                    modifier = Modifier.alpha(contentAlpha),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ObservationTextField(text, onTextChange)
                    DeadlineRow(nextCheckAt, onPickDate, onClearDate)
                    ColorSelector(color, customColor, onColorChange, onOpenColorPicker)
                    IntensitySelector(intensity, onIntensityChange)
                }
                VerifiedRow(isVerified, onVerifiedChange)
            }
        }
    }
}

/** Максимальная длина описания — защита от бесконечно длинного текста. */
private const val MAX_DESCRIPTION_LENGTH = 2000

/** Максимум видимых строк в поле описания; остальное прокручивается внутри поля. */
private const val MAX_LINES = 8

/**
 * Поле описания: растёт по мере ввода, но не ниже минимальной высоты.
 * Высота ограничена [MAX_LINES] строками: дальше текст прокручивается внутри поля,
 * а не растягивает карточку и экран бесконечно. Длина ограничена [MAX_DESCRIPTION_LENGTH].
 */
@Composable
private fun ObservationTextField(text: String, onTextChange: (String) -> Unit) {
    OutlinedTextField(
        value = text,
        onValueChange = { onTextChange(it.take(MAX_DESCRIPTION_LENGTH)) },
        label = { Text("Описание наблюдения") },
        supportingText = { Text("${text.length}/$MAX_DESCRIPTION_LENGTH") },
        minLines = 4,
        maxLines = MAX_LINES,
        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
    )
}

@Composable
private fun DeadlineRow(nextCheckAt: Long?, onPickDate: () -> Unit, onClearDate: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onPickDate) { Text("Выбрать дату") }
            if (nextCheckAt != null) {
                TextButton(onClick = onClearDate) { Text("Сбросить") }
            }
        }
        // Подпись на всю ширину — переносится по словам, а не по буквам.
        Text(
            text = if (nextCheckAt == null) "Повторный замер: не задан"
            else "Повторный замер: ${formatDate(nextCheckAt)}",
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun DeadlineDatePickerDialog(
    initialEpochSecond: Long?,
    onDateSelected: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    // Стандартный диалог Material 3 отдаёт полночь выбранного дня по UTC в миллисекундах.
    val state = rememberDatePickerState(initialSelectedDateMillis = initialEpochSecond?.times(1000))
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    state.selectedDateMillis?.let { onDateSelected(it / 1000) }
                    onDismiss()
                },
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    ) {
        DatePicker(state = state)
    }
}

@Composable
private fun ColorSelector(
    color: Int,
    customColor: Int?,
    onColorChange: (Int) -> Unit,
    onOpenColorPicker: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Цвет метки", style = MaterialTheme.typography.labelLarge)
        // FlowRow переносит квадратики на следующую строку, если ширины не хватает.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PresetColors.forEach { preset ->
                ColorSwatch(
                    color = Color(preset),
                    selected = color == preset,
                    onClick = { onColorChange(preset) },
                )
            }
            CustomColorSwatch(
                customColor = customColor,
                selected = customColor != null && color == customColor,
                onClick = {
                    if (customColor != null) onColorChange(customColor) else onOpenColorPicker()
                },
                onLongClick = onOpenColorPicker,
            )
        }
        Text(
            "Долгое нажатие на палитру — выбрать свой цвет",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

private val SwatchShape = RoundedCornerShape(8.dp)

/** Цветной квадратик с чёрной рамкой; выбранный помечается галочкой. */
@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(SwatchShape)
            .background(color)
            .border(if (selected) 3.dp else 1.dp, Color.Black, SwatchShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) CheckMark(color)
    }
}

/**
 * Дополнительный квадратик: пока свой цвет не выбран — выглядит как палитра,
 * после выбора заливается этим цветом. Долгое нажатие открывает ColorPicker.
 */
@Composable
private fun CustomColorSwatch(
    customColor: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val base = Modifier.size(44.dp).clip(SwatchShape)
    val filled = if (customColor != null) {
        base.background(Color(customColor))
    } else {
        base.background(Brush.sweepGradient(RainbowColors))
    }
    Box(
        modifier = filled
            .border(if (selected) 3.dp else 1.dp, Color.Black, SwatchShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected && customColor != null) CheckMark(Color(customColor))
    }
}

@Composable
private fun CheckMark(background: Color) {
    Icon(
        imageVector = Icons.Default.Check,
        contentDescription = "Выбрано",
        tint = if (background.luminance() > 0.5f) Color.Black else Color.White,
    )
}

@Composable
private fun IntensitySelector(intensity: Intensity, onIntensityChange: (Intensity) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Интенсивность", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Intensity.entries.forEach { option ->
                FilterChip(
                    selected = option == intensity,
                    onClick = { onIntensityChange(option) },
                    label = { Text(option.label) },
                )
            }
        }
    }
}

@Composable
private fun VerifiedRow(isVerified: Boolean, onVerifiedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Checkbox) { onVerifiedChange(!isVerified) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = isVerified, onCheckedChange = null)
        Spacer(Modifier.width(12.dp))
        Text("Наблюдение подтверждено")
    }
}

// ---------- Превью: проверяем длинный текст, пустое значение и включённый isVerified ----------

@Composable
private fun PreviewContent(
    text: String,
    isVerified: Boolean = false,
    nextCheckAt: Long? = null,
    color: Int = 0xFFFFFFFF.toInt(),
    customColor: Int? = null,
) {
    WeatherLogTheme {
        EditObservationContent(
            text = text,
            onTextChange = {},
            intensity = Intensity.NORMAL,
            onIntensityChange = {},
            color = color,
            customColor = customColor,
            onColorChange = {},
            onOpenColorPicker = {},
            nextCheckAt = nextCheckAt,
            onPickDate = {},
            onClearDate = {},
            isVerified = isVerified,
            onVerifiedChange = {},
        )
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
private fun EmptyPreview() = PreviewContent(text = "")

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
private fun LongTextPreview() = PreviewContent(
    text = "Утром туман, к полудню разошёлся. Ветер северный, 3–5 м/с, к вечеру усилился. " +
        "Давление растёт, ночью ожидается первый заморозок. ".repeat(3),
    nextCheckAt = 1_800_000_000,
    color = 0xFFB3E5FC.toInt(),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 720)
@Composable
private fun VerifiedPreview() = PreviewContent(
    text = "Лёгкий дождь, +7°C",
    isVerified = true,
    color = 0xFF3366CC.toInt(),
    customColor = 0xFF3366CC.toInt(),
)

@Preview(showBackground = true, widthDp = 900, heightDp = 400)
@Composable
private fun LandscapePreview() = PreviewContent(text = "Гроза", nextCheckAt = 1_800_000_000)
