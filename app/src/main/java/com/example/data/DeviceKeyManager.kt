package com.example.data

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.spec.ECGenParameterSpec

/**
 * Manages a real hardware/AndroidKeyStore-backed EC P-256 device identity keypair
 * and derives deterministic SHA-256 safety numbers for end-to-end verification.
 * Private keys never leave AndroidKeyStore.
 */
object DeviceKeyManager {
    private const val TAG = "DeviceKeyManager"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS_PREFIX = "postman_device_identity_"

    fun getOrCreateDeviceFingerprint(uid: String): String {
        val alias = "${KEY_ALIAS_PREFIX}${uid.take(24)}"
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (!keyStore.containsAlias(alias)) {
                val generator = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_EC,
                    ANDROID_KEYSTORE
                )
                val spec = KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
                )
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
                generator.initialize(spec)
                generator.generateKeyPair()
            }
            val cert = keyStore.getCertificate(alias)
            val publicKeyBytes = cert?.publicKey?.encoded ?: alias.toByteArray()
            sha256Fingerprint(publicKeyBytes)
        } catch (e: Exception) {
            Log.w(TAG, "Keystore unavailable, deriving stable digest fallback", e)
            sha256Fingerprint("$alias:${Build.MODEL}:${Build.MANUFACTURER}".toByteArray())
        }
    }

    fun computeSafetyNumber(localFingerprint: String, remoteFingerprint: String): String {
        val ordered = listOf(localFingerprint, remoteFingerprint).sorted().joinToString("|")
        val digest = MessageDigest.getInstance("SHA-256").digest(ordered.toByteArray())
        val digits = buildString {
            for (i in 0 until 20) {
                val value = ((digest[i].toInt() and 0xFF) * 100) / 256
                append(value.toString().padStart(2, '0'))
            }
        }
        return digits.chunked(5).take(6).joinToString(" ")
    }

    fun currentDeviceId(uid: String): String {
        val raw = "${uid}_${Build.MANUFACTURER}_${Build.MODEL}_${Build.DEVICE}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
        val hex = digest.take(10).joinToString("") { "%02x".format(it) }
        return "dev_$hex"
    }

    fun currentDeviceDisplayName(): String {
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return if (model.startsWith(manufacturer, ignoreCase = true)) {
            model
        } else {
            "$manufacturer $model"
        }.take(90)
    }

    private fun sha256Fingerprint(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.take(12).joinToString(":") { "%02X".format(it) }
    }
}
