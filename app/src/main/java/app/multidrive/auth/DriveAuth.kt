package app.multidrive.auth

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.multidrive.drive.TokenProvider
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.identity.RevokeAccessRequest
import com.google.android.gms.common.AccountPicker
import com.google.android.gms.common.api.Scope
import java.io.IOException
import kotlinx.coroutines.tasks.await

private const val ACCOUNT_TYPE = "com.google"
private val SCOPES = listOf(Scope("https://www.googleapis.com/auth/drive"))

/** The user has to approve access on screen before a token can be issued. */
class ConsentRequiredException(val account: String, val pendingIntent: PendingIntent?) :
    IOException("$account needs to be reconnected")

class DriveAuth(context: Context) : TokenProvider {
    private val client = Identity.getAuthorizationClient(context.applicationContext)

    /** System dialog listing the Google accounts on the phone, with an option to add another. */
    fun chooseAccountIntent(): Intent = AccountPicker.newChooseAccountIntent(
        AccountPicker.AccountChooserOptions.Builder()
            .setAllowableAccountsTypes(listOf(ACCOUNT_TYPE))
            .setAlwaysShowAccountPicker(true)
            .build(),
    )

    suspend fun authorize(email: String): AuthorizationResult = client.authorize(
        AuthorizationRequest.builder()
            .setRequestedScopes(SCOPES)
            .setAccount(Account(email, ACCOUNT_TYPE))
            .build(),
    ).await()

    /** Reads the outcome of the consent screen. Throws if the user declined. */
    fun resultFrom(data: Intent?): AuthorizationResult = client.getAuthorizationResultFromIntent(data)

    // Play services caches and refreshes tokens, so ask each time and keep none here.
    override suspend fun token(account: String): String {
        val result = authorize(account)
        if (result.hasResolution()) throw ConsentRequiredException(account, result.pendingIntent)
        return result.accessToken ?: throw IOException("No access token for $account")
    }

    override suspend fun invalidate(account: String, token: String) {
        client.clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
    }

    suspend fun revoke(email: String) {
        client.revokeAccess(
            RevokeAccessRequest.builder()
                .setAccount(Account(email, ACCOUNT_TYPE))
                .setScopes(SCOPES)
                .build(),
        ).await()
    }
}
