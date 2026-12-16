package com.example.call

import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class E2eeCallMaterial(
    val mediaKey: String,
    val verificationCode: String,
    val peerDeviceFingerprint: String = ""
)

/**
 * Pure Kotlin / JCA cryptographic primitives for per-call ECDH P-256 + HKDF-SHA256
 * key derivation. Zero Android-specific dependencies so JVM tests exercise the exact logic.
 */
object CallE2eeCrypto {
    const val ALGORITHM_ID = "ECDH-P256-HKDF-SHA256"
    private const val CURVE_NAME = "secp256r1"
    private const val MEDIA_KEY_INFO = "postman-livekit-media-v1"
    private const val SAS_KEY_INFO = "postman-livekit-sas-v1"

    fun generateEphemeralKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec(CURVE_NAME))
        return generator.generateKeyPair()
    }

    fun encodePublicKeyBase64(publicKey: PublicKey): String {
        return Base64Codec.encode(publicKey.encoded)
    }

    fun decodePublicKeyBase64(spkiBase64: String): PublicKey {
        val raw = Base64Codec.decode(spkiBase64.trim())
        val spec = X509EncodedKeySpec(raw)
        return KeyFactory.getInstance("EC").generatePublic(spec)
    }

    fun deriveCallKeyMaterial(
        localPrivateKey: PrivateKey,
        remotePublicKeyBase64: String,
        callId: String,
        roomName: String,
        peerDeviceFingerprint: String = ""
    ): E2eeCallMaterial {
        val remotePublicKey = decodePublicKeyBase64(remotePublicKeyBase64)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPrivateKey)
        agreement.doPhase(remotePublicKey, true)
        val sharedSecret = agreement.generateSecret()

        return try {
            val salt = "$callId|$roomName".toByteArray(Charsets.UTF_8)
            val prk = hmacSha256(key = salt, data = sharedSecret)
            val mediaKeyBytes = hkdfExpandSingleBlock(prk, MEDIA_KEY_INFO.toByteArray(Charsets.UTF_8))
            val sasBytes = hkdfExpandSingleBlock(prk, SAS_KEY_INFO.toByteArray(Charsets.UTF_8))

            val mediaKey = Base64Codec.encodeUrlNoPad(mediaKeyBytes)
            val sasCode = formatSasCode(sasBytes)
            E2eeCallMaterial(
                mediaKey = mediaKey,
                verificationCode = sasCode,
                peerDeviceFingerprint = peerDeviceFingerprint
            )
        } finally {
            sharedSecret.fill(0)
        }
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val effectiveKey = if (key.isEmpty()) ByteArray(32) else key
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(effectiveKey, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun hkdfExpandSingleBlock(prk: ByteArray, info: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(0x01.toByte())
        return mac.doFinal()
    }

    private fun formatSasCode(digest: ByteArray): String {
        val raw = ((digest[0].toInt() and 0x7F) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        val sixDigits = (raw % 1_000_000).toString().padStart(6, '0')
        return "${sixDigits.substring(0, 3)} ${sixDigits.substring(3, 6)}"
    }
}

/**
 * Pure Kotlin RFC 4648 Base64 & Base64URL codec (works on Android API 24+ and JVM tests).
 */
internal object Base64Codec {
    private const val STD_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private const val URL_ALPHABET =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun encode(input: ByteArray): String = encodeWith(input, STD_ALPHABET, pad = true)

    fun encodeUrlNoPad(input: ByteArray): String = encodeWith(input, URL_ALPHABET, pad = false)

    fun decode(input: String): ByteArray {
        val clean = input.trim().replace("\n", "").replace("\r", "")
        if (clean.isEmpty()) return ByteArray(0)
        val out = ByteArray((clean.length * 3) / 4)
        var outIdx = 0
        var buffer = 0
        var bitsCollected = 0
        for (ch in clean) {
            if (ch == '=') break
            val valIdx = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> throw IllegalArgumentException("Invalid Base64 character: $ch")
            }
            buffer = (buffer shl 6) or valIdx
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out[outIdx++] = ((buffer shr bitsCollected) and 0xFF).toByte()
            }
        }
        return out.copyOf(outIdx)
    }

    private fun encodeWith(input: ByteArray, alphabet: String, pad: Boolean): String {
        if (input.isEmpty()) return ""
        val sb = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val hasB1 = i + 1 < input.size
            val hasB2 = i + 2 < input.size
            val b1 = if (hasB1) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) input[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(alphabet[(triple shr 18) and 0x3F])
            sb.append(alphabet[(triple shr 12) and 0x3F])
            sb.append(if (hasB1) alphabet[(triple shr 6) and 0x3F] else if (pad) '=' else "")
            sb.append(if (hasB2) alphabet[triple and 0x3F] else if (pad) '=' else "")
            i += 3
        }
        return sb.toString()
    }
}

