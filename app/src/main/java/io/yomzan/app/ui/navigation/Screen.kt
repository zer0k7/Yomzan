package io.yomzan.app.ui.navigation

sealed class Screen(val route: String) {
    object Timeline : Screen("timeline")
    object Report : Screen("report")
    object DataUsage : Screen("data_usage")
    object Settings : Screen("settings")
    object Intelligence : Screen("intelligence")
}
