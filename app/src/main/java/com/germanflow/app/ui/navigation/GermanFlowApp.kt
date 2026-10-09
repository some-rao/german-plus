@file:OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)

package com.germanflow.app.ui.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.germanflow.app.ui.glass.LocalAppBackdrop
import com.germanflow.app.ui.glass.LocalLiquidGlassEnabled
import com.germanflow.app.ui.glass.backdrop.backdrops.layerBackdrop
import com.germanflow.app.ui.glass.backdrop.backdrops.rememberLayerBackdrop
import com.germanflow.app.ui.glass.f.FloatingTabBar
import com.germanflow.app.ui.glass.rememberIosOverscrollFactory
import com.germanflow.app.ui.screens.ExamScreen
import com.germanflow.app.ui.screens.HomeScreen
import com.germanflow.app.ui.screens.LearnScreen
import com.germanflow.app.ui.screens.ProfileScreen
import com.germanflow.app.ui.screens.VocabScreen
import com.germanflow.app.ui.theme.IOS
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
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
 * installs iOS overscroll, and hosts the 5-tab glass shell.
 */
@Composable
fun GermanFlowApp() {
    val navController = rememberNavController()

    val appBackdrop = rememberLayerBackdrop()

    CompositionLocalProvider(
        LocalOverscrollFactory provides rememberIosOverscrollFactory(),
        LocalLiquidGlassEnabled provides true,
        LocalAppBackdrop provides appBackdrop
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(appBackdrop)
        ) {
            ShellContent(navController)
        }
    }
}

@Composable
private fun ShellContent(navController: NavHostController) {
    val startDestination = Routes.HOME
    var currentTab by remember { mutableStateOf(Tab.HOME) }

    SharedTransitionLayout {
        Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier.fillMaxSize()
            ) {
                composable(Routes.HOME) { HomeScreen() }
                composable(Routes.LEARN) { LearnScreen() }
                composable(Routes.VOCAB) { VocabScreen() }
                composable(Routes.EXAM) { ExamScreen() }
                composable(Routes.PROFILE) { ProfileScreen() }
            }

            FloatingTabBar(
                isInline = false,
                selectedTabKey = currentTab.key,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = IOS.spacing.sm)
            ) {
                Tab.entries.forEach { t ->
                    tab(
                        key = t.key,
                        title = {
                            Text(
                                text = t.label,
                                style = IOS.typography.tinyLabel,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = t.icon,
                                contentDescription = t.label,
                                modifier = Modifier.padding(2.dp)
                            )
                        },
                        onClick = {
                            currentTab = t
                            navController.navigate(tabRoute(t)) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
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
