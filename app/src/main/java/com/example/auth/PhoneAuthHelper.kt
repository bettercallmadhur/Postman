package com.example.auth

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.auth.PhoneAuthOptions
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit

private const val PHONE_AUTH_TAG = "PhoneAuth"

data class CountryDialCode(
    val iso: String,
    val name: String,
    val dialCode: String,
    val flag: String
)

val SupportedCountryDialCodes: List<CountryDialCode> = listOf(
    CountryDialCode("IN", "India", "+91", "🇮🇳"),
    CountryDialCode("US", "United States", "+1", "🇺🇸"),
    CountryDialCode("GB", "United Kingdom", "+44", "🇬🇧"),
    CountryDialCode("CA", "Canada", "+1", "🇨🇦"),
    CountryDialCode("AU", "Australia", "+61", "🇦🇺"),
    CountryDialCode("AE", "United Arab Emirates", "+971", "🇦🇪"),
    CountryDialCode("SG", "Singapore", "+65", "🇸🇬"),
    CountryDialCode("DE", "Germany", "+49", "🇩🇪"),
    CountryDialCode("FR", "France", "+33", "🇫🇷"),
    CountryDialCode("JP", "Japan", "+81", "🇯🇵"),
    CountryDialCode("BR", "Brazil", "+55", "🇧🇷"),
    CountryDialCode("NL", "Netherlands", "+31", "🇳🇱"),
    CountryDialCode("SE", "Sweden", "+46", "🇸🇪"),
    CountryDialCode("KR", "South Korea", "+82", "🇰🇷"),
    CountryDialCode("ZA", "South Africa", "+27", "🇿🇦")
)

fun formatAndValidateE164(dialCode: String, localInput: String): Result<String> {
    val digits = localInput.filter { it.isDigit() }
    if (digits.length < 7 || digits.length > 14) {
        return Result.failure(IllegalArgumentException("Enter a valid mobile number (7–14 digits)."))
    }
    val e164 = "${dialCode.trim()}$digits"
    if (e164.length > 20 || !Regex("^\\+[1-9]\\d{7,14}$").matches(e164)) {
        return Result.failure(IllegalArgumentException("Mobile number must match international format (e.g. +14155550199)."))
    }
    return Result.success(e164)
}

fun requestSmsVerificationCode(
    context: Context,
    phoneNumberE164: String,
    resendToken: PhoneAuthProvider.ForceResendingToken? = null,
    onCodeSent: (verificationId: String, token: PhoneAuthProvider.ForceResendingToken) -> Unit,
    onInstantVerification: (credential: PhoneAuthCredential) -> Unit,
    onFailure: (message: String, providerDisabled: Boolean) -> Unit
) {
    val activity = context.findActivity()
    if (activity == null) {
        onFailure("Unable to start SMS verification without an Activity context.", false)
        return
    }

    val callbacks = object : PhoneAuthProvider.OnVerificationStateChangedCallbacks() {
        override fun onVerificationCompleted(credential: PhoneAuthCredential) {
            Log.d(PHONE_AUTH_TAG, "Phone verification auto-completed by Play Services")
            onInstantVerification(credential)
        }

        override fun onVerificationFailed(e: FirebaseException) {
            Log.w(PHONE_AUTH_TAG, "Phone verification failed: ${e.message}", e)
            val errorCode = (e as? FirebaseAuthException)?.errorCode.orEmpty()
            val msgLower = e.message.orEmpty().lowercase()

            val isBillingError =
                errorCode == "ERROR_BILLING_NOT_ENABLED" ||
                    msgLower.contains("billing")
            val isProviderDisabled =
                !isBillingError && (
                    errorCode == "ERROR_OPERATION_NOT_ALLOWED" ||
                        msgLower.contains("operation is not allowed") ||
                        msgLower.contains("not enabled")
                    )
            val isAppVerificationError =
                errorCode == "ERROR_MISSING_CLIENT_IDENTIFIER" ||
                    msgLower.contains("recaptcha") ||
                    msgLower.contains("app identifier") ||
                    msgLower.contains("play integrity") ||
                    msgLower.contains("web_context") ||
                    msgLower.contains("internal error")

            val codeTag = if (errorCode.isNotBlank()) " ($errorCode)" else ""
            val userMessage = when {
                e is FirebaseAuthInvalidCredentialsException ->
                    "Invalid mobile number format. Check the country code and digits."
                e is FirebaseTooManyRequestsException ->
                    "Too many SMS attempts. Wait a few minutes or configure a Firebase Console test phone number."
                isBillingError ->
                    "Live SMS to this country requires the Firebase Blaze plan$codeTag. You can still test SMS OTP for free by adding a test phone number in Firebase Console (Authentication → Sign-in method → Phone → Phone numbers for testing), or save your number directly below."
                isProviderDisabled ->
                    "Firebase Phone SMS sign-in is not enabled on this project yet$codeTag. Enable Phone in Firebase Console (Authentication → Sign-in method → Phone) to receive live SMS codes, or save your number directly below."
                isAppVerificationError ->
                    "App verification (Play Integrity / reCAPTCHA) is unavailable on this emulator$codeTag. Add a test phone number in Firebase Console (Authentication → Sign-in method → Phone → Phone numbers for testing) to verify via OTP on an emulator, or save your number directly below."
                else ->
                    "${e.localizedMessage ?: "SMS verification could not be started."}$codeTag"
            }
            onFailure(userMessage, isProviderDisabled || isBillingError || isAppVerificationError)
        }

        override fun onCodeSent(
            verificationId: String,
            token: PhoneAuthProvider.ForceResendingToken
        ) {
            Log.d(PHONE_AUTH_TAG, "SMS verification code dispatched")
            onCodeSent(verificationId, token)
        }
    }

    Firebase.auth.useAppLanguage()
    val builder = PhoneAuthOptions.newBuilder(Firebase.auth)
        .setPhoneNumber(phoneNumberE164)
        .setTimeout(60L, TimeUnit.SECONDS)
        .setActivity(activity)
        .setCallbacks(callbacks)

    if (resendToken != null) {
        builder.setForceResendingToken(resendToken)
    }

    PhoneAuthProvider.verifyPhoneNumber(builder.build())
}

