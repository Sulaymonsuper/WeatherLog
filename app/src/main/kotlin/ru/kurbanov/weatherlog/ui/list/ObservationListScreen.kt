package ru.kurbanov.weatherlog.ui.list

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import ru.kurbanov.weatherlog.list.ListAction
import ru.kurbanov.weatherlog.list.ListState
import ru.kurbanov.weatherlog.list.UiEvent
import ru.kurbanov.weatherlog.ui.formatDate
import ru.kurbanov.weatherlog.ui.label
import ru.kurbanov.weatherlog.ui.theme.WeatherLogTheme
import java.time.Instant

/**
 * Главный экран — список наблюдений. Чистое представление: получает [state] и
 * отправляет [ListAction] через [onAction]. Прямых изменений состояния и походов за
 * данными здесь нет; навигация приходит лямбдами.
 *
 * - тап по элементу — [onItemClick] (передаём только uid, не объект целиком);
 * - «+» — [onAddClick]; «Погода» — запрос текущей погоды по сети ([ListAction.FetchWeather]);
 * - иконка аккаунта → «Войти через Яндекс» (браузер + код подтверждения) / «Выйти из Яндекса»;
 * - свайп влево открывает кнопку «Удалить»; после удаления показывается снекбар «Отменить»;
 * - ошибки слоя данных приходят потоком [events] и показываются снекбаром один раз.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ObservationListScreen(
    state: ListState,
    events: Flow<UiEvent>,
    onAction: (ListAction) -> Unit,
    onItemClick: (uid: String) -> Unit,
    onAddClick: () -> Unit,
    isYandexLoggedIn: Boolean = false,
    onYandexLoginStart: () -> String? = { null },
    onYandexCode: (String) -> Unit = {},
    onYandexLoginCancel: () -> Unit = {},
    onYandexLogout: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val showYandexMessage: (String) -> Unit = { message ->
        coroutineScope.launch { snackbarHostState.showSnackbar(message) }
    }
    val openYandexBrowser: (String) -> Unit = { url ->
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            showYandexMessage("Не удалось открыть браузер")
        }
    }
    var yandexMenuExpanded by remember { mutableStateOf(false) }
    var yandexAuthUrl by remember { mutableStateOf<String?>(null) }
    var showYandexCodeDialog by remember { mutableStateOf(false) }
    var yandexCode by remember { mutableStateOf("") }

    // Разрешение на геолокацию запрашиваем только если IP не дал точный город.
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        onAction(ListAction.LocationPermissionResult(granted))
    }

    // Одноразовые события (ошибки и запрос «Отменить») приходят отдельным потоком,
    // а не через состояние: после поворота/возврата снекбар повторно не показывается.
    LaunchedEffect(events) {
        events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.text)
                UiEvent.ShowUndo -> {
                    val result = snackbarHostState.showSnackbar(
                        message = "Наблюдение удалено",
                        actionLabel = "Отменить",
                        duration = SnackbarDuration.Long,
                    )
                    onAction(
                        if (result == SnackbarResult.ActionPerformed) ListAction.UndoDelete
                        else ListAction.UndoExpired,
                    )
                }
                UiEvent.RequestLocationPermission -> {
                    locationPermissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            }
        }
    }

    if (showYandexCodeDialog) {
        AlertDialog(
            onDismissRequest = {
                showYandexCodeDialog = false
                onYandexLoginCancel()
            },
            title = { Text("Вход через Яндекс") },
            text = {
                Column {
                    Text("Войдите в Яндекс в браузере и введите код подтверждения с сайта Яндекса (цифры и латинские буквы).")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = yandexCode,
                        onValueChange = { yandexCode = it.filter { ch -> ch.isLetterOrDigit() }.take(64) },
                        label = { Text("Код подтверждения") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showYandexCodeDialog = false
                        onYandexCode(yandexCode)
                    },
                    enabled = yandexCode.isNotBlank(),
                ) {
                    Text("Войти")
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { yandexAuthUrl?.let(openYandexBrowser) }) {
                        Text("Открыть ещё раз")
                    }
                    TextButton(
                        onClick = {
                            showYandexCodeDialog = false
                            onYandexLoginCancel()
                        },
                    ) {
                        Text("Отмена")
                    }
                }
            },
        )
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("Мои наблюдения") },
                actions = {
                    if (state.isLoadingWeather) {
                        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        }
                    } else {
                        TextButton(onClick = { onAction(ListAction.FetchWeather) }) {
                            Text("Погода")
                        }
                    }
                    IconButton(onClick = { onAction(ListAction.Refresh) }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                    Box {
                        IconButton(onClick = { yandexMenuExpanded = true }) {
                            Icon(Icons.Default.Person, contentDescription = "Аккаунт Яндекс")
                        }
                        DropdownMenu(
                            expanded = yandexMenuExpanded,
                            onDismissRequest = { yandexMenuExpanded = false },
                        ) {
                            if (isYandexLoggedIn) {
                                DropdownMenuItem(
                                    text = { Text("Выйти из Яндекса") },
                                    onClick = {
                                        yandexMenuExpanded = false
                                        onYandexLogout()
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text("Войти через Яндекс") },
                                    onClick = {
                                        yandexMenuExpanded = false
                                        val url = onYandexLoginStart()
                                        if (url != null) {
                                            yandexAuthUrl = url
                                            yandexCode = ""
                                            showYandexCodeDialog = true
                                            openYandexBrowser(url)
                                        }
                                    },
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddClick) {
                Icon(Icons.Default.Add, contentDescription = "Новое наблюдение")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (state.items.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding).padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator()
                } else {
                    Text("Пока нет наблюдений. Нажмите «+», чтобы добавить первое.")
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                // запас снизу, чтобы кнопка «+» не закрывала последнюю строку
                contentPadding = PaddingValues(bottom = 88.dp),
            ) {
                // key обязателен: после удаления состояние свайпа не «переедет» на соседа
                items(state.items, key = { it.uid }) { observation ->
                    SwipeToDeleteRow(
                        observation = observation,
                        onClick = { onItemClick(observation.uid) },
                        onDelete = { onAction(ListAction.Delete(observation.uid)) },
                    )
                }
            }
        }
    }
}

/**
 * Строка со свайпом влево. Жест «завершается» на EndToStart: строка уезжает, и на её месте
 * остаётся фон с кнопкой «Удалить». Нажатие на фон вне кнопки возвращает строку обратно.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDeleteRow(
    observation: WeatherObservation,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberSwipeToDismissBoxState(
        // Разрешаем и Settled: иначе snapTo(Settled) вернёт строку визуально, но
        // currentValue останется EndToStart, и после возврата на экран (состояние
        // сохраняется через rememberSaveable) строка снова окажется раскрытой.
        confirmValueChange = {
            it == SwipeToDismissBoxValue.EndToStart || it == SwipeToDismissBoxValue.Settled
        },
    )
    val scope = rememberCoroutineScope()

    // Свайп — временное состояние строки. При повторном появлении (возврат с редактора,
    // «Отменить», прокрутка списка) не показываем строку раскрытой на удаление.
    LaunchedEffect(Unit) {
        state.snapTo(SwipeToDismissBoxValue.Settled)
    }

    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable { scope.launch { state.snapTo(SwipeToDismissBoxValue.Settled) } }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = {
                        scope.launch {
                            // Закрываем строку до удаления, чтобы после «Отменить»
                            // наблюдение вернулось в обычном, а не раскрытом виде.
                            state.snapTo(SwipeToDismissBoxValue.Settled)
                            onDelete()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Удалить")
                }
            }
        },
    ) {
        ObservationRow(observation = observation, onClick = onClick)
    }
}

/**
 * Одна строка списка. Жёсткой высоты нет: строка занимает столько, сколько запросило
 * содержимое — один короткий текст даёт низкую строку, длинный — высокую, без обрезки.
 * Подтверждённое наблюдение приглушено.
 */
