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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.germanflow.app.ui.glass.LocalAppBackdrop
import com.germanflow.app.ui.glass.LocalLiquidGlassEnabled
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.glass.backdrop.backdrops.LayerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.layerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import com.germanflow.app.ui.glass.isGlassSupported
import com.germanflow.app.ui.glass.rememberIosOverscrollFactory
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

    val context = LocalContext.current
    val container = remember(context) {
        (context.applicationContext as GermanFlowApplication).container
    }

    CompositionLocalProvider(
        LocalOverscrollFactory provides rememberIosOverscrollFactory(),
        LocalLiquidGlassEnabled provides true,
        LocalAppBackdrop provides appBackdrop,
        LocalAppContainer provides container
    ) {
        ShellContent(navController, appBackdrop)
    }
}

@Composable
private fun ShellContent(navController: NavHostController, appBackdrop: LayerBackdrop) {
    val startDestination = Routes.HOME
    var currentTab by remember { mutableStateOf(Tab.HOME) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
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
                composable(Routes.PROFILE) { ProfileScreen() }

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
            }
        }

        if (showTabBar) {
            // Floating glass capsule: circular icon buttons, selected tab
            // expands into an icon+label capsule (GlassTabBar.kt).
            GlassTabBar(
                selectedTab = currentTab,
                onTabSelected = { t ->
                    currentTab = t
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
