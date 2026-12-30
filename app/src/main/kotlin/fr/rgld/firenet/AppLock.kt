package fr.rgld.firenet

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import fr.rgld.firenet.core.EventLog
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hides the app until the owner of the phone is recognised, by fingerprint, face or the code of the phone. Only the
 * screens are concerned: notifications, the widget and the diagnostic report keep working.
 */
class AppLock(private val context: Context, private val journal: EventLog) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private var locks = 0
    private var leftAt: Long? = null

    private val _enabled = MutableStateFlow(prefs.getBoolean("enabled", false))
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _locked = MutableStateFlow(if (_enabled.value) 0 else null)

    /** A number identifying the current locking, or null when the app is open. */
    val locked: StateFlow<Int?> = _locked.asStateFlow()

    /** Without a code on the phone, nobody can be recognised. */
    val available: Boolean get() = keyguard.isDeviceSecure

    fun enable(on: Boolean) {
        journal.log("App lock ${if (on) "on" else "off"}")
        prefs.edit { putBoolean("enabled", on) }
        _enabled.value = on
    }

    fun unlock() {
        _locked.value = null
    }

    fun onStart() {
        val away = leftAt?.let { SystemClock.elapsedRealtime() - it }
        leftAt = null
        if (!_enabled.value) return
        if (!available) {
            // Removing the code of the phone requires knowing it. Staying locked would shut the owner out.
            if (_locked.value != null) journal.log("App lock ignored: the phone has no code any more")
            unlock()
        } else if (away != null && away > GRACE.inWholeMilliseconds) {
            _locked.value = ++locks
        }
    }

    fun onStop() {
        leftAt = SystemClock.elapsedRealtime()
    }

    /** For phones before Android 11, whose prompt cannot offer the code of the phone. The result is [Activity.RESULT_OK]. */
    @Suppress("DEPRECATION")
    fun codeScreen(title: String): Intent? = keyguard.createConfirmDeviceCredentialIntent(title, null)

    @RequiresApi(Build.VERSION_CODES.R)
    fun prompt(activity: Context, title: String, onResult: (Outcome) -> Unit) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(Outcome.RECOGNISED)

            override fun onAuthenticationError(code: Int, message: CharSequence?) {
                journal.log("App lock: error $code")
                onResult(if (code == BiometricPrompt.BIOMETRIC_ERROR_CANCELED) Outcome.INTERRUPTED else Outcome.REFUSED)
            }
        }
        try {
            BiometricPrompt.Builder(activity).setTitle(title)
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .setConfirmationRequired(false)
                .build().authenticate(CancellationSignal(), activity.mainExecutor, callback)
        } catch (e: RuntimeException) {
            journal.log("App lock: $e")
            onResult(Outcome.REFUSED)
        }
    }

    enum class Outcome {
        RECOGNISED, REFUSED,

        /** By the system, for example because the screen went off. */
        INTERRUPTED,
    }

    private companion object {
        /** Coming back this quickly does not lock. */
        val GRACE = 1.minutes
    }
}
