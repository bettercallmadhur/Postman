package com.example.call

import android.content.Context
import com.example.R
import com.example.data.CallType
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.functions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class StartCallResponse(
    val callId: String,
    val roomName: String,
    val conversationId: String,
    val callType: CallType,
    val status: String,
    val expiresAtMillis: Long
)

data class AcceptCallResponse(
    val callId: String,
    val roomName: String,
    val status: String,
    val alreadyAccepted: Boolean
)

data class LiveKitTokenResponse(
    val token: String,
    val url: String,
    val roomName: String,
    val identity: String,
    val expiresInSeconds: Long
)

data class EndCallResponse(
    val callId: String,
    val status: String,
    val duration: Long,
    val endReason: String
)

/**
 * Pure Kotlin JSON + URL helpers for standalone Spark HTTPS call endpoints.
 */
object CallBackendJsonCodec {
    fun resolveEndpointUrl(baseUrl: String, methodName: String): String {
        val cleanBase = baseUrl.trim().trimEnd('/')
        return "$cleanBase/api/calls/$methodName"
    }

    fun isStandaloneServerConfigured(baseUrl: String): Boolean {
        val clean = baseUrl.trim()
        return clean.startsWith("https://", ignoreCase = true) ||
            clean.startsWith("http://", ignoreCase = true)
    }

    fun encodeJsonObject(payload: Map<String, Any?>): String {
        val sb = StringBuilder()
        writeJsonValue(sb, payload)
        return sb.toString()
    }

    fun parseEnvelope(statusCode: Int, rawBody: String): Result<Map<String, Any?>> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(
                IllegalStateException("Empty response (HTTP $statusCode) from calling server.")
            )
        }
        return try {
            val root = MiniJsonParser(trimmed).parseValue() as? Map<*, *>
                ?: return Result.failure(IllegalStateException("Expected JSON object (HTTP $statusCode)"))
            @Suppress("UNCHECKED_CAST")
            val rootMap = root as Map<String, Any?>
            val errObj = rootMap["error"] as? Map<*, *>
            if (errObj != null) {
                val code = (errObj["code"] as? String).orEmpty().ifBlank { "HTTP_$statusCode" }
                val msg = (errObj["message"] as? String).orEmpty().ifBlank {
                    "Call backend error ($code)"
                }
                return Result.failure(IllegalStateException(msg))
            }
            if (statusCode !in 200..299) {
                return Result.failure(IllegalStateException("Call backend returned HTTP $statusCode"))
            }
            val resultObj = rootMap["result"] as? Map<*, *>
            @Suppress("UNCHECKED_CAST")
            val finalMap = (resultObj ?: rootMap) as Map<String, Any?>
            Result.success(finalMap)
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Malformed server response (HTTP $statusCode): ${e.message}"))
        }
    }

    private fun writeJsonValue(sb: StringBuilder, value: Any?) {
        when (value) {
            null -> sb.append("null")
            is Boolean -> sb.append(if (value) "true" else "false")
            is Number -> sb.append(value.toString())
            is String -> writeJsonString(sb, value)
            is Map<*, *> -> {
                sb.append('{')
                var first = true
                for ((k, v) in value) {
                    if (k == null) continue
                    if (!first) sb.append(',')
                    first = false
                    writeJsonString(sb, k.toString())
                    sb.append(':')
                    writeJsonValue(sb, v)
                }
                sb.append('}')
            }
            is Iterable<*> -> {
                sb.append('[')
                var first = true
                for (item in value) {
                    if (!first) sb.append(',')
                    first = false
                    writeJsonValue(sb, item)
                }
                sb.append(']')
            }
            else -> writeJsonString(sb, value.toString())
        }
    }

    private fun writeJsonString(sb: StringBuilder, text: String) {
        sb.append('"')
        for (ch in text) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append("\\u").append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
    }

    private class MiniJsonParser(private val src: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val c = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '$c' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val out = LinkedHashMap<String, Any?>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return out
            }
            while (true) {
                skipWhitespace()
                if (pos >= src.length || src[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= src.length || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at $pos")
                }
                pos++
                out[key] = parseValue()
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return out
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val out = ArrayList<Any?>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return out
            }
            while (true) {
                out.add(parseValue())
                skipWhitespace()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return out
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                pos += 4
                                sb.append(hex.toInt(16).toChar())
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseLiteral(expected: String, value: Any?): Any? {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Invalid literal at $pos")
            }
            pos += expected.length
            return value
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isDouble = false
            if (pos < src.length && src[pos] == '.') {
                isDouble = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isDouble = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val token = src.substring(start, pos)
            return if (isDouble) token.toDouble() else token.toLong()
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }
    }
}

/**
 * Dual-mode authenticated client for 1-to-1 call signaling and short-lived LiveKit tokens:
 * - Uses the Spark-compatible standalone Node HTTPS server when `R.string.call_backend_url` is set.
 * - Falls back to Firebase Callable Functions (`us-central1`) if `call_backend_url` is blank.
 * No LiveKit API secrets ever exist on Android.
 */
