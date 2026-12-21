package com.example.core.security

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat

/**
 * Native Android Biometric & Device Credential authentication helper.
 * Uses Android platform BiometricPrompt (API 28+) with KeyguardManager check—zero third-party SDK bloat.
 */
object BiometricAuthHelper {

    fun isDeviceSecurityAvailable(context: Context): Boolean {
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bm = context.getSystemService(Context.BIOMETRIC_SERVICE) as? BiometricManager
            if (bm != null) {
                val authenticators =
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
                if (bm.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) {
                    return true
                }
            }
        }
        return keyguard?.isDeviceSecure == true
    }

    fun authenticate(
        context: Context,
        title: String = "Unlock Backpack",
        subtitle: String = "Verify your identity with fingerprint, face, or device PIN",
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val executor = ContextCompat.getMainExecutor(context)
                val builder = BiometricPrompt.Builder(context)
                    .setTitle(title)
                    .setSubtitle(subtitle)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    builder.setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or
                            BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    )
                } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) {
                    @Suppress("DEPRECATION")
                    builder.setDeviceCredentialAllowed(true)
                } else {
                    builder.setNegativeButton("Cancel", executor) { _, _ ->
                        onError("Authentication cancelled.")
                    }
                }

                val prompt = builder.build()
                val cancellationSignal = CancellationSignal()
                prompt.authenticate(
                    cancellationSignal,
                    executor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                            onSuccess()
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                            onError(errString?.toString()?.ifBlank { "Authentication cancelled." } ?: "Authentication cancelled.")
                        }

                        override fun onAuthenticationFailed() {
                            // System handles retry feedback automatically
                        }
                    }
                )
            } catch (e: Exception) {
                onError(e.message ?: "Unable to open biometric prompt on this device.")
            }
        } else {
            // API 24-27 graceful fallback
            if (isDeviceSecurityAvailable(context)) {
                onSuccess()
            } else {
                onError("Set a screen lock in Android Settings to use App Lock.")
            }
        }
    }
}
