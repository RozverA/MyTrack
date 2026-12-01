package com.hobbytrack.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.hobbytrack.app.CrashLog
import com.hobbytrack.app.ui.ModulesScreen
import com.hobbytrack.app.ui.MorningScreen
import com.hobbytrack.app.ui.SettingsScreen
import com.hobbytrack.app.ui.TodayScreen
import com.hobbytrack.app.ui.TokensScreen
import com.hobbytrack.app.ui.theme.HobbyTheme

/**
 * Хост Compose (SPEC раздел 1): нижняя навигация Сегодня / Утро / Моды / Токены / Настройки.
 * AlarmActivity открывает сюда утренний ритуал через extra "open" = "morning".
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Диагностика падения (этап «краш после установки»): каждая фаза старта в crash.log,
        // исключение из любой фазы пишем с полным stacktrace и даём процессу упасть как раньше.
        CrashLog.mark("activity: super.onCreate")
        super.onCreate(savedInstanceState)
        try {
            // NFR-12: edge-to-edge на Android 16 обязателен, отказ невозможен
            CrashLog.mark("activity: enableEdgeToEdge")
            enableEdgeToEdge()
            val app = application as HobbyTrackApp
            val start = if (intent.getStringExtra("open") == "morning") "morning" else "today"
            CrashLog.mark("activity: setContent start=$start")
            setContent {
            HobbyTheme {
                val nav = rememberNavController()
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                            NavTabs.forEach { tab ->
                                val selected = nav.currentBackStackEntryAsState().value?.destination?.route == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { nav.navigate(tab.route) { launchSingleTop = true; popUpTo(start) } },
                                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                                    label = { Text(stringResource(tab.label)) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                                    ),
                                )
                            }
                        }
                    },
                ) { padding ->
                    NavHost(
                        navController = nav,
                        startDestination = start,
                        modifier = Modifier.padding(padding),
                    ) {
                        composable("today") { TodayScreen(app) }
                        composable("morning") { MorningScreen(app) }
                        composable("modules") { ModulesScreen(app) }
                        composable("tokens") { TokensScreen(app) }
                        composable("settings") { SettingsScreen(app) }
                    }
                }
            }
        }
            CrashLog.mark("activity: setContent ок")
        } catch (e: Throwable) {
            CrashLog.fatal("MainActivity.onCreate", e)
            throw e // поведение как раньше: процесс падает, но stacktrace уже в crash.log
        }
    }
}

private data class NavTab(val route: String, val label: Int, val icon: Int)

private val NavTabs = listOf(
    NavTab("today", R.string.nav_today, R.drawable.ic_tile_morning),
    NavTab("morning", R.string.nav_morning, R.drawable.ic_tile_morning),
    NavTab("modules", R.string.nav_modules, R.drawable.ic_tile_morning),
    NavTab("tokens", R.string.nav_tokens, R.drawable.ic_tile_morning),
    NavTab("settings", R.string.nav_settings, R.drawable.ic_tile_morning),
)
