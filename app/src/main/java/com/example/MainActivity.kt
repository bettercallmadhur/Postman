package com.example

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.signOutUser
import com.example.call.ActiveCallForegroundService
import com.example.call.CallE2eeKeyManager
import com.example.call.CallFunctionsClient
import com.example.call.CallNotificationHelper
import com.example.call.CallPermissions
import com.example.call.LiveKitCallManager
import com.example.data.CallStatus
import com.example.data.CallType
import com.example.data.DeviceKeyManager
import com.example.data.DirectoryProfile
import com.example.data.PostmanRepository
import com.example.data.PreferencesRepository
import com.example.data.ThemeMode
import com.example.data.UiState
import com.example.ui.components.AmbientGlassBackdrop
import com.example.ui.components.LiquidButtonStyle
import com.example.ui.components.LiquidGlassBottomDock
import com.example.ui.components.LiquidGlassIconButton
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.NavDestinationItem
import com.example.ui.components.PhoneAuthMode
import com.example.ui.components.PhoneOtpCard
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CallsScreen
import com.example.ui.screens.ChatsScreen
import com.example.ui.screens.ContactsScreen
import com.example.ui.screens.ConversationScreen
import com.example.ui.screens.CreateGroupSheetContent
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SignupStepIndicator
import com.example.ui.screens.UpdatesScreen
import com.example.ui.screens.call.IncomingCallScreen
import com.example.ui.screens.call.OutgoingCallScreen
import com.example.ui.screens.call.VideoCallScreen
import com.example.ui.screens.call.VoiceCallScreen
import com.example.ui.screens.call.countUnseenMissedCalls
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.PostmanTheme
import com.example.viewmodel.PostmanViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val pendingLaunchIntent = MutableStateFlow<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        CallNotificationHelper.ensureChannels(applicationContext)
        pendingLaunchIntent.value = intent

        setContent {
            val context = LocalContext.current
            val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
            val themeMode by prefsRepo.themeMode.collectAsStateWithLifecycle(initialValue = ThemeMode.DARK)
            val launchIntent by pendingLaunchIntent.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()

            PostmanTheme(themeMode = themeMode) {
                PostmanRoot(
                    themeMode = themeMode,
                    launchIntent = launchIntent,
                    onConsumeIntent = { pendingLaunchIntent.value = null },
                    onChangeThemeMode = { mode ->
                        scope.launch { prefsRepo.setThemeMode(mode) }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLaunchIntent.value = intent
    }
}

@Composable
private fun PostmanRoot(
    themeMode: ThemeMode,
    launchIntent: Intent?,
    onConsumeIntent: () -> Unit,
    onChangeThemeMode: (ThemeMode) -> Unit
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(
            onAuthSuccess = {
                currentUser = Firebase.auth.currentUser
            }
        )
    } else {
        val uid = user.uid
        key(uid) {
            PostmanAuthenticatedShell(
                currentUserId = uid,
                currentUserEmail = user.email.orEmpty(),
                themeMode = themeMode,
                launchIntent = launchIntent,
                onConsumeIntent = onConsumeIntent,
                onChangeThemeMode = onChangeThemeMode
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostmanAuthenticatedShell(
    currentUserId: String,
    currentUserEmail: String,
    themeMode: ThemeMode,
    launchIntent: Intent?,
    onConsumeIntent: () -> Unit,
    onChangeThemeMode: (ThemeMode) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: PostmanViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) { "APPLICATION_KEY missing" }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                val functionsClient = CallFunctionsClient(app)
                val liveKitManager = LiveKitCallManager(app)
                val e2eeKeyManager = CallE2eeKeyManager(db)
                PostmanViewModel(
                    repository = PostmanRepository(db, callFunctionsClient = functionsClient),
                    currentUserId = currentUserId,
                    initialPhoneNumber = null,
                    callManager = liveKitManager,
                    e2eeKeyManager = e2eeKeyManager
                )
            }
        }
    )

    val userAccountState by viewModel.userAccountState.collectAsStateWithLifecycle()
    val directoryState by viewModel.directoryState.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val statusesState by viewModel.statusesState.collectAsStateWithLifecycle()
    val callsState by viewModel.callsState.collectAsStateWithLifecycle()
    val linkedDevicesState by viewModel.linkedDevicesState.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val activeCallId by viewModel.activeCallId.collectAsStateWithLifecycle()
    val callMediaState by viewModel.callMediaState.collectAsStateWithLifecycle()
    val localVideoTrack by viewModel.localVideoTrack.collectAsStateWithLifecycle()
    val remoteVideoTrack by viewModel.remoteVideoTrack.collectAsStateWithLifecycle()
    val feedbackMessage by viewModel.feedbackMessage.collectAsStateWithLifecycle()
    val isUpdatingPhoto by viewModel.isUpdatingPhoto.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var showContactsScreen by remember { mutableStateOf(false) }
    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var pendingCallRequest by remember { mutableStateOf<PendingCallRequest?>(null) }
    var pendingAcceptFromNotification by remember { mutableStateOf<PendingAcceptCallRequest?>(null) }
    var promptedNotifPermission by remember(currentUserId) { mutableStateOf(false) }

    val prefsRepo = remember(context) { PreferencesRepository(context.applicationContext) }
    val lastCallsViewedAtMillis by prefsRepo.observeLastCallsViewedAt(currentUserId)
        .collectAsStateWithLifecycle(initialValue = 0L)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val pendingAccept = pendingAcceptFromNotification
        pendingAcceptFromNotification = null
        if (pendingAccept != null) {
            if (CallPermissions.hasRequiredCallPermissions(context, pendingAccept.callType)) {
                viewModel.acceptCall(pendingAccept.callId)
            } else {
                viewModel.showFeedback(
                    if (pendingAccept.callType == CallType.VIDEO) {
                        "Microphone & camera permissions are required to answer video calls"
                    } else {
                        "Microphone permission is required to answer voice calls"
                    }
                )
            }
        }

        val pending = pendingCallRequest
        pendingCallRequest = null
        if (pending != null) {
            if (CallPermissions.hasRequiredCallPermissions(context, pending.callType)) {
                viewModel.startCall(
                    calleeId = pending.calleeId,
                    calleeName = pending.calleeName,
                    callType = pending.callType,
                    conversationId = pending.conversationId
                )
            } else {
                viewModel.showFeedback(
                    if (pending.callType == CallType.VIDEO) {
                        "Microphone & camera permissions are required for video calls"
                    } else {
                        "Microphone permission is required for voice calls"
                    }
                )
            }
        }
    }

    val launchCallWithPermissions: (String, String, CallType, String?) -> Unit = { calleeId, calleeName, callType, convId ->
        if (CallPermissions.hasRequiredCallPermissions(context, callType)) {
            viewModel.startCall(calleeId, calleeName, callType, convId)
        } else {
            pendingCallRequest = PendingCallRequest(calleeId, calleeName, callType, convId)
            callPermissionLauncher.launch(CallPermissions.allPermissionsToRequest(callType))
        }
    }
    val localFingerprint = remember(currentUserId) {
        DeviceKeyManager.getOrCreateDeviceFingerprint(currentUserId)
    }

    val loadedAccount = (userAccountState as? UiState.Success)?.data
    val currentUserPhotoUrl = loadedAccount?.photoUrl
    val isAwaitingProfileInit = userAccountState is UiState.Loading ||
        (userAccountState is UiState.Success && loadedAccount == null)
    val needsPhoneOnboarding = loadedAccount != null && loadedAccount.phoneNumber.isNullOrBlank()

    // Auto-dismiss feedback toast
    LaunchedEffect(feedbackMessage) {
        if (!feedbackMessage.isNullOrBlank()) {
            delay(2800)
            viewModel.clearFeedback()
        }
    }

    val conversations = (conversationsState as? UiState.Success)?.data.orEmpty()
    val directoryProfiles = (directoryState as? UiState.Success)?.data.orEmpty()
    val calls = (callsState as? UiState.Success)?.data.orEmpty()
    val activeConversation = remember(conversations, activeConversationId) {
        activeConversationId?.let { id -> conversations.firstOrNull { it.id == id } }
    }

    // Resolve live incoming or active call session
    val activeCall = remember(calls, activeCallId, currentUserId) {
        val explicit = activeCallId?.let { cid -> calls.firstOrNull { it.resolvedCallId() == cid } }
        val incoming = calls.firstOrNull {
            it.resolvedReceiverUid() == currentUserId && it.resolvedStatus() == CallStatus.RINGING
        }
        val candidate = explicit ?: incoming
        if (candidate != null && (candidate.resolvedStatus() == CallStatus.RINGING || candidate.resolvedStatus() == CallStatus.ACCEPTED)) {
            candidate
        } else {
            null
        }
    }

    // Clear activeCallId automatically when peer terminates call
    LaunchedEffect(activeCall, activeCallId) {
        if (activeCall == null && activeCallId != null) {
            val resolved = calls.firstOrNull { it.resolvedCallId() == activeCallId }
            if (resolved != null && resolved.resolvedStatus() !in listOf(CallStatus.RINGING, CallStatus.ACCEPTED)) {
                viewModel.dismissActiveCallOverlay()
            }
        }
    }

    // Request Android 13+ notification permission after account onboarding completes
    LaunchedEffect(isAwaitingProfileInit, needsPhoneOnboarding, promptedNotifPermission) {
        if (!isAwaitingProfileInit && !needsPhoneOnboarding && !promptedNotifPermission) {
            promptedNotifPermission = true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !CallPermissions.hasNotificationPermission(context)
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // Process deep links from FCM call notifications (open, answer, missed-call history, call back)
    LaunchedEffect(launchIntent, isAwaitingProfileInit, needsPhoneOnboarding) {
        val intent = launchIntent ?: return@LaunchedEffect
        if (isAwaitingProfileInit || needsPhoneOnboarding) return@LaunchedEffect

        val callIdExtra = intent.getStringExtra(CallNotificationHelper.EXTRA_CALL_ID).orEmpty()
        val callTypeExtra = CallType.fromRaw(intent.getStringExtra(CallNotificationHelper.EXTRA_CALL_TYPE))
        when (intent.action) {
            CallNotificationHelper.ACTION_OPEN_CALL -> {
                if (callIdExtra.isNotBlank()) {
                    CallNotificationHelper.cancelIncomingCallNotification(context, callIdExtra)
                    viewModel.focusCall(callIdExtra)
                }
            }

            CallNotificationHelper.ACTION_ANSWER_CALL -> {
                if (callIdExtra.isNotBlank()) {
                    CallNotificationHelper.cancelIncomingCallNotification(context, callIdExtra)
                    viewModel.focusCall(callIdExtra)
                    if (CallPermissions.hasRequiredCallPermissions(context, callTypeExtra)) {
                        viewModel.acceptCall(callIdExtra)
                    } else {
                        pendingAcceptFromNotification = PendingAcceptCallRequest(callIdExtra, callTypeExtra)
                        callPermissionLauncher.launch(CallPermissions.allPermissionsToRequest(callTypeExtra))
                    }
                }
            }

            CallNotificationHelper.ACTION_OPEN_CALL_HISTORY -> {
                selectedTab = 2
            }

            CallNotificationHelper.ACTION_CALLBACK -> {
                val peerUid = intent.getStringExtra(CallNotificationHelper.EXTRA_PEER_UID).orEmpty()
                val peerName = intent.getStringExtra(CallNotificationHelper.EXTRA_PEER_NAME).orEmpty().ifBlank { "Postman User" }
                val convId = intent.getStringExtra(CallNotificationHelper.EXTRA_CONVERSATION_ID)?.takeIf { it.isNotBlank() }
                if (peerUid.isNotBlank()) {
                    launchCallWithPermissions(peerUid, peerName, callTypeExtra, convId)
                }
            }
        }
        onConsumeIntent()
    }

    // Manage lock-screen visibility, keep-screen-on, and native foreground service for active calls
    val activeCallStatus = activeCall?.resolvedStatus()
    val activeCallKey = activeCall?.resolvedCallId()
    LaunchedEffect(activeCallKey, activeCallStatus, currentUserId) {
        val currentCall = activeCall
        if (currentCall != null && activeCallStatus == CallStatus.ACCEPTED) {
            CallNotificationHelper.cancelIncomingCallNotification(context, currentCall.resolvedCallId())
            ActiveCallForegroundService.start(
                context = context,
                callId = currentCall.resolvedCallId(),
                peerName = currentCall.peerName(currentUserId),
                callType = currentCall.resolvedType()
            )
        } else {
            ActiveCallForegroundService.stop(context)
        }
    }

    DisposableEffect(activeCall != null) {
        val activity = context as? Activity
        val showOverLock = activeCall != null
        if (activity != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                activity.setShowWhenLocked(showOverLock)
                activity.setTurnScreenOn(showOverLock)
            }
            if (showOverLock) {
                activity.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
        onDispose {
            if (showOverLock && activity != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    activity.setShowWhenLocked(false)
                    activity.setTurnScreenOn(false)
                }
                activity.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activeCall != null) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> if (activeCall != null) viewModel.setCallBackgrounded(true)
                Lifecycle.Event.ON_START -> viewModel.setCallBackgrounded(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.setCallBackgrounded(false)
        }
    }

    DisposableEffect(currentUserId) {
        onDispose {
            ActiveCallForegroundService.stop(context)
        }
    }

    LaunchedEffect(selectedTab, calls.size, currentUserId) {
        if (selectedTab == 2) {
            prefsRepo.markCallsTabViewed(currentUserId, System.currentTimeMillis())
        }
    }

    val navItems = remember(statusesState, calls, lastCallsViewedAtMillis, currentUserId) {
        val missedCount = countUnseenMissedCalls(calls, currentUserId, lastCallsViewedAtMillis)
        listOf(
            NavDestinationItem("chats", "Chats", Icons.Rounded.ChatBubble, Icons.Outlined.ChatBubbleOutline),
            NavDestinationItem("updates", "Updates", Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome),
            NavDestinationItem("calls", "Calls", Icons.Rounded.Call, Icons.Outlined.Call, badgeCount = missedCount),
            NavDestinationItem("settings", "Settings", Icons.Rounded.Settings, Icons.Outlined.Settings)
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (isAwaitingProfileInit) {
            AmbientGlassBackdrop {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Preparing your account...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (needsPhoneOnboarding) {
            val signedInEmail = loadedAccount?.email?.ifBlank { currentUserEmail } ?: currentUserEmail
            AmbientGlassBackdrop {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 460.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        SignupStepIndicator(currentStep = 2)

                        if (signedInEmail.isNotBlank()) {
                            LiquidGlassSurface(
                                shape = RoundedCornerShape(50),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = LiquidEmerald,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = signedInEmail,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Enter Your Mobile Number",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Step 2 of 2 • Your mobile number is required to complete signup and connect with contacts on Postman.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PhoneOtpCard(
                            mode = PhoneAuthMode.LINK_ACCOUNT,
                            title = "Mobile Number (Required)",
                            subtitle = "Enter your number to finish setting up your Postman account",
                            primarySaveLabel = "Save & Continue",
                            onAuthenticated = { phoneE164, verified ->
                                viewModel.savePhoneNumber(phoneE164, verified)
                            },
                            onSaveUnverifiedFallback = { phoneE164 ->
                                viewModel.savePhoneNumber(phoneE164, false)
                            }
                        )
                        TextButton(
                            onClick = {
                                signOutUser(
                                    credentialManager = credentialManager,
                                    scope = scope,
                                    beforeSignOut = { viewModel.markOfflineBeforeSignOut() }
                                )
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Logout,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Use a different Google account")
                        }
                    }
                }
            }
        } else {
        // Main Tabbed Shell vs Contacts Picker vs Active Conversation Screen
        val activeOverlayKey = when {
            activeConversation != null -> "conv:${activeConversation.id}"
            showContactsScreen -> "contacts"
            else -> "tabs"
        }
        AnimatedContent(
            targetState = activeOverlayKey,
            transitionSpec = {
                if (targetState != "tabs") {
                    (slideInHorizontally(tween(260)) { it / 3 } + fadeIn(tween(240))) togetherWith
                        (fadeOut(tween(180)))
                } else {
                    (fadeIn(tween(220))) togetherWith
                        (slideOutHorizontally(tween(240)) { it / 3 } + fadeOut(tween(180)))
                }
            },
            label = "shell_overlay_transition"
        ) { routeKey ->
            val openedConv = if (routeKey.startsWith("conv:")) {
                val convId = routeKey.removePrefix("conv:")
                conversations.firstOrNull { it.id == convId } ?: activeConversation
            } else {
                null
            }
            if (openedConv != null) {
                val peerUid = openedConv.peerUid(currentUserId)
                val peerProfile = peerUid?.let { uid -> directoryProfiles.firstOrNull { it.userId == uid } }
                ConversationScreen(
                    currentUserId = currentUserId,
                    currentUserPhotoUrl = currentUserPhotoUrl,
                    localFingerprint = localFingerprint,
                    conversation = openedConv,
                    peerProfile = peerProfile,
                    directoryProfiles = directoryProfiles,
                    messagesState = messagesState,
                    onBack = { viewModel.openConversation(null) },
                    onSendMessage = { text, type, label, uri, dur, reply ->
                        viewModel.sendMessage(openedConv, text, type, label, uri, dur, reply)
                    },
                    onEditMessage = { msgId, newText -> viewModel.editMessage(openedConv.id, msgId, newText) },
                    onDeleteMessage = { msgId -> viewModel.deleteMessage(openedConv.id, msgId) },
                    onToggleReaction = { msg, emoji -> viewModel.toggleReaction(openedConv.id, msg, emoji) },
                    onToggleStar = { msg -> viewModel.toggleStarMessage(openedConv.id, msg) },
                    onPinMessage = { msgId -> viewModel.pinMessage(openedConv.id, msgId) },
                    onMarkRead = { msg -> viewModel.markMessageRead(openedConv.id, msg) },
                    onSetTyping = { typing -> viewModel.setTyping(openedConv, typing) },
                    onStartCall = { calleeId, calleeName, type ->
                        launchCallWithPermissions(calleeId, calleeName, type, openedConv.id)
                    },
                    onUpdateGroup = { title, desc -> viewModel.updateGroupInfo(openedConv.id, title, desc) },
                    onAddMember = { peer -> viewModel.addGroupMember(openedConv, peer) },
                    onRemoveMember = { memberUid -> viewModel.removeGroupMember(openedConv, memberUid) },
                    onLeaveGroup = { viewModel.leaveGroup(openedConv) },
                    onFeedback = { viewModel.showFeedback(it) }
                )
            } else if (routeKey == "contacts") {
                val blockedIds = loadedAccount?.blockedUserIds.orEmpty()
                ContactsScreen(
                    currentUserId = currentUserId,
                    currentUserName = loadedAccount?.displayName.orEmpty(),
                    currentUserPhoneNumber = loadedAccount?.phoneNumber,
                    directoryProfiles = directoryProfiles,
                    blockedUserIds = blockedIds,
                    onBack = { showContactsScreen = false },
                    onStartDirectChat = { peer ->
                        showContactsScreen = false
                        viewModel.openOrCreateDirectChat(peer)
                    },
                    onOpenSavedMessages = {
                        showContactsScreen = false
                        viewModel.openSavedMessages()
                    },
                    onOpenCreateGroup = {
                        showContactsScreen = false
                        showCreateGroupSheet = true
                    },
                    onLookupDirectory = { query -> viewModel.lookupDirectoryUsers(query) },
                    onFeedback = { viewModel.showFeedback(it) }
                )
            } else {
                AmbientGlassBackdrop {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                    ) {
                        val isExpanded = maxWidth >= 720.dp
                        val blockedIds = (userAccountState as? UiState.Success)?.data?.blockedUserIds.orEmpty()

                        if (isExpanded) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                // Side glass navigation rail for tablets/foldables
                                LiquidGlassSurface(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .padding(16.dp)
                                        .width(84.dp),
                                    shape = RoundedCornerShape(32.dp),
                                    elevated = true,
                                    contentPadding = PaddingValues(vertical = 20.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxSize(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
                                    ) {
                                        navItems.forEachIndexed { idx, item ->
                                            val selected = selectedTab == idx
                                            LiquidGlassIconButton(
                                                onClick = { selectedTab = idx },
                                                icon = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = item.label,
                                                style = if (selected) LiquidButtonStyle.PRIMARY else LiquidButtonStyle.GLASS,
                                                size = 52.dp
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    Box(modifier = Modifier.widthIn(max = 760.dp).fillMaxSize()) {
                                        TabContentHost(
                                            selectedTab = selectedTab,
                                            currentUserId = currentUserId,
                                            currentUserPhotoUrl = currentUserPhotoUrl,
                                            userAccountState = userAccountState,
                                            directoryState = directoryState,
                                            directoryProfiles = directoryProfiles,
                                            conversationsState = conversationsState,
                                            statusesState = statusesState,
                                            callsState = callsState,
                                            linkedDevicesState = linkedDevicesState,
                                            blockedIds = blockedIds,
                                            themeMode = themeMode,
                                            isUpdatingPhoto = isUpdatingPhoto,
                                            lastCallsViewedAtMillis = lastCallsViewedAtMillis,
                                            onChangeThemeMode = onChangeThemeMode,
                                            onOpenContacts = { showContactsScreen = true },
                                            onStartCallWithPermissions = { calleeId, calleeName, type ->
                                                launchCallWithPermissions(calleeId, calleeName, type, null)
                                            },
                                            onOpenChatWithPeer = { peerId ->
                                                val peer = directoryProfiles.firstOrNull { it.userId == peerId }
                                                    ?: DirectoryProfile(id = peerId, userId = peerId, displayName = "Postman User")
                                                viewModel.openOrCreateDirectChat(peer)
                                            },
                                            viewModel = viewModel,
                                            onSignOut = {
                                                signOutUser(
                                                    credentialManager = credentialManager,
                                                    scope = scope,
                                                    beforeSignOut = { viewModel.markOfflineBeforeSignOut() }
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxSize()) {
                                TabContentHost(
                                    selectedTab = selectedTab,
                                    currentUserId = currentUserId,
                                    currentUserPhotoUrl = currentUserPhotoUrl,
                                    userAccountState = userAccountState,
                                    directoryState = directoryState,
                                    directoryProfiles = directoryProfiles,
                                    conversationsState = conversationsState,
                                    statusesState = statusesState,
                                    callsState = callsState,
                                    linkedDevicesState = linkedDevicesState,
                                    blockedIds = blockedIds,
                                    themeMode = themeMode,
                                    isUpdatingPhoto = isUpdatingPhoto,
                                    lastCallsViewedAtMillis = lastCallsViewedAtMillis,
                                    onChangeThemeMode = onChangeThemeMode,
                                    onOpenContacts = { showContactsScreen = true },
                                    onStartCallWithPermissions = { calleeId, calleeName, type ->
                                        launchCallWithPermissions(calleeId, calleeName, type, null)
                                    },
                                    onOpenChatWithPeer = { peerId ->
                                        val peer = directoryProfiles.firstOrNull { it.userId == peerId }
                                            ?: DirectoryProfile(id = peerId, userId = peerId, displayName = "Postman User")
                                        viewModel.openOrCreateDirectChat(peer)
                                    },
                                    viewModel = viewModel,
                                    onSignOut = {
                                        signOutUser(
                                            credentialManager = credentialManager,
                                            scope = scope,
                                            beforeSignOut = { viewModel.markOfflineBeforeSignOut() }
                                        )
                                    }
                                )
                                LiquidGlassBottomDock(
                                    items = navItems,
                                    selectedIndex = selectedTab,
                                    onSelect = { selectedTab = it },
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                )
                            }
                        }
                    }
                }
            }
        }
        }

        if (showCreateGroupSheet) {
            val blockedIds = loadedAccount?.blockedUserIds.orEmpty()
            val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showCreateGroupSheet = false },
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface
            ) {
                CreateGroupSheetContent(
                    profiles = directoryProfiles.filter { it.userId != currentUserId && it.userId !in blockedIds },
                    onCreate = { title, desc, members ->
                        showCreateGroupSheet = false
                        viewModel.createGroup(title, desc, members)
                    }
                )
            }
        }

        // Full-screen Incoming / Outgoing / Active Call Overlay
        AnimatedVisibility(
            visible = activeCall != null,
            enter = fadeIn(tween(260)) + slideInVertically(tween(280)) { it / 6 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 6 }
        ) {
            activeCall?.let { call ->
                val peerId = call.peerId(currentUserId)
                val callPeerPhoto = if (peerId == currentUserId) {
                    currentUserPhotoUrl
                } else {
                    directoryProfiles.firstOrNull { it.userId == peerId }?.photoUrl
                }
                when (call.resolvedStatus()) {
                    CallStatus.RINGING -> {
                        if (call.resolvedReceiverUid() == currentUserId) {
                            IncomingCallScreen(
                                call = call,
                                currentUserId = currentUserId,
                                peerPhotoUrl = callPeerPhoto,
                                onAccept = { viewModel.acceptCall(call.resolvedCallId()) },
                                onDecline = { viewModel.declineCall(call.resolvedCallId()) }
                            )
                        } else {
                            OutgoingCallScreen(
                                call = call,
                                currentUserId = currentUserId,
                                peerPhotoUrl = callPeerPhoto,
                                onCancelCall = { viewModel.endCall(call.resolvedCallId(), "cancelled") }
                            )
                        }
                    }

                    CallStatus.ACCEPTED -> {
                        if (call.resolvedType() == CallType.VIDEO) {
                            VideoCallScreen(
                                call = call,
                                currentUserId = currentUserId,
                                mediaState = callMediaState,
                                room = viewModel.liveKitRoom,
                                localVideoTrack = localVideoTrack,
                                remoteVideoTrack = remoteVideoTrack,
                                peerPhotoUrl = callPeerPhoto,
                                onToggleMute = { viewModel.toggleCallMicrophone() },
                                onToggleSpeaker = { viewModel.toggleCallSpeakerphone() },
                                onToggleCamera = { viewModel.toggleCallCamera() },
                                onSwitchCamera = { viewModel.switchCallCamera() },
                                onRetryConnect = { viewModel.retryCallMedia(call) },
                                onEndCall = { viewModel.endCall(call.resolvedCallId(), "hangup") }
                            )
                        } else {
                            VoiceCallScreen(
                                call = call,
                                currentUserId = currentUserId,
                                mediaState = callMediaState,
                                peerPhotoUrl = callPeerPhoto,
                                onToggleMute = { viewModel.toggleCallMicrophone() },
                                onToggleSpeaker = { viewModel.toggleCallSpeakerphone() },
                                onRetryConnect = { viewModel.retryCallMedia(call) },
                                onEndCall = { viewModel.endCall(call.resolvedCallId(), "hangup") }
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }

        // Floating Liquid Glass Feedback Toast
        AnimatedVisibility(
            visible = !feedbackMessage.isNullOrBlank(),
            enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { -it },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 12.dp, start = 24.dp, end = 24.dp)
        ) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(50),
                elevated = true,
                accented = true,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(
                    text = feedbackMessage.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun TabContentHost(
    selectedTab: Int,
    currentUserId: String,
    currentUserPhotoUrl: String?,
    userAccountState: UiState<com.example.data.UserAccount?>,
    directoryState: UiState<List<com.example.data.DirectoryProfile>>,
    directoryProfiles: List<com.example.data.DirectoryProfile>,
    conversationsState: UiState<List<com.example.data.Conversation>>,
    statusesState: UiState<List<com.example.data.StatusUpdate>>,
    callsState: UiState<List<com.example.data.CallSession>>,
    linkedDevicesState: UiState<List<com.example.data.LinkedDevice>>,
    blockedIds: List<String>,
    themeMode: ThemeMode,
    isUpdatingPhoto: Boolean,
    lastCallsViewedAtMillis: Long,
    onChangeThemeMode: (ThemeMode) -> Unit,
    onOpenContacts: () -> Unit,
    onStartCallWithPermissions: (String, String, CallType) -> Unit,
    onOpenChatWithPeer: (String) -> Unit,
    viewModel: PostmanViewModel,
    onSignOut: () -> Unit
) {
    AnimatedContent(
        targetState = selectedTab,
        transitionSpec = {
            fadeIn(tween(220)) togetherWith fadeOut(tween(160))
        },
        label = "tab_content"
    ) { tab ->
        when (tab) {
            0 -> ChatsScreen(
                currentUserId = currentUserId,
                currentUserPhotoUrl = currentUserPhotoUrl,
                conversationsState = conversationsState,
                directoryState = directoryState,
                blockedUserIds = blockedIds,
                onOpenConversation = { viewModel.openConversation(it) },
                onStartDirectChat = { viewModel.openOrCreateDirectChat(it) },
                onOpenSavedMessages = { viewModel.openSavedMessages() },
                onCreateGroup = { title, desc, members -> viewModel.createGroup(title, desc, members) },
                onOpenContacts = onOpenContacts,
                onLookupDirectory = { query -> viewModel.lookupDirectoryUsers(query) }
            )
            1 -> UpdatesScreen(
                currentUserId = currentUserId,
                currentUserPhotoUrl = currentUserPhotoUrl,
                directoryProfiles = directoryProfiles,
                statusesState = statusesState,
                onCreateStatus = { text, preset, audience -> viewModel.createStatus(text, preset, audience) },
                onRecordView = { viewModel.recordStatusView(it) },
                onReactStatus = { status, emoji -> viewModel.reactToStatus(status, emoji) },
                onDeleteStatus = { viewModel.deleteStatus(it) }
            )
            2 -> CallsScreen(
                currentUserId = currentUserId,
                callsState = callsState,
                directoryProfiles = directoryProfiles,
                lastCallsViewedAtMillis = lastCallsViewedAtMillis,
                onStartCall = onStartCallWithPermissions,
                onDeleteCall = { viewModel.deleteCallLog(it) },
                onOpenChat = onOpenChatWithPeer
            )
            else -> SettingsScreen(
                currentUserId = currentUserId,
                userAccountState = userAccountState,
                linkedDevicesState = linkedDevicesState,
                themeMode = themeMode,
                isUpdatingPhoto = isUpdatingPhoto,
                onChangeThemeMode = onChangeThemeMode,
                onUpdateProfile = { name, handle, about, color -> viewModel.updateProfile(name, handle, about, color) },
                onUpdateProfilePhoto = { dataUri -> viewModel.updateProfilePhoto(dataUri) },
                onSavePhoneNumber = { phone, verified -> viewModel.savePhoneNumber(phone, verified) },
                onUpdatePrivacy = { rr, online, disc, notif -> viewModel.updatePrivacySettings(rr, online, disc, notif) },
                onRevokeDevice = { viewModel.revokeDevice(it) },
                onFeedback = { viewModel.showFeedback(it) },
                onSignOut = onSignOut
            )
        }
    }
}

private data class PendingCallRequest(
    val calleeId: String,
    val calleeName: String,
    val callType: CallType,
    val conversationId: String?
)

private data class PendingAcceptCallRequest(
    val callId: String,
    val callType: CallType
)
