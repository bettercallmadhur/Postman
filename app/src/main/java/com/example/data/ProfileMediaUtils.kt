package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import com.example.auth.SupportedCountryDialCodes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import kotlin.math.min

enum class DirectoryMatchKind {
    NONE,
    NAME_OR_USERNAME,
    PHONE_NUMBER
}

/**
 * Generates up to 3 privacy-preserving SHA-256 lookup tokens from an E.164 or local mobile number:
 * 1. Exact full digits (e.g. "917819065423")
 * 2. Last 10 digits (e.g. "7819065423") for cross-format national matching
 * 3. Dial-code-stripped local number (for 7-9 digit national numbers like Singapore +65)
 *
 * Raw phone numbers remain strictly inside owner-only `/users/{uid}` and are never exposed in `/directory`.
 */
fun computePhoneLookupHashes(phoneNumber: String?): List<String> {
    if (phoneNumber.isNullOrBlank()) return emptyList()
    val trimmed = phoneNumber.trim()
    val allDigits = trimmed.filter { it.isDigit() }
    if (allDigits.length < 7) return emptyList()

    val tokens = linkedSetOf<String>()
    tokens.add(sha256Hex("digits:$allDigits"))

    if (allDigits.length >= 10) {
        tokens.add(sha256Hex("tail10:${allDigits.takeLast(10)}"))
    }

    val matchedDial = SupportedCountryDialCodes
        .sortedByDescending { it.dialCode.length }
        .firstOrNull { trimmed.startsWith(it.dialCode) || allDigits.startsWith(it.dialCode.removePrefix("+")) }
    if (matchedDial != null) {
        val dialDigits = matchedDial.dialCode.removePrefix("+")
        val localDigits = if (allDigits.startsWith(dialDigits)) {
            allDigits.removePrefix(dialDigits)
        } else {
            allDigits
        }
        if (localDigits.length in 7..14 && localDigits != allDigits) {
            tokens.add(sha256Hex("local:$localDigits"))
        }
    }

    return tokens.take(3)
}

/**
 * Computes candidate lookup hashes for a user-entered search string when it looks like a phone number.
 */
fun computePhoneSearchTokens(rawQuery: String): Set<String> {
    val digits = rawQuery.filter { it.isDigit() }
    if (digits.length < 7) return emptySet()

    val candidates = linkedSetOf<String>()
    candidates.add(sha256Hex("digits:$digits"))
    candidates.add(sha256Hex("local:$digits"))
    if (digits.length >= 10) {
        candidates.add(sha256Hex("tail10:${digits.takeLast(10)}"))
    }
    return candidates
}

/**
 * Evaluates whether a directory profile matches a WhatsApp-style search query by display name,
 * `@username`, or mobile number (via privacy-preserving SHA-256 lookup hashes).
 */
fun matchDirectoryProfile(profile: DirectoryProfile, rawQuery: String): DirectoryMatchKind {
    val cleanQuery = rawQuery.trim()
    if (cleanQuery.isEmpty()) return DirectoryMatchKind.NAME_OR_USERNAME

    val handleQuery = cleanQuery.removePrefix("@").lowercase()
    val phoneTokens = computePhoneSearchTokens(cleanQuery)
    if (phoneTokens.isNotEmpty() && profile.phoneLookupHashes.any { it in phoneTokens }) {
        return DirectoryMatchKind.PHONE_NUMBER
    }

    if (profile.username.lowercase().contains(handleQuery) ||
        profile.displayName.contains(cleanQuery, ignoreCase = true)
    ) {
        return DirectoryMatchKind.NAME_OR_USERNAME
    }

    return DirectoryMatchKind.NONE
}

/**
 * Decodes, center-crops to a crisp 256x256 square, and JPEG-compresses a user-selected image
 * into a compact Base64 data URI suitable for real-time cross-device sync in Cloud Firestore.
 */
suspend fun encodeProfilePhotoDataUri(context: Context, uri: Uri): Result<String> =
    withContext(Dispatchers.IO) {
        try {
            val rawBitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val minSide = min(info.size.width, info.size.height).coerceAtLeast(1)
                    val sample = (minSide / 512).coerceAtLeast(1)
                    if (sample > 1) decoder.setTargetSampleSize(sample)
                }
            } else {
                val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, boundsOpts)
                }
                val minSide = min(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
                var sample = 1
                while (minSide / (sample * 2) >= 256) {
                    sample *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOpts)
                } ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected photo."))
            }

            val side = min(rawBitmap.width, rawBitmap.height).coerceAtLeast(1)
            val cropX = ((rawBitmap.width - side) / 2).coerceAtLeast(0)
            val cropY = ((rawBitmap.height - side) / 2).coerceAtLeast(0)
            val square = Bitmap.createBitmap(rawBitmap, cropX, cropY, side, side)
            val targetSize = 256
            val scaled = if (side != targetSize) {
                Bitmap.createScaledBitmap(square, targetSize, targetSize, true)
            } else {
                square
            }

            var quality = 82
            var encoded = ""
            while (quality >= 35) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val bytes = out.toByteArray()
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val candidate = "data:image/jpeg;base64,$b64"
                if (candidate.length <= 80_000) {
                    encoded = candidate
                    break
                }
                quality -= 12
            }

            if (scaled !== square) scaled.recycle()
            if (square !== rawBitmap) square.recycle()
            rawBitmap.recycle()

            if (encoded.isBlank()) {
                return@withContext Result.failure(IllegalArgumentException("Image is too large even after compression."))
            }
            Result.success(encoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

private fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}
