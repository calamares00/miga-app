package org.calamares.miga.ui.navigation

import org.calamares.miga.android.BuildConfig
import org.calamares.miga.bestEffort
import org.calamares.miga.ui.favorites.LinkImportHost
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import org.calamares.miga.data.update.ChangelogAnnouncement
import org.calamares.miga.data.update.WhatsNew
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import android.widget.Toast
import org.calamares.miga.data.follow.FollowCheck
import org.calamares.miga.data.follow.FollowResult
import org.calamares.miga.data.follow.SocialFeeds
import org.calamares.miga.data.ai.AiJobs
import org.calamares.miga.L10n
import org.calamares.miga.R
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.ui.Alignment
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Surface
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Text
import org.calamares.miga.data.follow.SocialLink
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import org.calamares.miga.MigaApp
import org.calamares.miga.data.repository.RecipeRepository
import org.calamares.miga.ui.books.RecipeBooksScreen
import org.calamares.miga.ui.components.FileExportHost
import org.calamares.miga.data.share.BookFileIntents
import kotlinx.coroutines.flow.filterNotNull
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.calamares.miga.data.share.AppShortcuts
import org.calamares.miga.data.share.RecipeLinkIntents
import org.calamares.miga.data.share.ShoppingIntents

private fun repositoryOf(context: android.content.Context): RecipeRepository =
    (context.applicationContext as MigaApp).repository

private data class BottomTab(val route: String, val label: String, val icon: ImageVector)

private val BOTTOM_TABS = listOf(
    BottomTab(Destinations.BOOKS_ROUTE, L10n.str(R.string.books), Icons.AutoMirrored.Outlined.MenuBook),
    BottomTab(Destinations.FAVORITES_ROUTE, L10n.str(R.string.favourites_2), Icons.Filled.Favorite),
    BottomTab(Destinations.SHOPPING_LIST_ROUTE, L10n.str(R.string.shopping), Icons.Filled.ShoppingCart),
    BottomTab(Destinations.SEARCH_ROUTE, L10n.str(R.string.search), Icons.Filled.Search),
    BottomTab(Destinations.SETTINGS_ROUTE, L10n.str(R.string.settings), Icons.Filled.Settings)
)

private val TAB_ROUTES = BOTTOM_TABS.map { it.route }.toSet()

/** Widest the bottom bar's row of tabs grows on a tablet. */
private val NAVIGATION_BAR_MAX_WIDTH = 640.dp

/** Height of the Material 3 navigation bar, without the system navigation bar under it. */
private val BOTTOM_BAR_HEIGHT = 80.dp

/** Room for the floating "Add" buttons of the screens, which the import progress stays above. */
private val LINK_IMPORT_ABOVE_BUTTONS = 72.dp

// Transitions follow Material's motion patterns: "shared axis" when opening or closing a screen
// (a short slide plus a fade) and "fade through" between tabs. The outgoing screen fades out
// quickly, so it is never seen half-transparent behind the new one (the default was a 700 ms
// cross-fade that showed both screens, and any change in the old one, for most of a second).
private const val PUSH_MILLIS = 300
private const val FADE_OUT_MILLIS = 90
private const val FADE_IN_MILLIS = 210
private const val BAR_ANIMATION_MILLIS = 200

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.route in TAB_ROUTES && targetState.destination.route in TAB_ROUTES

private fun pushEnter(forward: Boolean): EnterTransition =
    slideInHorizontally(tween(PUSH_MILLIS, easing = FastOutSlowInEasing)) { width -> if (forward) width / 10 else -width / 10 } +
        fadeIn(tween(FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS, easing = LinearOutSlowInEasing))

private fun pushExit(forward: Boolean): ExitTransition =
    slideOutHorizontally(tween(PUSH_MILLIS, easing = FastOutSlowInEasing)) { width -> if (forward) -width / 10 else width / 10 } +
        fadeOut(tween(FADE_OUT_MILLIS, easing = FastOutLinearInEasing))

private fun tabEnter(): EnterTransition =
    fadeIn(tween(FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS, easing = LinearOutSlowInEasing)) +
        scaleIn(tween(FADE_IN_MILLIS, delayMillis = FADE_OUT_MILLIS, easing = LinearOutSlowInEasing), initialScale = 0.96f)

private fun tabExit(): ExitTransition = fadeOut(tween(FADE_OUT_MILLIS, easing = FastOutLinearInEasing))

/** A destination; see [ScreenFrame]. */
internal fun NavGraphBuilder.screen(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit
) {
    composable(route, arguments) { entry -> ScreenFrame(isTab = route in TAB_ROUTES) { content(entry) } }
}

