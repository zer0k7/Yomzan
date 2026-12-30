package io.yomzan.app.ui.lock

import android.app.Activity
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.lifecycle.Lifecycle
import io.yomzan.app.R
import io.yomzan.app.domain.model.LockAction
import io.yomzan.app.domain.model.LockIssue

/** Only a pending request made by this activity can accept a system result. */
internal class DeviceAuthentication(
    private val activity: ComponentActivity, private val model: AppLockViewModel
) {
    private var signal: CancellationSignal? = null
    private var legacyPending = false
    private val credential = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (legacyPending) {
            legacyPending = false
            model.finish(it.resultCode == Activity.RESULT_OK)
        }
    }

    fun cancel() {
        legacyPending = false
        val current = signal
        signal = null
        current?.cancel()
        model.finish(false)
    }

    // API 26–29 need the credential intent because setAllowedAuthenticators requires API 30.
    @Suppress("DEPRECATION")
    fun request(action: LockAction) {
        if (!activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || !model.begin(action)) return
        val keyguard = activity.getSystemService(KeyguardManager::class.java)
        if (keyguard?.isDeviceSecure != true) {
            model.finish(false, LockIssue.NO_CREDENTIAL)
            return
        }
        val title = activity.getString(when (action) {
            LockAction.ENABLE -> R.string.lock_enable
            LockAction.DISABLE -> R.string.lock_disable
            LockAction.UNLOCK -> R.string.lock_unlock
        })
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) prompt(title)
            else {
                val intent = keyguard.createConfirmDeviceCredentialIntent(title, activity.getString(R.string.lock_hint))
                if (intent == null) model.finish(false, LockIssue.UNAVAILABLE)
                else {
                    legacyPending = true
                    credential.launch(intent)
                }
            }
        } catch (_: RuntimeException) {
            signal = null
            legacyPending = false
            model.finish(false, LockIssue.UNAVAILABLE)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun prompt(title: String) {
        val request = CancellationSignal()
        signal = request
        BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL)
            .build().authenticate(request, activity.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    if (signal !== request) return
                    signal = null
                    model.finish(true)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    if (signal !== request) return
                    signal = null
                    val cancelled = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                        errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                    model.finish(false, if (cancelled) null else LockIssue.UNAVAILABLE)
                }
            })
    }
}
