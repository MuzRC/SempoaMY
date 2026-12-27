package com.muzrc.sempoamy.security

import android.content.Context
import android.content.SharedPreferences
import java.security.MessageDigest
import java.security.SecureRandom

class ParentPinSecurity(context: Context) {

    enum class VerifyStatus {
        SUCCESS,
        WRONG_PIN,
        LOCKED_OUT
    }

    data class VerifyResult(
        val status: VerifyStatus,
        val remainingLockSeconds: Int = 0,
        val remainingAttempts: Int = MAX_ATTEMPTS
    )

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun hasPin(): Boolean {
        val hash = prefs.getString(KEY_PIN_HASH, null)
        val salt = prefs.getString(KEY_PIN_SALT, null)
        return !hash.isNullOrBlank() && !salt.isNullOrBlank()
    }

    fun isValidPinFormat(pin: String): Boolean {
        return pin.length == PIN_LENGTH && pin.all { it.isDigit() }
    }

    fun setPin(pin: String): Boolean {
        if (!isValidPinFormat(pin)) return false
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val saltHex = bytesToHex(saltBytes)
        val hashHex = sha256Hex("$saltHex:$pin")

        prefs.edit()
            .putString(KEY_PIN_SALT, saltHex)
            .putString(KEY_PIN_HASH, hashHex)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .apply()
        return true
    }

    fun clearPin() {
        prefs.edit().clear().apply()
    }

    fun getRemainingLockoutSeconds(): Int {
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        val diffMs = until - System.currentTimeMillis()
        if (diffMs <= 0L) return 0
        return ((diffMs + 999L) / 1000L).toInt()
    }

    fun verifyPin(pin: String): VerifyResult {
        if (!hasPin()) {
            return VerifyResult(VerifyStatus.SUCCESS)
        }

        val lockSec = getRemainingLockoutSeconds()
        if (lockSec > 0) {
            return VerifyResult(VerifyStatus.LOCKED_OUT, remainingLockSeconds = lockSec, remainingAttempts = 0)
        }

        val saltHex = prefs.getString(KEY_PIN_SALT, "") ?: ""
        val expectedHash = prefs.getString(KEY_PIN_HASH, "") ?: ""
        val candidateHash = sha256Hex("$saltHex:$pin")

        if (constantTimeEquals(expectedHash, candidateHash)) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply()
            return VerifyResult(VerifyStatus.SUCCESS)
        }

        val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
        if (attempts >= MAX_ATTEMPTS) {
            val until = System.currentTimeMillis() + LOCKOUT_DURATION_MS
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, until)
                .apply()
            return VerifyResult(
                status = VerifyStatus.LOCKED_OUT,
                remainingLockSeconds = (LOCKOUT_DURATION_MS / 1000L).toInt(),
                remainingAttempts = 0
            )
        }

        prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts).apply()
        return VerifyResult(
            status = VerifyStatus.WRONG_PIN,
            remainingAttempts = (MAX_ATTEMPTS - attempts).coerceAtLeast(1)
        )
    }

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            sb.append(String.format("%02x", b))
        }
        return sb.toString()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0
        for (i in a.indices) {
            diff = diff or (a[i].code xor b[i].code)
        }
        return diff == 0
    }

    companion object {
        private const val PREF_NAME = "sempoamy_parent_security"
        private const val KEY_PIN_SALT = "pin_salt"
        private const val KEY_PIN_HASH = "pin_hash"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until"

        const val PIN_LENGTH = 4
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L
    }
}
