package com.example.data

import android.content.Context
import com.example.R
import com.example.call.AcceptCallResponse
import com.example.call.CallFunctionsClient
import com.example.call.EndCallResponse
import com.example.call.LiveKitTokenResponse
import com.example.call.StartCallResponse
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID
import kotlin.math.abs

class PostmanRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
    private val callFunctionsClient: CallFunctionsClient? = null
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        callFunctionsClient = CallFunctionsClient(context.applicationContext)
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun <T> Flow<T>.logStreamErrors(uid: String, op: OperationType, path: String): Flow<T> =
        catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val toLog = firestoreError ?: (error as? Exception)
            if (toLog != null && auth.currentUser?.uid == uid) {
                handleFirestoreError(toLog, op, path)
            }
            throw error
        }

    // --- BOOTSTRAP PROFILE, DIRECTORY & LINKED DEVICE ---

    suspend fun ensureUserInitialized(
        user: FirebaseUser,
        pendingPhoneNumber: String? = null
    ): Result<UserAccount> {
        val uid = user.uid
        val userPath = "users/$uid"
        val cleanPendingPhone = pendingPhoneNumber?.trim()?.takeIf { it.isNotBlank() }?.take(24)
        return try {
            val currentUid = requireUserId()
            check(currentUid == uid) { "Authenticated UID mismatch." }

            val fingerprint = DeviceKeyManager.getOrCreateDeviceFingerprint(uid)
            val userRef = db.collection("users").document(uid)
            val dirRef = db.collection("directory").document(uid)
            val existingSnap = userRef.get().await()

            val account = if (existingSnap.exists()) {
                val parsed = existingSnap.toObject(
                    UserAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ) ?: UserAccount(userId = uid)
                val authPhone = user.phoneNumber?.take(24)
                val resolvedPhone = authPhone ?: cleanPendingPhone
                val updates = buildMap<String, Any> {
                    if (parsed.publicKeyFingerprint != fingerprint) {
                        put("publicKeyFingerprint", fingerprint)
                    }
                    if (!authPhone.isNullOrBlank() && (parsed.phoneNumber != authPhone || !parsed.phoneVerified)) {
                        put("phoneNumber", authPhone)
                        put("phoneVerified", true)
                    } else if (!cleanPendingPhone.isNullOrBlank() && parsed.phoneNumber != cleanPendingPhone) {
                        put("phoneNumber", cleanPendingPhone)
                        put("phoneVerified", false)
                    }
                }
                if (updates.isNotEmpty()) {
                    userRef.update(updates + ("updatedAt" to FieldValue.serverTimestamp())).await()
                }
                val effectivePhone = resolvedPhone ?: parsed.phoneNumber
                val phoneHashes = computePhoneLookupHashes(effectivePhone)
                val dirSnap = dirRef.get().await()
                if (dirSnap.exists()) {
                    dirRef.update(
                        mapOf(
                            "online" to parsed.showOnlineStatus,
                            "photoUrl" to parsed.photoUrl?.take(100_000),
                            "publicKeyFingerprint" to fingerprint,
                            "phoneLookupHashes" to phoneHashes,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    val dirPayload = buildMap<String, Any?> {
                        put("userId", uid)
                        put("displayName", parsed.displayName.ifBlank { "Postman User" }.take(80))
                        put("username", parsed.username.ifBlank { deriveUsername(user) }.take(40))
                        put("about", parsed.about.take(240))
                        put("avatarColor", parsed.avatarColor.coerceIn(0L, 20L))
                        put("photoUrl", parsed.photoUrl?.take(100_000))
                        put("phoneLookupHashes", phoneHashes)
                        put("discoverable", parsed.discoverable)
                        put("online", parsed.showOnlineStatus)
                        put("publicKeyFingerprint", fingerprint)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }.filterValues { it != null }
                    dirRef.set(dirPayload).await()
                }
                parsed.copy(
                    publicKeyFingerprint = fingerprint,
                    phoneNumber = resolvedPhone ?: parsed.phoneNumber,
                    phoneVerified = if (!authPhone.isNullOrBlank()) true else if (resolvedPhone != null && resolvedPhone != parsed.phoneNumber) false else parsed.phoneVerified
                )
            } else {
                val displayName = (user.displayName?.trim()?.ifBlank { null }
                    ?: user.email?.substringBefore("@")
                    ?: "Postman User").take(80)
                val username = deriveUsername(user)
                val colorIndex = (abs(uid.hashCode()) % 6).toLong()
                val photoUrl = user.photoUrl?.toString()?.take(100_000)

                val authPhone = user.phoneNumber?.take(24)
                val initialPhone = authPhone ?: cleanPendingPhone
                val isPhoneVerified = !authPhone.isNullOrBlank()
                val phoneHashes = computePhoneLookupHashes(initialPhone)
                val userPayload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("email", (user.email ?: "").take(200))
                    put("phoneNumber", initialPhone)
                    put("phoneVerified", isPhoneVerified)
                    put("displayName", displayName)
                    put("username", username)
                    put("about", "Connect. Communicate. Everywhere.")
                    put("avatarColor", colorIndex)
                    put("photoUrl", photoUrl)
                    put("readReceiptsEnabled", true)
                    put("showOnlineStatus", true)
                    put("discoverable", true)
                    put("notificationsEnabled", true)
                    put("blockedUserIds", emptyList<String>())
                    put("publicKeyFingerprint", fingerprint)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }

                val dirPayload = buildMap<String, Any?> {
                    put("userId", uid)
                    put("displayName", displayName)
                    put("username", username)
                    put("about", "Connect. Communicate. Everywhere.")
                    put("avatarColor", colorIndex)
                    put("photoUrl", photoUrl)
                    put("phoneLookupHashes", phoneHashes)
                    put("discoverable", true)
                    put("online", true)
                    put("publicKeyFingerprint", fingerprint)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }.filterValues { it != null }

                userRef.set(userPayload).await()
                dirRef.set(dirPayload).await()

                UserAccount(
                    id = uid,
                    userId = uid,
                    email = user.email ?: "",
                    phoneNumber = initialPhone,
                    phoneVerified = isPhoneVerified,
                    displayName = displayName,
                    username = username,
                    about = "Connect. Communicate. Everywhere.",
                    avatarColor = colorIndex,
                    photoUrl = photoUrl,
                    publicKeyFingerprint = fingerprint
                )
            }

            registerCurrentDevice(uid, fingerprint)
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, userPath)
            Result.failure(e)
        }
    }

    private suspend fun registerCurrentDevice(uid: String, fingerprint: String) {
        val deviceId = DeviceKeyManager.currentDeviceId(uid)
        val deviceRef = db.collection("users").document(uid).collection("devices").document(deviceId)
        val deviceSnap = deviceRef.get().await()
        if (deviceSnap.exists()) {
            deviceRef.update(
                mapOf(
                    "deviceName" to DeviceKeyManager.currentDeviceDisplayName(),
                    "active" to true,
                    "publicKeyFingerprint" to fingerprint,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        } else {
            deviceRef.set(
                mapOf(
                    "deviceName" to DeviceKeyManager.currentDeviceDisplayName(),
                    "platform" to "Android",
                    "publicKeyFingerprint" to fingerprint,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun setOnlineStatus(online: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "directory/$uid"
        return try {
            val dirRef = db.collection("directory").document(uid)
            val snap = dirRef.get().await()
            if (snap.exists()) {
                dirRef.update(
                    mapOf(
                        "online" to online,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- USER PROFILE & LINKED DEVICES ---

    fun observeUserAccount(userId: String): Flow<UserAccount?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Cannot observe another user's private account." }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .logStreamErrors(uid, OperationType.GET, path)
        )
    }

    fun observeLinkedDevices(userId: String): Flow<List<LinkedDevice>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Cannot observe another user's linked devices." }
        val path = "users/$userId/devices"
        emitAll(
            db.collection("users").document(userId).collection("devices")
                .snapshots()
                .map { snap ->
                    snap.toObjects(LinkedDevice::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun updateProfile(
        displayName: String,
        username: String,
        about: String,
        avatarColor: Long
    ): Result<Unit> {
        val cleanName = displayName.trim().take(80)
        val cleanUsername = username.trim().lowercase().replace(Regex("[^a-z0-9_.]"), "").take(40)
        val cleanAbout = about.trim().take(240)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Display name cannot be empty."))
        if (cleanUsername.length < 2) return Result.failure(IllegalArgumentException("Username must be at least 2 characters."))

        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid"
        return try {
            val safeColor = avatarColor.coerceIn(0L, 20L)
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "username" to cleanUsername,
                    "about" to cleanAbout,
                    "avatarColor" to safeColor,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "username" to cleanUsername,
                    "about" to cleanAbout,
                    "avatarColor" to safeColor,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePhoneNumber(phoneNumberE164: String, verified: Boolean): Result<Unit> {
        val cleanPhone = phoneNumberE164.trim().take(24)
        if (cleanPhone.isEmpty()) {
            return Result.failure(IllegalArgumentException("Mobile number cannot be empty."))
        }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid"
        return try {
            val phoneHashes = computePhoneLookupHashes(cleanPhone)
            db.collection("users").document(uid).update(
                mapOf(
                    "phoneNumber" to cleanPhone,
                    "phoneVerified" to verified,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            val dirRef = db.collection("directory").document(uid)
            val dirSnap = dirRef.get().await()
            if (dirSnap.exists()) {
                dirRef.update(
                    mapOf(
                        "phoneLookupHashes" to phoneHashes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePhoto(photoUrlOrDataUri: String?): Result<Unit> {
        val cleanPhoto = photoUrlOrDataUri?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPhoto != null && cleanPhoto.length > 100_000) {
            return Result.failure(IllegalArgumentException("Profile photo exceeds allowed size."))
        }
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid"
        return try {
            val payload: Map<String, Any?> = mapOf(
                "photoUrl" to cleanPhoto,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).update(payload).await()
            val dirRef = db.collection("directory").document(uid)
            val dirSnap = dirRef.get().await()
            if (dirSnap.exists()) {
                dirRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePrivacySettings(
        readReceiptsEnabled: Boolean,
        showOnlineStatus: Boolean,
        discoverable: Boolean,
        notificationsEnabled: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "readReceiptsEnabled" to readReceiptsEnabled,
                    "showOnlineStatus" to showOnlineStatus,
                    "discoverable" to discoverable,
                    "notificationsEnabled" to notificationsEnabled,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            db.collection("directory").document(uid).update(
                mapOf(
                    "discoverable" to discoverable,
                    "online" to showOnlineStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleBlockUser(targetUid: String, currentBlocked: List<String>): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid"
        return try {
            val updated = if (targetUid in currentBlocked) {
                currentBlocked - targetUid
            } else {
                (currentBlocked + targetUid).distinct().take(100)
            }
            db.collection("users").document(uid).update(
                mapOf(
                    "blockedUserIds" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun revokeDevice(deviceId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "users/$uid/devices/$deviceId"
        return try {
            require(deviceId.isNotBlank()) { "Device ID cannot be blank" }
            db.collection("users").document(uid).collection("devices").document(deviceId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- DIRECTORY / CONTACTS ---

    fun observeDirectory(): Flow<List<DirectoryProfile>> = flow {
        val uid = requireUserId()
        val path = "directory"
        emitAll(
            db.collection("directory")
                .whereEqualTo("discoverable", true)
                .snapshots()
                .map { snap ->
                    snap.toObjects(DirectoryProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.displayName.lowercase() }
                }
                .logStreamErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun findDirectoryUsers(rawQuery: String): Result<List<DirectoryProfile>> {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return Result.success(emptyList())
        val path = "directory"
        return try {
            requireUserId()
            val results = linkedMapOf<String, DirectoryProfile>()

            val handle = clean.removePrefix("@").lowercase()
            if (handle.length >= 2 && handle.matches(Regex("^[a-z0-9_.]+$"))) {
                val handleSnap = db.collection("directory")
                    .whereEqualTo("discoverable", true)
                    .whereEqualTo("username", handle)
                    .get()
                    .await()
                handleSnap.toObjects(DirectoryProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { results[it.userId] = it }
            }

            val phoneTokens = computePhoneSearchTokens(clean)
            for (token in phoneTokens) {
                val phoneSnap = db.collection("directory")
                    .whereEqualTo("discoverable", true)
                    .whereArrayContains("phoneLookupHashes", token)
                    .get()
                    .await()
                phoneSnap.toObjects(DirectoryProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .forEach { results[it.userId] = it }
            }

            Result.success(results.values.toList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    // --- CONVERSATIONS ---

    fun observeConversations(userId: String): Flow<List<Conversation>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "conversations"
        emitAll(
            db.collection("conversations")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Conversation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun createDirectConversation(
        currentUser: UserAccount,
        peer: DirectoryProfile
    ): Result<String> {
        val path = "conversations"
        return try {
            val uid = requireUserId()
            val memberUids = if (peer.userId == uid) listOf(uid) else listOf(uid, peer.userId)
            val names = buildMap {
                put(uid, currentUser.displayName.ifBlank { "You" })
                put(peer.userId, peer.displayName.ifBlank { "Postman User" })
            }
            val colors = buildMap {
                put(uid, currentUser.avatarColor)
                put(peer.userId, peer.avatarColor)
            }
            val docRef = db.collection("conversations").document()
            val payload = mapOf(
                "type" to ConversationType.DIRECT.name,
                "title" to if (peer.userId == uid) "Saved Messages" else "",
                "description" to "",
                "memberUids" to memberUids,
                "adminUids" to memberUids,
                "participantNames" to names,
                "participantColors" to colors,
                "lastMessageText" to "",
                "lastMessageSenderId" to "",
                "lastMessageType" to MessageType.TEXT.name,
                "typingUids" to emptyList<String>(),
                "encrypted" to true,
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun createGroupConversation(
        currentUser: UserAccount,
        title: String,
        description: String,
        peers: List<DirectoryProfile>
    ): Result<String> {
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Group name is required."))
        val path = "conversations"
        return try {
            val uid = requireUserId()
            val memberUids = (listOf(uid) + peers.map { it.userId }).distinct().take(50)
            val names = buildMap {
                put(uid, currentUser.displayName.ifBlank { "You" })
                peers.forEach { put(it.userId, it.displayName.ifBlank { "Member" }) }
            }
            val colors = buildMap {
                put(uid, currentUser.avatarColor)
                peers.forEach { put(it.userId, it.avatarColor) }
            }
            val docRef = db.collection("conversations").document()
            val payload = mapOf(
                "type" to ConversationType.GROUP.name,
                "title" to cleanTitle,
                "description" to description.trim().take(300),
                "memberUids" to memberUids,
                "adminUids" to listOf(uid),
                "participantNames" to names,
                "participantColors" to colors,
                "lastMessageText" to "Group created by ${currentUser.displayName.ifBlank { "Admin" }}",
                "lastMessageSenderId" to uid,
                "lastMessageType" to MessageType.SYSTEM.name,
                "typingUids" to emptyList<String>(),
                "encrypted" to true,
                "createdBy" to uid,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateGroupInfo(
        conversationId: String,
        title: String,
        description: String
    ): Result<Unit> {
        val cleanTitle = title.trim().take(100)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Group name cannot be empty."))
        val path = "conversations/$conversationId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId).update(
                mapOf(
                    "title" to cleanTitle,
                    "description" to description.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addGroupMember(
        conversation: Conversation,
        peer: DirectoryProfile
    ): Result<Unit> {
        val path = "conversations/${conversation.id}"
        return try {
            requireUserId()
            if (peer.userId in conversation.memberUids) return Result.success(Unit)
            val updatedMembers = (conversation.memberUids + peer.userId).distinct().take(50)
            val updatedNames = conversation.participantNames.toMutableMap().apply {
                put(peer.userId, peer.displayName.ifBlank { "Member" })
            }
            val updatedColors = conversation.participantColors.toMutableMap().apply {
                put(peer.userId, peer.avatarColor)
            }
            db.collection("conversations").document(conversation.id).update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "participantNames" to updatedNames,
                    "participantColors" to updatedColors,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun removeGroupMember(
        conversation: Conversation,
        targetUid: String
    ): Result<Unit> {
        val path = "conversations/${conversation.id}"
        return try {
            requireUserId()
            val updatedMembers = (conversation.memberUids - targetUid).ifEmpty { return Result.failure(IllegalStateException("Cannot remove the last member.")) }
            val updatedAdmins = (conversation.adminUids - targetUid).ifEmpty { listOf(updatedMembers.first()) }
            db.collection("conversations").document(conversation.id).update(
                mapOf(
                    "memberUids" to updatedMembers,
                    "adminUids" to updatedAdmins,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveGroup(conversation: Conversation): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in."))
        val path = "conversations/${conversation.id}"
        return try {
            val remainingMembers = conversation.memberUids - uid
            if (remainingMembers.isEmpty()) {
                db.collection("conversations").document(conversation.id).delete().await()
            } else {
                val remainingAdmins = (conversation.adminUids - uid).ifEmpty { listOf(remainingMembers.first()) }
                db.collection("conversations").document(conversation.id).update(
                    mapOf(
                        "memberUids" to remainingMembers,
                        "adminUids" to remainingAdmins,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun setTyping(conversation: Conversation, typing: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        val path = "conversations/${conversation.id}"
        return try {
            val updated = if (typing) {
                (conversation.typingUids + uid).distinct().take(20)
            } else {
                conversation.typingUids - uid
            }
            if (updated == conversation.typingUids) return Result.success(Unit)
            db.collection("conversations").document(conversation.id).update(
                mapOf(
                    "typingUids" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun pinMessage(conversationId: String, messageId: String?): Result<Unit> {
        val path = "conversations/$conversationId"
        return try {
            requireUserId()
            val payload: Map<String, Any?> = mapOf(
                "pinnedMessageId" to messageId?.take(128),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("conversations").document(conversationId).update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- MESSAGES ---

    fun observeMessages(conversationId: String, userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "conversations/$conversationId/messages"
        emitAll(
            db.collection("conversations")
                .document(conversationId)
                .collection("messages")
                .whereArrayContains("memberUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun sendMessage(
        conversation: Conversation,
        senderName: String,
        text: String,
        messageType: MessageType = MessageType.TEXT,
        mediaLabel: String? = null,
        mediaUri: String? = null,
        voiceDurationSec: Long = 0L,
        replyTo: ChatMessage? = null
    ): Result<Unit> {
        val cleanText = text.trim().take(2000)
        if (cleanText.isEmpty() && messageType == MessageType.TEXT) {
            return Result.failure(IllegalArgumentException("Message cannot be empty."))
        }
        val cleanMediaUri = mediaUri?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanMediaUri != null && cleanMediaUri.length > 700_000) {
            return Result.failure(IllegalArgumentException("Attachment exceeds cloud sync size limit."))
        }
        val path = "conversations/${conversation.id}/messages"
        return try {
            val uid = requireUserId()
            val msgRef = db.collection("conversations")
                .document(conversation.id)
                .collection("messages")
                .document()
            val clientMsgId = UUID.randomUUID().toString()
            val payload = buildMap<String, Any?> {
                put("conversationId", conversation.id)
                put("senderId", uid)
                put("senderName", senderName.ifBlank { "Postman User" }.take(80))
                put("memberUids", conversation.memberUids.take(50))
                put("text", cleanText)
                put("messageType", messageType.name)
                put("mediaLabel", mediaLabel?.take(200))
                put("mediaUri", cleanMediaUri)
                put("voiceDurationSec", voiceDurationSec.coerceIn(0L, 600L))
                put("replyToMessageId", replyTo?.id?.take(128))
                put("replyToPreview", replyTo?.text?.ifBlank { replyTo.mediaLabel ?: replyTo.messageType }?.take(200))
                put("replyToSender", replyTo?.senderName?.take(80))
                put("reactions", emptyMap<String, String>())
                put("readByUids", listOf(uid))
                put("starredByUids", emptyList<String>())
                put("edited", false)
                put("deleted", false)
                put("clientMessageId", clientMsgId)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }.filterValues { it != null }

            msgRef.set(payload).await()

            val preview = when (messageType) {
                MessageType.TEXT -> cleanText
                MessageType.IMAGE -> cleanText.ifBlank { "Photo • ${mediaLabel ?: "Image"}" }
                MessageType.VOICE -> "Voice message (${voiceDurationSec}s)"
                MessageType.DOCUMENT -> "Document • ${mediaLabel ?: "Attachment"}"
                MessageType.SYSTEM -> cleanText
            }.take(500)

            db.collection("conversations").document(conversation.id).update(
                mapOf(
                    "lastMessageText" to preview,
                    "lastMessageSenderId" to uid,
                    "lastMessageType" to messageType.name,
                    "typingUids" to (conversation.typingUids - uid),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun editMessage(conversationId: String, messageId: String, newText: String): Result<Unit> {
        val clean = newText.trim().take(2000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Edited text cannot be empty."))
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to clean,
                        "edited" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun softDeleteMessage(conversationId: String, messageId: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/$messageId"
        return try {
            requireUserId()
            db.collection("conversations").document(conversationId)
                .collection("messages").document(messageId)
                .update(
                    mapOf(
                        "text" to "This message was deleted",
                        "deleted" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleReaction(conversationId: String, message: ChatMessage, emoji: String): Result<Unit> {
        val path = "conversations/$conversationId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val updated = message.reactions.toMutableMap()
            if (updated[uid] == emoji) {
                updated.remove(uid)
            } else {
                updated[uid] = emoji
            }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "reactions" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleStarMessage(conversationId: String, message: ChatMessage): Result<Unit> {
        val path = "conversations/$conversationId/messages/${message.id}"
        return try {
            val uid = requireUserId()
            val updated = if (uid in message.starredByUids) {
                message.starredByUids - uid
            } else {
                (message.starredByUids + uid).distinct().take(50)
            }
            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "starredByUids" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markMessageRead(conversationId: String, message: ChatMessage): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (uid in message.readByUids) return Result.success(Unit)
        val path = "conversations/$conversationId/messages/${message.id}"
        return try {
            val updated = (message.readByUids + uid).distinct().take(50)
            db.collection("conversations").document(conversationId)
                .collection("messages").document(message.id)
                .update(
                    mapOf(
                        "readByUids" to updated,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- TEMPORARY 24-HOUR STATUS UPDATES ---

    fun observeStatusFeed(userId: String): Flow<List<StatusUpdate>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val publicFlow = db.collection("statuses")
            .whereEqualTo("audience", StatusAudience.PUBLIC.name)
            .snapshots()
            .map { it.toObjects(StatusUpdate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .logStreamErrors(uid, OperationType.LIST, "statuses[PUBLIC]")

        val ownFlow = db.collection("statuses")
            .whereEqualTo("authorId", uid)
            .snapshots()
            .map { it.toObjects(StatusUpdate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .logStreamErrors(uid, OperationType.LIST, "statuses[own]")

        emitAll(
            combine(publicFlow, ownFlow) { publicList, ownList ->
                val now = System.currentTimeMillis()
                (publicList + ownList)
                    .distinctBy { it.id }
                    .filter { it.activeAt(now) }
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
        )
    }

    suspend fun createStatus(
        authorName: String,
        avatarColor: Long,
        text: String,
        backgroundPreset: Long,
        audience: StatusAudience
    ): Result<Unit> {
        val clean = text.trim().take(400)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Status text cannot be empty."))
        val path = "statuses"
        return try {
            val uid = requireUserId()
            val expiresAt = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
            val docRef = db.collection("statuses").document()
            docRef.set(
                mapOf(
                    "authorId" to uid,
                    "authorName" to authorName.ifBlank { "Postman User" }.take(80),
                    "authorAvatarColor" to avatarColor.coerceIn(0L, 20L),
                    "text" to clean,
                    "backgroundPreset" to backgroundPreset.coerceIn(0L, 10L),
                    "audience" to audience.name,
                    "viewerUids" to listOf(uid),
                    "reactions" to emptyMap<String, String>(),
                    "expiresAtMillis" to expiresAt,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordStatusView(status: StatusUpdate): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        if (uid in status.viewerUids || status.resolvedAudience() != StatusAudience.PUBLIC) {
            return Result.success(Unit)
        }
        val path = "statuses/${status.id}"
        return try {
            val updated = (status.viewerUids + uid).distinct().take(100)
            db.collection("statuses").document(status.id).update(
                mapOf(
                    "viewerUids" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun reactToStatus(status: StatusUpdate, emoji: String): Result<Unit> {
        val path = "statuses/${status.id}"
        return try {
            val uid = requireUserId()
            if (status.resolvedAudience() != StatusAudience.PUBLIC) return Result.success(Unit)
            val updated = status.reactions.toMutableMap()
            if (updated[uid] == emoji) updated.remove(uid) else updated[uid] = emoji
            db.collection("statuses").document(status.id).update(
                mapOf(
                    "reactions" to updated,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteStatus(statusId: String): Result<Unit> {
        val path = "statuses/$statusId"
        return try {
            requireUserId()
            db.collection("statuses").document(statusId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- PROTECTED DEVICE FCM TOKENS ---

    suspend fun upsertFcmToken(deviceId: String, token: String): Result<Unit> {
        val cleanToken = token.trim()
        if (cleanToken.length < 20 || cleanToken.length > 512) {
            return Result.failure(IllegalArgumentException("Invalid FCM token."))
        }
        return try {
            val uid = requireUserId()
            val safeDeviceId = deviceId.trim().take(128).ifBlank { DeviceKeyManager.currentDeviceId(uid) }
            val ref = db.collection("users").document(uid)
                .collection("fcmTokens").document(safeDeviceId)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "token" to cleanToken,
                        "deviceId" to safeDeviceId,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "token" to cleanToken,
                        "deviceId" to safeDeviceId,
                        "platform" to "Android",
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/*/fcmTokens")
            Result.failure(e)
        }
    }

    suspend fun deactivateFcmToken(deviceId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            val safeDeviceId = deviceId.trim().take(128).ifBlank { DeviceKeyManager.currentDeviceId(uid) }
            val ref = db.collection("users").document(uid)
                .collection("fcmTokens").document(safeDeviceId)
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "active" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/fcmTokens")
            Result.failure(e)
        }
    }

    // --- SERVER-MANAGED CALL SIGNALING & HISTORY ---

    suspend fun ensureDirectConversationId(
        currentUser: UserAccount,
        peerUid: String,
        peerDisplayName: String,
        peerAvatarColor: Long = 0L
    ): Result<String> {
        return try {
            val uid = requireUserId()
            if (peerUid == uid) {
                return Result.failure(IllegalArgumentException("Cannot call yourself."))
            }
            val existingSnap = db.collection("conversations")
                .whereArrayContains("memberUids", uid)
                .get()
                .await()
            val existing = existingSnap.toObjects(
                Conversation::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ).firstOrNull { conv ->
                conv.resolvedType() == ConversationType.DIRECT &&
                    conv.memberUids.size == 2 &&
                    conv.memberUids.containsAll(listOf(uid, peerUid))
            }
            if (existing != null) {
                return Result.success(existing.id)
            }
            createDirectConversation(
                currentUser = currentUser,
                peer = DirectoryProfile(
                    id = peerUid,
                    userId = peerUid,
                    displayName = peerDisplayName.ifBlank { "Postman User" },
                    avatarColor = peerAvatarColor
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "conversations")
            Result.failure(e)
        }
    }

    fun observeCalls(userId: String): Flow<List<CallSession>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "Authenticated user mismatch." }
        val path = "calls"
        emitAll(
            db.collection("calls")
                .whereArrayContains("participantUids", uid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(CallSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt ?: it.updatedAt ?: Timestamp(0, 0) }
                }
                .logStreamErrors(uid, OperationType.LIST, path)
        )
    }

    suspend fun startCall(
        receiverUid: String,
        conversationId: String,
        callType: CallType
    ): Result<StartCallResponse> {
        val client = callFunctionsClient
            ?: return Result.failure(IllegalStateException("Call backend client is not configured."))
        return try {
            val uid = requireUserId()
            if (receiverUid == uid) {
                return Result.failure(IllegalArgumentException("You cannot call yourself."))
            }
            client.startCall(
                receiverUid = receiverUid,
                conversationId = conversationId,
                callType = callType
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun acceptCall(callId: String): Result<AcceptCallResponse> {
        val client = callFunctionsClient
            ?: return Result.failure(IllegalStateException("Call backend client is not configured."))
        requireUserId()
        return client.acceptCall(callId)
    }

    suspend fun rejectCall(callId: String): Result<String> {
        val client = callFunctionsClient
            ?: return Result.failure(IllegalStateException("Call backend client is not configured."))
        requireUserId()
        return client.rejectCall(callId)
    }

    suspend fun getLiveKitToken(callId: String): Result<LiveKitTokenResponse> {
        val client = callFunctionsClient
            ?: return Result.failure(IllegalStateException("Call backend client is not configured."))
        requireUserId()
        return client.getLiveKitToken(callId)
    }

    suspend fun endCall(callId: String, endReason: String? = null): Result<EndCallResponse> {
        val client = callFunctionsClient
            ?: return Result.failure(IllegalStateException("Call backend client is not configured."))
        requireUserId()
        return client.endCall(callId, endReason)
    }

    suspend fun handleMissedCall(callId: String): Result<String> {
        val client = callFunctionsClient
            ?: return Result.failure(IllegalStateException("Call backend client is not configured."))
        requireUserId()
        return client.handleMissedCall(callId)
    }

    suspend fun deleteCallLog(callId: String): Result<Unit> {
        val path = "calls/$callId"
        return try {
            requireUserId()
            db.collection("calls").document(callId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun deriveUsername(user: FirebaseUser): String {
        val base = (user.email?.substringBefore("@")
            ?: user.displayName
            ?: "user")
            .lowercase()
            .replace(Regex("[^a-z0-9_]"), "")
            .ifBlank { "postman" }
            .take(24)
        val suffix = user.uid.take(4).lowercase()
        return "${base}_$suffix".take(40)
    }
}