@Composable
private fun ObservationRow(
    observation: WeatherObservation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Surface с непрозрачным фоном нужен, чтобы красный фон свайпа не просвечивал.
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .alpha(if (observation.isVerified) 0.5f else 1f)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(observation.color))
                        .border(1.dp, Color.Black, CircleShape),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = observation.text.ifBlank { "(без описания)" },
                        style = MaterialTheme.typography.bodyLarge,
                        textDecoration = if (observation.isVerified) TextDecoration.LineThrough else null,
                    )
                    Text(
                        text = buildString {
                            append(observation.intensity.label)
                            observation.nextCheckAt?.let { append(" · повторный замер: ${formatDate(it.epochSecond)}") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (observation.isVerified) {
                    Icon(Icons.Default.Check, contentDescription = "Подтверждено")
                }
            }
            HorizontalDivider()
        }
    }
}

private val previewItems = listOf(
    WeatherObservation("Ясно", Intensity.NORMAL, uid = "1", color = 0xFFB3E5FC.toInt()),
    WeatherObservation(
        "Утром туман, к полудню разошёлся. Ветер северный, 3–5 м/с, к вечеру усилился, " +
            "ночью ожидается первый заморозок, давление растёт.",
        Intensity.MILD,
        uid = "2",
        color = 0xFFC8E6C9.toInt(),
        nextCheckAt = Instant.ofEpochSecond(1_800_000_000),
    ),
    WeatherObservation("Гроза", Intensity.EXTREME, uid = "3", color = 0xFFFFCDD2.toInt(), isVerified = true),
)

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun ListPreview() {
    WeatherLogTheme {
        ObservationListScreen(ListState(items = previewItems), events = emptyFlow(), onAction = {}, onItemClick = {}, onAddClick = {})
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun EmptyListPreview() {
    WeatherLogTheme {
        ObservationListScreen(ListState(), events = emptyFlow(), onAction = {}, onItemClick = {}, onAddClick = {})
    }
}

@Preview(showBackground = true, widthDp = 360, heightDp = 640)
@Composable
private fun LoadingPreview() {
    WeatherLogTheme {
        ObservationListScreen(ListState(isLoading = true), events = emptyFlow(), onAction = {}, onItemClick = {}, onAddClick = {})
    }
}
