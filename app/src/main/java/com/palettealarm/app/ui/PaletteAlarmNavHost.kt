package com.palettealarm.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.palettealarm.app.data.model.AlarmItem
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.theme.PaletteAlarmTheme
import com.palettealarm.app.theme.ThemeAmbientBackground
import com.palettealarm.app.ui.screens.AlarmEditorScreen
import com.palettealarm.app.ui.screens.HistoryScreen
import com.palettealarm.app.ui.screens.HomeScreen
import com.palettealarm.app.ui.screens.SettingsScreen
import com.palettealarm.app.ui.screens.ThemeStudioScreen
import com.palettealarm.app.ui.screens.TimerScreen
import java.util.UUID

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    ALARMS("alarms", "アラーム", Icons.Rounded.Alarm),
    TIMER("timer", "タイマー", Icons.Rounded.Timer),
    THEMES("themes", "着せ替え", Icons.Rounded.Palette),
    HISTORY("history", "履歴", Icons.Rounded.History),
    SETTINGS("settings", "設定", Icons.Rounded.Settings)
}

@Composable
fun PaletteAlarmNavHost(viewModel: MainViewModel) {
    val snapshot by viewModel.snapshot.collectAsState()
    val toastMessage by viewModel.toastMessage.collectAsState()
    val activeTheme = snapshot.resolveTheme(null)
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearToast()
        }
    }

    PaletteAlarmTheme(themePreset = activeTheme) {
        val tokens = LocalAppThemeTokens.current
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route.orEmpty()
        val showBottomBar = !currentRoute.startsWith("alarm_editor")

        ThemeAmbientBackground(tokens = tokens) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (showBottomBar) {
                        NavigationBar(
                            containerColor = tokens.cardSurface.copy(alpha = 0.94f),
                            contentColor = tokens.onCard
                        ) {
                            TopTab.entries.forEach { tab ->
                                val selected = currentRoute == tab.route ||
                                    (tab == TopTab.THEMES && currentRoute.startsWith("themes"))
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        navController.navigate(tab.route) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                                    icon = {
                                        Icon(imageVector = tab.icon, contentDescription = tab.label)
                                    },
                                    label = { Text(tab.label, fontSize = 11.sp, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = tokens.primaryAccent,
                                        selectedTextColor = tokens.primaryAccent,
                                        indicatorColor = tokens.primaryAccent.copy(alpha = 0.16f),
                                        unselectedIconColor = tokens.secondaryText,
                                        unselectedTextColor = tokens.secondaryText
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (showBottomBar) innerPadding else androidx.compose.foundation.layout.PaddingValues())
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = TopTab.ALARMS.route
                    ) {
                        composable(TopTab.ALARMS.route) {
                            HomeScreen(
                                viewModel = viewModel,
                                onCreateAlarm = { navController.navigate("alarm_editor/new") },
                                onEditAlarm = { id -> navController.navigate("alarm_editor/$id") },
                                onOpenThemeStudio = { navController.navigate(TopTab.THEMES.route) }
                            )
                        }

                        composable(
                            route = "alarm_editor/{alarmId}",
                            arguments = listOf(navArgument("alarmId") { type = NavType.StringType })
                        ) { entry ->
                            val alarmId = entry.arguments?.getString("alarmId").orEmpty()
                            val existing = snapshot.alarms.firstOrNull { it.id == alarmId }
                            val initial = existing ?: AlarmItem(id = UUID.randomUUID().toString())
                            AlarmEditorScreen(
                                initialAlarm = initial,
                                viewModel = viewModel,
                                onOpenThemeStudio = { themeId ->
                                    navController.navigate("themes?themeId=$themeId")
                                },
                                onCancel = { navController.popBackStack() },
                                onSaved = { navController.popBackStack() }
                            )
                        }

                        composable(TopTab.TIMER.route) {
                            TimerScreen(viewModel = viewModel)
                        }

                        composable(
                            route = "themes?themeId={themeId}",
                            arguments = listOf(
                                navArgument("themeId") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                }
                            )
                        ) { entry ->
                            val themeId = entry.arguments?.getString("themeId")
                            ThemeStudioScreen(viewModel = viewModel, initialThemeId = themeId)
                        }

                        composable(TopTab.THEMES.route) {
                            ThemeStudioScreen(viewModel = viewModel, initialThemeId = null)
                        }

                        composable(TopTab.HISTORY.route) {
                            HistoryScreen(viewModel = viewModel)
                        }

                        composable(TopTab.SETTINGS.route) {
                            SettingsScreen(viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}
