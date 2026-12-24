package com.pocketnoc.data

import android.util.Base64
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object BackupCrypto {

    private const val PREFERRED_KDF = "PBKDF2WithHmacSHA256"
    private const val FALLBACK_KDF = "PBKDF2WithHmacSHA1"
    private const val DEFAULT_ITERATIONS = 65_536
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    fun isEncryptedBackup(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return false
        return runCatching {
            JSONObject(trimmed).optBoolean("pocketNocEncrypted", false)
        }.getOrDefault(false)
    }

    fun encrypt(plainJson: String, password: String): String {
        val random = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }

        val (kdfUsed, keyBytes) = deriveKey(password, salt, PREFERRED_KDF, DEFAULT_ITERATIONS)
        val secretKey = SecretKeySpec(keyBytes, "AES")

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainJson.toByteArray(Charsets.UTF_8))

        return JSONObject().apply {
            put("pocketNocEncrypted", true)
            put("v", 1)
            put("kdf", kdfUsed)
            put("iter", DEFAULT_ITERATIONS)
            put("salt", Base64.encodeToString(salt, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("data", Base64.encodeToString(cipherBytes, Base64.NO_WRAP))
        }.toString(2)
    }

    fun decrypt(rawEncryptedJson: String, password: String): String? {
        return runCatching {
            val obj = JSONObject(rawEncryptedJson.trim())
            if (!obj.optBoolean("pocketNocEncrypted", false)) return null

            val kdf = obj.optString("kdf", PREFERRED_KDF)
            val iterations = obj.optInt("iter", DEFAULT_ITERATIONS).coerceIn(10_000, 300_000)
            val salt = Base64.decode(obj.getString("salt"), Base64.NO_WRAP)
            val iv = Base64.decode(obj.getString("iv"), Base64.NO_WRAP)
            val cipherBytes = Base64.decode(obj.getString("data"), Base64.NO_WRAP)

            val (_, keyBytes) = deriveKey(password, salt, kdf, iterations)
            val secretKey = SecretKeySpec(keyBytes, "AES")

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            String(plainBytes, Charsets.UTF_8)
        }.getOrNull()
    }

    private fun deriveKey(
        password: String,
        salt: ByteArray,
        algorithm: String,
        iterations: Int
    ): Pair<String, ByteArray> {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(algorithm)
            algorithm to factory.generateSecret(spec).encoded
        } catch (_: Exception) {
            val factory = SecretKeyFactory.getInstance(FALLBACK_KDF)
            FALLBACK_KDF to factory.generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
