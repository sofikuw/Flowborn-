package com.example.data.firebase

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class GoogleAuthHelper(private val context: Context) {

    private val auth: FirebaseAuth = Firebase.auth
    private val credentialManager: CredentialManager = CredentialManager.create(context)

    val currentUser: FirebaseUser?
        get() = auth.currentUser

    val authStateFlow: Flow<FirebaseUser?> = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            trySend(firebaseAuth.currentUser)
        }
        auth.addAuthStateListener(listener)
        trySend(auth.currentUser)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun signInInteractive(activityContext: Context): Result<FirebaseUser> {
        return try {
            val webClientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrDefault("")
            if (webClientId.isBlank() || webClientId.startsWith("YOUR_")) {
                return Result.failure(Exception("Google sign-in not configured for this build"))
            }
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()

            val result = credentialManager.getCredential(
                context = activityContext,
                request = request,
            )
            val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            val authResult = auth.signInWithCredential(firebaseCred).await()
            val user = authResult.user ?: error("Sign-in returned no user")
            Result.success(user)
        } catch (e: GetCredentialCancellationException) {
            Result.failure(Exception("Sign-in cancelled"))
        } catch (e: NoCredentialException) {
            Result.failure(Exception("No Google account available on this device"))
        } catch (e: Exception) {
            Log.e("GoogleAuthHelper", "Interactive Google Sign-In failed", e)
            Result.failure(e)
        }
    }

    suspend fun signInWithGitHub(activity: android.app.Activity): Result<FirebaseUser> {
        return try {
            val provider = com.google.firebase.auth.OAuthProvider.newBuilder("github.com")
                .setScopes(listOf("read:user", "user:email"))
                .build()
            val pending = auth.pendingAuthResult
            val authResult = if (pending != null) {
                pending.await()
            } else {
                auth.startActivityForSignInWithProvider(activity, provider).await()
            }
            val user = authResult.user ?: error("GitHub sign-in returned no user")
            Result.success(user)
        } catch (e: Exception) {
            Log.e("GoogleAuthHelper", "GitHub sign-in failed", e)
            Result.failure(Exception(e.message ?: "GitHub sign-in failed"))
        }
    }

    suspend fun attemptSilentSignIn(activityContext: Context): FirebaseUser? {
        if (auth.currentUser != null) return auth.currentUser
        return runCatching {
            val webClientId = runCatching { context.getString(R.string.default_web_client_id) }.getOrDefault("")
            if (webClientId.isBlank() || webClientId.startsWith("YOUR_")) return@runCatching null
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val result = credentialManager.getCredential(activityContext, request)
            val googleCred = GoogleIdTokenCredential.createFrom(result.credential.data)
            val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
            auth.signInWithCredential(firebaseCred).await().user
        }.getOrNull()
    }

    suspend fun signOut() {
        withContext(NonCancellable) {
            auth.signOut()
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }
        }
    }
}
