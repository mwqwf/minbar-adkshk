package com.ali.menbaradkshk.ui.adminbridge

import android.app.Activity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.io.IOException
import kotlinx.coroutines.CancellationException

internal sealed interface AdminGoogleResult {
    data class Issued(val token: String) : AdminGoogleResult
    data object Cancelled : AdminGoogleResult
    data object Unavailable : AdminGoogleResult
    data object NoAccount : AdminGoogleResult
    class NeedsApproval(val identity: String) : AdminGoogleResult
    data object Retry : AdminGoogleResult
    data object TokenRejected : AdminGoogleResult
    data object Blocked : AdminGoogleResult
    data object Misconfigured : AdminGoogleResult
}

/** An identity token goes straight to the existing membership-gated session exchange. */
internal suspend fun signInExistingAdminWithGoogle(
    activity: Activity?,
    webClientId: String,
): AdminGoogleResult {
    if (activity == null || webClientId.isBlank()) return AdminGoogleResult.Unavailable
    return try {
        val option = GetSignInWithGoogleOption.Builder(webClientId).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential !is CustomCredential ||
            credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) return AdminGoogleResult.Unavailable
        val identityToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
        try {
            AdminGoogleResult.Issued(AdminBridgeApi.exchangeIdentity(identityToken))
        } catch (e: AdminBridgeFailure) {
            classifyAdminExchangeFailure(e.statusCode, e.errorCode, identityToken)
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: GetCredentialCancellationException) {
        classifyGoogleCredentialFailure(e::class.java.name, e.type, e.message.orEmpty())
    } catch (e: NoCredentialException) {
        classifyGoogleCredentialFailure(e::class.java.name, e.type, e.message.orEmpty())
    } catch (e: GetCredentialException) {
        classifyGoogleCredentialFailure(e::class.java.name, e.type, e.message.orEmpty())
    } catch (_: IOException) {
        AdminGoogleResult.Retry
    } catch (_: Exception) {
        // Do not expose SDK exception strings or provider response bodies to the user or logs.
        AdminGoogleResult.Unavailable
    }
}
