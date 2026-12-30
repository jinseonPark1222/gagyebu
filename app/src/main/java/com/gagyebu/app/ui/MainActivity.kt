package com.gagyebu.app.ui

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.SystemBarStyle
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.lifecycleScope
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
import com.gagyebu.app.BuildConfig
import com.gagyebu.app.GagyebuApp
import com.gagyebu.app.appLock
import androidx.compose.runtime.setValue
import com.gagyebu.app.notify.InboxNotifier
import com.gagyebu.app.repo
import com.gagyebu.app.widget.BudgetWidget
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

object Routes {
    const val HOME = "home"
    const val INBOX = "inbox"
    const val STATS = "stats"
    const val MORE = "more"
    const val ENTRY = "entry?id={id}&pendingId={pendingId}&date={date}"
    const val HISTORY = "history?cat={cat}&ym={ym}&cal={cal}&card={card}"
    const val CARDS = "cards"
    const val PATCH = "patch"
    const val CATEGORIES = "categories"
    const val SOURCES = "sources"
    const val PARSER_TEST = "parsertest"
    const val FIXED = "fixed"
    const val SAVINGS = "savings"

    fun entry(id: Long = -1L) = "entry?id=$id&pendingId=-1&date="
    fun entryOn(date: java.time.LocalDate) = "entry?id=-1&pendingId=-1&date=$date"
    fun entryFromPending(pendingId: Long) = "entry?id=-1&pendingId=$pendingId&date="
    fun history(cat: Long? = null, ym: java.time.YearMonth? = null, calendar: Boolean = false, card: Long? = null) =
        "history?cat=${cat ?: -1L}&ym=${ym ?: ""}&cal=$calendar&card=${card ?: -1L}"
}