suspend fun signInWithPhoneOtp(verificationId: String, smsCode: String): Result<Unit> {
    val cleanCode = smsCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
        return Result.failure(IllegalArgumentException("Enter the 6-digit SMS code."))
    }
    return signInWithPhoneCredential(PhoneAuthProvider.getCredential(verificationId, cleanCode))
}

suspend fun signInWithPhoneCredential(credential: PhoneAuthCredential): Result<Unit> {
    return try {
        Firebase.auth.signInWithCredential(credential).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthInvalidCredentialsException) {
        Result.failure(IllegalArgumentException("Incorrect verification code. Please check the SMS and try again."))
    } catch (e: Exception) {
        Log.e(PHONE_AUTH_TAG, "Phone sign-in failed", e)
        Result.failure(e)
    }
}

suspend fun linkPhoneOtpToCurrentUser(verificationId: String, smsCode: String): Result<Unit> {
    val cleanCode = smsCode.filter { it.isDigit() }
    if (cleanCode.length != 6) {
        return Result.failure(IllegalArgumentException("Enter the 6-digit SMS code."))
    }
    return linkPhoneCredentialToCurrentUser(PhoneAuthProvider.getCredential(verificationId, cleanCode))
}

suspend fun linkPhoneCredentialToCurrentUser(credential: PhoneAuthCredential): Result<Unit> {
    val user = Firebase.auth.currentUser
        ?: return Result.failure(IllegalStateException("You must be signed in before verifying your mobile number."))
    return try {
        user.linkWithCredential(credential).await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: FirebaseAuthInvalidCredentialsException) {
        Result.failure(IllegalArgumentException("Incorrect verification code. Please try again."))
    } catch (e: FirebaseAuthUserCollisionException) {
        // Number already verified on another Firebase identity; update phone number credential on current user instead
        try {
            user.updatePhoneNumber(credential).await()
            Result.success(Unit)
        } catch (updateErr: CancellationException) {
            throw updateErr
        } catch (updateErr: Exception) {
            Result.failure(IllegalStateException("This mobile number is already linked to another Postman account."))
        }
    } catch (e: FirebaseAuthException) {
        if (e.errorCode == "ERROR_PROVIDER_ALREADY_LINKED") {
            try {
                user.updatePhoneNumber(credential).await()
                Result.success(Unit)
            } catch (updateErr: CancellationException) {
                throw updateErr
            } catch (updateErr: Exception) {
                Result.failure(updateErr)
            }
        } else {
            Result.failure(e)
        }
    } catch (e: Exception) {
        Log.e(PHONE_AUTH_TAG, "Phone linking failed", e)
        Result.failure(e)
    }
}
