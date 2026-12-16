package com.example.repository

import android.util.Log
import com.example.utils.GoogleDriveManager
import com.example.utils.MediaResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Uploads any user media (including >100 MB videos) directly into the owner's 5 TB Google Drive
 * shared app folder via short-lived server-minted resumable upload sessions.
 *
 * Security: Drive OAuth credentials/refresh tokens NEVER leave Cloud Functions (`admin_secrets`).
 * Normal users never get Drive secrets and don't need Google Drive login to upload.
 */
object ServerDriveUploadClient {
    private const val TAG = "ServerDriveUploadClient"

    @Volatile
    private var serverUnavailableUntilMs: Long = 0L

    suspend fun uploadTo5TbAdminPool(
        file: File,
        fileName: String,
        mimeType: String,
        onProgress: (Int) -> Unit = {}
    ): GoogleDriveManager.UploadedDriveMeta? = withContext(Dispatchers.IO) {
        if (!file.exists() || file.length() <= 0L) return@withContext null
        val now = System.currentTimeMillis()
        if (now < serverUnavailableUntilMs) return@withContext null
        try {
            val mintPayload = JSONObject().apply {
                put("fileName", fileName)
                put("mimeType", mimeType)
                put("sizeBytes", file.length())
            }
            val mintRes = ServerWalletClient.callFunction("mintDriveUploadSession", mintPayload)
            val mintJson = mintRes.getOrElse { err ->
                val msg = err.message.orEmpty()
                if (err is CloudFunctionNotDeployedException ||
                    msg.contains("404") || msg.contains("Not Found", ignoreCase = true) ||
                    msg.contains("UNAVAILABLE", ignoreCase = true) ||
                    msg.contains("not configured", ignoreCase = true)
                ) {
                    serverUnavailableUntilMs = System.currentTimeMillis() + 5L * 60L * 1000L
                }
                Log.d(TAG, "mintDriveUploadSession unavailable/failed: $msg")
                return@withContext null
            }
            val sessionUri = mintJson.optString("sessionUri")
            val accountId = mintJson.optString("accountId")
            if (sessionUri.isBlank()) {
                Log.w(TAG, "mintDriveUploadSession returned blank sessionUri")
                return@withContext null
            }

            onProgress(10)
            val completedJson = GoogleDriveManager.uploadFileToResumableSession(
                file = file,
                mimeType = mimeType,
                sessionUri = sessionUri
            ) { chunkPct ->
                onProgress((10 + (chunkPct * 0.80f).toInt()).coerceIn(10, 90))
            } ?: return@withContext null

            val fileId = completedJson.optString("id")
            if (fileId.isBlank()) return@withContext null

            val actualMime = completedJson.optString("mimeType").ifBlank { mimeType }
            val sizeBytes = completedJson.optString("size").toLongOrNull() ?: file.length()

            // Confirm public anyone:reader permission on server (3 retries + backoff) before saving post/profile
            val finPayload = JSONObject().apply {
                put("fileId", fileId)
                put("mimeType", actualMime)
                put("sizeBytes", sizeBytes)
                if (accountId.isNotBlank()) put("accountId", accountId)
            }
            val finRes = ServerWalletClient.callFunction("finalizeDriveUploadPermission", finPayload)
            val finJson = finRes.getOrElse { err ->
                Log.e(TAG, "finalizeDriveUploadPermission failed for $fileId: ${err.message}")
                return@withContext null
            }
            if (!finJson.optBoolean("shared", false)) {
                Log.e(TAG, "Server did not confirm public permission for $fileId")
                return@withContext null
            }

            onProgress(98)
            val isImg = actualMime.startsWith("image/", ignoreCase = true)
            val resolvedUrl = if (isImg) {
                MediaResolver.buildDriveImageUrl(fileId, 1080)
            } else {
                MediaResolver.buildDriveVideoUrl(fileId)
            }
            GoogleDriveManager.UploadedDriveMeta(
                fileId = fileId,
                mediaUrl = resolvedUrl,
                mimeType = actualMime,
                sizeBytes = sizeBytes
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Server Drive upload failed: ${e.message}")
            null
        }
    }

    suspend fun saveAdminDriveOAuthConfig(
        clientId: String,
        clientSecret: String,
        refreshToken: String,
        folderId: String = ""
    ): Result<JSONObject> {
        val payload = JSONObject().apply {
            put("clientId", clientId.trim())
            put("clientSecret", clientSecret.trim())
            put("refreshToken", refreshToken.trim())
            if (folderId.isNotBlank()) put("folderId", folderId.trim())
        }
        return ServerWalletClient.callFunction("adminSaveDriveOAuthConfig", payload)
    }
}
