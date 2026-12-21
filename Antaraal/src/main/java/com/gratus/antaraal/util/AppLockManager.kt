package com.gratus.antaraal.util

import android.util.Base64
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom

object AppLockManager {

    const val REQUIRED_UNLOCK_COUNT = 10
    const val COOLDOWN_SECONDS = 20
    const val MIN_PASSCODE_LENGTH = 4

    enum class LockType {
        PIN,
        ALPHANUMERIC
    }

    fun hasPasscode(): Boolean {
        val hash = prefs.getString("app_lock_hash", null)
        val salt = prefs.getString("app_lock_salt", null)
        return !hash.isNullOrBlank() && !salt.isNullOrBlank()
    }

    fun isLockEnabled(): Boolean {
        return hasPasscode() && prefs.getBoolean("app_lock_enabled", false)
    }

    /**
     * App opening and browsing remain zero-friction.
     * The 10x20s lock challenge triggers only when App Lock is enabled AND Mindful Launch is active
     * (deactivating Mindful Launch, removing selected apps, opening Mindful Launch settings, or weakening App Lock).
     */
    fun shouldRequireChallenge(): Boolean {
        return isLockEnabled() && MindfulLaunchManager.isEnabled()
    }

    fun getLockType(): LockType {
        val raw = prefs.getString("app_lock_type", LockType.PIN.name) ?: LockType.PIN.name
        return runCatching { LockType.valueOf(raw) }.getOrDefault(LockType.PIN)
    }

    fun setLockEnabled(enabled: Boolean) {
        prefs.edit {
            putBoolean("app_lock_enabled", enabled && hasPasscode())
        }
    }

    fun setPasscode(rawPasscode: String, type: LockType) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val hashBytes = computeHash(saltBytes, rawPasscode)

        val saltB64 = Base64.encodeToString(saltBytes, Base64.NO_WRAP)
        val hashB64 = Base64.encodeToString(hashBytes, Base64.NO_WRAP)

        prefs.edit {
            putString("app_lock_salt", saltB64)
            putString("app_lock_hash", hashB64)
            putString("app_lock_type", type.name)
            putBoolean("app_lock_enabled", true)
        }
    }

    fun verifyPasscode(candidate: String): Boolean {
        val saltB64 = prefs.getString("app_lock_salt", null) ?: return false
        val hashB64 = prefs.getString("app_lock_hash", null) ?: return false
        return try {
            val saltBytes = Base64.decode(saltB64, Base64.NO_WRAP)
            val expectedHash = Base64.decode(hashB64, Base64.NO_WRAP)
            val candidateHash = computeHash(saltBytes, candidate)
            MessageDigest.isEqual(expectedHash, candidateHash)
        } catch (_: Exception) {
            false
        }
    }

    private fun computeHash(salt: ByteArray, passcode: String): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt)
        return digest.digest(passcode.toByteArray(Charsets.UTF_8))
    }
}
