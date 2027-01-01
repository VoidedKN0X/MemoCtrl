package com.vknxworks.memoctrl.ui.nav
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.only
import com.vknxworks.memoctrl.ui.theme.islandSource

import com.vknxworks.memoctrl.ui.theme.pulseBackground
import com.vknxworks.memoctrl.ui.theme.PulseStatusBar
import com.vknxworks.memoctrl.ui.theme.pulseGlow
import com.vknxworks.memoctrl.ui.theme.LocalCtrlColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.vknxworks.memoctrl.PendingAction
import com.vknxworks.memoctrl.container
import com.vknxworks.memoctrl.ui.auth.SignInScreen
import com.vknxworks.memoctrl.ui.components.LoadingView
import com.vknxworks.memoctrl.ui.components.LocalBottomClearance
import com.vknxworks.memoctrl.ui.editor.EditorScreen
import com.vknxworks.memoctrl.ui.explore.ExploreScreen
import com.vknxworks.memoctrl.ui.memos.LoginLostDialog
import com.vknxworks.memoctrl.ui.memos.MemoDetailScreen
import com.vknxworks.memoctrl.ui.memos.MemosScreen
import com.vknxworks.memoctrl.ui.memos.SharedMemoScreen
import com.vknxworks.memoctrl.ui.memos.TagMemosScreen
import com.vknxworks.memoctrl.ui.components.InfoDialog
import com.vknxworks.memoctrl.ui.more.CalendarScreen
import com.vknxworks.memoctrl.ui.more.PlacesScreen
import com.vknxworks.memoctrl.ui.more.ViewMemosScreen
import com.vknxworks.memoctrl.ui.more.ViewsScreen
import com.vknxworks.memoctrl.ui.search.SearchScreen
import com.vknxworks.memoctrl.ui.settings.AccountsScreen
import com.vknxworks.memoctrl.ui.settings.ArchivedScreen
import com.vknxworks.memoctrl.ui.settings.AttachmentsScreen
import com.vknxworks.memoctrl.ui.settings.SettingsScreen
import com.vknxworks.memoctrl.ui.settings.YouScreen
import com.vknxworks.memoctrl.ui.tags.TagsScreen
import com.vknxworks.memoctrl.ui.theme.CtrlColors
import androidx.compose.ui.res.stringResource
import com.vknxworks.memoctrl.R
import com.vknxworks.memoctrl.data.auth.SessionManager.SignedOut

@Composable
fun AppRoot() {
    val c = LocalContext.current.container
    val ready by c.sessions.ready.collectAsStateWithLifecycle()
    val active by c.sessions.active.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize().pulseBackground(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground) {
        val generation by c.db.generation.collectAsStateWithLifecycle()
        val problem by c.db.problem.collectAsStateWithLifecycle()
        // How often the pages started over, also counted on when Android starts the app again.
        var startedOver by rememberSaveable { mutableIntStateOf(0) }
        var renewed by remember { mutableIntStateOf(c.sessions.renewed) }
        active?.let { if (it.renewed != renewed) { renewed = it.renewed; startedOver++ } }
        when {
            c.sessions.unreadable.collectAsStateWithLifecycle().value -> AccountsUnreadableScreen()
            !ready -> LoadingView()
            active == null -> {
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(1_500)
                    c.cleanOldText()
                }
                SignInScreen(onDone = {}, onCancel = null)
            }
            // Signing in again makes a new session for the same account: the pages start over with it. A login found lost when
            // Android starts the app again doesn't: a page behind Android's file window still writes its file.
            else -> key(active!!.account.key, startedOver, generation) {
                // A first sync for this account; later ones happen whenever the app comes back.
                LaunchedEffect(Unit) { c.syncInBackground() }
                MainScaffold()
            }
        }
        // Over the pages and not in their place: what is being written stays while this is read.
        problem?.let { MemosUnreadableScreen(it) }
        val signedOut by c.signedOut.collectAsStateWithLifecycle()
        val done = { c.signedOut.value = SignedOut.DONE }
        when (signedOut) {
            SignedOut.TOKEN_KEPT -> InfoDialog(stringResource(R.string.signed_out_token_kept_title), stringResource(R.string.signed_out_token_kept), done)
            SignedOut.SOMETHING_LEFT -> InfoDialog(stringResource(R.string.signed_out_left_title), stringResource(R.string.signed_out_left), done)
            SignedOut.NOT_SAVED -> InfoDialog(stringResource(R.string.not_signed_out_title), stringResource(R.string.not_signed_out), done)
            SignedOut.DONE -> Unit
        }
    }
}

private data class TopDest(val route: Any, val item: TabItem)

private val topDestinations = listOf(
    TopDest(MemosRoute, TabItem(R.string.tab_memos, Icons.Outlined.GridView, Icons.Outlined.GridView)),
    TopDest(TagsRoute, TabItem(R.string.tab_tags, Icons.Outlined.Tag, Icons.Outlined.Tag)),
    TopDest(ExploreRoute, TabItem(R.string.tab_explore, Icons.Outlined.Public, Icons.Outlined.Public)),
    TopDest(SearchRoute, TabItem(R.string.tab_search, Icons.Outlined.Search, Icons.Outlined.Search)),
)

