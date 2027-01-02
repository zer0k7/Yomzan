package io.yomzan.app.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import io.yomzan.app.core.util.Constants
import io.yomzan.app.ui.components.YomzanNavigationRail
import io.yomzan.app.ui.components.FloatingNavigationBar
import io.yomzan.app.ui.datausage.DataUsageScreen
import io.yomzan.app.ui.onboarding.OnboardingScreen
import io.yomzan.app.ui.report.ReportScreen
import io.yomzan.app.ui.settings.SettingsScreen
import io.yomzan.app.ui.settings.IntelligenceDashboard
import io.yomzan.app.ui.timeline.TimelineScreen

@Composable
fun YomzanNavGraph(
    navController: NavHostController,
    isOnboardingCompleted: Boolean,
    widthSizeClass: WindowWidthSizeClass = WindowWidthSizeClass.Compact,
    targetRoute: String? = null,
    onTargetHandled: () -> Unit = {}
) {
    // Enter the main graph only once preferences confirm setup was saved.
    if (!isOnboardingCompleted) {
        OnboardingScreen()
        return
    }

    var openCycle by rememberSaveable { mutableStateOf(false) }
    val entry by navController.currentBackStackEntryAsState()
    val currentRoute = entry?.destination?.route ?: Screen.Timeline.route
    val useRail = widthSizeClass != WindowWidthSizeClass.Compact
    val dashboard = currentRoute == Screen.Intelligence.route
    val navigate: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(Screen.Timeline.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    androidx.compose.runtime.LaunchedEffect(targetRoute) {
        if (targetRoute == null) return@LaunchedEffect
        val cycle = targetRoute == Constants.CURRENT_CYCLE_ROUTE
        val route = if (cycle) Screen.DataUsage.route else targetRoute
        if (route in listOf(
                Screen.Timeline.route, Screen.Report.route, Screen.DataUsage.route, Screen.Settings.route
            )
        ) {
            openCycle = cycle
            navigate(route)
        }
        onTargetHandled()
    }

    Row(modifier = Modifier.fillMaxSize()) {
        if (useRail && !dashboard) {
            YomzanNavigationRail(currentRoute = currentRoute, onNavigate = navigate)
        }
        Box(modifier = Modifier.weight(1f)) {
            NavHost(
                navController = navController,
                startDestination = Screen.Timeline.route,
                enterTransition = { fadeIn() },
                exitTransition = { fadeOut() }
            ) {
                composable(Screen.Timeline.route) { TimelineScreen(hasBottomBar = !useRail) }
                composable(Screen.Report.route) { ReportScreen(hasBottomBar = !useRail) }
                composable(Screen.DataUsage.route) {
                    DataUsageScreen(hasBottomBar = !useRail, openCycle = openCycle, onCycleOpened = { openCycle = false })
                }
                composable(Screen.Settings.route) {
                    SettingsScreen(onIntelligence = {
                        navController.navigate(Screen.Intelligence.route) { launchSingleTop = true }
                    })
                }
                composable(Screen.Intelligence.route) {
                    IntelligenceDashboard(
                        close = {
                            if (navController.currentDestination?.route == Screen.Intelligence.route) {
                                navController.popBackStack()
                            }
                        },
                        cycle = {
                            if (navController.currentDestination?.route == Screen.Intelligence.route) {
                                navController.popBackStack()
                                openCycle = true
                                navigate(Screen.DataUsage.route)
                            }
                        }
                    )
                }
            }
            if (!useRail && !dashboard) {
                FloatingNavigationBar(
                    currentRoute = currentRoute,
                    onNavigate = navigate,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }
        }
    }
}
