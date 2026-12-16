package com.example.utils

import android.accounts.Account
import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.model.AdminDriveAccount
import com.example.model.RepositoryManager
import com.google.android.gms.auth.GoogleAuthUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

object AdminDriveStoragePoolManager {
    private const val TAG = "AdminDrivePool"
    private const val COLLECTION_ACCOUNTS = "admin_drive_accounts"
    const val MAX_POOL_ACCOUNTS = 100
    private const val MAX_AUTO_STORAGE_BYTES = 14L * 1024 * 1024 * 1024 // 14 GB threshold (safe before 15GB hard limit)

    fun selectCandidateAccounts(
        accounts: List<AdminDriveAccount>,
        fileSizeBytes: Long
    ): List<AdminDriveAccount> {
        return accounts
            .filter { acc ->
                val safeLimit = if (acc.totalStorageBytes > 0L) {
                    (acc.totalStorageBytes - (100L * 1024L * 1024L)).coerceAtLeast(1024L * 1024L)
                } else {
                    MAX_AUTO_STORAGE_BYTES
                }
                acc.isActive && !acc.isFull && (acc.usedStorageBytes + fileSizeBytes < safeLimit)
            }
            .sortedWith(
                compareBy<AdminDriveAccount>(
                    { it.priorityOrder },
                    { it.lastUsedTimestamp }
                )
            )
    }

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    /**
     * Get all linked admin drive accounts from Firestore ordered by priority.
     * Uses defensive field parsing so malformed Firestore documents never crash or disappear.
     */
    suspend fun getAllAccounts(): List<AdminDriveAccount> = withContext(Dispatchers.IO) {
        try {
            val snapshot = RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS).get().await()
            snapshot.documents.mapNotNull { doc ->
                try {
                    doc.toObject(AdminDriveAccount::class.java)?.copy(
                        id = doc.id.ifBlank { doc.getString("id") ?: UUID.randomUUID().toString() }
                    )
                } catch (_: Exception) {
                    try {
                        val data = doc.data ?: return@mapNotNull null
                        AdminDriveAccount(
                            id = (data["id"] as? String)?.ifBlank { doc.id } ?: doc.id,
                            email = (data["email"] as? String) ?: "",
                            displayName = (data["displayName"] as? String) ?: "",
                            clientId = (data["clientId"] as? String) ?: "",
                            clientSecret = (data["clientSecret"] as? String) ?: "",
                            accessToken = (data["accessToken"] as? String) ?: "",
                            refreshToken = (data["refreshToken"] as? String) ?: "",
                            tokenExpiry = (data["tokenExpiry"] as? Number)?.toLong() ?: 0L,
                            folderId = (data["folderId"] as? String) ?: "",
                            totalStorageBytes = (data["totalStorageBytes"] as? Number)?.toLong() ?: (15L * 1024 * 1024 * 1024),
                            usedStorageBytes = (data["usedStorageBytes"] as? Number)?.toLong() ?: 0L,
                            priorityOrder = (data["priorityOrder"] as? Number)?.toInt() ?: 1,
                            isActive = (data["isActive"] as? Boolean) ?: true,
                            isFull = (data["isFull"] as? Boolean) ?: false,
                            uploadedFilesCount = (data["uploadedFilesCount"] as? Number)?.toInt() ?: 0,
                            lastUsedTimestamp = (data["lastUsedTimestamp"] as? Number)?.toLong() ?: 0L
                        )
                    } catch (_: Exception) {
                        null
                    }
                }
            }
                .filter { it.email.isNotBlank() }
                .distinctBy { it.email.trim().lowercase() }
                .sortedWith(compareBy({ !it.isActive }, { it.isFull }, { it.priorityOrder }, { it.lastUsedTimestamp }))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load admin drive accounts", e)
            emptyList()
        }
    }

    /**
     * Link or update an Admin Drive Account in the pool (Supports up to 50+ accounts).
     * Deduplicates by email so re-linking an existing email updates it in place.
     */
    suspend fun linkOrUpdateAccount(account: AdminDriveAccount): Boolean = withContext(Dispatchers.IO) {
        try {
            val cleanEmail = account.email.trim()
            val existingAccounts = getAllAccounts()
            val matchingExisting = existingAccounts.firstOrNull {
                it.email.trim().equals(cleanEmail, ignoreCase = true)
            }
            val docId = when {
                matchingExisting != null && matchingExisting.id.isNotBlank() -> matchingExisting.id
                account.id.isNotBlank() -> account.id
                cleanEmail.isNotBlank() -> "drive_" + cleanEmail.lowercase().replace(Regex("[^a-z0-9]"), "_")
                else -> UUID.randomUUID().toString()
            }
            val finalAccount = account.copy(
                id = docId,
                email = cleanEmail,
                usedStorageBytes = if (account.usedStorageBytes > 0L) account.usedStorageBytes else (matchingExisting?.usedStorageBytes ?: 0L),
                uploadedFilesCount = if (account.uploadedFilesCount > 0) account.uploadedFilesCount else (matchingExisting?.uploadedFilesCount ?: 0)
            )
            RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                .document(docId)
                .set(finalAccount)
                .await()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save admin drive account", e)
            false
        }
    }

    /**
     * Synchronizes existing uploaded media count with the active Drive Pool account if pool stats are still zero.
     */
    suspend fun syncPoolStatsWithExistingMedia(totalMediaCount: Int) = withContext(Dispatchers.IO) {
        if (totalMediaCount <= 0) return@withContext
        try {
            val accounts = getAllAccounts()
            if (accounts.isEmpty()) return@withContext
            val totalPoolFiles = accounts.sumOf { it.uploadedFilesCount }
            val totalPoolBytes = accounts.sumOf { it.usedStorageBytes }
            if (totalPoolFiles == 0 && totalPoolBytes == 0L) {
                val primary = accounts.firstOrNull { it.isActive && !it.isFull } ?: accounts.first()
                // Average ~2.2 MB per social media photo/reel upload
                val estimatedBytes = totalMediaCount.toLong() * 2_306_867L
                RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                    .document(primary.id)
                    .update(
                        mapOf(
                            "uploadedFilesCount" to totalMediaCount,
                            "usedStorageBytes" to estimatedBytes,
                            "lastUsedTimestamp" to System.currentTimeMillis()
                        )
                    )
                    .await()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not sync initial pool media stats", e)
        }
    }

    /**
     * Records a media upload's size and file count into the highest-priority active Admin Drive Pool account,
     * automatically rolling over to the next linked account if the current one reaches capacity.
     */
    suspend fun recordMediaUploadInPool(fileSizeBytes: Long) = withContext(Dispatchers.IO) {
        if (fileSizeBytes <= 0L) return@withContext
        try {
            val target = getNextAvailableAccount() ?: return@withContext
            updateAccountStats(target.id, fileSizeBytes)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to record media upload in pool", e)
        }
    }

    /**
     * Delete an account from pool
     */
    suspend fun removeAccount(accountId: String): Boolean = withContext(Dispatchers.IO) {
        try {
            RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                .document(accountId)
                .delete()
                .await()
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to remove account", e)
            false
        }
    }

    /**
     * Fetch real storage quota directly from Google Drive API.
     * Returns Pair(totalLimitBytes, usedBytes).
     * Automatically handles free (15GB), Google One (100GB, 2TB), and Workspace/Enterprise (5TB+) accounts!
     */
    suspend fun fetchAccountStorageQuota(token: String): Pair<Long, Long>? = withContext(Dispatchers.IO) {
        try {
            if (token.isBlank() || token.startsWith("pool_linked_")) return@withContext null
            val request = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/about?fields=storageQuota")
                .addHeader("Authorization", "Bearer $token")
                .get()
                .build()
            val response = httpClient.newCall(request).execute()
            val body = response.body?.string()
            if (response.isSuccessful && body != null) {
                val json = JSONObject(body)
                val quota = json.optJSONObject("storageQuota")
                if (quota != null) {
                    val limitStr = quota.optString("limit", "")
                    val usageStr = quota.optString("usage", "")
                    val limitBytes = limitStr.toLongOrNull() ?: (15L * 1024 * 1024 * 1024)
                    val usedBytes = usageStr.toLongOrNull() ?: 0L
                    Log.d(TAG, "Fetched quota: Limit=${limitBytes / (1024 * 1024 * 1024)}GB, Used=${usedBytes / (1024 * 1024 * 1024)}GB")
                    return@withContext Pair(limitBytes, usedBytes)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error fetching storage quota from Google Drive", e)
        }
        null
    }

    /**
     * Finds the next available non-full, active admin drive account.
     * Respects each account's real limit (15 GB, 100 GB, 2 TB, 5 TB, etc.).
     */
    suspend fun getNextAvailableAccount(): AdminDriveAccount? = withContext(Dispatchers.IO) {
        try {
            val accounts = getAllAccounts()
            accounts.firstOrNull { account ->
                val safeLimit = if (account.totalStorageBytes > 0) {
                    account.totalStorageBytes - (100L * 1024 * 1024)
                } else {
                    14L * 1024 * 1024 * 1024
                }
                account.isActive && !account.isFull && (account.usedStorageBytes < safeLimit)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error finding next available account", e)
            null
        }
    }

    /**
     * Upload user media directly using the Admin Drive Storage Pool.
     * ZERO Google Sign-in needed for the normal user!
     * If current account fills up, it automatically marks it full and tries the next available account.
     */
    suspend fun uploadToAdminDrivePool(
        context: Context,
        fileUri: Uri,
        mimeType: String,
        onProgress: (Int) -> Unit = {}
    ): String? = uploadToAdminDrivePoolWithMeta(context, fileUri, mimeType, onProgress)?.mediaUrl

    suspend fun uploadToAdminDrivePoolWithMeta(
        context: Context,
        fileUri: Uri,
        mimeType: String,
        onProgress: (Int) -> Unit = {}
    ): GoogleDriveManager.UploadedDriveMeta? = withContext(Dispatchers.IO) {
        try {
            val allAccounts = getAllAccounts()
            val candidateAccounts = selectCandidateAccounts(allAccounts, 0L)
            if (candidateAccounts.isEmpty()) {
                Log.d(TAG, "No active non-full admin drive accounts configured.")
                return@withContext null
            }

            val localPath = fileUri.path
            val inputStream = if (fileUri.scheme == "file" && localPath != null) {
                java.io.FileInputStream(File(localPath))
            } else {
                context.contentResolver.openInputStream(fileUri)
            } ?: return@withContext null
            val uriLower = fileUri.toString().lowercase()
            val isImg = mimeType.startsWith("image/") || uriLower.endsWith(".jpg") || uriLower.endsWith(".jpeg") || uriLower.endsWith(".png") || uriLower.endsWith(".webp") || uriLower.endsWith(".gif")
            val isVid = !isImg && (mimeType.startsWith("video/") || mimeType.contains("mp4") || uriLower.contains("video") || uriLower.endsWith(".mp4") || uriLower.endsWith(".mov") || uriLower.endsWith(".mkv"))
            val ext = if (isVid) ".mp4" else if (mimeType.startsWith("audio/")) ".mp3" else if (mimeType.contains("png") || uriLower.endsWith(".png")) ".png" else if (mimeType.contains("webp") || uriLower.endsWith(".webp")) ".webp" else if (mimeType.contains("gif") || uriLower.endsWith(".gif")) ".gif" else ".jpg"
            val tempFile = File(context.cacheDir, "admin_pool_${System.currentTimeMillis()}$ext")
            inputStream.use { input ->
                FileOutputStream(tempFile).use { out ->
                    input.copyTo(out)
                }
            }
            val fileSize = tempFile.length()

            try {
                // Rotate across eligible accounts in priority + LRU order until one succeeds
                for (targetAccount in candidateAccounts) {
                    val safeLimit = if (targetAccount.totalStorageBytes > 0) {
                        targetAccount.totalStorageBytes - (100L * 1024 * 1024)
                    } else {
                        14L * 1024 * 1024 * 1024
                    }
                    // If this account will exceed safe threshold, mark as full and cascade to next
                    if (targetAccount.usedStorageBytes + fileSize >= safeLimit) {
                        markAccountFull(targetAccount.id, true)
                        continue
                    }

                    val uploadedMeta = uploadFileToSpecificAccount(context, tempFile, targetAccount, mimeType, isVid, ext, onProgress)
                    if (uploadedMeta != null) {
                        // Update stats & lastUsedTimestamp so next upload rotates cleanly
                        updateAccountStats(targetAccount.id, fileSize)
                        onProgress(100)
                        return@withContext uploadedMeta
                    }
                }
            } finally {
                try { tempFile.delete() } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in uploadToAdminDrivePool", e)
        }
        return@withContext null
    }

    private suspend fun refreshDeviceAccountToken(
        context: Context,
        account: AdminDriveAccount,
        staleToken: String?
    ): String? = withContext(Dispatchers.IO) {
        // 1. Prefer OAuth2 Refresh Token exchange when Client ID + Refresh Token are configured (never fails due to Play Services!)
        val defaultClient = GoogleDriveOAuthHelper.getDefaultOAuthAppClient(context)
        val cid = account.clientId.ifBlank { defaultClient?.clientId.orEmpty() }
        val csec = account.clientSecret.ifBlank { defaultClient?.clientSecret.orEmpty() }
        val rtok = account.refreshToken.trim()
        if (cid.isNotBlank() && rtok.isNotBlank() && !rtok.startsWith("ya29.") && !rtok.startsWith("pool_linked_")) {
            val res = GoogleDriveOAuthHelper.refreshAccessToken(cid, csec, rtok)
            if (res.success && res.accessToken.isNotBlank()) {
                GoogleDrivePermissionRepairManager.cacheBearerToken(res.accessToken)
                runCatching {
                    RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                        .document(account.id)
                        .update(
                            mapOf(
                                "accessToken" to res.accessToken,
                                "tokenExpiry" to res.expiresAtMs
                            )
                        )
                        .await()
                }
                return@withContext res.accessToken
            }
        }

        // 2. Fallback: Refresh via Android AccountManager / GoogleAuthUtil when account is signed in on this device
        val email = account.email.trim()
        if (email.isBlank()) return@withContext null
        return@withContext try {
            if (!staleToken.isNullOrBlank() && !staleToken.startsWith("pool_linked_")) {
                runCatching { GoogleAuthUtil.clearToken(context, staleToken) }
            }
            val sysAcc = Account(email, "com.google")
            val fresh = GoogleAuthUtil.getToken(
                context,
                sysAcc,
                "oauth2:https://www.googleapis.com/auth/drive.file"
            )
            if (!fresh.isNullOrBlank()) {
                GoogleDrivePermissionRepairManager.cacheBearerToken(fresh)
                runCatching {
                    RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                        .document(account.id)
                        .update(
                            mapOf(
                                "accessToken" to fresh,
                                "refreshToken" to fresh,
                                "tokenExpiry" to (System.currentTimeMillis() + 50L * 60L * 1000L)
                            )
                        )
                        .await()
                }
                fresh
            } else {
                null
            }
        } catch (e: Exception) {
            Log.d(TAG, "Device token refresh skipped for $email: ${e.message}")
            null
        }
    }

    private suspend fun uploadFileToSpecificAccount(
        context: Context,
        tempFile: File,
        account: AdminDriveAccount,
        mimeType: String,
        isVid: Boolean,
        ext: String,
        onProgress: (Int) -> Unit = {}
    ): GoogleDriveManager.UploadedDriveMeta? = withContext(Dispatchers.IO) {
        try {
            val initialToken = account.accessToken.ifEmpty { account.refreshToken }
            val actualMime = when {
                isVid && (mimeType == "application/octet-stream" || mimeType.isEmpty()) -> "video/mp4"
                !isVid && (mimeType == "application/octet-stream" || mimeType.isEmpty()) -> "image/jpeg"
                else -> mimeType
            }

            val isTokenKnownExpired = account.tokenExpiry > 0L && System.currentTimeMillis() >= (account.tokenExpiry - 60_000L)
            if (!isTokenKnownExpired && initialToken.isNotBlank() && !initialToken.startsWith("pool_linked_")) {
                val sharedFolderId = GoogleDrivePermissionRepairManager.ensureSharedAppMediaFolder(initialToken, account.folderId)
                if (!sharedFolderId.isNullOrBlank() && sharedFolderId != account.folderId) {
                    runCatching {
                        RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                            .document(account.id)
                            .update("folderId", sharedFolderId)
                            .await()
                    }
                }
                val firstTry = GoogleDriveManager.uploadLocalFileResumableWithToken(
                    file = tempFile,
                    fileName = "SocialIndia_${System.currentTimeMillis()}$ext",
                    mimeType = actualMime,
                    token = initialToken,
                    folderId = sharedFolderId ?: account.folderId.takeIf { it.isNotBlank() },
                    onProgress = onProgress
                )
                if (firstTry != null) return@withContext firstTry
            }

            // Access token was missing, placeholder, or expired (401): auto-refresh on this device and retry!
            val refreshedToken = refreshDeviceAccountToken(context, account, initialToken)
            if (!refreshedToken.isNullOrBlank()) {
                val sharedFolderId = GoogleDrivePermissionRepairManager.ensureSharedAppMediaFolder(refreshedToken, account.folderId)
                if (!sharedFolderId.isNullOrBlank() && sharedFolderId != account.folderId) {
                    runCatching {
                        RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                            .document(account.id)
                            .update("folderId", sharedFolderId)
                            .await()
                    }
                }
                return@withContext GoogleDriveManager.uploadLocalFileResumableWithToken(
                    file = tempFile,
                    fileName = "SocialIndia_${System.currentTimeMillis()}$ext",
                    mimeType = actualMime,
                    token = refreshedToken,
                    folderId = sharedFolderId ?: account.folderId.takeIf { it.isNotBlank() },
                    onProgress = onProgress
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Exception uploading to account ${account.email}", e)
        }
        return@withContext null
    }

    private suspend fun markAccountFull(accountId: String, isFull: Boolean) {
        try {
            RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS)
                .document(accountId)
                .update(mapOf("isFull" to isFull))
                .await()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update full status", e)
        }
    }

    private suspend fun updateAccountStats(accountId: String, additionalBytes: Long) {
        try {
            val docRef = RepositoryManager.firestore.collection(COLLECTION_ACCOUNTS).document(accountId)
            RepositoryManager.firestore.runTransaction { tx ->
                val snapshot = tx.get(docRef)
                val currentBytes = snapshot.getLong("usedStorageBytes") ?: 0L
                val currentCount = snapshot.getLong("uploadedFilesCount")?.toInt() ?: 0
                val totalCapacity = snapshot.getLong("totalStorageBytes") ?: (15L * 1024 * 1024 * 1024)
                val safeLimit = if (totalCapacity > 0) totalCapacity - (100L * 1024 * 1024) else (14L * 1024 * 1024 * 1024)
                val newBytes = currentBytes + additionalBytes
                val isNowFull = newBytes >= safeLimit

                tx.update(
                    docRef,
                    mapOf(
                        "usedStorageBytes" to newBytes,
                        "uploadedFilesCount" to (currentCount + 1),
                        "lastUsedTimestamp" to System.currentTimeMillis(),
                        "isFull" to isNowFull
                    )
                )
            }.await()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update stats", e)
        }
    }
}