class CallFunctionsClient(
    private val functions: FirebaseFunctions,
    private val backendBaseUrl: String = "",
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        functions = Firebase.functions(context.getString(R.string.firebase_functions_region)),
        backendBaseUrl = context.getString(R.string.call_backend_url).trim(),
        auth = Firebase.auth
    )

    suspend fun startCall(
        receiverUid: String,
        conversationId: String,
        callType: CallType
    ): Result<StartCallResponse> = runBackendCall("startCall", mapOf(
        "receiverUid" to receiverUid,
        "conversationId" to conversationId,
        "callType" to callType.name
    )) { map ->
        StartCallResponse(
            callId = map["callId"] as? String ?: error("Missing callId"),
            roomName = map["roomName"] as? String ?: error("Missing roomName"),
            conversationId = map["conversationId"] as? String ?: conversationId,
            callType = CallType.fromRaw(map["callType"] as? String),
            status = map["status"] as? String ?: "ringing",
            expiresAtMillis = (map["expiresAtMillis"] as? Number)?.toLong() ?: 0L
        )
    }

    suspend fun acceptCall(callId: String): Result<AcceptCallResponse> =
        runBackendCall("acceptCall", mapOf("callId" to callId)) { map ->
            AcceptCallResponse(
                callId = map["callId"] as? String ?: callId,
                roomName = map["roomName"] as? String ?: "",
                status = map["status"] as? String ?: "accepted",
                alreadyAccepted = map["alreadyAccepted"] as? Boolean ?: false
            )
        }

    suspend fun rejectCall(callId: String): Result<String> =
        runBackendCall("rejectCall", mapOf("callId" to callId)) { map ->
            map["status"] as? String ?: "rejected"
        }

    suspend fun getLiveKitToken(callId: String): Result<LiveKitTokenResponse> =
        runBackendCall("getLiveKitToken", mapOf("callId" to callId)) { map ->
            val token = map["token"] as? String ?: error("Missing LiveKit token")
            val url = map["url"] as? String ?: error("Missing LiveKit URL")
            val roomName = map["roomName"] as? String ?: error("Missing roomName")
            val identity = map["identity"] as? String ?: ""
            val expiresIn = (map["expiresInSeconds"] as? Number)?.toLong() ?: 900L
            LiveKitTokenResponse(
                token = token,
                url = url,
                roomName = roomName,
                identity = identity,
                expiresInSeconds = expiresIn
            )
        }

    suspend fun endCall(callId: String, endReason: String? = null): Result<EndCallResponse> {
        val payload = buildMap<String, Any> {
            put("callId", callId)
            if (!endReason.isNullOrBlank()) {
                put("endReason", endReason)
            }
        }
        return runBackendCall("endCall", payload) { map ->
            EndCallResponse(
                callId = map["callId"] as? String ?: callId,
                status = map["status"] as? String ?: "ended",
                duration = (map["duration"] as? Number)?.toLong() ?: 0L,
                endReason = map["endReason"] as? String ?: ""
            )
        }
    }

    suspend fun handleMissedCall(callId: String): Result<String> =
        runBackendCall("handleMissedCall", mapOf("callId" to callId)) { map ->
            map["status"] as? String ?: "missed"
        }

    private suspend fun <T> runBackendCall(
        name: String,
        payload: Map<String, Any>,
        mapper: (Map<*, *>) -> T
    ): Result<T> {
        return if (CallBackendJsonCodec.isStandaloneServerConfigured(backendBaseUrl)) {
            runSparkHttpCall(name, payload, mapper)
        } else {
            runCallableFallback(name, payload, mapper)
        }
    }

    private suspend fun <T> runSparkHttpCall(
        name: String,
        payload: Map<String, Any>,
        mapper: (Map<*, *>) -> T
    ): Result<T> {
        return try {
            val user = auth.currentUser
                ?: return Result.failure(IllegalStateException("Sign in required to place or manage calls."))
            val idToken = user.getIdToken(false).await().token
                ?: return Result.failure(IllegalStateException("Unable to read Firebase Auth token."))

            val endpoint = CallBackendJsonCodec.resolveEndpointUrl(backendBaseUrl, name)
            val requestBody = CallBackendJsonCodec.encodeJsonObject(payload)

            val (statusCode, responseText) = withContext(Dispatchers.IO) {
                val connection = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = HTTP_TIMEOUT_MS
                    readTimeout = HTTP_TIMEOUT_MS
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer $idToken")
                }
                try {
                    connection.outputStream.use { out ->
                        out.write(requestBody.toByteArray(Charsets.UTF_8))
                    }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                    code to body
                } finally {
                    connection.disconnect()
                }
            }

            CallBackendJsonCodec.parseEnvelope(statusCode, responseText).map { map -> mapper(map) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(
                    e.localizedMessage ?: "Unable to reach calling server ($name)."
                )
            )
        }
    }

    private suspend fun <T> runCallableFallback(
        name: String,
        payload: Map<String, Any>,
        mapper: (Map<*, *>) -> T
    ): Result<T> {
        return try {
            val result = functions.getHttpsCallable(name).call(payload).await()
            val map = result.getData() as? Map<*, *>
                ?: return Result.failure(IllegalStateException("Unexpected response from $name"))
            Result.success(mapper(map))
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            val msg = if (e.code == FirebaseFunctionsException.Code.NOT_FOUND) {
                "Calling server not configured. Deploy /server and set call_backend_url in strings.xml."
            } else {
                e.message ?: "Call backend error ($name)"
            }
            Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private companion object {
        const val HTTP_TIMEOUT_MS = 15_000
    }
}
