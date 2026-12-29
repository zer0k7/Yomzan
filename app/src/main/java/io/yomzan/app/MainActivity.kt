package io.yomzan.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import io.yomzan.app.core.updater.AppUpdateManager
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.ui.components.UpdateDialog
import io.yomzan.app.ui.navigation.YomzanNavGraph
import io.yomzan.app.ui.theme.YomzanTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    @Inject
    lateinit var appUpdateManager: AppUpdateManager

    private var targetRouteState = androidx.compose.runtime.mutableStateOf<String?>(null)

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) io.yomzan.app.ui.widget.YomzanWidgetUpdater.updateAll(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        targetRouteState.value = intent.getStringExtra("target_route")
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        var ready = false
        splashScreen.setKeepOnScreenCondition { !ready }

        targetRouteState.value = intent.getStringExtra("target_route")

        enableEdgeToEdge()

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val settings by userPreferencesRepository.userSettingsFlow
                .collectAsStateWithLifecycle(initialValue = null)
            val updateState by appUpdateManager.updateState
                .collectAsStateWithLifecycle()
            val isUpdateDialogVisible by appUpdateManager.isDialogVisible
                .collectAsStateWithLifecycle()
            val targetRoute by targetRouteState

            val currentSettings = settings ?: return@setContent
            androidx.compose.runtime.SideEffect { ready = true }

            LaunchedEffect(currentSettings.isOnboardingCompleted) {
                if (currentSettings.isOnboardingCompleted && targetRoute == null) {
                    appUpdateManager.checkForUpdates(silent = true)
                }
            }

            YomzanTheme(
                themeMode = currentSettings.themeMode,
                accentColor = currentSettings.accentColor
            ) {
                val navController = rememberNavController()
                YomzanNavGraph(
                    navController = navController,
                    isOnboardingCompleted = currentSettings.isOnboardingCompleted,
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    targetRoute = targetRoute,
                    onTargetHandled = {
                        targetRouteState.value = null
                        intent.removeExtra("target_route")
                    }
                )

                // Global in-app update dialog
                UpdateDialog(
                    updateState = updateState,
                    isVisible = isUpdateDialogVisible,
                    onDismiss = { appUpdateManager.dismissDialog() },
                    onDownload = { info -> appUpdateManager.startDownload(info) },
                    onInstall = { file -> appUpdateManager.installApk(file) },
                    onRetry = { appUpdateManager.checkForUpdates(silent = false) }
                )
            }
        }
    }
}
