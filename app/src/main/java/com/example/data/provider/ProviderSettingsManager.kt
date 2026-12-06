package com.example.data.provider

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.BuildConfig
import com.example.data.local.SettingsPreferences
import com.example.data.local.UserSettings
import com.example.data.remote.NetworkClient
import com.example.domain.model.ApiProvider
import com.example.domain.model.ProviderAuthState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

@Serializable
private data class OAuthTokenResponse(
    val access_token: String = "",
    val refresh_token: String? = null,
    val expires_in: Long = 3600L,
    val token_type: String? = null,
)

class ProviderSettingsManager(
    private val context: Context,
    private val settingsPreferences: SettingsPreferences,
    private val httpClient: OkHttpClient,
) {
    private val prefs = context.getSharedPreferences("flowborn_provider_secure_prefs", Context.MODE_PRIVATE)
    private val json = NetworkClient.json

    val settingsFlow: Flow<UserSettings> = settingsPreferences.settingsFlow

    private val _authStateMap = MutableStateFlow(loadInitialAuthStates())
    val authStateMap: StateFlow<Map<ApiProvider, ProviderAuthState>> = _authStateMap.asStateFlow()

    suspend fun setActiveProvider(provider: ApiProvider) = settingsPreferences.setActiveProvider(provider)
    suspend fun setPreferredProvider(provider: ApiProvider) = settingsPreferences.setPreferredProvider(provider)
    suspend fun setAutoFallbackEnabled(enabled: Boolean) = settingsPreferences.setAutoFallbackEnabled(enabled)

    fun getAccessToken(provider: ApiProvider): String? {
        val expiresAt = prefs.getLong("${provider.id}_expires", 0L)
        if (expiresAt in 1 until System.currentTimeMillis()) {
            return null
        }
        return decrypt(prefs.getString("${provider.id}_access", null))
    }

    fun getProviderUserId(provider: ApiProvider): String? =
        prefs.getString("${provider.id}_user_id", null)?.takeIf { it.isNotBlank() }

    fun saveProviderUserId(provider: ApiProvider, userId: String) {
        if (userId.isNotBlank()) {
            prefs.edit().putString("${provider.id}_user_id", userId).apply()
        }
    }

    fun getCustomOAuthClientId(provider: ApiProvider): String =
        prefs.getString("${provider.id}_custom_client_id", null).orEmpty()

    fun saveCustomOAuthClientId(provider: ApiProvider, clientId: String) {
        val clean = clientId.trim()
        if (clean.isBlank()) {
            prefs.edit().remove("${provider.id}_custom_client_id").apply()
        } else {
            prefs.edit().putString("${provider.id}_custom_client_id", clean).apply()
        }
    }

    fun getEffectiveClientId(provider: ApiProvider): String = when (provider) {
        ApiProvider.ANILIST -> getCustomOAuthClientId(ApiProvider.ANILIST).ifBlank { BuildConfig.ANILIST_CLIENT_ID }
        ApiProvider.MAL -> getCustomOAuthClientId(ApiProvider.MAL).ifBlank { BuildConfig.MAL_CLIENT_ID }
        ApiProvider.KITSU -> ""
    }

    fun getKitsuUsername(): String = prefs.getString("KITSU_username", "").orEmpty()

    fun hasMalOfficialConfig(): Boolean =
        getEffectiveClientId(ApiProvider.MAL).isNotBlank() || !getAccessToken(ApiProvider.MAL).isNullOrBlank()

    fun buildAniListOAuthUrl(clientIdOverride: String? = null): String? {
        val clientId = clientIdOverride?.trim()?.ifBlank { null }
            ?: getEffectiveClientId(ApiProvider.ANILIST)
        if (clientId.isBlank()) return null
        return "https://anilist.co/api/v2/oauth/authorize?client_id=$clientId&response_type=token"
    }

    fun buildMalPkceAuthUrl(clientIdOverride: String? = null): String? {
        val clientId = clientIdOverride?.trim()?.ifBlank { null }
            ?: getEffectiveClientId(ApiProvider.MAL)
        if (clientId.isBlank()) return null
        val verifier = generatePkceVerifier()
        prefs.edit().putString("MAL_pending_verifier", verifier).apply()
        return Uri.Builder()
            .scheme("https")
            .authority("myanimelist.net")
            .appendEncodedPath("v1/oauth2/authorize")
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("code_challenge", verifier)
            .appendQueryParameter("code_challenge_method", "plain")
            .appendQueryParameter("redirect_uri", OAUTH_REDIRECT_URI)
            .appendQueryParameter("state", "mal_flowborn")
            .build()
            .toString()
    }

    fun hasAniListOfficialConfig(): Boolean = getEffectiveClientId(ApiProvider.ANILIST).isNotBlank() || !getAccessToken(ApiProvider.ANILIST).isNullOrBlank()

    suspend fun handleOAuthRedirect(uri: Uri): Result<ApiProvider> = withContext(Dispatchers.IO) {
        runCatching {
            val fragment = uri.fragment.orEmpty()
            // AniList implicit grant returns #access_token=...
            val rawAccessToken = if (fragment.contains("access_token=")) {
                fragment.split('&').associate { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) pair.substring(0, idx) to Uri.decode(pair.substring(idx + 1)) else pair to ""
                }["access_token"].orEmpty()
            } else {
                uri.getQueryParameter("access_token").orEmpty()
            }
            if (rawAccessToken.isNotBlank()) {
                val expiresIn = fragment.split('&').associate { pair ->
                    val idx = pair.indexOf('=')
                    if (idx > 0) pair.substring(0, idx) to Uri.decode(pair.substring(idx + 1)) else pair to ""
                }["expires_in"]?.toLongOrNull() ?: 31_536_000L
                val profile = fetchAniListViewerProfile(rawAccessToken)
                saveToken(
                    provider = ApiProvider.ANILIST,
                    access = rawAccessToken,
                    refresh = null,
                    expiresInSec = expiresIn,
                    username = profile?.second ?: "AniList Member",
                    methodLabel = "OAuth2 Connected",
                    userId = profile?.first,
                )
                return@runCatching ApiProvider.ANILIST
            }

            // MAL PKCE returns ?code=...&state=mal_flowborn
            val code = uri.getQueryParameter("code")
            val state = uri.getQueryParameter("state")
            if (!code.isNullOrBlank() && (state == "mal_flowborn" || state.isNullOrBlank())) {
                val verifier = prefs.getString("MAL_pending_verifier", null)
                    ?: error("PKCE session expired; please start MAL sign-in again")
                val clientId = getEffectiveClientId(ApiProvider.MAL)
                require(clientId.isNotBlank()) { "Enter your MAL Client ID first" }
                val form = FormBody.Builder()
                    .add("client_id", clientId)
                    .add("code", code)
                    .add("code_verifier", verifier)
                    .add("grant_type", "authorization_code")
                    .add("redirect_uri", OAUTH_REDIRECT_URI)
                    .build()
                val req = Request.Builder()
                    .url("https://myanimelist.net/v1/oauth2/token")
                    .post(form)
                    .build()
                val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 1)
                val tokenRes = json.decodeFromString<OAuthTokenResponse>(raw)
                require(tokenRes.access_token.isNotBlank()) { "Empty MAL access token" }
                val profile = fetchMalViewerProfile(tokenRes.access_token)
                saveToken(
                    provider = ApiProvider.MAL,
                    access = tokenRes.access_token,
                    refresh = tokenRes.refresh_token,
                    expiresInSec = tokenRes.expires_in,
                    username = profile?.second ?: "MAL User",
                    methodLabel = "OAuth2 PKCE",
                    userId = profile?.first,
                )
                return@runCatching ApiProvider.MAL
            }

            error("Unrecognized OAuth callback")
        }
    }

    /**
     * Allows connecting AniList, MyAnimeList, or Kitsu directly using either:
     * - A pasted callback URL (e.g. flowborn://oauth/callback#access_token=... or ?code=...)
     * - Or a personal OAuth2 Bearer access token.
     * Validates live against the provider's identity endpoint before saving.
     */
    suspend fun connectWithInput(provider: ApiProvider, rawInput: String): Result<ProviderAuthState> =
        withContext(Dispatchers.IO) {
            runCatching {
                val clean = rawInput.trim()
                require(clean.isNotBlank()) { "Paste your token or redirect URL" }

                if (clean.contains("://") || clean.contains("access_token=") || clean.contains("code=")) {
                    val normalizedUri = if (clean.contains("://")) {
                        Uri.parse(clean)
                    } else if (clean.contains("access_token=")) {
                        Uri.parse("$OAUTH_REDIRECT_URI#${clean.removePrefix("#")}")
                    } else {
                        Uri.parse("$OAUTH_REDIRECT_URI?${clean.removePrefix("?")}")
                    }
                    handleOAuthRedirect(normalizedUri).getOrThrow()
                    return@runCatching _authStateMap.value[provider]!!
                }

                val token = clean.removePrefix("Bearer ").removePrefix("bearer ").trim()
                when (provider) {
                    ApiProvider.ANILIST -> {
                        val profile = fetchAniListViewerProfile(token)
                            ?: error("AniList rejected this token. Check that it was copied completely.")
                        saveToken(
                            provider = ApiProvider.ANILIST,
                            access = token,
                            refresh = null,
                            expiresInSec = 31_536_000L,
                            username = profile.second,
                            methodLabel = "AniList Connected",
                            userId = profile.first,
                        )
                    }
                    ApiProvider.MAL -> {
                        val profile = fetchMalViewerProfile(token)
                            ?: error("MyAnimeList rejected this token.")
                        saveToken(
                            provider = ApiProvider.MAL,
                            access = token,
                            refresh = null,
                            expiresInSec = 2_592_000L,
                            username = profile.second,
                            methodLabel = "MAL Connected",
                            userId = profile.first,
                        )
                    }
                    ApiProvider.KITSU -> {
                        val profile = fetchKitsuViewerProfile(token)
                            ?: error("Kitsu rejected this token.")
                        saveToken(
                            provider = ApiProvider.KITSU,
                            access = token,
                            refresh = null,
                            expiresInSec = 2_592_000L,
                            username = profile.second,
                            methodLabel = "Kitsu Connected",
                            userId = profile.first,
                        )
                        prefs.edit().putString("KITSU_username", profile.second).apply()
                    }
                }
                _authStateMap.value[provider]!!
            }
        }

    suspend fun fetchAniListViewerProfile(token: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("query", JsonPrimitive("query { Viewer { id name } }"))
            }.toString()
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 0)
            val viewer = json.parseToJsonElement(raw).jsonObject["data"]?.jsonObject?.get("Viewer")?.jsonObject
                ?: return@runCatching null
            val id = viewer["id"]?.jsonPrimitive?.intOrNull?.toString() ?: return@runCatching null
            val name = viewer["name"]?.jsonPrimitive?.contentOrNull ?: "AniList User"
            id to name
        }.getOrNull()
    }

    suspend fun fetchMalViewerProfile(token: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://api.myanimelist.net/v2/users/@me")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .get()
                .build()
            val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 0)
            val obj = json.parseToJsonElement(raw).jsonObject
            val id = obj["id"]?.jsonPrimitive?.intOrNull?.toString() ?: return@runCatching null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "MAL User"
            id to name
        }.getOrNull()
    }

    suspend fun fetchKitsuViewerProfile(token: String): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://kitsu.app/api/edge/users?filter[self]=true")
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/vnd.api+json")
                .get()
                .build()
            val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 0)
            val dataArr = json.parseToJsonElement(raw).jsonObject["data"] as? JsonArray ?: return@runCatching null
            val first = dataArr.firstOrNull() as? JsonObject ?: return@runCatching null
            val id = first["id"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
            val name = first["attributes"]?.jsonObject?.get("name")?.jsonPrimitive?.contentOrNull
                ?: first["attributes"]?.jsonObject?.get("slug")?.jsonPrimitive?.contentOrNull
                ?: "Kitsu User"
            id to name
        }.getOrNull()
    }

    suspend fun signInKitsu(usernameOrEmail: String, password: String): Result<ProviderAuthState> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(usernameOrEmail.isNotBlank() && password.isNotBlank()) {
                    "Enter your Kitsu email/username and password"
                }
                val form = FormBody.Builder()
                    .add("grant_type", "password")
                    .add("username", usernameOrEmail.trim())
                    .add("password", password)
                    .build()
                val req = Request.Builder()
                    .url("https://kitsu.io/api/oauth/token")
                    .post(form)
                    .header("Accept", "application/json")
                    .build()
                val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 0)
                val tokenRes = json.decodeFromString<OAuthTokenResponse>(raw)
                require(tokenRes.access_token.isNotBlank()) { "Kitsu authentication failed" }
                val profile = fetchKitsuViewerProfile(tokenRes.access_token)
                val displayName = profile?.second ?: usernameOrEmail.trim()
                saveToken(
                    provider = ApiProvider.KITSU,
                    access = tokenRes.access_token,
                    refresh = tokenRes.refresh_token,
                    expiresInSec = tokenRes.expires_in,
                    username = displayName,
                    methodLabel = "Kitsu Connected",
                    userId = profile?.first,
                )
                prefs.edit().putString("KITSU_username", displayName).apply()
                _authStateMap.value[ApiProvider.KITSU]!!
            }
        }

    suspend fun refreshKitsuTokenIfNeeded(): Boolean = withContext(Dispatchers.IO) {
        val refresh = decrypt(prefs.getString("KITSU_refresh", null)) ?: return@withContext false
        runCatching {
            val form = FormBody.Builder()
                .add("grant_type", "refresh_token")
                .add("refresh_token", refresh)
                .build()
            val req = Request.Builder()
                .url("https://kitsu.io/api/oauth/token")
                .post(form)
                .build()
            val (raw, _) = ProviderHttpHelper.executeProviderRequest(httpClient, req, maxRetries = 0)
            val res = json.decodeFromString<OAuthTokenResponse>(raw)
            if (res.access_token.isNotBlank()) {
                saveToken(
                    provider = ApiProvider.KITSU,
                    access = res.access_token,
                    refresh = res.refresh_token ?: refresh,
                    expiresInSec = res.expires_in,
                    username = getKitsuUsername().ifBlank { "Kitsu Member" },
                    methodLabel = "Kitsu Connected",
                    userId = getProviderUserId(ApiProvider.KITSU),
                )
                true
            } else false
        }.getOrDefault(false)
    }

    fun disconnectProviderAuth(provider: ApiProvider) {
        prefs.edit()
            .remove("${provider.id}_access")
            .remove("${provider.id}_refresh")
            .remove("${provider.id}_expires")
            .remove("${provider.id}_user")
            .remove("${provider.id}_user_id")
            .apply()
        if (provider == ApiProvider.KITSU) {
            prefs.edit().remove("KITSU_username").apply()
        }
        _authStateMap.update { it + (provider to defaultAuthStateFor(provider)) }
    }

    private fun saveToken(
        provider: ApiProvider,
        access: String,
        refresh: String?,
        expiresInSec: Long,
        username: String,
        methodLabel: String,
        userId: String? = null,
    ) {
        val expiresAt = System.currentTimeMillis() + (expiresInSec * 1000L)
        prefs.edit()
            .putString("${provider.id}_access", encrypt(access))
            .apply {
                if (!refresh.isNullOrBlank()) putString("${provider.id}_refresh", encrypt(refresh))
                if (!userId.isNullOrBlank()) putString("${provider.id}_user_id", userId)
            }
            .putLong("${provider.id}_expires", expiresAt)
            .putString("${provider.id}_user", username)
            .apply()

        _authStateMap.update {
            it + (provider to ProviderAuthState(
                isAuthenticated = true,
                username = username,
                expiresAtMs = expiresAt,
                authMethodLabel = methodLabel,
            ))
        }
    }

    private fun loadInitialAuthStates(): Map<ApiProvider, ProviderAuthState> =
        ApiProvider.entries.associateWith { provider ->
            val token = getAccessToken(provider)
            if (!token.isNullOrBlank()) {
                ProviderAuthState(
                    isAuthenticated = true,
                    username = prefs.getString("${provider.id}_user", "${provider.displayName} User"),
                    expiresAtMs = prefs.getLong("${provider.id}_expires", 0L),
                    authMethodLabel = "${provider.displayName} Connected",
                )
            } else {
                defaultAuthStateFor(provider)
            }
        }

    private fun defaultAuthStateFor(provider: ApiProvider): ProviderAuthState = when (provider) {
        ApiProvider.ANILIST -> ProviderAuthState(
            isAuthenticated = false,
            authMethodLabel = "Not connected",
        )
        ApiProvider.MAL -> ProviderAuthState(
            isAuthenticated = false,
            authMethodLabel = "Not connected",
        )
        ApiProvider.KITSU -> ProviderAuthState(
            isAuthenticated = false,
            authMethodLabel = "Not connected",
        )
    }

    private fun generatePkceVerifier(): String {
        val bytes = ByteArray(48)
        SecureRandom().nextBytes(bytes)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            .take(64)
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        gen.generateKey()
    }.getOrNull()

    private fun encrypt(plain: String): String {
        val key = getOrCreateKey() ?: return Base64.encodeToString(plain.toByteArray(), Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val enc = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(enc, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String?): String? {
        if (encoded.isNullOrBlank()) return null
        return runCatching {
            val parts = encoded.split(':')
            if (parts.size != 2) {
                return String(Base64.decode(encoded, Base64.NO_WRAP), Charsets.UTF_8)
            }
            val key = getOrCreateKey() ?: return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val data = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        }.getOrNull()
    }

    companion object {
        const val OAUTH_REDIRECT_URI = "flowborn://oauth/callback"
        private const val KEY_ALIAS = "flowborn_oauth_aes_key"
    }
}
