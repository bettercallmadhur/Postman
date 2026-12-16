package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PersonSearch
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.DeviceKeyManager
import com.example.data.LinkedDevice
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.data.UserAccount
import com.example.data.encodeProfilePhotoDataUri
import kotlinx.coroutines.launch
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassButton
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PhoneAuthMode
import com.example.ui.components.PhoneOtpCard
import com.example.ui.components.PostmanAvatar
import com.example.ui.theme.AvatarGradients
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.MonoFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    currentUserId: String,
    userAccountState: UiState<UserAccount?>,
    linkedDevicesState: UiState<List<LinkedDevice>>,
    themeMode: ThemeMode,
    isUpdatingPhoto: Boolean = false,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onUpdateProfile: (String, String, String, Long) -> Unit,
    onUpdateProfilePhoto: (String?) -> Unit,
    onSavePhoneNumber: (String, Boolean) -> Unit,
    onUpdatePrivacy: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onRevokeDevice: (String) -> Unit,
    onFeedback: (String) -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val account = (userAccountState as? UiState.Success)?.data
    val devices = (linkedDevicesState as? UiState.Success)?.data.orEmpty()
    val thisDeviceId = remember(currentUserId) { DeviceKeyManager.currentDeviceId(currentUserId) }
    var showEditProfile by remember { mutableStateOf(false) }
    var showPhoneVerifySheet by remember { mutableStateOf(false) }
    var isEncodingPhoto by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isEncodingPhoto = true
                val encoded = encodeProfilePhotoDataUri(context, uri)
                isEncodingPhoto = false
                encoded.onSuccess { dataUri ->
                    onUpdateProfilePhoto(dataUri)
                }.onFailure { err ->
                    onFeedback(err.localizedMessage ?: "Unable to process selected photo")
                }
            }
        }
    }

    val launchProfilePhotoPicker: () -> Unit = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    val photoBusy = isUpdatingPhoto || isEncodingPhoto

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 118.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Profile, privacy, devices & glass theme",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Profile glass card
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                elevated = true,
                contentPadding = PaddingValues(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .testTag("change_profile_photo_avatar")
                            .clickable(enabled = !photoBusy) { launchProfilePhotoPicker() },
                        contentAlignment = Alignment.Center
                    ) {
                        PostmanAvatar(
                            name = account?.displayName ?: "Postman",
                            colorIndex = account?.avatarColor ?: 0L,
                            size = 64.dp,
                            photoUrl = account?.photoUrl,
                            online = false
                        )
                        if (photoBusy) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhotoCamera,
                                    contentDescription = "Add or change profile photo",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = account?.displayName?.ifBlank { "Postman User" } ?: "Loading...",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "@${account?.username ?: "..."}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = account?.about ?: "Connect. Communicate. Everywhere.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LiquidGlassIconButton(
                        onClick = { showEditProfile = true },
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Edit profile",
                        style = LiquidButtonStyle.PRIMARY,
                        size = 44.dp,
                        modifier = Modifier.testTag("edit_profile_button")
                    )
                }
            }
        }

        // Mobile Number Verification Card
        if (account != null) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (account.phoneVerified) Icons.Rounded.Verified else Icons.Rounded.PhoneAndroid,
                            contentDescription = null,
                            tint = if (account.phoneVerified) LiquidEmerald else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = account.phoneNumber?.ifBlank { "No mobile number linked" } ?: "No mobile number linked",
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when {
                                    account.phoneVerified -> "SMS verified via Firebase Auth"
                                    !account.phoneNumber.isNullOrBlank() -> "Linked to account • SMS verification optional"
                                    else -> "Add or verify your mobile number"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (account.phoneVerified) LiquidEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LiquidGlassButton(
                            onClick = { showPhoneVerifySheet = true },
                            style = if (!account.phoneNumber.isNullOrBlank()) LiquidButtonStyle.GLASS else LiquidButtonStyle.PRIMARY,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            modifier = Modifier.testTag("settings_verify_phone_button")
                        ) {
                            Text(
                                text = if (!account.phoneNumber.isNullOrBlank()) "Manage" else "Add",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }
        }

        // Appearance selector
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LiquidGlassPill(
                            text = "Dark",
                            selected = themeMode == ThemeMode.DARK,
                            icon = Icons.Rounded.DarkMode,
                            onClick = { onChangeThemeMode(ThemeMode.DARK) },
                            modifier = Modifier.weight(1f).testTag("theme_dark_pill")
                        )
                        LiquidGlassPill(
                            text = "Light",
                            selected = themeMode == ThemeMode.LIGHT,
                            icon = Icons.Rounded.LightMode,
                            onClick = { onChangeThemeMode(ThemeMode.LIGHT) },
                            modifier = Modifier.weight(1f).testTag("theme_light_pill")
                        )
                        LiquidGlassPill(
                            text = "Auto",
                            selected = themeMode == ThemeMode.SYSTEM,
                            icon = Icons.Rounded.SettingsBrightness,
                            onClick = { onChangeThemeMode(ThemeMode.SYSTEM) },
                            modifier = Modifier.weight(1f).testTag("theme_system_pill")
                        )
                    }
                }
            }
        }

        // Privacy & Controls
        if (account != null) {
            item {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    contentPadding = PaddingValues(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "Privacy & Presence",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        SettingsToggleRow(
                            icon = Icons.Rounded.Visibility,
                            title = "Online Status",
                            subtitle = "Show live green indicator in chats",
                            checked = account.showOnlineStatus,
                            onCheckedChange = {
                                onUpdatePrivacy(account.readReceiptsEnabled, it, account.discoverable, account.notificationsEnabled)
                            }
                        )
                        SettingsToggleRow(
                            icon = Icons.Rounded.PersonSearch,
                            title = "Directory Discovery",
                            subtitle = "Allow people to find you by @username or mobile",
                            checked = account.discoverable,
                            onCheckedChange = {
                                onUpdatePrivacy(account.readReceiptsEnabled, account.showOnlineStatus, it, account.notificationsEnabled)
                            }
                        )
                        SettingsToggleRow(
                            icon = Icons.Rounded.Notifications,
                            title = "Read Receipts",
                            subtitle = "Send read confirmations when viewing chats",
                            checked = account.readReceiptsEnabled,
                            onCheckedChange = {
                                onUpdatePrivacy(it, account.showOnlineStatus, account.discoverable, account.notificationsEnabled)
                            }
                        )
                    }
                }
            }
        }

        // Cryptographic Identity Fingerprint
        item {
            val fingerprint = account?.publicKeyFingerprint?.ifBlank {
                DeviceKeyManager.getOrCreateDeviceFingerprint(currentUserId)
            } ?: DeviceKeyManager.getOrCreateDeviceFingerprint(currentUserId)

            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                accented = true,
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Device Identity Key (EC P-256)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = fingerprint,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Private key locked in AndroidKeyStore",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LiquidGlassIconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(fingerprint))
                                onFeedback("Key fingerprint copied")
                            },
                            icon = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy fingerprint",
                            size = 40.dp,
                            iconSize = 18.dp
                        )
                    }
                }
            }
        }

        // Linked Devices
        item {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Devices,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Linked Devices (${devices.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (devices.isEmpty()) {
                        Text(
                            text = "Syncing current device session...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        devices.forEach { dev ->
                            val isCurrent = dev.id == thisDeviceId
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = if (isCurrent) LiquidEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isCurrent) "${dev.deviceName} (This device)" else dev.deviceName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = "${dev.platform} • ${dev.publicKeyFingerprint.take(14)}...",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (!isCurrent) {
                                    LiquidGlassIconButton(
                                        onClick = { onRevokeDevice(dev.id) },
                                        icon = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Revoke device",
                                        style = LiquidButtonStyle.DESTRUCTIVE,
                                        size = 38.dp,
                                        iconSize = 18.dp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sign Out
        item {
            LiquidGlassButton(
                onClick = onSignOut,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("sign_out_button"),
                style = LiquidButtonStyle.DESTRUCTIVE,
                shape = RoundedCornerShape(24.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sign Out of Postman")
            }
        }
    }

    if (showEditProfile && account != null) {
        ModalBottomSheet(
            onDismissRequest = { showEditProfile = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            EditProfileSheet(
                account = account,
                photoBusy = photoBusy,
                onPickPhoto = launchProfilePhotoPicker,
                onRemovePhoto = { onUpdateProfilePhoto(null) },
                onSave = { name, handle, about, color ->
                    showEditProfile = false
                    onUpdateProfile(name, handle, about, color)
                }
            )
        }
    }

    if (showPhoneVerifySheet && account != null) {
        ModalBottomSheet(
            onDismissRequest = { showPhoneVerifySheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                PhoneOtpCard(
                    mode = PhoneAuthMode.LINK_ACCOUNT,
                    title = "Mobile Number",
                    subtitle = "Save your number now, or verify with a 6-digit Firebase SMS code",
                    initialPhone = account.phoneNumber.orEmpty(),
                    onAuthenticated = { phoneE164, verified ->
                        showPhoneVerifySheet = false
                        onSavePhoneNumber(phoneE164, verified)
                    },
                    onSaveUnverifiedFallback = { phoneE164 ->
                        showPhoneVerifySheet = false
                        onSavePhoneNumber(phoneE164, false)
                    }
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun EditProfileSheet(
    account: UserAccount,
    photoBusy: Boolean,
    onPickPhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onSave: (String, String, String, Long) -> Unit
) {
    var displayName by remember { mutableStateOf(account.displayName) }
    var username by remember { mutableStateOf(account.username) }
    var about by remember { mutableStateOf(account.about) }
    var colorIndex by remember { mutableLongStateOf(account.avatarColor) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Edit Profile", style = MaterialTheme.typography.headlineSmall)

        // Profile Photo Picker Section
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clickable(enabled = !photoBusy, onClick = onPickPhoto),
                contentAlignment = Alignment.Center
            ) {
                PostmanAvatar(
                    name = displayName.ifBlank { account.displayName },
                    colorIndex = colorIndex,
                    size = 86.dp,
                    photoUrl = account.photoUrl
                )
                if (photoBusy) {
                    Box(
                        modifier = Modifier
                            .size(86.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoCamera,
                            contentDescription = "Choose photo",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LiquidGlassButton(
                    onClick = onPickPhoto,
                    enabled = !photoBusy,
                    loading = photoBusy,
                    style = LiquidButtonStyle.GLASS,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier.testTag("pick_profile_photo_button")
                ) {
                    Icon(Icons.Rounded.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (account.photoUrl.isNullOrBlank()) "Add Photo" else "Change Photo",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                if (!account.photoUrl.isNullOrBlank()) {
                    LiquidGlassButton(
                        onClick = onRemovePhoto,
                        enabled = !photoBusy,
                        style = LiquidButtonStyle.DESTRUCTIVE,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("remove_profile_photo_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Remove", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AvatarGradients.forEachIndexed { idx, pair ->
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(pair.first, pair.second)))
                        .border(
                            width = if (colorIndex == idx.toLong()) 2.5.dp else 1.dp,
                            color = if (colorIndex == idx.toLong()) Color.White else Color.Transparent,
                            shape = CircleShape
                        )
                        .clickable { colorIndex = idx.toLong() }
                )
            }
        }

        OutlinedTextField(
            value = displayName,
            onValueChange = { displayName = it.take(80) },
            label = { Text("Display Name") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("edit_display_name_input")
        )
        OutlinedTextField(
            value = username,
            onValueChange = { username = it.take(40) },
            label = { Text("Username") },
            prefix = { Text("@") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("edit_username_input")
        )
        OutlinedTextField(
            value = about,
            onValueChange = { about = it.take(240) },
            label = { Text("About") },
            maxLines = 2,
            shape = RoundedCornerShape(18.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("edit_about_input")
        )

        LiquidGlassButton(
            onClick = { onSave(displayName, username, about, colorIndex) },
            enabled = displayName.trim().isNotEmpty() && username.trim().length >= 2,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("save_profile_button"),
            style = LiquidButtonStyle.PRIMARY
        ) {
            Text("Save Profile")
        }
    }
}
