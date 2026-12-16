package com.example.data

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Device phonebook entry read strictly on-device with user permission.
 * Raw contact phone numbers are never uploaded to Firestore; matching uses SHA-256 tokens locally.
 */
data class DeviceContact(
    val id: String,
    val name: String,
    val phoneNumber: String,
    val normalizedDigits: String,
    val lookupTokens: Set<String>,
    val avatarColorIndex: Long
)

data class MatchedDeviceContact(
    val contact: DeviceContact,
    val postmanProfile: DirectoryProfile?
) {
    val isOnPostman: Boolean get() = postmanProfile != null
}

data class ContactsMatchResult(
    val onPostman: List<MatchedDeviceContact>,
    val inviteList: List<MatchedDeviceContact>
)

object DeviceContactsManager {

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Reads all contacts with phone numbers from Android's ContactsContract on Dispatchers.IO,
     * deduplicates repeated entries per contact/number, and computes privacy-preserving SHA-256 lookup tokens.
     */
    suspend fun loadDeviceContacts(context: Context): Result<List<DeviceContact>> =
        withContext(Dispatchers.IO) {
            if (!hasContactsPermission(context)) {
                return@withContext Result.failure(SecurityException("Contacts permission not granted."))
            }
            try {
                val projection = arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER
                )
                val sortOrder = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} COLLATE NOCASE ASC"

                val contacts = mutableListOf<DeviceContact>()
                val seenKeys = hashSetOf<String>()

                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    projection,
                    "${ContactsContract.CommonDataKinds.Phone.NUMBER} IS NOT NULL",
                    null,
                    sortOrder
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY)
                    val numberIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    val normIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NORMALIZED_NUMBER)

                    while (cursor.moveToNext()) {
                        val rawNumber = if (numberIdx >= 0) cursor.getString(numberIdx)?.trim().orEmpty() else ""
                        val normNumber = if (normIdx >= 0) cursor.getString(normIdx)?.trim().orEmpty() else ""
                        val displayPhone = rawNumber.ifBlank { normNumber }
                        val digits = (normNumber.ifBlank { rawNumber }).filter { it.isDigit() }
                        if (displayPhone.isBlank() || digits.length < 5) continue

                        val contactId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else ""
                        val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx)?.trim() else null)
                            ?.takeIf { it.isNotBlank() }
                            ?: displayPhone

                        val dedupeTail = if (digits.length >= 10) digits.takeLast(10) else digits
                        val dedupeKey = "${displayName.lowercase()}|$dedupeTail"
                        if (!seenKeys.add(dedupeKey)) continue

                        val tokens = linkedSetOf<String>()
                        tokens.addAll(computePhoneSearchTokens(rawNumber))
                        if (normNumber.isNotBlank()) {
                            tokens.addAll(computePhoneSearchTokens(normNumber))
                        }

                        contacts.add(
                            DeviceContact(
                                id = "${contactId}_$dedupeTail",
                                name = displayName,
                                phoneNumber = displayPhone,
                                normalizedDigits = digits,
                                lookupTokens = tokens,
                                avatarColorIndex = abs(displayName.hashCode() % 6).toLong()
                            )
                        )
                    }
                }

                Result.success(contacts.sortedBy { it.name.lowercase() })
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    /**
     * Matches local device contacts against live Postman directory profiles using SHA-256 phone lookup hashes.
     * Splits results into WhatsApp-style "Contacts on Postman" and "Invite to Postman" lists.
     */
    fun matchWithDirectory(
        contacts: List<DeviceContact>,
        directoryProfiles: List<DirectoryProfile>,
        currentUserId: String,
        blockedUserIds: List<String>,
        currentUserPhoneNumber: String? = null
    ): ContactsMatchResult {
        val ownTokens = computePhoneSearchTokens(currentUserPhoneNumber.orEmpty())
        val hashToProfile = HashMap<String, DirectoryProfile>()
        directoryProfiles.forEach { profile ->
            if (profile.userId != currentUserId && profile.userId !in blockedUserIds) {
                profile.phoneLookupHashes.forEach { hash ->
                    if (hash.isNotBlank()) {
                        hashToProfile.putIfAbsent(hash, profile)
                    }
                }
            }
        }

        val onPostman = mutableListOf<MatchedDeviceContact>()
        val inviteList = mutableListOf<MatchedDeviceContact>()
        val matchedProfileUids = hashSetOf<String>()

        contacts.forEach { contact ->
            if (ownTokens.isNotEmpty() && contact.lookupTokens.any { it in ownTokens }) {
                return@forEach
            }
            val matchedProfile = contact.lookupTokens.firstNotNullOfOrNull { token ->
                hashToProfile[token]
            }
            if (matchedProfile != null) {
                if (matchedProfileUids.add(matchedProfile.userId)) {
                    onPostman.add(MatchedDeviceContact(contact = contact, postmanProfile = matchedProfile))
                }
            } else {
                inviteList.add(MatchedDeviceContact(contact = contact, postmanProfile = null))
            }
        }

        return ContactsMatchResult(
            onPostman = onPostman.sortedBy { it.contact.name.lowercase() },
            inviteList = inviteList.sortedBy { it.contact.name.lowercase() }
        )
    }

    /**
     * Redirects to the device's default Messages (SMS) app with the contact's number and a ready-to-send
     * Postman invite message. Uses zero-permission ACTION_SENDTO intent (Google Play compliant).
     */
    fun launchSmsInvite(context: Context, contact: DeviceContact, senderName: String): Boolean {
        val cleanRecipient = contact.phoneNumber.filter { it.isDigit() || it == '+' }
            .ifBlank { contact.phoneNumber.trim() }
        val senderTag = senderName.trim().takeIf { it.isNotBlank() }?.let { " — $it" }.orEmpty()
        val inviteMessage = "Hey ${contact.name}! Join me on Postman for fast, private end-to-end encrypted messaging.$senderTag"

        val smsToIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:${Uri.encode(cleanRecipient)}")
            putExtra("sms_body", inviteMessage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(smsToIntent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall through to ACTION_VIEW sms: URI
        }

        val smsViewIntent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("sms:${Uri.encode(cleanRecipient)}")
            putExtra("sms_body", inviteMessage)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(smsViewIntent)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall through to generic share chooser
        }

        val fallbackShare = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, inviteMessage)
        }
        return try {
            val chooser = Intent.createChooser(fallbackShare, "Invite ${contact.name} to Postman").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            false
        }
    }
}
