package com.palettealarm.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AlarmOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.palettealarm.app.alarm.ActiveRingingSession
import com.palettealarm.app.alarm.AlarmMediaController
import com.palettealarm.app.alarm.AlarmNotificationHelper
import com.palettealarm.app.theme.LocalAppThemeTokens
import com.palettealarm.app.theme.PaletteAlarmTheme
import com.palettealarm.app.theme.ThemeAmbientBackground
import com.palettealarm.app.ui.screens.AlarmEditorScreen
import com.palettealarm.app.ui.screens.HistoryScreen
import com.palettealarm.app.ui.screens.HomeScreen
import com.palettealarm.app.ui.screens.SettingsScreen
import com.palettealarm.app.ui.screens.ThemeStudioScreen
import com.palettealarm.app.ui.screens.TimerScreen
import com.palettealarm.app.util.ExternalAppLauncher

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
    val activeRinging by AlarmMediaController.activeSession.collectAsState()
    val activeTheme = snapshot.resolveTheme(null)
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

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
                topBar = {
                    val ringing = activeRinging
                    if (ringing != null && !ringing.isPreview) {
                        ActiveRingingStopBanner(
                            session = ringing,
                            onReopenRingingScreen = {
                                ringing.ringingIntent?.let { intent ->
                                    runCatching { context.startActivity(intent) }
                                }
                            },
                            onStopNow = {
                                AlarmMediaController.stopAll(context)
                                AlarmNotificationHelper.cancelRingingNotification(context)
                                if (ringing.openRadikoAfterDismiss) {
                                    ExternalAppLauncher.openRadiko(context)
                                }
                                viewModel.showToast("鳴動を停止しました")
                            }
                        )
                    }
                },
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
                        .padding(
                            if (showBottomBar || (activeRinging != null && !activeRinging!!.isPreview)) {
                                innerPadding
                            } else {
                                PaddingValues()
                            }
                        )
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = TopTab.ALARMS.route
                    ) {
                        composable(TopTab.ALARMS.route) {
                            HomeScreen(
                                viewModel = viewModel,
                                onCreateAlarm = {
                                    viewModel.openNewAlarmEditor()
                                    navController.navigate("alarm_editor/new")
                                },
                                onEditAlarm = { id ->
                                    viewModel.openExistingAlarmEditor(id)
                                    navController.navigate("alarm_editor/$id")
                                },
                                onOpenThemeStudio = { navController.navigate(TopTab.THEMES.route) }
                            )
                        }

                        composable(
                            route = "alarm_editor/{alarmId}",
                            arguments = listOf(navArgument("alarmId") { type = NavType.StringType })
                        ) { entry ->
                            val alarmIdArg = entry.arguments?.getString("alarmId").orEmpty()
                            AlarmEditorScreen(
                                alarmIdArg = alarmIdArg,
                                viewModel = viewModel,
                                onOpenThemeStudio = { themeId ->
                                    navController.navigate("themes?themeId=$themeId")
                                },
                                onCancel = {
                                    viewModel.discardEditingAlarm()
                                    navController.popBackStack()
                                },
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

/**
 * アプリを開いた際、現在アラームまたはタイマーが鳴動中であれば
 * 最上部に表示される即時停止・鳴動画面再表示バナー。
 */
@Composable
private fun ActiveRingingStopBanner(
    session: ActiveRingingSession,
    onReopenRingingScreen: () -> Unit,
    onStopNow: () -> Unit
) {
    val tokens = LocalAppThemeTokens.current
    Surface(
        shape = RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp),
        color = tokens.dangerAccent.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "鳴動中: ${session.timeLabel} ${session.alarmName}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!session.statusMessage.isNullOrBlank()) {
                        Text(
                            text = session.statusMessage,
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onReopenRingingScreen,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.85f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("鳴動画面を開く", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                Button(
                    onClick = onStopNow,
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFFB71C1C)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.AlarmOff, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("鳴動を停止", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
