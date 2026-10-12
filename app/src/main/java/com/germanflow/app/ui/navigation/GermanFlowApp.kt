package com.germanflow.app.ui.navigation

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.germanflow.app.GermanFlowApplication
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.ui.components.pearlAtmosphere
import com.germanflow.app.ui.concepts.ConceptsScreen
import com.germanflow.app.ui.glass.LocalAppBackdrop
import com.germanflow.app.ui.glass.LocalBackgroundBackdrop
import com.germanflow.app.ui.glass.LocalLiquidGlassEnabled
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.glass.backdrop.backdrops.LayerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.layerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import com.germanflow.app.ui.glass.isGlassSupported
import com.germanflow.app.ui.glass.rememberIosOverscrollFactory
import com.germanflow.app.ui.legal.LegalScreen
import com.germanflow.app.ui.screens.AccountScreen
import com.germanflow.app.ui.screens.ExamScreen
import com.germanflow.app.ui.screens.ExamSessionScreen
import com.germanflow.app.ui.screens.HomeScreen
import com.germanflow.app.ui.screens.LearnScreen
import com.germanflow.app.ui.screens.ProfileScreen
import com.germanflow.app.ui.screens.SectionScreen
import com.germanflow.app.ui.screens.VocabScreen

/**
 * P2 root: records the app page into a LayerBackdrop (what glass samples),
 * installs iOS overscroll, and hosts the 5-tab glass shell (P6: real
 * screens + pushed detail routes).
 */
@Composable
fun GermanFlowApp() {
    val navController = rememberNavController()
    val appBackdrop = rememberLayerBackdrop()
    // Second layer, background ONLY (atmosphere, no cards): the surface card
    // blur samples. See [LocalBackgroundBackdrop] for why cards must not
    // sample appBackdrop itself.
    val backgroundBackdrop = rememberLayerBackdrop()

    val context = LocalContext.current
    val container = remember(context) {
        (context.applicationContext as GermanFlowApplication).container
    }

    CompositionLocalProvider(
        LocalOverscrollFactory provides rememberIosOverscrollFactory(),
        LocalLiquidGlassEnabled provides true,
        LocalAppBackdrop provides appBackdrop,
        LocalBackgroundBackdrop provides backgroundBackdrop,
        LocalAppContainer provides container
    ) {
        ShellContent(navController, appBackdrop, backgroundBackdrop)
    }
}

