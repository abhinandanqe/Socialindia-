package com.example.utils

import android.content.Context
import android.util.Log
import com.example.BuildConfig
import com.example.myAppInstance
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Manages Google Drive permission verification and retroactive auto-repair.
 * Guarantees that every Google Drive fileId is granted the public 'anyone' reader permission
 * so media is 100% visible across all devices and accounts without 403 Forbidden errors.
 */
object GoogleDrivePermissionRepairManager {
    private const val TAG = "DrivePermissionRepair"

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // Cache of file IDs and shared app folders confirmed public 'anyone' readers
    private val repairedFileIds = ConcurrentHashMap.newKeySet<String>()
    private val inFlightRepairs = ConcurrentHashMap.newKeySet<String>()
    private val cachedBearerTokens = java.util.concurrent.CopyOnWriteArrayList<String>()
    private val tokenAcquiredAtMs = ConcurrentHashMap<String, Long>()
    private val sharedFolderIdsByTokenHash = ConcurrentHashMap<String, String>()
    const val SHARED_APP_FOLDER_NAME = "SocialIndia_App_Media"
    private const val TOKEN_FRESH_TTL_MS = 45L * 60L * 1000L // Refresh OAuth token before 60m expiry

    fun cacheBearerToken(token: String?) {
        if (!token.isNullOrBlank() && !token.startsWith("pool_linked_") && !token.startsWith("1//")) {
            tokenAcquiredAtMs[token] = System.currentTimeMillis()
            if (!cachedBearerTokens.contains(token)) {
                cachedBearerTokens.add(0, token)
            }
        }
    }

    private fun isTokenFresh(token: String): Boolean {
        val acquired = tokenAcquiredAtMs[token] ?: return true
        return (System.currentTimeMillis() - acquired) < TOKEN_FRESH_TTL_MS
    }

    @Volatile
    private var isWarmingTokens = false

    fun warmBearerTokensAsync() {
        if (isWarmingTokens) return
        if (!NetworkMonitor.isOnline.value) return
        isWarmingTokens = true
        CoroutineScope(Dispatchers.IO).launch {
            try {
                try {
                    val accounts = AdminDriveStoragePoolManager.getAllAccounts()
                    for (acc in accounts) {
                        val tok = acc.accessToken
                        if (tok.isNotBlank() && !tok.startsWith("pool_linked_") && !tok.startsWith("1//")) {
                            cacheBearerToken(tok)
                        }
                    }
                } catch (_: Exception) {}
                try {
                    val context: Context? = try { myAppInstance } catch (_: Exception) { null }
                    if (context != null) {
                        val googleAccount = GoogleSignIn.getLastSignedInAccount(context)
                        val driveScope = Scope("https://www.googleapis.com/auth/drive.file")
                        if (googleAccount != null && GoogleSignIn.hasPermissions(googleAccount, driveScope)) {
                            googleAccount.account?.let { acc ->
                                val userToken = GoogleAuthUtil.getToken(context, acc, "oauth2:https://www.googleapis.com/auth/drive.file")
                                if (userToken.isNotBlank()) {
                                    cacheBearerToken(userToken)
                                }
                            }
                        }
                    }
                } catch (_: Exception) {}
            } finally {
                isWarmingTokens = false
            }
        }
    }

    fun getValidBearerToken(): String? {
        val existing = cachedBearerTokens.firstOrNull {
            it.isNotBlank() && !it.startsWith("pool_linked_") && !it.startsWith("1//") && isTokenFresh(it)
        }
        if (existing != null) return existing
        if (NetworkMonitor.isOnline.value) {
            warmBearerTokensAsync()
        }
        return null
    }

    /**
     * Synchronously invalidates an expired/rejected Google Drive OAuth token (401/403/429)
     * and acquires a fresh token before retrying media requests.
     */
    fun invalidateAndRefreshBearerTokenBlocking(failedToken: String? = null): String? {
        if (!failedToken.isNullOrBlank()) {
            cachedBearerTokens.remove(failedToken)
            tokenAcquiredAtMs.remove(failedToken)
            try {
                val context: Context? = try { myAppInstance } catch (_: Exception) { null }
                if (context != null) {
                    GoogleAuthUtil.clearToken(context, failedToken)
                }
            } catch (e: Exception) {
                Log.w(TAG, "clearToken failed: ${e.message}")
            }
        }
        if (!NetworkMonitor.isOnline.value) return null
        return try {
            val context: Context? = try { myAppInstance } catch (_: Exception) { null }
            if (context != null) {
                val googleAccount = GoogleSignIn.getLastSignedInAccount(context)
                val driveScope = Scope("https://www.googleapis.com/auth/drive.file")
                if (googleAccount != null && GoogleSignIn.hasPermissions(googleAccount, driveScope)) {
                    googleAccount.account?.let { acc ->
                        val fresh = GoogleAuthUtil.getToken(context, acc, "oauth2:https://www.googleapis.com/auth/drive.file")
                        if (fresh.isNotBlank()) {
                            cacheBearerToken(fresh)
                            return fresh
                        }
                    }
                }
            }
            cachedBearerTokens.firstOrNull { it.isNotBlank() && !it.startsWith("pool_linked_") && !it.startsWith("1//") }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to refresh Drive OAuth token: ${e.message}")
            null
        }
    }

