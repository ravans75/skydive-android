package com.skydive.android.auth

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class GoogleAuthSession(
    val email: String = "",
    val displayName: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtEpochMs: Long = 0L
) {
    val isSignedIn: Boolean get() = accessToken.isNotBlank() || refreshToken.isNotBlank()
    val isAccessTokenValid: Boolean
        get() = accessToken.isNotBlank() && System.currentTimeMillis() < (expiresAtEpochMs - 60_000L)
}

/**
 * Pure JVM PKCE + OAuth 2.0 helper so crypto and URL logic can be unit tested directly.
 */
object GoogleOAuthPkce {
    const val REDIRECT_URI = "com.skydive.android:/oauth2redirect"
    const val AUTH_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
    const val USERINFO_ENDPOINT = "https://openidconnect.googleapis.com/v1/userinfo"
    const val REVOKE_ENDPOINT = "https://oauth2.googleapis.com/revoke"

    const val DEFAULT_SCOPES =
        "openid email profile https://www.googleapis.com/auth/generative-language.retriever"
    const val CLOUD_PLATFORM_SCOPE =
        "openid email profile https://www.googleapis.com/auth/cloud-platform"

    private const val VERIFIER_CHARS =
        "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-._~"

    fun generateCodeVerifier(length: Int = 64): String {
        val random = SecureRandom()
        return buildString(length) {
            repeat(length) {
                append(VERIFIER_CHARS[random.nextInt(VERIFIER_CHARS.length)])
            }
        }
    }

    fun generateState(length: Int = 24): String = generateCodeVerifier(length)

    fun computeCodeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun buildAuthorizationUrl(
        clientId: String,
        codeChallenge: String,
        state: String,
        scopes: String = DEFAULT_SCOPES,
        redirectUri: String = REDIRECT_URI
    ): String {
        val params = listOf(
            "client_id" to clientId.trim(),
            "redirect_uri" to redirectUri,
            "response_type" to "code",
            "scope" to scopes,
            "code_challenge" to codeChallenge,
            "code_challenge_method" to "S256",
            "state" to state,
            "access_type" to "offline",
            "prompt" to "consent"
        )
        val query = params.joinToString("&") { (k, v) ->
            "${java.net.URLEncoder.encode(k, "UTF-8")}=${java.net.URLEncoder.encode(v, "UTF-8")}"
        }
        return "$AUTH_ENDPOINT?$query"
    }

    fun validateRedirectState(expectedState: String, receivedState: String?): Boolean {
        return expectedState.isNotBlank() && !receivedState.isNullOrBlank() && expectedState == receivedState
    }
}

/**
 * Handles standards-compliant Google OAuth 2.0 + PKCE using the user's OWN Google Cloud OAuth Client ID.
 * Never embeds or extracts Google Antigravity's private/internal OAuth credentials.
 */
