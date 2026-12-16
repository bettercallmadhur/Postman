package com.example.media

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Encodes chat images, voice notes, and documents into compact Base64 data URIs for
 * real-time cross-device sync via Cloud Firestore, and decodes/materializes them safely on recipients.
 */
object ChatMediaCodec {

    const val MAX_DATA_URI_CHARS = 680_000
    private const val MAX_IMAGE_DATA_URI_CHARS = 520_000
    private const val MAX_RAW_DOCUMENT_BYTES = 480_000
    private const val MAX_RAW_VOICE_BYTES = 480_000

    /**
     * Scales and compresses a user-selected chat photo to a crisp JPEG Base64 data URI
     * suitable for instant real-time Firestore sync across devices.
     */
    suspend fun encodeChatImageDataUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val sourceBitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val src = ImageDecoder.createSource(context.contentResolver, uri)
                    ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        val maxSide = max(info.size.width, info.size.height).coerceAtLeast(1)
                        val sample = (maxSide / 1280).coerceAtLeast(1)
                        if (sample > 1) decoder.setTargetSampleSize(sample)
                    }
                } else {
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, boundsOpts)
                    }
                    val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
                    var sample = 1
                    while (maxSide / (sample * 2) >= 1080) {
                        sample *= 2
                    }
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream, null, decodeOpts)
                    } ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected image."))
                }

                val targetMaxSides = listOf(1080, 820, 640)
                val qualities = listOf(84, 72, 60, 48, 36)
                var encoded = ""

                outer@ for (maxDim in targetMaxSides) {
                    val scaled = scalePreservingAspect(sourceBitmap, maxDim)
                    try {
                        for (q in qualities) {
                            val out = ByteArrayOutputStream()
                            scaled.compress(Bitmap.CompressFormat.JPEG, q, out)
                            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                            val candidate = "data:image/jpeg;base64,$b64"
                            if (candidate.length <= MAX_IMAGE_DATA_URI_CHARS) {
                                encoded = candidate
                                break@outer
                            }
                        }
                    } finally {
                        if (scaled !== sourceBitmap) scaled.recycle()
                    }
                }
                sourceBitmap.recycle()

                if (encoded.isBlank()) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Photo is too large to sync even after compression.")
                    )
                }
                Result.success(encoded)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Encodes a recorded .m4a voice note into a compact data:audio/mp4;base64 URI for cross-device playback.
     */
    suspend fun encodeVoiceNoteDataUri(file: File): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                if (!file.exists() || file.length() <= 0L) {
                    return@withContext Result.failure(IllegalArgumentException("Voice recording is empty."))
                }
                if (file.length() > MAX_RAW_VOICE_BYTES) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Voice note exceeds 480 KB sync limit (keep voice notes under ~2 minutes).")
                    )
                }
                val bytes = file.readBytes()
                val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
                val dataUri = "data:audio/mp4;base64,$b64"
                if (dataUri.length > MAX_DATA_URI_CHARS) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Voice note is too large for instant cloud sync.")
                    )
                }
                Result.success(dataUri)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Encodes a user-selected document (PDF, TXT, DOCX, etc.) up to 480 KB into a Base64 data URI.
     */
    suspend fun encodeDocumentDataUri(context: Context, uri: Uri): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val mimeType = context.contentResolver.getType(uri)
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && it.length <= 80 }
                    ?: "application/octet-stream"

                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var totalRead = 0

                context.contentResolver.openInputStream(uri)?.use { input ->
                    while (true) {
                        val read = input.read(chunk)
                        if (read <= 0) break
                        totalRead += read
                        if (totalRead > MAX_RAW_DOCUMENT_BYTES) {
                            return@withContext Result.failure(
                                IllegalArgumentException("Document is too large for instant cloud sync (max 480 KB).")
                            )
                        }
                        buffer.write(chunk, 0, read)
                    }
                } ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected document."))

                if (totalRead == 0) {
                    return@withContext Result.failure(IllegalArgumentException("Selected document is empty."))
                }

                val b64 = Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP)
                val dataUri = "data:$mimeType;base64,$b64"
                if (dataUri.length > MAX_DATA_URI_CHARS) {
                    return@withContext Result.failure(
                        IllegalArgumentException("Document exceeds cloud sync size limit (max 480 KB).")
                    )
                }
                Result.success(dataUri)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Decodes a Base64 image data URI into a Compose ImageBitmap for instant display.
     */
    fun decodeImageDataUri(mediaUri: String?): ImageBitmap? {
        if (mediaUri.isNullOrBlank() || !mediaUri.startsWith("data:image")) return null
        val commaIdx = mediaUri.indexOf(',')
        if (commaIdx <= 0 || commaIdx >= mediaUri.length - 1) return null
        return try {
            val bytes = Base64.decode(mediaUri.substring(commaIdx + 1), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts MIME type and decodes raw bytes from any Base64 data URI, caching deterministically
     * inside cacheDir/synced_media/ so audio playback and document opening are instant across devices.
     */
    fun materializeDataUriToCache(
        context: Context,
        cacheKey: String,
        mediaUri: String,
        fallbackFileName: String
    ): Result<Pair<File, String>> {
        if (!mediaUri.startsWith("data:")) {
            return Result.failure(IllegalArgumentException("Not a synced data URI."))
        }
        val commaIdx = mediaUri.indexOf(',')
        if (commaIdx <= 0 || commaIdx >= mediaUri.length - 1) {
            return Result.failure(IllegalArgumentException("Malformed media payload."))
        }
        return try {
            val header = mediaUri.substring(5, commaIdx) // e.g. "audio/mp4;base64"
            val mimeType = header.substringBefore(';').ifBlank { "application/octet-stream" }
            val safeKey = cacheKey.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(32).ifBlank { "media" }
            val safeName = fallbackFileName
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(64)
                .ifBlank { "attachment" }

            val dir = File(context.cacheDir, "synced_media").apply { mkdirs() }
            val outFile = File(dir, "${safeKey}_$safeName")
            if (!outFile.exists() || outFile.length() == 0L) {
                val bytes = Base64.decode(mediaUri.substring(commaIdx + 1), Base64.DEFAULT)
                outFile.writeBytes(bytes)
            }
            Result.success(outFile to mimeType)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Opens a cloud-synced document (or legacy local URI) via Android's FileProvider + ACTION_VIEW.
     */
    suspend fun openSyncedDocument(
        context: Context,
        messageId: String,
        mediaUri: String?,
        fileName: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (mediaUri.isNullOrBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Attachment data is unavailable."))
        }
        try {
            val (contentUri, mimeType) = if (mediaUri.startsWith("data:")) {
                val (file, mime) = materializeDataUriToCache(
                    context = context,
                    cacheKey = "doc_$messageId",
                    mediaUri = mediaUri,
                    fallbackFileName = fileName
                ).getOrElse { return@withContext Result.failure(it) }
                val authority = "${context.packageName}.fileprovider"
                FileProvider.getUriForFile(context, authority, file) to mime
            } else {
                val parsed = Uri.parse(mediaUri)
                val mime = context.contentResolver.getType(parsed) ?: "*/*"
                parsed to mime
            }

            withContext(Dispatchers.Main) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(contentUri, mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(viewIntent)
                } catch (_: ActivityNotFoundException) {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(shareIntent, "Open $fileName").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(chooser)
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun scalePreservingAspect(source: Bitmap, maxDimension: Int): Bitmap {
        val w = source.width.coerceAtLeast(1)
        val h = source.height.coerceAtLeast(1)
        val longest = max(w, h)
        if (longest <= maxDimension) return source
        val ratio = maxDimension.toFloat() / longest.toFloat()
        val newW = (w * ratio).roundToInt().coerceAtLeast(1)
        val newH = (h * ratio).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, newW, newH, true)
    }
}