/**
 * Frame of every screen. The app draws edge to edge and the window is never panned for the
 * keyboard (adjustResize in the manifest), so every screen is lifted above it here, once. Tabs
 * also leave room for the bottom bar drawn over them, which already covers part of the keyboard's
 * height. That room is fixed, not taken from the bar, so a tab keeps its size while it animates
 * out even though the bar is already hiding.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScreenFrame(isTab: Boolean, content: @Composable () -> Unit) {
    val frame = if (isTab) {
        val barSpace = PaddingValues(bottom = BOTTOM_BAR_HEIGHT + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        Modifier.padding(barSpace).consumeWindowInsets(barSpace)
    } else {
        Modifier
    }
    Box(modifier = Modifier.fillMaxSize().then(frame).imePadding()) { content() }
}

@Composable
fun MigaNavHost(initialRoute: String? = null) {
    val navController = rememberNavController()
    // Destination chosen on the welcome screen (packs, restore a backup...), opened on top of the
    // main screen.
    LaunchedEffect(initialRoute) {
        if (initialRoute != null) bestEffort { navController.navigate(initialRoute) }
    }
    val context = LocalContext.current
    val repository = repositoryOf(context)
    val settingsRepository = (context.applicationContext as MigaApp).settingsRepository
    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route

    // What's new after an update, over whichever screen Miga opens on (see WhatsNew).
    LaunchedEffect(Unit) { WhatsNew.load(settingsRepository, BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME) }
    val whatsNew by WhatsNew.pending.collectAsStateWithLifecycle()
    val whatsNewScope = rememberCoroutineScope()

    /**
     * Text shared to Miga or the widget button: go to the shopping tab, which consumes the event.
     */
    val shoppingEvent by ShoppingIntents.event.collectAsStateWithLifecycle()
    LaunchedEffect(shoppingEvent) {
        if (shoppingEvent != null) {
            navController.navigate(Destinations.SHOPPING_LIST_ROUTE) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    /** A recipe link shared to Miga (Instagram, the browser): import it in the book the user picks. */
    val sharedLink by RecipeLinkIntents.event.collectAsStateWithLifecycle()
    val linkScope = rememberCoroutineScope()
    val social = sharedLink?.let { SocialFeeds.parse(it.url) }
    // A channel or profile: follow it in Favourites.
    // A channel that does not look like cooking: asked before following it.
    var notCooking by remember { mutableStateOf<Pair<SocialLink, String>?>(null) }
    fun followShared(link: SocialLink, accepted: Set<FollowCheck>) = linkScope.launch {
        when (val result = repository.follows.follow(link, accepted)) {
            is FollowResult.Followed -> navController.navigate(Destinations.source(result.sourceId))
            is FollowResult.AlreadyFollowing -> navController.navigate(Destinations.source(result.sourceId))
            is FollowResult.SameSite -> navController.navigate(Destinations.source(result.sourceId))
            is FollowResult.NotAboutCooking -> notCooking = link to L10n.str(R.string.follow_not_cooking, result.name)
            is FollowResult.Error -> Toast.makeText(context, result.reason, Toast.LENGTH_LONG).show()
        }
    }
    notCooking?.let { (link, question) ->
        AlertDialog(
            onDismissRequest = { notCooking = null },
            text = { Text(question) },
            confirmButton = { TextButton(onClick = { notCooking = null; followShared(link, setOf(FollowCheck.COOKING)) }) { Text(L10n.str(R.string.follow_anyway)) } },
            dismissButton = { TextButton(onClick = { notCooking = null }) { Text(L10n.str(R.string.cancel)) } }
        )
    }
    if (sharedLink != null && social != null && social.isSource) {
        FollowSharedDialog(
            link = social,
            onFollow = {
                RecipeLinkIntents.consume()
                followShared(social, emptySet())
            },
            onDismiss = { RecipeLinkIntents.consume() }
        )
    } else sharedLink?.let { link ->
        val books by remember { repository.books.observeRecipeBooks() }.collectAsStateWithLifecycle(initialValue = emptyList())
        SharedRecipeLinkDialog(
            link = link,
            books = books.filter { it.acceptsRecipes },
            // A video or reel can also be kept in Favourites to cook it later.
            onSave = if (social != null) ({
                RecipeLinkIntents.consume()
                linkScope.launch {
                    val post = repository.follows.postFromLink(social)
                    if (post != null) repository.follows.save(post)
                    Toast.makeText(context, L10n.str(if (post != null) R.string.favorites_post_saved else R.string.follow_not_readable), Toast.LENGTH_SHORT).show()
                }
            }) else null,
            onImport = { bookId ->
                RecipeLinkIntents.consume()
                navController.navigate(Destinations.BOOKS_ROUTE) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
                navController.navigate(Destinations.editor(bookId = bookId, sourceRecipeUrl = link.url)) { launchSingleTop = true }
            },
            onShoppingList = {
                RecipeLinkIntents.consume()
                ShoppingIntents.shareText(link.text)
            },
            onDismiss = { RecipeLinkIntents.consume() }
        )
    }

    /**
     * "New recipe" app shortcut: the editor opens in the user's first book (pinned ones first), or
     * the books tab when there is none to write in yet.
     */
    val newRecipeRequested by AppShortcuts.newRecipe.collectAsStateWithLifecycle()
    LaunchedEffect(newRecipeRequested) {
        if (newRecipeRequested) {
            AppShortcuts.consume()
            val book = repository.books.getAllRecipeBooksOnce().filter { it.acceptsRecipes }.let { own ->
                own.firstOrNull { it.isPinned } ?: own.firstOrNull()
            }
            navController.navigate(Destinations.BOOKS_ROUTE) {
                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                launchSingleTop = true
            }
            if (book != null) navController.navigate(Destinations.editor(bookId = book.id)) { launchSingleTop = true }
        }
    }

    /** A Miga file opened from another app: the books tab asks whether to import it. */
    // Only while this Miga is on screen (see RecipeBooksScreen: a second Miga may be in the background).
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            BookFileIntents.event.filterNotNull().collect {
                navController.navigate(Destinations.BOOKS_ROUTE) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    /** A notification of finished AI work (a recipe improved with AI): open where its result is. */
    val openRoute by AiJobs.openRoute.collectAsStateWithLifecycle()
    LaunchedEffect(openRoute) {
        openRoute?.let { route ->
            AiJobs.consumeOpenRoute()
            navController.navigate(route) { launchSingleTop = true }
        }
    }

    // The bar is drawn over the screens instead of shrinking them: the tabs leave room for it
    // themselves (see ScreenFrame), so a screen never changes size while it animates out. Before,
    // the bar vanished as soon as a non-tab screen opened and the outgoing tab grew and jumped
    // under the transition.
    val showBottomBar = currentRoute == null || currentRoute in TAB_ROUTES
    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = Destinations.BOOKS_ROUTE,
            modifier = Modifier.fillMaxSize(),
            enterTransition = { if (isTabSwitch()) tabEnter() else pushEnter(forward = true) },
            exitTransition = { if (isTabSwitch()) tabExit() else pushExit(forward = true) },
            popEnterTransition = { if (isTabSwitch()) tabEnter() else pushEnter(forward = false) },
            popExitTransition = { if (isTabSwitch()) tabExit() else pushExit(forward = false) }
        ) {
            screens(navController, repository, settingsRepository, context)
        }
        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(tween(BAR_ANIMATION_MILLIS)) { it },
            exit = slideOutVertically(tween(BAR_ANIMATION_MILLIS)) { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            // The bar's colour spans the screen; on a tablet its items stay together in the middle
            // instead of spreading across the full width.
            Surface(color = NavigationBarDefaults.containerColor, tonalElevation = NavigationBarDefaults.Elevation) {
                NavigationBar(
                    modifier = Modifier.fillMaxWidth().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = NAVIGATION_BAR_MAX_WIDTH),
                    tonalElevation = 0.dp
                ) {
                    BOTTOM_TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
        FileExportHost()
        // A recipe imported from Favourites: its progress over the screen, above the bar and the
        // screens' add buttons; the editor opens only with something found.
        LinkImportHost(
            bottomPadding = (if (showBottomBar) BOTTOM_BAR_HEIGHT else 0.dp) + LINK_IMPORT_ABOVE_BUTTONS +
                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            onFound = { bookId, url, importId ->
                navController.navigate(Destinations.editor(bookId = bookId, sourceRecipeUrl = url, importId = importId))
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
    // Only while Miga is really in front: right after an update from the "Update" button, Google
    // Play's screen can still be over it, and a tap meant for that screen must not close the notes.
    val resumed = LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle().value.isAtLeast(Lifecycle.State.RESUMED)
    whatsNew?.takeIf { resumed }?.let { announcement ->
        WhatsNewDialog(announcement) { whatsNewScope.launch { WhatsNew.dismiss(settingsRepository) } }
    }
}

/**
 * The release notes of the versions installed since the last one seen. They count as seen only
 * with the button: a tap outside or Back (easy by mistake right after an update) does not lose them.
 */
@Composable
private fun WhatsNewDialog(announcement: ChangelogAnnouncement, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text(L10n.str(R.string.whats_new_version_x, announcement.versionName)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 400.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                announcement.entries.forEach { entry ->
                    Text(
                        "• $entry",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(L10n.str(R.string.got)) }
        }
    )
}
