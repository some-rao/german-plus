@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.germanflow.app.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.germanflow.app.GermanFlowApplication
import com.germanflow.app.di.LocalAppContainer
import com.germanflow.app.ui.glass.LocalAppBackdrop
import com.germanflow.app.ui.glass.LocalLiquidGlassEnabled
import com.germanflow.app.ui.glass.LocalReduceDynamicBlur
import com.germanflow.app.ui.glass.backdrop.backdrops.LayerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.layerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import com.germanflow.app.ui.glass.f.FloatingTabBar
import com.germanflow.app.ui.glass.f.FloatingTabBarDefaults
import com.germanflow.app.ui.glass.glassContentColor
import com.germanflow.app.ui.glass.glassIndicatorColor
import com.germanflow.app.ui.glass.isGlassSupported
import com.germanflow.app.ui.glass.liquidGlass
import com.germanflow.app.ui.glass.rememberIosOverscrollFactory
import com.germanflow.app.ui.screens.ExamScreen
import com.germanflow.app.ui.screens.ExamSessionScreen
import com.germanflow.app.ui.screens.HomeScreen
import com.germanflow.app.ui.screens.LearnScreen
import com.germanflow.app.ui.screens.ProfileScreen
import com.germanflow.app.ui.screens.SectionScreen
import com.germanflow.app.ui.screens.VocabScreen
import com.germanflow.app.ui.theme.IOS
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.text.font.FontWeight

private val Tab.icon: ImageVector
    get() = when (this) {
        Tab.HOME -> Icons.Rounded.Home
        Tab.LEARN -> Icons.Rounded.MenuBook
        Tab.VOCAB -> Icons.Rounded.Style
        Tab.EXAM -> Icons.Rounded.Quiz
        Tab.PROFILE -> Icons.Rounded.Person
    }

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

    SharedTransitionLayout {
        Box(modifier = Modifier.fillMaxSize()) {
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
                        // floating tab bar above handles its own insets.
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
                // BitChord GlassNavBar pattern: liquid-glass surfaces, transparent
                // bar background, zero elevation (the glass draws its own), 16dp
                // side gutters so the bar floats instead of spanning the phone,
                // and per-tab padding without the library's 20dp horizontal (the
                // cause of the label overflow) — tabs divide the pill by weight.
                val pillShape = remember { RoundedCornerShape(percent = 50) }
                val glassSurface: @Composable () -> Modifier = {
                    if (glass) Modifier.liquidGlass(shape = pillShape) else Modifier
                }
                val selectedTint = if (glass) glassContentColor() else IOS.colors.textPrimary
                val unselectedTint = selectedTint.copy(alpha = 0.65f)

                FloatingTabBar(
                    isInline = false,
                    selectedTabKey = currentTab.key,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = BAR_GUTTER)
                        .padding(bottom = 2.dp),
                    tabBarContentModifier = glassSurface,
                    colors = if (glass) {
                        FloatingTabBarDefaults.colors(
                            backgroundColor = Color.Transparent,
                            accessoryBackgroundColor = Color.Transparent,
                            indicatorColor = glassIndicatorColor().copy(alpha = 0.5f)
                        )
                    } else {
                        FloatingTabBarDefaults.colors(
                            backgroundColor = IOS.colors.cardElevated,
                            accessoryBackgroundColor = IOS.colors.cardElevated,
                            indicatorColor = IOS.colors.fillTertiary
                        )
                    },
                    elevations = FloatingTabBarDefaults.elevations(
                        inlineElevation = if (glass) 0.dp else 6.dp,
                        expandedElevation = if (glass) 0.dp else 12.dp
                    ),
                    sizes = FloatingTabBarDefaults.sizes(
                        tabBarContentPadding = PaddingValues(PILL_INSET),
                        tabExpandedContentPadding = PaddingValues(vertical = TAB_VERTICAL_PADDING)
                    ),
                    contentKey = currentTab.key
                ) {
                    Tab.entries.forEachIndexed { i, t ->
                        val tint = if (t == currentTab) selectedTint else unselectedTint
                        val onClick = {
                            currentTab = t
                            navController.navigate(tabRoute(t)) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                        if (i == Tab.entries.lastIndex) {
                            // BitChord's layout: the last tab is a standalone
                            // circle beside the pill (their Search).
                            standaloneTab(
                                key = t.key,
                                icon = {
                                    Icon(
                                        imageVector = t.icon,
                                        contentDescription = t.label,
                                        tint = tint,
                                        modifier = Modifier.size(25.dp)
                                    )
                                },
                                onClick = onClick
                            )
                        } else {
                            tab(
                                key = t.key,
                                icon = {
                                    Icon(
                                        imageVector = t.icon,
                                        contentDescription = t.label,
                                        tint = tint,
                                        modifier = Modifier.size(25.dp)
                                    )
                                },
                                title = {
                                    Text(
                                        text = t.label,
                                        style = IOS.typography.tinyLabel,
                                        color = tint,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(top = TAB_ICON_LABEL_GAP)
                                    )
                                },
                                onClick = onClick
                            )
                        }
                    }
                }
            }
        }
    }
}

/** BitChord floating-bar metrics (GlassNavBar / FloatingBottomBar). */
private val BAR_GUTTER = 16.dp
private val PILL_INSET = 6.dp
private val TAB_VERTICAL_PADDING = 9.dp
private val TAB_ICON_LABEL_GAP = 2.dp

private fun tabRoute(tab: Tab): String = when (tab) {
    Tab.HOME -> Routes.HOME
    Tab.LEARN -> Routes.LEARN
    Tab.VOCAB -> Routes.VOCAB
    Tab.EXAM -> Routes.EXAM
    Tab.PROFILE -> Routes.PROFILE
}
