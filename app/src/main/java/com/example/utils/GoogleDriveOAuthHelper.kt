package com.example.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ParsedOAuthClient(
    val clientId: String,
    val clientSecret: String,
    val projectId: String = ""
)

data class DriveTokenResult(
    val success: Boolean,
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val error: String = ""
)

data class DriveConnectionTestResult(
    val success: Boolean,
    val email: String = "",
    val displayName: String = "",
    val accessToken: String = "",
    val refreshToken: String = "",
    val expiresAtMs: Long = 0L,
    val folderId: String = "",
    val totalStorageBytes: Long = 15L * 1024 * 1024 * 1024,
    val usedStorageBytes: Long = 0L,
    val message: String = ""
)

/**
 * Pure OAuth 2.0 + Drive REST helper supporting:
 * 1. Parsing Google Cloud Console OAuth JSON (`installed` or `web` client).
 * 2. Exchanging Refresh Token + Client ID + Client Secret for live access tokens.
 * 3. Browser Loopback OAuth (`http://127.0.0.1:<port>`) so Admin can connect up to 100+
 *    Google Drive accounts without Play Services `UnregisteredOnApiConsole` errors.
 * 4. Testing live connection & fetching exact storage quota / email / shared folder.
 */
object GoogleDriveOAuthHelper {
    private const val TAG = "GoogleDriveOAuthHelper"
    private const val PREFS_NAME = "si_admin_drive_oauth_prefs"
    private const val KEY_CLIENT_ID = "default_oauth_client_id"
    private const val KEY_CLIENT_SECRET = "default_oauth_client_secret"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    fun parseGoogleOAuthClientJson(rawInput: String): ParsedOAuthClient? {
        val raw = rawInput.trim()
        if (raw.isBlank() || !raw.startsWith("{")) return null
        return try {
            val root = JSONObject(raw)
            val node = root.optJSONObject("installed")
                ?: root.optJSONObject("web")
                ?: root
            val cid = node.optString("client_id").trim()
            val csec = node.optString("client_secret").trim()
            val pid = node.optString("project_id").trim()
            if (cid.isBlank()) null else ParsedOAuthClient(cid, csec, pid)
        } catch (_: Exception) {
            null
        }
    }

    private fun generatePkceVerifier(): String {
        val bytes = ByteArray(32)
        java.security.SecureRandom().nextBytes(bytes)
        return android.util.Base64.encodeToString(
            bytes,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
        )
    }

    private fun computePkceChallenge(verifier: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return android.util.Base64.encodeToString(
            digest,
            android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
        )
    }

