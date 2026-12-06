package com.example.util

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class AppAuthMode(val label: String, val description: String) {
    PASSWORD_ONLY(
        label = "Somente Senha",
        description = "Solicita sua senha/PIN do aplicativo ao abrir."
    ),
    BIOMETRIC_ONLY(
        label = "Somente Biometria",
        description = "Usa digital, reconhecimento facial ou bloqueio do aparelho."
    ),
    BIOMETRIC_OR_PASSWORD(
        label = "Biometria + Senha",
        description = "Abre a biometria automaticamente com opção de usar sua senha."
    )
}

data class AppSecurityConfig(
    val isLockEnabled: Boolean = false,
    val authMode: AppAuthMode = AppAuthMode.BIOMETRIC_OR_PASSWORD,
    val hasPasswordConfigured: Boolean = false,
    val lockOnBackground: Boolean = false
)

enum class BiometricAvailability {
    AVAILABLE,
    NONE_ENROLLED,
    UNAVAILABLE
}

object AppSecurityManager {

    private const val PREFS_NAME = "belotto_app_security_prefs"
    private const val KEY_LOCK_ENABLED = "lock_enabled"
    private const val KEY_AUTH_MODE = "auth_mode"
    private const val KEY_PASSWORD_HASH = "password_hash"
    private const val KEY_PASSWORD_SALT = "password_salt"
    private const val KEY_LOCK_ON_BACKGROUND = "lock_on_background"

    private const val PBKDF2_ITERATIONS = 10_000
    private const val KEY_LENGTH_BITS = 256
    const val BACKGROUND_LOCK_TIMEOUT_MILLIS = 60_000L

    fun shouldLockAfterBackground(
        backgroundedAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        return backgroundedAtMillis > 0L && (nowMillis - backgroundedAtMillis) >= BACKGROUND_LOCK_TIMEOUT_MILLIS
    }

    private val _configState = MutableStateFlow<AppSecurityConfig?>(null)

    fun configFlow(context: Context): StateFlow<AppSecurityConfig> {
        if (_configState.value == null) {
            _configState.value = loadConfig(context)
        }
        @Suppress("UNCHECKED_CAST")
        return _configState as StateFlow<AppSecurityConfig>
    }

    fun loadConfig(context: Context): AppSecurityConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val modeName = prefs.getString(KEY_AUTH_MODE, AppAuthMode.BIOMETRIC_OR_PASSWORD.name)
        val mode = try {
            AppAuthMode.valueOf(modeName ?: AppAuthMode.BIOMETRIC_OR_PASSWORD.name)
        } catch (_: Exception) {
            AppAuthMode.BIOMETRIC_OR_PASSWORD
        }
        val hasPassword = !prefs.getString(KEY_PASSWORD_HASH, null).isNullOrBlank() &&
            !prefs.getString(KEY_PASSWORD_SALT, null).isNullOrBlank()

        val cfg = AppSecurityConfig(
            isLockEnabled = prefs.getBoolean(KEY_LOCK_ENABLED, false),
            authMode = mode,
            hasPasswordConfigured = hasPassword,
            lockOnBackground = prefs.getBoolean(KEY_LOCK_ON_BACKGROUND, false)
        )
        _configState.value = cfg
        return cfg
    }

    fun setPassword(context: Context, rawPassword: String): Boolean {
        val trimmed = rawPassword.trim()
        if (trimmed.length < 4) return false

        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val saltHex = saltBytes.toHex()
        val hashHex = hashPassword(trimmed, saltBytes)

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_PASSWORD_SALT, saltHex)
            .putString(KEY_PASSWORD_HASH, hashHex)
            .apply()
        loadConfig(context)
        return true
    }

    fun verifyPassword(context: Context, candidate: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val storedSalt = prefs.getString(KEY_PASSWORD_SALT, null) ?: return false
        val storedHash = prefs.getString(KEY_PASSWORD_HASH, null) ?: return false
        val saltBytes = storedSalt.hexToBytesOrNull() ?: return false
        val computedHash = hashPassword(candidate.trim(), saltBytes)
        return MessageDigest.isEqual(
            computedHash.toByteArray(Charsets.UTF_8),
            storedHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun updateSecuritySettings(
        context: Context,
        isLockEnabled: Boolean,
        authMode: AppAuthMode,
        lockOnBackground: Boolean
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LOCK_ENABLED, isLockEnabled)
            .putString(KEY_AUTH_MODE, authMode.name)
            .putBoolean(KEY_LOCK_ON_BACKGROUND, lockOnBackground)
            .apply()
        loadConfig(context)
    }

    fun clearPasswordAndDisableLock(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_LOCK_ENABLED, false)
            .remove(KEY_PASSWORD_HASH)
            .remove(KEY_PASSWORD_SALT)
            .apply()
        loadConfig(context)
    }

    fun checkBiometricAvailability(context: Context): BiometricAvailability {
        return try {
            val manager = BiometricManager.from(context)
            when (
                manager.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
            ) {
                BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.AVAILABLE
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NONE_ENROLLED
                else -> BiometricAvailability.UNAVAILABLE
            }
        } catch (_: Exception) {
            BiometricAvailability.UNAVAILABLE
        }
    }

    fun canUseDeviceCredentialOrBiometric(context: Context): Boolean {
        return try {
            val manager = BiometricManager.from(context)
            val res = manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            res == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) {
            false
        }
    }

    fun launchBiometricPrompt(
        activity: FragmentActivity,
        allowDeviceCredentialFallback: Boolean,
        title: String = "Desbloquear Belotto Tech",
        subtitle: String = "Confirme sua biometria para acessar o aplicativo",
        negativeButtonText: String = "Usar Senha",
        onSuccess: () -> Unit,
        onErrorOrCancelled: (errorCode: Int, message: String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    onErrorOrCancelled(errorCode, errString.toString())
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        if (allowDeviceCredentialFallback) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.BIOMETRIC_WEAK
            )
            builder.setNegativeButtonText(negativeButtonText)
        }

        try {
            prompt.authenticate(builder.build())
        } catch (e: Exception) {
            onErrorOrCancelled(-1, e.localizedMessage ?: "Biometria indisponível neste dispositivo.")
        }
    }

    private fun hashPassword(password: String, salt: ByteArray): String {
        return try {
            val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_LENGTH_BITS)
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            factory.generateSecret(spec).encoded.toHex()
        } catch (_: Exception) {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(salt)
            digest.digest(password.toByteArray(Charsets.UTF_8)).toHex()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    private fun String.hexToBytesOrNull(): ByteArray? {
        if (length % 2 != 0 || isEmpty()) return null
        return try {
            ByteArray(length / 2) { i ->
                substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        } catch (_: Exception) {
            null
        }
    }
}