/**
 * Coordinates per-call ephemeral ECDH P-256 public key publication and peer key observation
 * via `/calls/{callId}/e2eeKeys/{participantUid}` in Firestore.
 * Private keys and derived LiveKit media keys remain strictly in RAM and are wiped on call end.
 */
class CallE2eeKeyManager(
    private val db: FirebaseFirestore
) {
    private val ephemeralPairs = ConcurrentHashMap<String, KeyPair>()
    private val publishedPairs = ConcurrentHashMap<String, Boolean>()

    fun ensureLocalKeyPair(callId: String): KeyPair {
        return ephemeralPairs.computeIfAbsent(callId) {
            CallE2eeCrypto.generateEphemeralKeyPair()
        }
    }

    suspend fun ensureLocalKeyPublished(
        callId: String,
        localUid: String,
        deviceFingerprint: String
    ): Result<Unit> {
        if (callId.isBlank() || localUid.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid call or user ID."))
        }
        val cacheKey = "$callId|$localUid"
        if (publishedPairs[cacheKey] == true) {
            return Result.success(Unit)
        }
        return try {
            val keyPair = ensureLocalKeyPair(callId)
            val publicKeyB64 = CallE2eeCrypto.encodePublicKeyBase64(keyPair.public)
            val safeFingerprint = deviceFingerprint.trim().ifBlank { "00:00:00:00" }.take(128)
            db.collection("calls")
                .document(callId)
                .collection("e2eeKeys")
                .document(localUid)
                .set(
                    mapOf(
                        "uid" to localUid,
                        "callId" to callId,
                        "publicKey" to publicKeyB64,
                        "deviceFingerprint" to safeFingerprint,
                        "algorithm" to CallE2eeCrypto.ALGORITHM_ID,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            publishedPairs[cacheKey] = true
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Unable to publish ephemeral E2EE public key for $callId", e)
            Result.failure(e)
        }
    }

    suspend fun awaitCallE2eeMaterial(
        callId: String,
        roomName: String,
        localUid: String,
        peerUid: String,
        deviceFingerprint: String,
        timeoutMillis: Long = DEFAULT_EXCHANGE_TIMEOUT_MS
    ): E2eeCallMaterial? {
        if (callId.isBlank() || roomName.isBlank() || localUid.isBlank() || peerUid.isBlank()) {
            return null
        }

        val localKeyPair = ensureLocalKeyPair(callId)
        ensureLocalKeyPublished(callId, localUid, deviceFingerprint)

        return try {
            withTimeoutOrNull(timeoutMillis) {
                observePeerPublicKey(callId, peerUid)
                    .filterNotNull()
                    .firstOrNull()
                    ?.let { peerData ->
                        CallE2eeCrypto.deriveCallKeyMaterial(
                            localPrivateKey = localKeyPair.private,
                            remotePublicKeyBase64 = peerData.publicKey,
                            callId = callId,
                            roomName = roomName,
                            peerDeviceFingerprint = peerData.deviceFingerprint
                        )
                    }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "E2EE key derivation fallback to transport encryption for $callId", e)
            null
        }
    }

    private fun observePeerPublicKey(callId: String, peerUid: String) = callbackFlow {
        val docRef = db.collection("calls")
            .document(callId)
            .collection("e2eeKeys")
            .document(peerUid)

        val registration = docRef.addSnapshotListener { snap, error ->
            if (error != null) {
                Log.w(TAG, "Peer E2EE key snapshot error for $callId/$peerUid", error)
                return@addSnapshotListener
            }
            if (snap != null && snap.exists()) {
                val publicKey = snap.getString("publicKey")?.trim().orEmpty()
                val algorithm = snap.getString("algorithm")?.trim().orEmpty()
                val fingerprint = snap.getString("deviceFingerprint")?.trim().orEmpty()
                if (publicKey.length >= 40 && algorithm == CallE2eeCrypto.ALGORITHM_ID) {
                    trySend(PeerKeyDoc(publicKey = publicKey, deviceFingerprint = fingerprint))
                }
            }
        }
        awaitClose { registration.remove() }
    }

    suspend fun cleanupCallKeys(callId: String, localUid: String) {
        if (callId.isBlank()) return
        ephemeralPairs.remove(callId)
        if (localUid.isNotBlank()) {
            publishedPairs.remove("$callId|$localUid")
            try {
                db.collection("calls")
                    .document(callId)
                    .collection("e2eeKeys")
                    .document(localUid)
                    .delete()
                    .await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "Non-fatal ephemeral E2EE key cleanup note for $callId: ${e.message}")
            }
        }
    }

    fun clearAllInMemoryKeys() {
        ephemeralPairs.clear()
        publishedPairs.clear()
    }

    private data class PeerKeyDoc(
        val publicKey: String,
        val deviceFingerprint: String
    )

    private companion object {
        const val TAG = "CallE2eeKeyManager"
        const val DEFAULT_EXCHANGE_TIMEOUT_MS = 2_500L
    }
}
