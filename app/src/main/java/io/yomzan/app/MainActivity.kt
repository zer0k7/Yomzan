package io.yomzan.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import io.yomzan.app.ui.lock.*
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
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.yomzan.app.worker.ReleaseAlerts
import androidx.navigation.compose.rememberNavController
import dagger.hilt.android.AndroidEntryPoint
import io.yomzan.app.core.updater.AppUpdateManager
import io.yomzan.app.data.local.preferences.UserPreferencesRepository
import io.yomzan.app.ui.components.UpdateSheet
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
    private val openUpdate = androidx.compose.runtime.mutableStateOf(false)

    private val lockModel: AppLockViewModel by viewModels()
    private lateinit var authentication: DeviceAuthentication
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) {
                authentication.cancel()
                lockModel.lock()
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        authentication.cancel()
        super.onDestroy()
    }

    override fun onStop() {
        if (!isChangingConfigurations) lockModel.lock()
        super.onStop()
        if (!isChangingConfigurations) io.yomzan.app.ui.widget.YomzanWidgetUpdater.updateAll(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openUpdate.value = intent.action == ReleaseAlerts.OPEN
        targetRouteState.value = intent.getStringExtra("target_route")
    }

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        authentication = DeviceAuthentication(this, lockModel)
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        var ready = false
        splashScreen.setKeepOnScreenCondition { !ready }

        openUpdate.value = intent.action == ReleaseAlerts.OPEN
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
            val showUpdate by openUpdate
            val alerts by appUpdateManager.releaseAlerts.collectAsStateWithLifecycle(initialValue = null)
            val alertError by appUpdateManager.releaseAlertError.collectAsStateWithLifecycle()

            val currentSettings = settings ?: return@setContent
            val lock by lockModel.state.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
            val controls = LockControls(lock, authentication::request, lockModel::lock, lockModel::read)
            val holder = rememberSaveableStateHolder()
            SideEffect { ready = lock.enabled != null || lock.issue != null }
            LaunchedEffect(lock.enabled, lock.saving) {
                if (lock.enabled == false && !lock.saving) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }

            YomzanTheme(
                themeMode = currentSettings.themeMode,
                accentColor = currentSettings.accentColor
            ) {
                if (lock.locked) {
                    LockScreen(controls)
                } else CompositionLocalProvider(LocalAppLock provides controls) {
                    holder.SaveableStateProvider("unlocked") {
                        LifecycleResumeEffect(currentSettings.isOnboardingCompleted, showUpdate) {
                            if (currentSettings.isOnboardingCompleted) {
                                appUpdateManager.onResume(showUpdate)
                                if (showUpdate) {
                                    intent.action = null
                                    openUpdate.value = false
                                }
                            }
                            onPauseOrDispose { appUpdateManager.onPause() }
                        }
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

                        UpdateSheet(
                            updateState = updateState,
                            isVisible = isUpdateDialogVisible,
                            alertsEnabled = alerts,
                            alertError = alertError,
                            onAlertsChange = appUpdateManager::setReleaseAlerts,
                            onDismiss = { appUpdateManager.dismissDialog() },
                            onDownload = { info -> appUpdateManager.startDownload(info) },
                            onInstall = { file -> appUpdateManager.installApk(file) },
                            onRetry = { appUpdateManager.checkForUpdates(silent = false) }
                        )
                    }
                }
            }
        }
    }
}