class GoogleOAuthManager(
    private val context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private var pendingVerifier: String = ""
    private var pendingState: String = ""
    private var pendingClientId: String = ""

    fun startSignIn(clientId: String, includeCloudPlatformScope: Boolean = false): Result<Unit> {
        val cleanId = clientId.trim()
        if (cleanId.isBlank() || !cleanId.contains(".apps.googleusercontent.com")) {
            return Result.failure(
                IllegalArgumentException("Enter a valid Google OAuth Client ID ending in .apps.googleusercontent.com")
            )
        }

        val verifier = GoogleOAuthPkce.generateCodeVerifier()
        val state = GoogleOAuthPkce.generateState()
        val challenge = GoogleOAuthPkce.computeCodeChallenge(verifier)
        val scope = if (includeCloudPlatformScope) {
            GoogleOAuthPkce.CLOUD_PLATFORM_SCOPE
        } else {
            GoogleOAuthPkce.DEFAULT_SCOPES
        }

        pendingVerifier = verifier
        pendingState = state
        pendingClientId = cleanId

        val url = GoogleOAuthPkce.buildAuthorizationUrl(
            clientId = cleanId,
            codeChallenge = challenge,
            state = state,
            scopes = scope
        )

        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }
    }

    suspend fun handleRedirectUri(uri: Uri): Result<GoogleAuthSession> = withContext(Dispatchers.IO) {
        val error = uri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            val desc = uri.getQueryParameter("error_description") ?: error
            return@withContext Result.failure(IllegalStateException("Google Sign-In failed: $desc"))
        }

        val receivedState = uri.getQueryParameter("state")
        if (!GoogleOAuthPkce.validateRedirectState(pendingState, receivedState)) {
            return@withContext Result.failure(IllegalStateException("Invalid OAuth state. Please try signing in again."))
        }

        val code = uri.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            return@withContext Result.failure(IllegalStateException("Missing authorization code in redirect."))
        }

        val verifier = pendingVerifier
        val clientId = pendingClientId
        pendingVerifier = ""
        pendingState = ""

        val form = FormBody.Builder()
            .add("client_id", clientId)
            .add("code", code)
            .add("code_verifier", verifier)
            .add("grant_type", "authorization_code")
            .add("redirect_uri", GoogleOAuthPkce.REDIRECT_URI)
            .build()

        val tokenResp = executeTokenRequest(form)
            .getOrElse { return@withContext Result.failure(it) }

        val accessToken = tokenResp.optString("access_token", "")
        val refreshToken = tokenResp.optString("refresh_token", "")
        val expiresInSec = tokenResp.optLong("expires_in", 3600L)
        if (accessToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Token response did not contain access_token."))
        }

        val (email, name) = fetchUserProfile(accessToken)
        Result.success(
            GoogleAuthSession(
                email = email,
                displayName = name,
                accessToken = accessToken,
                refreshToken = refreshToken,
                expiresAtEpochMs = System.currentTimeMillis() + expiresInSec * 1000L
            )
        )
    }

    suspend fun refreshAccessToken(
        clientId: String,
        current: GoogleAuthSession
    ): Result<GoogleAuthSession> = withContext(Dispatchers.IO) {
        if (current.refreshToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Session expired. Please sign in with Google again."))
        }
        val form = FormBody.Builder()
            .add("client_id", clientId.trim())
            .add("refresh_token", current.refreshToken)
            .add("grant_type", "refresh_token")
            .build()

        val tokenResp = executeTokenRequest(form)
            .getOrElse { return@withContext Result.failure(it) }

        val newAccess = tokenResp.optString("access_token", "")
        val expiresInSec = tokenResp.optLong("expires_in", 3600L)
        if (newAccess.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Failed to refresh Google access token."))
        }

        Result.success(
            current.copy(
                accessToken = newAccess,
                expiresAtEpochMs = System.currentTimeMillis() + expiresInSec * 1000L
            )
        )
    }

    suspend fun revokeToken(token: String) = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext
        val body = FormBody.Builder().add("token", token).build()
        val req = Request.Builder().url(GoogleOAuthPkce.REVOKE_ENDPOINT).post(body).build()
        runCatching { httpClient.newCall(req).execute().close() }
    }

    private fun executeTokenRequest(form: FormBody): Result<JSONObject> {
        val req = Request.Builder()
            .url(GoogleOAuthPkce.TOKEN_ENDPOINT)
            .post(form)
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.code !in 200..299) {
                    val err = runCatching {
                        val j = JSONObject(text)
                        j.optString("error_description").ifBlank { j.optString("error") }
                    }.getOrNull()?.takeIf { it.isNotBlank() } ?: text.take(200)
                    error("Google OAuth HTTP ${resp.code}: $err")
                }
                JSONObject(text)
            }
        }
    }

    private fun fetchUserProfile(accessToken: String): Pair<String, String> {
        val req = Request.Builder()
            .url(GoogleOAuthPkce.USERINFO_ENDPOINT)
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code !in 200..299) return@use "" to ""
                val j = JSONObject(resp.body?.string().orEmpty())
                j.optString("email", "") to j.optString("name", "")
            }
        }.getOrDefault("" to "")
    }
}
