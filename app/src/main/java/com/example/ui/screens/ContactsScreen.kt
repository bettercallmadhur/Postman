package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.DeviceContact
import com.example.data.DeviceContactsManager
import com.example.data.DirectoryMatchKind
import com.example.data.DirectoryProfile
import com.example.data.MatchedDeviceContact
import com.example.data.computePhoneSearchTokens
import com.example.data.matchDirectoryProfile
import com.example.ui.components.AmbientGlassBackdrop
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PostmanAvatar
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LocalGlassTokens
import kotlinx.coroutines.delay

/**
 * WhatsApp-style full-screen Select Contact experience with runtime READ_CONTACTS permission flow,
 * privacy-preserving on-device hash matching ("Contacts on Postman"), global directory search,
 * and zero-permission Messages (SMS) invitation ("Invite to Postman").
 */
@Composable
fun ContactsScreen(
    currentUserId: String,
    currentUserName: String,
    currentUserPhoneNumber: String?,
    directoryProfiles: List<DirectoryProfile>,
    blockedUserIds: List<String>,
    onBack: () -> Unit,
    onStartDirectChat: (DirectoryProfile) -> Unit,
    onOpenSavedMessages: () -> Unit,
    onOpenCreateGroup: () -> Unit,
    onLookupDirectory: suspend (String) -> List<DirectoryProfile>,
    onFeedback: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPermission by remember { mutableStateOf(DeviceContactsManager.hasContactsPermission(context)) }
    var permissionDenied by remember { mutableStateOf(false) }
    var isLoadingContacts by remember { mutableStateOf(false) }
    var contactsError by remember { mutableStateOf<String?>(null) }
    var deviceContacts by remember { mutableStateOf<List<DeviceContact>>(emptyList()) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var remoteMatches by remember { mutableStateOf<List<DirectoryProfile>>(emptyList()) }
    var isLookingUpRemote by remember { mutableStateOf(false) }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        permissionDenied = !granted
        if (granted) {
            refreshNonce++
        } else {
            onFeedback("Contacts permission denied. You can enable it anytime in Settings.")
        }
    }

    // Re-check permission automatically when returning from Android App Settings
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowGranted = DeviceContactsManager.hasContactsPermission(context)
                if (nowGranted && !hasPermission) {
                    hasPermission = true
                    permissionDenied = false
                    refreshNonce++
                } else if (!nowGranted && hasPermission) {
                    hasPermission = false
                    deviceContacts = emptyList()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Load full device contact list whenever permission is granted or user taps Refresh
    LaunchedEffect(hasPermission, refreshNonce) {
        if (!hasPermission) {
            deviceContacts = emptyList()
            isLoadingContacts = false
            contactsError = null
            return@LaunchedEffect
        }
        isLoadingContacts = true
        contactsError = null
        DeviceContactsManager.loadDeviceContacts(context)
            .onSuccess { list ->
                deviceContacts = list
            }
            .onFailure { err ->
                contactsError = err.localizedMessage ?: "Unable to read phone contacts"
            }
        isLoadingContacts = false
    }

    // Remote directory search by @username or typed mobile number
    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        val isPhone = computePhoneSearchTokens(trimmed).isNotEmpty()
        val isHandle = trimmed.removePrefix("@").length >= 2
        if (trimmed.isNotEmpty() && (isPhone || isHandle)) {
            delay(260)
            isLookingUpRemote = true
            remoteMatches = onLookupDirectory(trimmed)
                .filter { it.userId != currentUserId && it.userId !in blockedUserIds }
            isLookingUpRemote = false
        } else {
            remoteMatches = emptyList()
            isLookingUpRemote = false
        }
    }

    val matchResult = remember(
        deviceContacts,
        directoryProfiles,
        remoteMatches,
        currentUserId,
        blockedUserIds,
        currentUserPhoneNumber
    ) {
        val mergedDirectory = buildList {
            addAll(directoryProfiles)
            val existingIds = directoryProfiles.mapTo(hashSetOf()) { it.userId }
            remoteMatches.forEach { if (it.userId !in existingIds) add(it) }
        }
        DeviceContactsManager.matchWithDirectory(
            contacts = deviceContacts,
            directoryProfiles = mergedDirectory,
            currentUserId = currentUserId,
            blockedUserIds = blockedUserIds,
            currentUserPhoneNumber = currentUserPhoneNumber
        )
    }

    val queryTrimmed = searchQuery.trim()
    val queryDigits = queryTrimmed.filter { it.isDigit() }

    val filteredOnPostman = remember(matchResult.onPostman, queryTrimmed, queryDigits) {
        if (queryTrimmed.isEmpty()) {
            matchResult.onPostman
        } else {
            matchResult.onPostman.filter { item ->
                val profile = item.postmanProfile
                item.contact.name.contains(queryTrimmed, ignoreCase = true) ||
                    item.contact.phoneNumber.contains(queryTrimmed, ignoreCase = true) ||
                    (queryDigits.length >= 3 && item.contact.normalizedDigits.contains(queryDigits)) ||
                    (profile != null && matchDirectoryProfile(profile, queryTrimmed) != DirectoryMatchKind.NONE)
            }
        }
    }

    val matchedContactProfileIds = remember(matchResult.onPostman) {
        matchResult.onPostman.mapNotNullTo(hashSetOf()) { it.postmanProfile?.userId }
    }

    val otherDirectoryPeople = remember(directoryProfiles, remoteMatches, matchedContactProfileIds, currentUserId, blockedUserIds, queryTrimmed) {
        val merged = linkedMapOf<String, Pair<DirectoryProfile, DirectoryMatchKind>>()
        val candidates = buildList {
            addAll(directoryProfiles)
            addAll(remoteMatches)
        }
        candidates.forEach { profile ->
            if (profile.userId == currentUserId || profile.userId in blockedUserIds) return@forEach
            if (profile.userId in matchedContactProfileIds) return@forEach
            val match = matchDirectoryProfile(profile, queryTrimmed)
            if (queryTrimmed.isEmpty() || match != DirectoryMatchKind.NONE) {
                merged[profile.userId] = profile to match
            }
        }
        merged.values.toList()
    }

    val filteredInviteList = remember(matchResult.inviteList, queryTrimmed, queryDigits) {
        if (queryTrimmed.isEmpty()) {
            matchResult.inviteList
        } else {
            matchResult.inviteList.filter { item ->
                item.contact.name.contains(queryTrimmed, ignoreCase = true) ||
                    item.contact.phoneNumber.contains(queryTrimmed, ignoreCase = true) ||
                    (queryDigits.length >= 3 && item.contact.normalizedDigits.contains(queryDigits))
            }
        }
    }

    val subtitleText = when {
        !hasPermission -> "Connect your phone contacts"
        isLoadingContacts -> "Syncing your contacts..."
        else -> "${deviceContacts.size} contacts • ${matchResult.onPostman.size} on Postman"
    }

    AmbientGlassBackdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(10.dp))

            // Top Liquid Glass Navigation Bar
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                elevated = true,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LiquidGlassIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to chats",
                        size = 44.dp,
                        modifier = Modifier.testTag("contacts_back_button")
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Select contact",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (hasPermission) {
                        LiquidGlassIconButton(
                            onClick = { refreshNonce++ },
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Refresh contacts",
                            size = 42.dp,
                            iconSize = 19.dp,
                            modifier = Modifier.testTag("contacts_refresh_button")
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    LiquidGlassIconButton(
                        onClick = {
                            searchExpanded = !searchExpanded
                            if (!searchExpanded) searchQuery = ""
                        },
                        icon = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = "Search contacts",
                        size = 42.dp,
                        iconSize = 19.dp,
                        modifier = Modifier.testTag("contacts_search_toggle")
                    )
                }
            }

            AnimatedVisibility(
                visible = searchExpanded,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search name, @username, or phone number...") },
                    leadingIcon = { Icon(Icons.Rounded.PersonSearch, contentDescription = null) },
                    trailingIcon = {
                        if (isLookingUpRemote) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(22.dp),
                    colors = glassTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .testTag("contacts_search_input")
                )
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                // Quick WhatsApp-style top actions (New Group + Saved Notes)
                item(key = "quick_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LiquidGlassButton(
                            onClick = onOpenCreateGroup,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contacts_new_group_button"),
                            style = LiquidButtonStyle.GLASS
                        ) {
                            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("New Group")
                        }
                        LiquidGlassButton(
                            onClick = onOpenSavedMessages,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("contacts_saved_notes_button"),
                            style = LiquidButtonStyle.PRIMARY
                        ) {
                            Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Saved Notes")
                        }
                    }
                }

                // Contacts Permission Gate Card when READ_CONTACTS is not yet granted
                if (!hasPermission) {
                    item(key = "contacts_permission_card") {
                        ContactsPermissionCard(
                            wasDenied = permissionDenied,
                            onRequestPermission = {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            onOpenAppSettings = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                ).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }
                        )
                    }
                } else if (isLoadingContacts) {
                    item(key = "contacts_loading") {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(24.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.4.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = "Matching your contacts securely...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else if (contactsError != null) {
                    item(key = "contacts_error") {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Could not load contacts",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = contactsError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                LiquidGlassButton(
                                    onClick = { refreshNonce++ },
                                    style = LiquidButtonStyle.GLASS
                                ) {
                                    Text("Try Again")
                                }
                            }
                        }
                    }
                } else if (deviceContacts.isEmpty()) {
                    item(key = "contacts_empty_device") {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(20.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "No phone contacts found",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Contacts permission is active, but there are no saved contacts with phone numbers on this device yet. Add contacts in your phone's Contacts app and tap Refresh, or search by @username above.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // SECTION 1: Phone Contacts already on Postman (WhatsApp-style instant chat)
                if (hasPermission && filteredOnPostman.isNotEmpty()) {
                    item(key = "section_contacts_on_postman") {
                        SectionHeaderLabel(
                            title = "Contacts on Postman (${filteredOnPostman.size})",
                            accented = true
                        )
                    }
                    items(filteredOnPostman, key = { "on_postman_${it.contact.id}" }) { matched ->
                        val profile = matched.postmanProfile ?: return@items
                        ContactOnPostmanRow(
                            matched = matched,
                            profile = profile,
                            onClick = { onStartDirectChat(profile) }
                        )
                    }
                }

                // SECTION 2: Other discoverable users on Postman (by @username or mobile number)
                if (otherDirectoryPeople.isNotEmpty()) {
                    item(key = "section_other_directory") {
                        SectionHeaderLabel(
                            title = if (hasPermission && filteredOnPostman.isNotEmpty()) {
                                "More People on Postman (${otherDirectoryPeople.size})"
                            } else {
                                "People on Postman (${otherDirectoryPeople.size})"
                            },
                            accented = false
                        )
                    }
                    items(otherDirectoryPeople, key = { "dir_${it.first.userId}" }) { (profile, matchKind) ->
                        DiscoverableDirectoryRow(
                            profile = profile,
                            matchedByPhone = matchKind == DirectoryMatchKind.PHONE_NUMBER,
                            onClick = { onStartDirectChat(profile) }
                        )
                    }
                }

                // SECTION 3: Phone Contacts NOT yet on Postman -> Invite button -> redirects to Messages app
                if (hasPermission && filteredInviteList.isNotEmpty()) {
                    item(key = "section_invite_to_postman") {
                        SectionHeaderLabel(
                            title = "Invite to Postman (${filteredInviteList.size})",
                            accented = false
                        )
                    }
                    items(filteredInviteList, key = { "invite_${it.contact.id}" }) { item ->
                        InviteContactRow(
                            contact = item.contact,
                            onInvite = {
                                val launched = DeviceContactsManager.launchSmsInvite(
                                    context = context,
                                    contact = item.contact,
                                    senderName = currentUserName
                                )
                                if (!launched) {
                                    onFeedback("No messaging app available on this device to send SMS invites")
                                }
                            }
                        )
                    }
                }

                // Empty search results state
                if (queryTrimmed.isNotEmpty() &&
                    filteredOnPostman.isEmpty() &&
                    otherDirectoryPeople.isEmpty() &&
                    filteredInviteList.isEmpty() &&
                    !isLookingUpRemote
                ) {
                    item(key = "no_search_results") {
                        LiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Text(
                                text = "No contacts or Postman users matched \"$queryTrimmed\".",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeaderLabel(
    title: String,
    accented: Boolean
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = if (accented) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 6.dp, start = 4.dp, bottom = 2.dp)
    )
}

@Composable
private fun ContactsPermissionCard(
    wasDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        elevated = true,
        accented = true,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassSurface(
                    shape = CircleShape,
                    accented = true,
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contacts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sync Your Full Contact List",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "See who is on Postman and invite others via Messages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = LiquidEmerald,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Privacy-first: contacts are matched locally using hashes and never uploaded to servers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LiquidGlassButton(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("grant_contacts_permission_button"),
                style = LiquidButtonStyle.PRIMARY
            ) {
                Icon(Icons.Rounded.Contacts, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Allow Contacts Access")
            }

            if (wasDenied) {
                LiquidGlassButton(
                    onClick = onOpenAppSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .testTag("open_app_settings_button"),
                    style = LiquidButtonStyle.GLASS
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open App Settings")
                }
            }
        }
    }
}

@Composable
private fun ContactOnPostmanRow(
    matched: MatchedDeviceContact,
    profile: DirectoryProfile,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contact_on_postman_${profile.userId}")
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        accented = true,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PostmanAvatar(
                name = matched.contact.name,
                colorIndex = profile.avatarColor,
                size = 48.dp,
                photoUrl = profile.photoUrl,
                online = profile.online
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = matched.contact.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(LiquidEmerald.copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "On Postman",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = LiquidEmerald
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "@${profile.username} • ${profile.about.ifBlank { matched.contact.phoneNumber }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChatBubbleOutline,
                contentDescription = "Start chat with ${matched.contact.name}",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun DiscoverableDirectoryRow(
    profile: DirectoryProfile,
    matchedByPhone: Boolean,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("contacts_directory_${profile.userId}")
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        accented = matchedByPhone,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PostmanAvatar(
                name = profile.displayName,
                colorIndex = profile.avatarColor,
                size = 46.dp,
                photoUrl = profile.photoUrl,
                online = profile.online
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = profile.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (matchedByPhone) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(LiquidEmerald.copy(alpha = 0.16f))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneAndroid,
                                contentDescription = null,
                                tint = LiquidEmerald,
                                modifier = Modifier.size(11.dp)
                            )
                            Text(
                                text = "Mobile",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = LiquidEmerald
                            )
                        }
                    }
                }
                Text(
                    text = "@${profile.username} • ${profile.about}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = Icons.Rounded.ChatBubbleOutline,
                contentDescription = "Chat with ${profile.displayName}",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun InviteContactRow(
    contact: DeviceContact,
    onInvite: () -> Unit
) {
    val glass = LocalGlassTokens.current
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("invite_contact_row_${contact.id}")
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onInvite),
        shape = RoundedCornerShape(22.dp),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PostmanAvatar(
                name = contact.name,
                colorIndex = contact.avatarColorIndex,
                size = 46.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = contact.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = contact.phoneNumber,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("invite_button_${contact.id}")
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = if (glass.isDark) 0.22f else 0.14f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(50)
                    )
                    .clickable(role = Role.Button, onClick = onInvite)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sms,
                    contentDescription = "Invite ${contact.name} via Messages",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Invite",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