@Composable
private fun ShellContent(
    navController: NavHostController,
    appBackdrop: LayerBackdrop,
    backgroundBackdrop: LayerBackdrop
) {
    val startDestination = Routes.HOME

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    // Selected tab is DERIVED from the route actually on top of the back
    // stack — never maintained by hand. Navigation does not only happen
    // through this bar: Home's "Start reviews" pushes VOCAB (popUpTo /
    // saveState / restoreState), and the old manual `currentTab` copy
    // silently desynced — the bar kept highlighting Home while the user was
    // already on Vocab, and the same could happen on any path written
    // later. [Routes.tabFor] resolves every base route to exactly one tab
    // and everything else (pushed detail routes, no route) to null, so the
    // indicator is correct for ALL navigation paths by construction.
    val currentTab = Routes.tabFor(currentRoute)
    val showTabBar = currentRoute in Routes.baseRoutes

    // BitChord only records the page into the backdrop when glass is actually
    // going to sample it — recording the whole page into a layer for no reader
    // is exactly the cost "reduce dynamic blur" exists to remove.
    val reduceBlur = LocalReduceDynamicBlur.current
    val glass = LocalLiquidGlassEnabled.current && isGlassSupported() && !reduceBlur

    Box(
        modifier = Modifier
            .fillMaxSize()
            // Atmospheric canvas under the whole shell — also fills the
            // status/nav-bar inset strips the NavHost's safeDrawing padding
            // leaves bare, so the atmosphere runs edge to edge.
            .pearlAtmosphere()
    ) {
        // BACKGROUND-ONLY layer — what card blur samples (IOSCard).
        //
        // It is its own sibling Box containing nothing but the atmosphere, so
        // no card is ever inside it. A card therefore samples a layer that
        // structurally cannot contain the card, which is what keeps the old
        // crash away: sampling appBackdrop (the layer the card IS recorded
        // into) from the card made the layer draw itself, and libhwui's
        // prepareTreeImpl recursed forever until the RenderThread died of a
        // stack overflow (the SIGSEGV that was killing the app a couple of
        // seconds after every launch).
        //
        // Drawn FIRST among the shell's children so the layer is already
        // recorded when the content layer's cards blit it in the same frame.
        // On screen it paints the same atmosphere as the outer Box beneath it
        // — identical pixels, so the extra layer is invisible except to cards.
        //
        // Only recorded when glass will actually sample it: a layer nobody
        // reads is exactly the cost "reduce dynamic blur" exists to remove.
        if (glass) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // layerBackdrop BEFORE pearlAtmosphere in the chain (i.e.
                    // an outer node) so the atmosphere is drawn inside the
                    // record block and lands in the layer.
                    .layerBackdrop(backgroundBackdrop)
                    .pearlAtmosphere()
            )
        }

        // Only the *page* is recorded into the layer the glass samples.
        // The glass tab bar below lives OUTSIDE this Box, so it draws the
        // recorded layer as a sibling. Placing the bar inside this Box —
        // i.e. recording the bar into the very layer its own glass draws —
        // makes the layer draw itself: libhwui's prepareTreeImpl then
        // recurses forever and the RenderThread dies of a stack overflow
        // (the SIGSEGV that was killing the app a couple of seconds after
        // every launch).
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (glass) Modifier.layerBackdrop(appBackdrop) else Modifier)
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier
                    .fillMaxSize()
                    // Android 15 enforces edge-to-edge: without this the
                    // big titles slide under the camera notch and bottom
                    // action bars sit beneath the system nav buttons.
                    // One padding at the shell lifts every page — the
                    // floating tab bar below handles its own insets.
                    .windowInsetsPadding(WindowInsets.safeDrawing)
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenSection = { chapterId, sectionId ->
                            navController.navigate(Routes.section(chapterId, sectionId))
                        },
                        onStartReviews = {
                            NavSignals.startReview = true
                            navController.navigate(Routes.VOCAB) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenConcepts = {
                            // Home's concept card is this parameter's ONLY
                            // caller, so it pushes the dedicated CONCEPTS
                            // detail route instead of tab-hopping to Profile —
                            // a plain push like SECTION (pushed detail: tab bar
                            // hides via [Routes.tabFor] == null, back returns
                            // to Home). No popUpTo/saveState dance because that
                            // exists to preserve state across TAB switches.
                            navController.navigate(Routes.CONCEPTS)
                        }
                    )
                }
                composable(Routes.LEARN) {
                    LearnScreen(
                        onOpenSection = { chapterId, sectionId ->
                            navController.navigate(Routes.section(chapterId, sectionId))
                        }
                    )
                }
                composable(Routes.VOCAB) { VocabScreen() }
                composable(Routes.EXAM) {
                    ExamScreen(
                        onOpenExam = { chapterId ->
                            navController.navigate(Routes.examSession(chapterId))
                        }
                    )
                }
                composable(Routes.PROFILE) {
                    // onOpenConcepts must be wired here: with its default
                    // no-op the concepts row renders but does nothing, which
                    // is worse than no row at all. Plain push, same as Home's
                    // card — pushed detail, tab bar hides, back returns.
                    // onOpenAccount for the same reason: the account row is
                    // now the ONLY route to identity, export and deletion.
                    ProfileScreen(
                        onOpenConcepts = { navController.navigate(Routes.CONCEPTS) },
                        onOpenAccount = { navController.navigate(Routes.ACCOUNT) }
                    )
                }

                composable(
                    route = Routes.SECTION,
                    arguments = listOf(
                        navArgument(Routes.ARG_CHAPTER) { type = NavType.StringType },
                        navArgument(Routes.ARG_SECTION) { type = NavType.StringType }
                    )
                ) { entry ->
                    val chapterId = entry.arguments?.getString(Routes.ARG_CHAPTER).orEmpty()
                    val sectionId = entry.arguments?.getString(Routes.ARG_SECTION).orEmpty()
                    SectionScreen(
                        chapterId = chapterId,
                        sectionId = sectionId,
                        onBack = { navController.popBackStack() },
                        onFinished = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Routes.EXAM_SESSION,
                    arguments = listOf(
                        navArgument(Routes.ARG_CHAPTER) { type = NavType.StringType }
                    )
                ) { entry ->
                    val chapterId = entry.arguments?.getString(Routes.ARG_CHAPTER).orEmpty()
                    ExamSessionScreen(
                        chapterId = chapterId,
                        onBack = { navController.popBackStack() }
                    )
                }

                // Pushed detail route, same shape as SECTION/EXAM_SESSION
                // (no arguments, no custom transitions): the tab bar hides
                // because [Routes.tabFor] returns null for it.
                composable(Routes.CONCEPTS) {
                    ConceptsScreen(onBack = { navController.popBackStack() })
                }

                // Privacy policy — same plain-push shape as CONCEPTS. This is
                // the destination Profile's About/privacy rows link to; the
                // first-run consent prompt reads the same screen before the
                // shell exists (see MainActivity / ui/legal/ConsentScreen).
                composable(Routes.PRIVACY) {
                    LegalScreen(onBack = { navController.popBackStack() })
                }

                // My Account — same plain-push shape as CONCEPTS/PRIVACY (no
                // arguments, no custom transitions): the tab bar hides because
                // [Routes.tabFor] returns null for it. It owns everything that
                // governs the identity itself — sign-in, sign-out, profile
                // photo, data export and account deletion — which used to sit
                // inline on Profile and made a settings screen read like a
                // warning.
                composable(Routes.ACCOUNT) {
                    AccountScreen(onBack = { navController.popBackStack() })
                }
            }
        }

        if (showTabBar) {
            // Floating glass capsule: circular icon buttons, selected tab
            // expands into an icon+label capsule (GlassTabBar.kt).
            GlassTabBar(
                selectedTab = currentTab,
                onTabSelected = { t ->
                    // Nothing to record here: the selected tab is derived
                    // from whatever route this navigate() lands on.
                    navController.navigate(tabRoute(t)) {
                        popUpTo(Routes.HOME) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                glass = glass,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

private fun tabRoute(tab: Tab): String = when (tab) {
    Tab.HOME -> Routes.HOME
    Tab.LEARN -> Routes.LEARN
    Tab.VOCAB -> Routes.VOCAB
    Tab.EXAM -> Routes.EXAM
    Tab.PROFILE -> Routes.PROFILE
}