    fun saveDefaultOAuthAppClient(context: Context, clientId: String, clientSecret: String) {
        if (clientId.isBlank()) return
        runCatching {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CLIENT_ID, clientId.trim())
                .putString(KEY_CLIENT_SECRET, clientSecret.trim())
                .apply()
        }
    }

    fun getDefaultOAuthAppClient(context: Context): ParsedOAuthClient? {
        return try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val cid = prefs.getString(KEY_CLIENT_ID, "").orEmpty().trim()
            val csec = prefs.getString(KEY_CLIENT_SECRET, "").orEmpty().trim()
            if (cid.isNotBlank()) ParsedOAuthClient(cid, csec) else null
        } catch (_: Exception) {
            null
        }
    }

    suspend fun refreshAccessToken(
        clientId: String,
        clientSecret: String,
        refreshToken: String
    ): DriveTokenResult = withContext(Dispatchers.IO) {
        val cid = clientId.trim()
        val csec = clientSecret.trim()
        val rtok = refreshToken.trim()
        if (cid.isBlank() || rtok.isBlank()) {
            return@withContext DriveTokenResult(false, error = "Client ID and Refresh Token required")
        }
        try {
            val formBuilder = FormBody.Builder()
                .add("client_id", cid)
                .add("refresh_token", rtok)
                .add("grant_type", "refresh_token")
            if (csec.isNotBlank()) {
                formBuilder.add("client_secret", csec)
            }
            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(formBuilder.build())
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                val access = json?.optString("access_token").orEmpty().trim()
                val expiresSec = json?.optLong("expires_in", 3600L) ?: 3600L
                if (resp.isSuccessful && access.isNotBlank()) {
                    DriveTokenResult(
                        success = true,
                        accessToken = access,
                        refreshToken = json?.optString("refresh_token").orEmpty().ifBlank { rtok },
                        expiresAtMs = System.currentTimeMillis() + (expiresSec * 1000L)
                    )
                } else {
                    val err = json?.optString("error_description")?.ifBlank { json.optString("error") }
                        ?: "HTTP ${resp.code}"
                    DriveTokenResult(false, error = err)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "refreshAccessToken error: ${e.message}")
            DriveTokenResult(false, error = e.message ?: "Network error")
        }
    }

    suspend fun exchangeAuthCode(
        clientId: String,
        clientSecret: String,
        authCode: String,
        redirectUri: String,
        codeVerifier: String = ""
    ): DriveTokenResult = withContext(Dispatchers.IO) {
        try {
            val formBuilder = FormBody.Builder()
                .add("code", authCode.trim())
                .add("client_id", clientId.trim())
                .add("redirect_uri", redirectUri)
                .add("grant_type", "authorization_code")
            if (clientSecret.isNotBlank()) {
                formBuilder.add("client_secret", clientSecret.trim())
            }
            if (codeVerifier.isNotBlank()) {
                formBuilder.add("code_verifier", codeVerifier.trim())
            }
            val req = Request.Builder()
                .url("https://oauth2.googleapis.com/token")
                .post(formBuilder.build())
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull()
                val access = json?.optString("access_token").orEmpty().trim()
                val refresh = json?.optString("refresh_token").orEmpty().trim()
                val expiresSec = json?.optLong("expires_in", 3600L) ?: 3600L
                if (resp.isSuccessful && access.isNotBlank()) {
                    DriveTokenResult(
                        success = true,
                        accessToken = access,
                        refreshToken = refresh,
                        expiresAtMs = System.currentTimeMillis() + (expiresSec * 1000L)
                    )
                } else {
                    val err = json?.optString("error_description")?.ifBlank { json.optString("error") }
                        ?: "HTTP ${resp.code}"
                    DriveTokenResult(false, error = err)
                }
            }
        } catch (e: Exception) {
            DriveTokenResult(false, error = e.message ?: "Token exchange failed")
        }
    }

    /**
     * Tests a Drive account (via OAuth refresh token OR direct access token),
     * fetches its real email, display name, storage quota, and ensures the shared SocialIndia_App_Media folder exists.
     */
    suspend fun testAndInspectConnection(
        clientId: String = "",
        clientSecret: String = "",
        refreshToken: String = "",
        accessToken: String = "",
        folderId: String = ""
    ): DriveConnectionTestResult = withContext(Dispatchers.IO) {
        val cleanClientId = clientId.trim()
        val cleanSecret = clientSecret.trim()
        val rawToken = refreshToken.trim().ifBlank { accessToken.trim() }

        var liveAccess = accessToken.trim()
        var effectiveRefresh = refreshToken.trim()
        var expiresAtMs = System.currentTimeMillis() + 50L * 60L * 1000L

        if (cleanClientId.isNotBlank() && effectiveRefresh.isNotBlank() && !effectiveRefresh.startsWith("ya29.")) {
            val refRes = refreshAccessToken(cleanClientId, cleanSecret, effectiveRefresh)
            if (!refRes.success) {
                return@withContext DriveConnectionTestResult(
                    success = false,
                    message = "OAuth Refresh failed: ${refRes.error}"
                )
            }
            liveAccess = refRes.accessToken
            effectiveRefresh = refRes.refreshToken.ifBlank { effectiveRefresh }
            expiresAtMs = refRes.expiresAtMs
        } else if (liveAccess.isBlank()) {
            liveAccess = rawToken
        }

        if (liveAccess.isBlank() || liveAccess.startsWith("pool_linked_")) {
            return@withContext DriveConnectionTestResult(
                success = false,
                message = "No valid OAuth Access or Refresh Token provided."
            )
        }

        try {
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress,displayName),storageQuota(limit,usage)")
                .addHeader("Authorization", "Bearer $liveAccess")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errMsg = runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()
                        ?.ifBlank { "HTTP ${resp.code}" } ?: "HTTP ${resp.code}"
                    return@withContext DriveConnectionTestResult(
                        success = false,
                        message = "Google Drive rejected token: $errMsg"
                    )
                }
                val json = JSONObject(body)
                val userObj = json.optJSONObject("user")
                val quotaObj = json.optJSONObject("storageQuota")
                val email = userObj?.optString("emailAddress").orEmpty().trim()
                val displayName = userObj?.optString("displayName").orEmpty().trim()
                val totalBytes = quotaObj?.optString("limit")?.toLongOrNull() ?: (15L * 1024 * 1024 * 1024)
                val usedBytes = quotaObj?.optString("usage")?.toLongOrNull() ?: 0L

                GoogleDrivePermissionRepairManager.cacheBearerToken(liveAccess)
                val ensuredFolder = GoogleDrivePermissionRepairManager.ensureSharedAppMediaFolder(
                    liveAccess,
                    folderId.takeIf { it.isNotBlank() }
                ) ?: folderId.trim()

                val limitGb = totalBytes / (1024.0 * 1024.0 * 1024.0)
                val limitStr = if (limitGb >= 1000.0) String.format("%.2f TB", limitGb / 1024.0) else "${limitGb.toInt()} GB"
                DriveConnectionTestResult(
                    success = true,
                    email = email,
                    displayName = displayName,
                    accessToken = liveAccess,
                    refreshToken = effectiveRefresh,
                    expiresAtMs = expiresAtMs,
                    folderId = ensuredFolder,
                    totalStorageBytes = totalBytes,
                    usedStorageBytes = usedBytes,
                    message = "Connected: ${email.ifBlank { "Drive OK" }} ($limitStr Plan)"
                )
            }
        } catch (e: Exception) {
            DriveConnectionTestResult(
                success = false,
                message = "Drive API connection failed: ${e.message}"
            )
        }
    }

    /**
     * Opens browser OAuth using a temporary 127.0.0.1 loopback redirect listener so Admin
     * can connect any number of Google Drive accounts (1..100+) bypassing Play Services SHA-1 blocks.
     */
    suspend fun authorizeViaBrowserLoopback(
        context: Context,
        clientId: String,
        clientSecret: String
    ): DriveConnectionTestResult = withContext(Dispatchers.IO) {
        val cid = clientId.trim()
        val csec = clientSecret.trim()
        if (cid.isBlank()) {
            return@withContext DriveConnectionTestResult(false, message = "OAuth Client ID is required")
        }
        if (csec.isBlank()) {
            return@withContext DriveConnectionTestResult(
                false,
                message = "Client Secret required for Browser OAuth. Create a 'Desktop app' OAuth Client in Google Cloud Console (Android client JSON does not support 127.0.0.1 Browser OAuth)."
            )
        }

        val pkceVerifier = generatePkceVerifier()
        val pkceChallenge = computePkceChallenge(pkceVerifier)

        var server: ServerSocket? = null
        try {
            server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).apply {
                soTimeout = 180_000 // Wait up to 3 minutes for user login in browser
            }
            val port = server.localPort
            val redirectUri = "http://127.0.0.1:$port"
            val scopeEnc = URLEncoder.encode(
                "https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/userinfo.profile",
                "UTF-8"
            )
            val authUrl = "https://accounts.google.com/o/oauth2/v2/auth" +
                "?client_id=${URLEncoder.encode(cid, "UTF-8")}" +
                "&redirect_uri=${URLEncoder.encode(redirectUri, "UTF-8")}" +
                "&response_type=code" +
                "&scope=$scopeEnc" +
                "&code_challenge=${URLEncoder.encode(pkceChallenge, "UTF-8")}" +
                "&code_challenge_method=S256" +
                "&access_type=offline" +
                "&prompt=consent%20select_account"

            withContext(Dispatchers.Main) {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }

            var authCode: String? = null
            var oauthErr: String? = null
            val deadline = System.currentTimeMillis() + 180_000L
            while (System.currentTimeMillis() < deadline && authCode == null && oauthErr == null) {
                val socket = server.accept()
                socket.use { s ->
                    val reader = BufferedReader(InputStreamReader(s.getInputStream()))
                    val requestLine = reader.readLine().orEmpty()
                    val queryPart = requestLine.substringAfter("GET ", "").substringBefore(" HTTP/").substringAfter("?", "")
                    if (queryPart.contains("code=") || queryPart.contains("error=")) {
                        val params = queryPart.split("&").mapNotNull { pair ->
                            val idx = pair.indexOf('=')
                            if (idx > 0) {
                                pair.substring(0, idx) to URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                            } else null
                        }.toMap()
                        authCode = params["code"]
                        oauthErr = params["error_description"] ?: params["error"]
                    }
                    val html = if (authCode != null) {
                        "<html><body style='font-family:sans-serif;text-align:center;padding:48px;'><h2>&#9989; Google Drive Linked!</h2><p>Return to <b>Social India Admin Panel</b> now.</p></body></html>"
                    } else {
                        "<html><body style='font-family:sans-serif;text-align:center;padding:48px;'><h2>OAuth Response Received</h2><p>${oauthErr ?: "Close this tab and return to the app."}</p></body></html>"
                    }
                    val out = s.getOutputStream()
                    val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=UTF-8\r\nContent-Length: ${html.toByteArray().size}\r\nConnection: close\r\n\r\n$html"
                    out.write(resp.toByteArray())
                    out.flush()
                }
            }

            if (!oauthErr.isNullOrBlank()) {
                return@withContext DriveConnectionTestResult(false, message = "Google OAuth cancelled/denied: $oauthErr")
            }
            val code = authCode ?: return@withContext DriveConnectionTestResult(false, message = "Timed out waiting for browser Google login")

            val tokRes = exchangeAuthCode(cid, csec, code, redirectUri, pkceVerifier)
            if (!tokRes.success || tokRes.accessToken.isBlank()) {
                return@withContext DriveConnectionTestResult(false, message = "OAuth token exchange failed: ${tokRes.error}")
            }

            saveDefaultOAuthAppClient(context, cid, csec)
            testAndInspectConnection(
                clientId = cid,
                clientSecret = csec,
                refreshToken = tokRes.refreshToken,
                accessToken = tokRes.accessToken
            )
        } catch (e: Exception) {
            Log.e(TAG, "Browser loopback OAuth failed", e)
            DriveConnectionTestResult(false, message = e.message ?: "Browser OAuth failed")
        } finally {
            runCatching { server?.close() }
        }
    }
}
