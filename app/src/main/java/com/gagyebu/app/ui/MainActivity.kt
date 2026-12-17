package com.gagyebu.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.gagyebu.app.notify.InboxNotifier
import com.gagyebu.app.repo

object Routes {
    const val HOME = "home"
    const val INBOX = "inbox"
    const val STATS = "stats"
    const val MORE = "more"
    const val ENTRY = "entry?id={id}&pendingId={pendingId}"
    const val HISTORY = "history?cat={cat}&ym={ym}&cal={cal}"
    const val CATEGORIES = "categories"
    const val SOURCES = "sources"
    const val PARSER_TEST = "parsertest"
    const val FIXED = "fixed"
    const val SAVINGS = "savings"

    fun entry(id: Long = -1L) = "entry?id=$id&pendingId=-1"
    fun entryFromPending(pendingId: Long) = "entry?id=-1&pendingId=$pendingId"
    fun history(cat: Long? = null, ym: java.time.YearMonth? = null, calendar: Boolean = false) =
        "history?cat=${cat ?: -1L}&ym=${ym ?: ""}&cal=$calendar"
}

class MainActivity : ComponentActivity() {
    /** 새 결제 알림을 눌러서 들어오면 대기함을 연다. */
    private val openInbox = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openInbox.value = wantsInbox(intent)
        setContent {
            GagyebuTheme {
                AppRoot(openInbox = openInbox.value, onInboxOpened = { openInbox.value = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (wantsInbox(intent)) openInbox.value = true
    }

    private fun wantsInbox(intent: Intent?) =
        intent?.getStringExtra(InboxNotifier.EXTRA_OPEN) == InboxNotifier.OPEN_INBOX
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppRoot(openInbox: Boolean, onInboxOpened: () -> Unit) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val navReady = backStack != null
    // 화면 이동은 내비게이션이 준비된(첫 화면이 뜬) 다음에 한다.
    LaunchedEffect(openInbox, navReady) {
        if (openInbox && navReady) {
            nav.switchTab(Routes.INBOX)
            onInboxOpened()
        }
    }
    val route = backStack?.destination?.route
    val showBar = route in setOf(Routes.HOME, Routes.INBOX, Routes.STATS, Routes.MORE)
    val pendingCount by LocalContext.current.repo.pendingCount.collectAsStateWithLifecycle(0)

    Scaffold(
        containerColor = Palette.Bg,
        bottomBar = { if (showBar) BottomBar(nav, route, pendingCount) },
    ) { inner ->
        NavHost(
            nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(inner).consumeWindowInsets(inner),
            // 화면 전환: 아래 탭끼리는 바로 바뀌고, 안쪽 화면(더보기 메뉴·내역·입력 등)은 밀려 들어오지 않고 살짝 겹치듯 바뀐다.
            enterTransition = {
                if (targetState.isTab() && initialState.isTab()) EnterTransition.None
                else fadeIn(tween(FADE_MS))
            },
            exitTransition = {
                if (targetState.isTab() && initialState.isTab()) ExitTransition.None
                else fadeOut(tween(FADE_MS))
            },
            popEnterTransition = { fadeIn(tween(FADE_MS)) },
            popExitTransition = { fadeOut(tween(FADE_MS)) },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    onOpenInbox = { nav.switchTab(Routes.INBOX) },
                    onOpenItem = { id -> nav.navigate(Routes.entry(id)) },
                    onOpenHistory = { nav.navigate(Routes.history()) },
                    onOpenCalendar = { nav.navigate(Routes.history(calendar = true)) },
                )
            }
            composable(Routes.INBOX) {
                InboxScreen(
                    onGoHome = { nav.switchTab(Routes.HOME) },
                    onEditPending = { id -> nav.navigate(Routes.entryFromPending(id)) },
                )
            }
            composable(Routes.STATS) {
                StatsScreen(onOpenHistory = { cat, ym -> nav.navigate(Routes.history(cat, ym)) })
            }
            composable(Routes.MORE) {
                MoreScreen(
                    onCategories = { nav.navigate(Routes.CATEGORIES) },
                    onSources = { nav.navigate(Routes.SOURCES) },
                    onParserTest = { nav.navigate(Routes.PARSER_TEST) },
                    onFixed = { nav.navigate(Routes.FIXED) },
                    onSavings = { nav.navigate(Routes.SAVINGS) },
                )
            }
            composable(
                Routes.HISTORY,
                arguments = listOf(
                    navArgument("cat") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("ym") { type = NavType.StringType; defaultValue = "" },
                    navArgument("cal") { type = NavType.BoolType; defaultValue = false },
                ),
            ) {
                HistoryScreen(
                    onBack = { nav.popBackStack() },
                    onOpenItem = { id -> nav.navigate(Routes.entry(id)) },
                )
            }
            composable(Routes.FIXED) { FixedScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SAVINGS) { SavingsScreen(onBack = { nav.popBackStack() }) }
            composable(
                Routes.ENTRY,
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("pendingId") { type = NavType.LongType; defaultValue = -1L },
                ),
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

private const val FADE_MS = 180
private val TAB_ROUTES = setOf(Routes.HOME, Routes.INBOX, Routes.STATS, Routes.MORE)
private fun NavBackStackEntry.isTab() = destination.route in TAB_ROUTES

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