class MainActivity : androidx.fragment.app.FragmentActivity() {
    /** 새 결제 알림·위젯을 눌러서 들어오면 열 화면 (대기함 / 입력) */
    private val openTarget = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 화면 모드(시스템/밝게/어둡게): 처음 그리기 전에 정하고, 설정이 바뀌면 바로 바꾼다
        val prefs = repo.prefs
        applyTheme(prefs.theme.value)
        lifecycleScope.launch { prefs.theme.collect { applyTheme(it) } }
        if (savedInstanceState == null) openTarget.value = targetOf(intent)
        setContent {
            GagyebuTheme {
                val locked by appLock.locked.collectAsStateWithLifecycle()
                androidx.compose.foundation.layout.Box {
                    AppRoot(openTarget = openTarget.value, onOpened = { openTarget.value = null })
                    if (locked) LockScreen()
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        appLock.onForeground()
    }

    override fun onStop() {
        super.onStop()
        // 화면 돌리기처럼 잠깐 다시 만드는 경우는 나간 것으로 치지 않는다
        if (!isChangingConfigurations) appLock.onBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        targetOf(intent)?.let { openTarget.value = it }
    }

    private fun systemDark(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun applyTheme(mode: String) {
        val dark = when (mode) {
            "dark" -> true
            "light" -> false
            else -> systemDark()
        }
        Palette.dark = dark
        // 위쪽 시계·배터리 글자색을 바탕에 맞춘다
        val bars = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        window.decorView.setBackgroundColor(Palette.Bg.toArgb())
    }

    private fun targetOf(intent: Intent?): String? =
        intent?.getStringExtra(InboxNotifier.EXTRA_OPEN)?.takeIf {
            it == InboxNotifier.OPEN_INBOX || it == BudgetWidget.OPEN_ENTRY ||
                it.startsWith(com.gagyebu.app.notify.MonthlyReport.OPEN_STATS_PREFIX)
        }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppRoot(openTarget: String?, onOpened: () -> Unit) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val navReady = backStack != null
    // 화면 이동은 내비게이션이 준비된(첫 화면이 뜬) 다음에 한다.
    LaunchedEffect(openTarget, navReady) {
        if (openTarget != null && navReady) {
            when (openTarget) {
                InboxNotifier.OPEN_INBOX -> nav.switchTab(Routes.INBOX)
                BudgetWidget.OPEN_ENTRY -> nav.navigate(Routes.entry())
                else -> if (openTarget.startsWith(com.gagyebu.app.notify.MonthlyReport.OPEN_STATS_PREFIX)) {
                    runCatching { java.time.YearMonth.parse(openTarget.removePrefix(com.gagyebu.app.notify.MonthlyReport.OPEN_STATS_PREFIX)) }
                        .getOrNull()?.let { StatsJump.month.value = it }
                    nav.switchTab(Routes.STATS)
                }
            }
            onOpened()
        }
    }
    val route = backStack?.destination?.route
    val showBar = route in setOf(Routes.HOME, Routes.INBOX, Routes.STATS, Routes.MORE)
    val context = LocalContext.current
    val pendingCount by context.repo.pendingCount.collectAsStateWithLifecycle(0)

    // 되돌리기: 저장·버리기·지우기 뒤 5초 동안 화면 아래에 '되돌리기'
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) {
        context.repo.undoEvents.collectLatest { ev ->
            snackbar.currentSnackbarData?.dismiss()
            val result = withTimeoutOrNull(UNDO_MS) {
                snackbar.showSnackbar(ev.message, actionLabel = "되돌리기", duration = SnackbarDuration.Indefinite)
            }
            if (result == SnackbarResult.ActionPerformed) {
                (context.applicationContext as GagyebuApp).appScope.launch { runCatching { ev.undo() } }
            }
        }
    }

    // 업데이트 뒤 처음 열면 바뀐 점을 한 번 보여준다 (새로 깐 경우는 안 보여줌)
    val prefs = context.repo.prefs
    var whatsNewSince by remember { mutableStateOf<String?>(null) }
    var showWhatsNew by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val seen = prefs.seenVersion
        val current = BuildConfig.VERSION_NAME
        if (seen != current) {
            val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
            val freshInstall = info != null && info.firstInstallTime == info.lastUpdateTime
            prefs.seenVersion = current
            if (!freshInstall) {
                whatsNewSince = seen
                showWhatsNew = true
            }
        }
    }
    if (showWhatsNew) {
        WhatsNewDialog(
            sinceVersion = whatsNewSince,
            onAll = { showWhatsNew = false; nav.navigate(Routes.PATCH) },
            onDismiss = { showWhatsNew = false },
        )
    }

    Scaffold(
        containerColor = Palette.Bg,
        contentColor = Palette.Ink,
        bottomBar = { if (showBar) BottomBar(nav, route, pendingCount) },
        snackbarHost = {
            SnackbarHost(snackbar) { data ->
                Snackbar(
                    data,
                    shape = RoundedCornerShape(14.dp),
                    containerColor = Palette.Snack,
                    contentColor = Color.White,
                    actionColor = Color(0xFF7FE0C4),
                )
            }
        },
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
                    onAddOn = { date -> nav.navigate(Routes.entryOn(date)) },
                    onOpenCard = { card, ym -> nav.navigate(Routes.history(ym = ym, card = card)) },
                )
            }
            composable(Routes.INBOX) {
                InboxScreen(
                    onGoHome = { nav.switchTab(Routes.HOME) },
                    onEditPending = { id -> nav.navigate(Routes.entryFromPending(id)) },
                )
            }
            composable(Routes.STATS) {
                StatsScreen(
                    onOpenHistory = { cat, ym -> nav.navigate(Routes.history(cat, ym)) },
                    onOpenCard = { card, ym -> nav.navigate(Routes.history(ym = ym, card = card)) },
                )
            }
            composable(Routes.MORE) {
                MoreScreen(
                    onCategories = { nav.navigate(Routes.CATEGORIES) },
                    onSources = { nav.navigate(Routes.SOURCES) },
                    onParserTest = { nav.navigate(Routes.PARSER_TEST) },
                    onFixed = { nav.navigate(Routes.FIXED) },
                    onSavings = { nav.navigate(Routes.SAVINGS) },
                    onCards = { nav.navigate(Routes.CARDS) },
                    onPatchNotes = { nav.navigate(Routes.PATCH) },
                )
            }
            composable(
                Routes.HISTORY,
                arguments = listOf(
                    navArgument("cat") { type = NavType.LongType; defaultValue = -1L },
                    navArgument("ym") { type = NavType.StringType; defaultValue = "" },
                    navArgument("cal") { type = NavType.BoolType; defaultValue = false },
                    navArgument("card") { type = NavType.LongType; defaultValue = -1L },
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
                    navArgument("date") { type = NavType.StringType; defaultValue = "" },
                ),
            ) {
                EntryScreen(
                    onClose = { nav.popBackStack() },
                    onEditCategories = { nav.navigate(Routes.CATEGORIES) },
                    onEditCards = { nav.navigate(Routes.CARDS) },
                )
            }
            composable(Routes.CATEGORIES) { CategoriesScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.CARDS) { CardsScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.PATCH) { PatchNotesScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.SOURCES) { SourcesScreen(onBack = { nav.popBackStack() }) }
            composable(Routes.PARSER_TEST) { ParserTestScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

private const val FADE_MS = 180
private const val UNDO_MS = 5_000L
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
    NavigationBar(containerColor = Palette.Card, tonalElevation = 0.dp) {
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