@Composable
private fun MainScaffold() {
    val c = LocalContext.current.container
    val navController = rememberNavController()
    val navigator = remember(navController) { Navigator(navController) }
    val backStack by navController.currentBackStackEntryAsState()
    val dest = backStack?.destination
    // Explore needs a server: a local-only account doesn't get the tab.
    val local = c.sessions.active.collectAsStateWithLifecycle().value?.account?.isLocal == true
    val tabs = remember(local) { if (local) topDestinations.filterNot { it.route == ExploreRoute } else topDestinations }
    val selectedIndex = tabs.indexOfFirst { top -> dest?.hierarchy?.any { it.hasRoute(top.route::class) } == true }

    fun selectTab(i: Int) {
        // The tab you're already on: back to the top of its page.
        if (i == selectedIndex) {
            TabReselect.fire(tabs[i].route)
            return
        }
        navController.navigate(tabs[i].route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // Shares from other apps and launcher shortcuts.
    val pending by c.inbox.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pending, backStack != null) {
        val action = pending ?: return@LaunchedEffect
        if (backStack == null) return@LaunchedEffect
        if (c.inbox.take(action)) navigator.openEditor(share = action is PendingAction.Share)
    }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        val lost = c.sessions.active.collectAsStateWithLifecycle().value?.loginLost == true
        if (lost && !c.loginLostSaid.collectAsStateWithLifecycle().value) LoginLostDialog { c.loginLostSaid.value = true }
        // One navigation host for both layouts: turning the phone keeps the page you were on, with what you typed.
        val host = remember(navController) { androidx.compose.runtime.movableContentOf { AppNavHost(navController) } }
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pulseGlow(LocalCtrlColors.current.isDark).windowInsetsPadding(sideInsets())) {
            if (maxWidth >= 600.dp) {
                // Tablets and unfolded foldables: a side rail.
                Row(Modifier.fillMaxSize()) {
                    NavigationRail(
                        containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.fillMaxHeight().statusBarsPadding(),
                    ) {
                        Spacer(Modifier.weight(1f))
                        tabs.forEachIndexed { i, top ->
                            val selected = i == selectedIndex
                            NavigationRailItem(
                                selected = selected,
                                onClick = { selectTab(i) },
                                icon = { Icon(if (selected) top.item.selectedIcon else top.item.icon, contentDescription = stringResource(top.item.label)) },
                                label = { Text(stringResource(top.item.label)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CtrlColors.OnAccent,
                                    selectedTextColor = CtrlColors.AccentText,
                                    indicatorColor = CtrlColors.Accent,
                                    unselectedIconColor = CtrlColors.Muted,
                                    unselectedTextColor = CtrlColors.Muted,
                                ),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    Box(Modifier.weight(1f).fillMaxHeight().navigationBarsPadding()) { host() }
                }
            } else {
                PhoneLayout(host, tabs, showTabs = selectedIndex >= 0, selectedIndex = selectedIndex, onSelect = ::selectTab)
            }
            PulseStatusBar(LocalCtrlColors.current.isDark)
        }
    }
}

/**
 * Phones: content runs edge to edge and scrolls under the floating Ctrl tab bar.
 * The bar shows on the main tabs; pushed screens get the full height.
 */
@Composable
private fun PhoneLayout(
    host: @Composable () -> Unit,
    tabs: List<TopDest>,
    showTabs: Boolean,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    val density = LocalDensity.current
    var overlayHeight by remember { mutableStateOf(0.dp) }

    CompositionLocalProvider(
        LocalBottomClearance provides if (showTabs) overlayHeight else 0.dp,
    ) {
        Box(Modifier.fillMaxSize()) {
            // Pushed screens stop above the navigation bar; the tabs scroll under the floating bar.
            Box(Modifier.fillMaxSize().then(if (showTabs) Modifier else Modifier.navigationBarsPadding())) {
                host()
            }
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .onSizeChanged { overlayHeight = with(density) { it.height.toDp() } }
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(
                    visible = showTabs,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                ) {
                    CtrlBottomBar(items = tabs.map { it.item }, selectedIndex = selectedIndex, onSelect = onSelect)
                }
            }
        }
    }
}

@Composable
private fun AppNavHost(navController: NavHostController) {
    NavHost(navController, startDestination = MemosRoute, modifier = Modifier.islandSource()) {
        composable<MemosRoute> { MemosScreen() }
        composable<TagsRoute> { TagsScreen() }
        composable<ExploreRoute> { ExploreScreen() }
        composable<SearchRoute> { SearchScreen() }

        composable<MemoRoute> { MemoDetailScreen(it.toRoute<MemoRoute>().id) }
        composable<SharedMemoRoute> { SharedMemoScreen(it.toRoute<SharedMemoRoute>().remoteId) }
        composable<TagRoute> { TagMemosScreen(it.toRoute<TagRoute>().tag) }
        composable<EditorRoute> {
            val r = it.toRoute<EditorRoute>()
            EditorScreen(memoId = r.id, fromShare = r.share, initialText = r.text)
        }

        composable<CalendarRoute> { CalendarScreen() }
        composable<PlacesRoute> { PlacesScreen() }
        composable<ViewsRoute> { ViewsScreen() }
        composable<ViewMemosRoute> {
            val r = it.toRoute<ViewMemosRoute>()
            ViewMemosScreen(r.title, r.filter)
        }
        composable<YouRoute> { YouScreen() }
        composable<ArchivedRoute> { ArchivedScreen() }
        composable<AttachmentsRoute> { AttachmentsScreen() }
        composable<SettingsRoute> { SettingsScreen() }
        composable<AccountsRoute> { AccountsScreen() }
        composable<AddAccountRoute> {
            val navigator = LocalNavigator.current
            SignInScreen(onDone = { navController.popBackStack(MemosRoute, false) }, onCancel = navigator::back)
        }
    }
}

/**
 * Sideways, the navigation buttons and the camera cutout sit at the left or right edge: the screens keep clear of
 * them (the background still runs edge to edge).
 */
@Composable
private fun sideInsets(): androidx.compose.foundation.layout.WindowInsets =
    androidx.compose.foundation.layout.WindowInsets.navigationBars.union(androidx.compose.foundation.layout.WindowInsets.displayCutout)
        .only(androidx.compose.foundation.layout.WindowInsetsSides.Horizontal)
