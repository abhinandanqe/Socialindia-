package com.example.zego

import android.util.Log
import com.example.repository.ServerWalletClient
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ZegoTokenResult(
    val token: String?,
    val appId: Long,
    val errorMessage: String? = null
)

/**
 * Social India Token Service for ZEGOCLOUD Token04 authentication.
 * Fetches short-lived room tokens securely from the Render backend using Firebase ID auth
 * so ZEGO_SERVER_SECRET and ZEGO_CALLBACK_SECRET are never shipped inside the APK.
 */
object SocialIndiaZegoTokenService : ZegoTokenProvider {
    private const val TAG = "ZegoTokenService"
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    override suspend fun getToken(roomId: String, userId: String): String? {
        return fetchToken(roomId = roomId, userId = userId, canPublish = true).token
    }

    suspend fun fetchToken(
        roomId: String,
        userId: String,
        canPublish: Boolean = true,
        effectiveTimeSeconds: Int = 3600
    ): ZegoTokenResult = withContext(Dispatchers.IO) {
        try {
            val baseUrl = ServerWalletClient.getServerBaseUrl().trimEnd('/')
            val currentUser = FirebaseAuth.getInstance().currentUser
                ?: return@withContext ZegoTokenResult(
                    token = null,
                    appId = SocialIndiaZegoConfig.appId,
                    errorMessage = "Please sign in to start or join live streams."
                )
            val idToken = currentUser.getIdToken(false).await().token
                ?: return@withContext ZegoTokenResult(
                    token = null,
                    appId = SocialIndiaZegoConfig.appId,
                    errorMessage = "Could not verify login session."
                )
            val bodyJson = JSONObject().apply {
                put("roomId", roomId)
                put("userId", userId)
                put("canPublish", canPublish)
                put("effectiveTimeSeconds", effectiveTimeSeconds)
            }.toString()

            val request = Request.Builder()
                .url("$baseUrl/api/zego/token")
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toRequestBody(jsonMediaType))
                .build()

            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverMsg = try {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                            ?.takeIf { it.isNotBlank() }
                    } catch (_: Exception) {
                        null
                    }
                    Log.w(TAG, "ZEGO token endpoint HTTP ${response.code}: $serverMsg")
                    return@withContext ZegoTokenResult(
                        token = null,
                        appId = SocialIndiaZegoConfig.appId,
                        errorMessage = serverMsg ?: "Live token server error (HTTP ${response.code})"
                    )
                }
                val parsed = JSONObject(rawBody)
                val data = parsed.optJSONObject("data") ?: parsed
                val token = data.optString("token").takeIf { it.startsWith("04") }
                val appId = data.optLong("appId", SocialIndiaZegoConfig.appId)
                if (token.isNullOrBlank()) {
                    return@withContext ZegoTokenResult(
                        token = null,
                        appId = appId,
                        errorMessage = "Invalid token returned by server."
                    )
                }
                ZegoTokenResult(token = token, appId = appId)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Token fetch failed", e)
            ZegoTokenResult(
                token = null,
                appId = SocialIndiaZegoConfig.appId,
                errorMessage = e.localizedMessage ?: "Couldn't reach live token server."
            )
        }
    }
}
