package com.gagyebu.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gagyebu.app.repo

object Routes {
    const val HOME = "home"
    const val INBOX = "inbox"
    const val STATS = "stats"
    const val MORE = "more"
    const val ENTRY = "entry?id={id}"
    const val CATEGORIES = "categories"
    const val SOURCES = "sources"
    const val PARSER_TEST = "parsertest"

    fun entry(id: Long = -1L) = "entry?id=$id"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GagyebuTheme { AppRoot() }
        }
    }
}

@Composable
private fun AppRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = route in setOf(Routes.HOME, Routes.INBOX, Routes.STATS, Routes.MORE)
    val pendingCount by LocalContext.current.repo.pendingCount.collectAsStateWithLifecycle(0)

    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = { if (showBar) BottomBar(nav, route, pendingCount) },
    ) { inner ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(inner)) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenInbox = { nav.switchTab(Routes.INBOX) },
                    onOpenItem = { id -> nav.navigate(Routes.entry(id)) },
                    onOpenStats = { nav.switchTab(Routes.STATS) },
                )
            }
            composable(Routes.INBOX) { InboxScreen(onGoHome = { nav.switchTab(Routes.HOME) }) }
            composable(Routes.STATS) { StatsScreen() }
            composable(Routes.MORE) {
                MoreScreen(
                    onCategories = { nav.navigate(Routes.CATEGORIES) },
                    onSources = { nav.navigate(Routes.SOURCES) },
                    onParserTest = { nav.navigate(Routes.PARSER_TEST) },
                )
            }
            composable(
                Routes.ENTRY,
                arguments = listOf(navArgument("id") { type = NavType.LongType; defaultValue = -1L }),
            ) {
                EntryScreen(
                    onClose = { nav.popBackStack() },
                    onEditCategories = { nav.navigate(Routes.CATEGORIES) },
                )
            }
            composable(Routes.CATEGORIES) { CategoriesScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SOURCES) { SourcesScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.PARSER_TEST) { ParserTestScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

private fun NavHostController.switchTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun BottomBar(nav: NavHostController, route: String?, pendingCount: Int) {
    val colors = NavigationBarItemDefaults.colors(
        selectedIconColor = Palette.Teal,
        selectedTextColor = Palette.Teal,
        indicatorColor = Color.Transparent,
        unselectedIconColor = Palette.Muted,
        unselectedTextColor = Palette.Muted,
    )
    NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
        NavigationBarItem(
            selected = route == Routes.HOME,
            onClick = { nav.switchTab(Routes.HOME) },
            icon = { Icon(AppIcons.Home, contentDescription = null) },
            label = { Text("홈", fontSize = 11.sp) },
            colors = colors,
        )
        NavigationBarItem(
            selected = route == Routes.INBOX,
            onClick = { nav.switchTab(Routes.INBOX) },
            icon = {
                BadgedBox(badge = {
                    if (pendingCount > 0) Badge(containerColor = Palette.Orange, contentColor = Color.White) {
                        Text("$pendingCount")
                    }
                }) { Icon(AppIcons.Inbox, contentDescription = null) }
            },
            label = { Text("대기함", fontSize = 11.sp) },
            colors = colors,
        )
        NavigationBarItem(
            selected = false,
            onClick = { nav.navigate(Routes.entry()) },
            icon = {
                Box(
                    Modifier.size(52.dp).clip(CircleShape).background(Palette.Teal),
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.Plus, contentDescription = "내역 입력", tint = Color.White) }
            },
            colors = colors,
        )
        NavigationBarItem(
            selected = route == Routes.STATS,
            onClick = { nav.switchTab(Routes.STATS) },
            icon = { Icon(AppIcons.Pie, contentDescription = null) },
            label = { Text("통계", fontSize = 11.sp) },
            colors = colors,
        )
        NavigationBarItem(
            selected = route == Routes.MORE,
            onClick = { nav.switchTab(Routes.MORE) },
            icon = { Icon(AppIcons.More, contentDescription = null) },
            label = { Text("더보기", fontSize = 11.sp) },
            colors = colors,
        )
    }
}
