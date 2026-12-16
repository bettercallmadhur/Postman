package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.auth.CountryDialCode
import com.example.auth.SupportedCountryDialCodes
import com.example.auth.formatAndValidateE164
import com.example.auth.linkPhoneCredentialToCurrentUser
import com.example.auth.linkPhoneOtpToCurrentUser
import com.example.auth.requestSmsVerificationCode
import com.example.auth.signInWithPhoneCredential
import com.example.auth.signInWithPhoneOtp
import com.example.ui.screens.glassTextFieldColors
import com.example.ui.theme.LiquidEmerald
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MonoFontFamily
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class PhoneAuthMode {
    SIGN_IN,
    LINK_ACCOUNT
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhoneOtpCard(
    mode: PhoneAuthMode,
    title: String,
    subtitle: String,
    initialPhone: String = "",
    primarySaveLabel: String = "Save Mobile Number",
    onAuthenticated: (phoneE164: String, verified: Boolean) -> Unit,
    onSaveUnverifiedFallback: ((phoneE164: String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val glass = LocalGlassTokens.current

    val initialCountry = remember(initialPhone) {
        if (initialPhone.startsWith("+")) {
            SupportedCountryDialCodes
                .sortedByDescending { it.dialCode.length }
                .firstOrNull { initialPhone.startsWith(it.dialCode) }
                ?: SupportedCountryDialCodes.first()
        } else {
            SupportedCountryDialCodes.first()
        }
    }
    var selectedCountry by remember(initialPhone) { mutableStateOf(initialCountry) }
    var localNumber by remember(initialPhone) {
        mutableStateOf(
            initialPhone.removePrefix(initialCountry.dialCode).filter { it.isDigit() }
        )
    }
    var showCountryPicker by remember { mutableStateOf(false) }

    var verificationId by remember { mutableStateOf<String?>(null) }
    var resendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var activePhoneE164 by remember { mutableStateOf("") }
    var otpCode by remember { mutableStateOf("") }
    var resendCooldownSec by remember { mutableIntStateOf(0) }

    var isSendingCode by remember { mutableStateOf(false) }
    var isVerifyingCode by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var providerDisabledHint by remember { mutableStateOf(false) }

    LaunchedEffect(resendCooldownSec) {
        if (resendCooldownSec > 0) {
            delay(1000)
            resendCooldownSec -= 1
        }
    }

    fun triggerSmsDispatch(isResend: Boolean) {
        errorMessage = null
        providerDisabledHint = false
        val formatted = formatAndValidateE164(selectedCountry.dialCode, localNumber)
            .getOrElse { err ->
                errorMessage = err.message
                return
            }
        activePhoneE164 = formatted
        isSendingCode = true
        requestSmsVerificationCode(
            context = context,
            phoneNumberE164 = formatted,
            resendToken = if (isResend) resendToken else null,
            onCodeSent = { verId, token ->
                isSendingCode = false
                verificationId = verId
                resendToken = token
                resendCooldownSec = 60
                otpCode = ""
            },
            onInstantVerification = { credential ->
                scope.launch {
                    isSendingCode = false
                    isVerifyingCode = true
                    val result = if (mode == PhoneAuthMode.SIGN_IN) {
                        signInWithPhoneCredential(credential)
                    } else {
                        linkPhoneCredentialToCurrentUser(credential)
                    }
                    isVerifyingCode = false
                    result.onSuccess {
                        onAuthenticated(formatted, true)
                    }.onFailure { err ->
                        errorMessage = err.localizedMessage ?: "Auto-verification failed"
                    }
                }
            },
            onFailure = { msg, disabled ->
                isSendingCode = false
                errorMessage = msg
                providerDisabledHint = disabled
            }
        )
    }

    LiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        elevated = true,
        contentPadding = PaddingValues(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LiquidGlassSurface(
                    shape = RoundedCornerShape(14.dp),
                    accented = true,
                    contentPadding = PaddingValues(10.dp)
                ) {
                    Icon(
                        imageVector = if (verificationId == null) Icons.Rounded.PhoneAndroid else Icons.Rounded.Sms,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedContent(
                targetState = verificationId != null,
                transitionSpec = {
                    if (targetState) {
                        (slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(180)))
                    } else {
                        (slideInHorizontally(tween(240)) { -it / 4 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { it / 4 } + fadeOut(tween(180)))
                    }
                },
                label = "phone_otp_step"
            ) { awaitingOtp ->
                if (!awaitingOtp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MobileNumberInputRow(
                            selectedCountry = selectedCountry,
                            localNumber = localNumber,
                            onLocalNumberChange = { digits ->
                                localNumber = digits
                                errorMessage = null
                            },
                            onOpenCountryPicker = { showCountryPicker = true }
                        )

                        if (mode == PhoneAuthMode.LINK_ACCOUNT && onSaveUnverifiedFallback != null) {
                            LiquidGlassButton(
                                onClick = {
                                    errorMessage = null
                                    val formatted = formatAndValidateE164(selectedCountry.dialCode, localNumber)
                                        .getOrElse { err ->
                                            errorMessage = err.message
                                            return@LiquidGlassButton
                                        }
                                    onSaveUnverifiedFallback(formatted)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("save_mobile_number_button"),
                                style = LiquidButtonStyle.PRIMARY,
                                enabled = localNumber.length >= 7 && !isSendingCode && !isVerifyingCode,
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = primarySaveLabel,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }

                            LiquidGlassButton(
                                onClick = { triggerSmsDispatch(isResend = false) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("send_otp_button"),
                                style = LiquidButtonStyle.GLASS,
                                enabled = localNumber.length >= 7 && !isSendingCode && !isVerifyingCode,
                                loading = isSendingCode || isVerifyingCode,
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Verify with Firebase SMS OTP",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        } else {
                            LiquidGlassButton(
                                onClick = { triggerSmsDispatch(isResend = false) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("send_otp_button"),
                                style = LiquidButtonStyle.PRIMARY,
                                enabled = localNumber.length >= 7 && !isSendingCode && !isVerifyingCode,
                                loading = isSendingCode || isVerifyingCode,
                                shape = RoundedCornerShape(22.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Send SMS Verification Code",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Code sent to $activePhoneE164",
                                style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                color = LiquidEmerald
                            )
                            TextButton(
                                onClick = {
                                    verificationId = null
                                    otpCode = ""
                                    errorMessage = null
                                }
                            ) {
                                Text("Change")
                            }
                        }

                        // Visual 6-digit liquid glass OTP preview cells
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            repeat(6) { idx ->
                                val char = otpCode.getOrNull(idx)?.toString() ?: ""
                                val filled = char.isNotEmpty()
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (filled) glass.accentTint else glass.surfaceFill
                                        )
                                        .border(
                                            width = if (filled) 1.4.dp else 1.dp,
                                            color = if (filled) MaterialTheme.colorScheme.primary else glass.borderTop.copy(alpha = 0.45f),
                                            shape = RoundedCornerShape(14.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = char,
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = otpCode,
                            onValueChange = { input ->
                                otpCode = input.filter { it.isDigit() }.take(6)
                                errorMessage = null
                            },
                            label = { Text("Enter 6-digit SMS OTP") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            shape = RoundedCornerShape(18.dp),
                            colors = glassTextFieldColors(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("otp_code_input")
                        )

                        LiquidGlassButton(
                            onClick = {
                                val verId = verificationId ?: return@LiquidGlassButton
                                errorMessage = null
                                scope.launch {
                                    isVerifyingCode = true
                                    val result = if (mode == PhoneAuthMode.SIGN_IN) {
                                        signInWithPhoneOtp(verId, otpCode)
                                    } else {
                                        linkPhoneOtpToCurrentUser(verId, otpCode)
                                    }
                                    isVerifyingCode = false
                                    result.onSuccess {
                                        onAuthenticated(activePhoneE164, true)
                                    }.onFailure { err ->
                                        errorMessage = err.localizedMessage ?: "Invalid verification code"
                                    }
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("verify_otp_button"),
                            style = LiquidButtonStyle.EMERALD,
                            enabled = otpCode.length == 6 && !isVerifyingCode,
                            loading = isVerifyingCode,
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Verify & Authenticate", style = MaterialTheme.typography.labelLarge)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            TextButton(
                                onClick = { triggerSmsDispatch(isResend = true) },
                                enabled = resendCooldownSec == 0 && !isSendingCode
                            ) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (resendCooldownSec > 0) "Resend code in ${resendCooldownSec}s" else "Resend SMS code"
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = !errorMessage.isNullOrBlank()) {
                LiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        if (providerDisabledHint && onSaveUnverifiedFallback != null && activePhoneE164.isNotBlank()) {
                            LiquidGlassButton(
                                onClick = { onSaveUnverifiedFallback(activePhoneE164) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("save_unverified_phone_button"),
                                style = LiquidButtonStyle.GLASS
                            ) {
                                Text(
                                    text = "Save $activePhoneE164 & Verify Later",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCountryPicker) {
        CountryCodePickerSheet(
            selectedCountry = selectedCountry,
            onSelect = {
                selectedCountry = it
                showCountryPicker = false
            },
            onDismiss = { showCountryPicker = false }
        )
    }
}

@Composable
fun MobileNumberInputRow(
    selectedCountry: CountryDialCode,
    localNumber: String,
    onLocalNumberChange: (String) -> Unit,
    onOpenCountryPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalGlassTokens.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .height(56.dp)
                .testTag("country_code_picker_button")
                .clip(RoundedCornerShape(18.dp))
                .background(glass.surfaceFill)
                .border(
                    width = 1.dp,
                    color = glass.borderTop.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(18.dp)
                )
                .clickable(onClick = onOpenCountryPicker)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${selectedCountry.flag} ${selectedCountry.dialCode}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Icon(
                    imageVector = Icons.Rounded.ArrowDropDown,
                    contentDescription = "Select country code",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        OutlinedTextField(
            value = localNumber,
            onValueChange = { input ->
                onLocalNumberChange(input.filter { it.isDigit() }.take(14))
            },
            label = { Text("Mobile Number") },
            placeholder = { Text("9876543210") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            shape = RoundedCornerShape(18.dp),
            colors = glassTextFieldColors(),
            modifier = Modifier
                .weight(1f)
                .testTag("mobile_number_input")
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountryCodePickerSheet(
    selectedCountry: CountryDialCode,
    onSelect: (CountryDialCode) -> Unit,
    onDismiss: () -> Unit
) {
    var countrySearch by remember { mutableStateOf("") }
    val filteredCountries = remember(countrySearch) {
        SupportedCountryDialCodes.filter {
            countrySearch.isBlank() ||
                it.name.contains(countrySearch, ignoreCase = true) ||
                it.dialCode.contains(countrySearch)
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Select Country Code", style = MaterialTheme.typography.headlineSmall)
            OutlinedTextField(
                value = countrySearch,
                onValueChange = { countrySearch = it },
                placeholder = { Text("Search country or code...") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = glassTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredCountries, key = { "${it.iso}_${it.dialCode}" }) { item ->
                    CountryRowItem(
                        country = item,
                        selected = item == selectedCountry,
                        onClick = { onSelect(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CountryRowItem(
    country: CountryDialCode,
    selected: Boolean,
    onClick: () -> Unit
) {
    LiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        accented = selected,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = country.flag, fontSize = 20.sp)
                Spacer(Modifier.width(12.dp))
                Text(
                    text = country.name,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = country.dialCode,
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.End
            )
        }
    }
}
