package ru.kurbanov.weatherlog.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ru.kurbanov.weatherlog.domain.Intensity
import ru.kurbanov.weatherlog.domain.WeatherObservation
import ru.kurbanov.weatherlog.list.ListAction
import ru.kurbanov.weatherlog.list.ObservationsStore
import ru.kurbanov.weatherlog.ui.colorpicker.ColorPickerScreen
import ru.kurbanov.weatherlog.ui.edit.EditObservationScreen
import ru.kurbanov.weatherlog.ui.list.ObservationListScreen

/** «Внутренний язык» навигации: маршруты и аргументы собраны в одном месте. */
object Routes {
    const val LIST = "list"

    const val ARG_OBSERVATION_ID = "observationId"
    const val EDIT = "edit?$ARG_OBSERVATION_ID={$ARG_OBSERVATION_ID}"

    const val ARG_COLOR = "color"
    const val COLOR_PICKER = "colorPicker/{$ARG_COLOR}"

    /** Ключ, под которым ColorPicker возвращает результат редактору. */
    const val KEY_PICKED_COLOR = "pickedColor"

    /** Без [observationId] открывается редактор нового наблюдения. */
    fun edit(observationId: String? = null): String =
        if (observationId == null) "edit" else "edit?$ARG_OBSERVATION_ID=$observationId"

    fun colorPicker(color: Int): String = "colorPicker/$color"
}

/**
 * Граф навигации: список → редактор → выбор цвета. Только здесь есть NavController;
 * экраны получают лямбды и про навигацию ничего не знают.
 */
@Composable
fun WeatherLogNavHost(
    store: ObservationsStore,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = Routes.LIST,
        modifier = modifier,
    ) {
        composable(Routes.LIST) {
            val state by store.state.collectAsState()
            ObservationListScreen(
                state = state,
                onAction = store::dispatch,
                // launchSingleTop: двойное нажатие не открывает два экрана подряд
                onItemClick = { uid ->
                    navController.navigate(Routes.edit(uid)) { launchSingleTop = true }
                },
                onAddClick = {
                    navController.navigate(Routes.edit()) { launchSingleTop = true }
                },
            )
        }

        composable(
            route = Routes.EDIT,
            arguments = listOf(
                navArgument(Routes.ARG_OBSERVATION_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null // «нового наблюдения»
                },
            ),
        ) { entry ->
            val uid = entry.arguments?.getString(Routes.ARG_OBSERVATION_ID)
            val observation = remember(uid) {
                store.state.value.items.firstOrNull { it.uid == uid }
                    ?: WeatherObservation(text = "", intensity = Intensity.NORMAL)
            }
            // Результат экрана ColorPicker приходит через savedStateHandle этой записи.
            val pickedColor by entry.savedStateHandle
                .getStateFlow<Int?>(Routes.KEY_PICKED_COLOR, null)
                .collectAsState()

            EditObservationScreen(
                observation = observation,
                pickedColor = pickedColor,
                onPickedColorConsumed = { entry.savedStateHandle[Routes.KEY_PICKED_COLOR] = null },
                onOpenColorPicker = { current ->
                    navController.navigate(Routes.colorPicker(current)) { launchSingleTop = true }
                },
                onSave = {
                    store.dispatch(ListAction.Save(it))
                    navController.popBackStack()
                },
                onClose = { navController.popBackStack() },
            )
        }

        composable(
            route = Routes.COLOR_PICKER,
            arguments = listOf(navArgument(Routes.ARG_COLOR) { type = NavType.IntType }),
            // Кастомная анимация вместо стандартной: выбор цвета выезжает снизу и уезжает обратно.
            enterTransition = {
                slideInVertically(animationSpec = tween(350)) { fullHeight -> fullHeight } +
                    fadeIn(tween(350))
            },
            popExitTransition = {
                slideOutVertically(animationSpec = tween(300)) { fullHeight -> fullHeight } +
                    fadeOut(tween(300))
            },
        ) { entry ->
            val initial = entry.arguments?.getInt(Routes.ARG_COLOR) ?: 0xFFFFFFFF.toInt()
            ColorPickerScreen(
                initialColor = initial,
                onColorSelected = { color ->
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(Routes.KEY_PICKED_COLOR, color)
                    navController.popBackStack()
                },
                onBack = { navController.popBackStack() },
            )
        }
    }
}