    /**
     * Checks and sets public 'anyone' reader permission during upload.
     * Retries up to maxRetries times to confirm permission before allowing the file to be saved.
     */
    suspend fun ensurePublicPermission(fileId: String, token: String, maxRetries: Int = 3): Boolean = withContext(Dispatchers.IO) {
        if (fileId.isBlank() || token.isBlank()) return@withContext false
        cacheBearerToken(token)

        val permJson = JSONObject().apply {
            put("role", "reader")
            put("type", "anyone")
        }
        val mediaType = "application/json; charset=UTF-8".toMediaTypeOrNull()

        for (attempt in 1..maxRetries) {
            try {
                val permRequest = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/$fileId/permissions?supportsAllDrives=true")
                    .addHeader("Authorization", "Bearer $token")
                    .post(permJson.toString().toRequestBody(mediaType))
                    .build()

                val response = httpClient.newCall(permRequest).execute()
                val responseBody = response.body?.string()
                response.close()

                if (response.isSuccessful || response.code == 200 || response.code == 201) {
                    repairedFileIds.add(fileId)
                    Log.d(TAG, "Successfully confirmed public 'anyone' permission for file: $fileId")
                    return@withContext true
                } else if (responseBody?.contains("alreadyExists", ignoreCase = true) == true) {
                    repairedFileIds.add(fileId)
                    Log.d(TAG, "File $fileId already has public permission.")
                    return@withContext true
                } else {
                    Log.w(TAG, "Permission attempt $attempt failed ($responseBody). Retrying...")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Exception on permission attempt $attempt: ${e.message}")
            }

            if (attempt < maxRetries) {
                delay(500L shl (attempt - 1).coerceAtMost(3)) // 500ms, 1000ms, 2000ms backoff
            }
        }
        return@withContext false
    }

    /**
     * Finds or creates the single dedicated shared app folder ("SocialIndia_App_Media")
     * and guarantees it is shared as "anyone with the link -> reader" with 3-retry backoff.
     */
    suspend fun ensureSharedAppMediaFolder(
        token: String,
        existingFolderId: String? = null
    ): String? = withContext(Dispatchers.IO) {
        if (token.isBlank() || token.startsWith("pool_linked_")) return@withContext null
        val cacheKey = token.takeLast(24)
        sharedFolderIdsByTokenHash[cacheKey]?.takeIf { it.isNotBlank() }?.let { cachedId ->
            if (ensurePublicPermission(cachedId, token, maxRetries = 2)) return@withContext cachedId
        }
        if (!existingFolderId.isNullOrBlank()) {
            try {
                val checkReq = Request.Builder()
                    .url("https://www.googleapis.com/drive/v3/files/${existingFolderId.trim()}?fields=id,trashed,mimeType")
                    .addHeader("Authorization", "Bearer $token")
                    .get()
                    .build()
                httpClient.newCall(checkReq).execute().use { resp ->
                    val body = resp.body?.string()
                    if (resp.isSuccessful && body != null) {
                        val j = JSONObject(body)
                        if (!j.optBoolean("trashed", false)) {
                            val fid = j.optString("id")
                            if (fid.isNotBlank() && ensurePublicPermission(fid, token, maxRetries = 3)) {
                                sharedFolderIdsByTokenHash[cacheKey] = fid
                                return@withContext fid
                            }
                        }
                    }
                }
            } catch (_: Exception) {}
        }

        // Query Drive for existing SocialIndia_App_Media folder
        try {
            val q = java.net.URLEncoder.encode(
                "name='$SHARED_APP_FOLDER_NAME' and mimeType='application/vnd.google-apps.folder' and trashed=false",
                "UTF-8"
            )
            val findReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?q=$q&fields=files(id,name)&pageSize=1")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            httpClient.newCall(findReq).execute().use { resp ->
                val body = resp.body?.string()
                if (resp.isSuccessful && body != null) {
                    val arr = JSONObject(body).optJSONArray("files")
                    if (arr != null && arr.length() > 0) {
                        val foundId = arr.getJSONObject(0).optString("id")
                        if (foundId.isNotBlank() && ensurePublicPermission(foundId, token, maxRetries = 3)) {
                            sharedFolderIdsByTokenHash[cacheKey] = foundId
                            return@withContext foundId
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Folder search failed: ${e.message}")
        }

        // Create dedicated shared app media folder
        try {
            val meta = JSONObject().apply {
                put("name", SHARED_APP_FOLDER_NAME)
                put("mimeType", "application/vnd.google-apps.folder")
                put("description", "Social India public app media (anyone with link: viewer)")
            }
            val mediaType = "application/json; charset=UTF-8".toMediaTypeOrNull()
            val createReq = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?fields=id")
                .addHeader("Authorization", "Bearer $token")
                .post(meta.toString().toRequestBody(mediaType))
                .build()
            // Drive metadata-only folder creation uses /drive/v3/files (not /upload)
            val metaReq = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files?fields=id")
                .addHeader("Authorization", "Bearer $token")
                .post(meta.toString().toRequestBody(mediaType))
                .build()
            httpClient.newCall(metaReq).execute().use { resp ->
                val body = resp.body?.string()
                if (resp.isSuccessful && body != null) {
                    val createdId = JSONObject(body).optString("id")
                    if (createdId.isNotBlank()) {
                        val sharedOk = ensurePublicPermission(createdId, token, maxRetries = 3)
                        if (sharedOk) {
                            sharedFolderIdsByTokenHash[cacheKey] = createdId
                            return@withContext createdId
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Folder create failed: ${e.message}")
        }
        return@withContext null
    }

    /**
     * Retroactively checks and repairs permissions in the background for existing posts, Reels, and Stories.
     * Uses linked Admin Drive pool tokens and active Google Sign-In accounts to grant public reader rights.
     */
    fun repairPermissionAsync(fileId: String) {
        if (fileId.isBlank() || repairedFileIds.contains(fileId) || !inFlightRepairs.add(fileId)) return

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val tokens = mutableListOf<String>()

                // 1. Gather cached tokens and Admin Drive Storage Pool accounts
                for (tok in cachedBearerTokens) {
                    if (tok.isNotBlank() && !tok.startsWith("pool_linked_") && !tok.startsWith("1//") && !tokens.contains(tok)) {
                        tokens.add(tok)
                    }
                }
                try {
                    val accounts = AdminDriveStoragePoolManager.getAllAccounts()
                    for (acc in accounts) {
                        val tok = acc.accessToken.ifEmpty { acc.refreshToken }
                        if (tok.isNotBlank() && !tok.startsWith("pool_linked_") && !tokens.contains(tok)) {
                            tokens.add(tok)
                            cacheBearerToken(tok)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to load admin accounts for repair: ${e.message}")
                }

                // 2. Gather token from active Google Sign-In if available
                try {
                    val context: Context? = try { myAppInstance } catch (_: Exception) { null }
                    if (context != null) {
                        val googleAccount = GoogleSignIn.getLastSignedInAccount(context)
                        val driveScope = Scope("https://www.googleapis.com/auth/drive.file")
                        if (googleAccount != null && GoogleSignIn.hasPermissions(googleAccount, driveScope)) {
                            googleAccount.account?.let { acc ->
                                val userToken = GoogleAuthUtil.getToken(context, acc, "oauth2:https://www.googleapis.com/auth/drive.file")
                                if (userToken.isNotBlank() && !tokens.contains(userToken)) {
                                    tokens.add(userToken)
                                    cacheBearerToken(userToken)
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Could not fetch user Google token for repair: ${e.message}")
                }

                // 3. Attempt repair with each available token; only cache in repairedFileIds on real confirmation
                val permJson = JSONObject().apply {
                    put("role", "reader")
                    put("type", "anyone")
                }
                val mediaType = "application/json; charset=UTF-8".toMediaTypeOrNull()

                for (token in tokens) {
                    try {
                        val permRequest = Request.Builder()
                            .url("https://www.googleapis.com/drive/v3/files/$fileId/permissions?supportsAllDrives=true")
                            .addHeader("Authorization", "Bearer $token")
                            .post(permJson.toString().toRequestBody(mediaType))
                            .build()

                        val resp = httpClient.newCall(permRequest).execute()
                        val body = resp.body?.string()
                        resp.close()
                        if (resp.isSuccessful || resp.code == 200 || resp.code == 201 || body?.contains("alreadyExists", ignoreCase = true) == true) {
                            repairedFileIds.add(fileId)
                            Log.d(TAG, "Retroactive repair confirmed public 'anyone' for fileId: $fileId")
                            break
                        }
                    } catch (_: Exception) {
                        // Continue to next available token
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error in retroactive permission repair: ${e.message}")
            } finally {
                inFlightRepairs.remove(fileId)
            }
        }
    }

    /**
     * Normalizes any Google Drive link to a direct streaming or thumbnail endpoint without invalid API keys.
     */
    fun normalizeDriveUrl(url: String, isVideo: Boolean): String {
        val fileId = MediaResolver.extractGoogleDriveFileId(url) ?: return url
        repairPermissionAsync(fileId)

        return if (isVideo) {
            "https://drive.usercontent.google.com/download?id=$fileId&export=download&confirm=t"
        } else {
            "https://drive.google.com/thumbnail?id=$fileId&sz=w1080"
        }
    }
}
