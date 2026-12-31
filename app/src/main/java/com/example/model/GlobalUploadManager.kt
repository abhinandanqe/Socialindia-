package com.example.model

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.security.InputGuard
import com.example.worker.MediaUploadWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class UploadStatus {
    IDLE,
    PREPARING,
    UPLOADING,
    PROCESSING,
    SUCCESS,
    ERROR
}

data class ActiveUpload(
    val id: String = UUID.randomUUID().toString(),
    val thumbnailUri: Uri? = null,
    val caption: String = "",
    val isVideo: Boolean = true,
    val progress: Float = 0f,
    val statusText: String = "Preparing upload...",
    val status: UploadStatus = UploadStatus.IDLE,
    val errorMessage: String? = null,
    val canRetry: Boolean = false,
    val itemCount: Int = 1
)

/**
 * Resumable WorkManager-backed Global Upload Coordinator.
 * Persists upload specs on disk and executes via FOREGROUND_SERVICE_TYPE_DATA_SYNC
 * so uploads finish even when the app is closed or swiped away.
 */
object GlobalUploadManager {
    private const val MAX_VIDEO_BYTES = 250L * 1024L * 1024L
    private const val MAX_IMAGE_BYTES = 25L * 1024L * 1024L

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _currentUpload = MutableStateFlow<ActiveUpload?>(null)
    val currentUpload: StateFlow<ActiveUpload?> = _currentUpload.asStateFlow()

    @Volatile
    private var lastUploadId: String? = null

    var onUploadSuccessCallback: (() -> Unit)? = null

    fun getSpecFile(context: Context, uploadId: String): File {
        val dir = File(context.applicationContext.filesDir, "pending_uploads").apply { mkdirs() }
        return File(dir, "$uploadId.json")
    }

    private fun resolveFileSizeBytes(context: Context, uri: Uri): Long {
        return try {
            if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                File(uri.path!!).length()
            } else {
                var size = -1L
                context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0 && !cursor.isNull(idx)) size = cursor.getLong(idx)
                    }
                }
                size
            }
        } catch (_: Exception) {
            -1L
        }
    }

    /**
     * Copies content:// URIs into persistent app storage so WorkManager survives process death / gallery permission loss.
     */
    private fun copyUriToPersistentUploadCache(context: Context, uri: Uri, uploadId: String, idx: Int, isVideo: Boolean): Uri {
        if (uri == Uri.EMPTY) return uri
        val s = uri.scheme?.lowercase().orEmpty()
        if (s == "http" || s == "https" || (s == "file" && !uri.path.isNullOrBlank() && File(uri.path!!).exists())) {
            return uri
        }
        return try {
            val dir = File(context.applicationContext.filesDir, "pending_uploads_media").apply { mkdirs() }
            val ext = if (isVideo) "mp4" else "jpg"
            val dest = File(dir, "${uploadId}_${idx}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
            if (dest.exists() && dest.length() > 0L) Uri.fromFile(dest) else uri
        } catch (_: Exception) {
            uri
        }
    }

    fun startUpload(
        context: Context,
        mediaUris: List<Uri>,
        caption: String,
        userId: String,
        musicTrack: String? = null,
        musicTrackUrl: String? = null,
        musicTrackImageUrl: String? = null,
        musicTrackId: String? = null,
        musicTrackArtist: String? = null,
        isVideo: Boolean = true,
        collaboratorIds: List<String> = emptyList(),
        isPremium: Boolean = false,
        premiumPrice: Double = 0.0,
        isTrialReel: Boolean = false,
        trialAudience: String = "test_audience",
        addYoursPromptId: String? = null,
        addYoursPromptText: String? = null,
        videoWidth: Int = 0,
        videoHeight: Int = 0,
        aspectRatio: Float = 0f,
        mentionedUsers: List<User> = emptyList(),
        isPaidPost: Boolean = false,
        postUnlockPrice: Double = 0.0,
        accessType: String = "PUBLIC",
        visibility: String = "PUBLIC",
        teaserCaption: String = "",
        customCoverUri: Uri? = null,
        hideLikes: Boolean = false,
        closeFriendsOnly: Boolean = false,
        filterId: String = "normal",
        filterIntensity: Float = 1f,
        isFilterBaked: Boolean = false,
        locationName: String = "",
        latitude: Double = 0.0,
        longitude: Double = 0.0,
        monetizationEnabled: Boolean = true,
        inStreamAdsEnabled: Boolean = true,
        giftsEnabled: Boolean = true,
        isBrandedContent: Boolean = false,
        brandPartnerName: String = "",
        allowComments: Boolean = true,
        allowReuse: Boolean = true,
        visualSearch: Boolean = true,
        highQualityUpload: Boolean = true,
        saveCopyToDevice: Boolean = true,
        aiGeneratedLabel: Boolean = false,
        includeWatermark: Boolean = true,
        postOnlyToProfile: Boolean = false,
        hideShareCounts: Boolean = false,
        altText: String = ""
    ) {
        if (mediaUris.isEmpty()) return
        val existingStatus = _currentUpload.value?.status
        if (existingStatus != null && existingStatus != UploadStatus.SUCCESS && existingStatus != UploadStatus.ERROR) return

        val appContext = context.applicationContext
        val safeCaption = InputGuard.sanitizeCaption(caption)
        val safeTeaserCaption = InputGuard.sanitizeCaption(teaserCaption)
        val firstUri = mediaUris.first()

        val maxBytes = if (isVideo) MAX_VIDEO_BYTES else MAX_IMAGE_BYTES
        val maxMbLabel = if (isVideo) "250 MB" else "25 MB"
        for (uri in mediaUris) {
            val sizeBytes = resolveFileSizeBytes(appContext, uri)
            if (sizeBytes > maxBytes) {
                _currentUpload.value = ActiveUpload(
                    thumbnailUri = firstUri,
                    caption = safeCaption,
                    isVideo = isVideo,
                    progress = 0f,
                    statusText = "File exceeds $maxMbLabel limit. Please trim or compress.",
                    status = UploadStatus.ERROR,
                    errorMessage = "File too large",
                    canRetry = false
                )
                return
            }
        }

        val uploadId = UUID.randomUUID().toString()
        lastUploadId = uploadId

        val persistentUris = mediaUris.mapIndexed { idx, uri ->
            copyUriToPersistentUploadCache(appContext, uri, uploadId, idx, isVideo)
        }
        val persistentCover = customCoverUri?.let {
            copyUriToPersistentUploadCache(appContext, it, uploadId, 99, false)
        }

        val specJson = JSONObject().apply {
            put("uploadId", uploadId)
            put("postId", UUID.randomUUID().toString())
            put("isStory", false)
            put("mediaUris", JSONArray(persistentUris.map { it.toString() }))
            put("caption", safeCaption)
            put("userId", userId)
            put("musicTrack", musicTrack.orEmpty())
            put("musicTrackUrl", musicTrackUrl.orEmpty())
            put("musicTrackImageUrl", musicTrackImageUrl.orEmpty())
            put("musicTrackId", musicTrackId.orEmpty())
            put("musicTrackArtist", musicTrackArtist.orEmpty())
            put("isVideo", isVideo)
            put("collaboratorIds", JSONArray(collaboratorIds))
            put("isPremium", isPremium)
            put("premiumPrice", premiumPrice)
            put("isTrialReel", isTrialReel)
            put("trialAudience", trialAudience)
            put("addYoursPromptId", addYoursPromptId.orEmpty())
            put("addYoursPromptText", addYoursPromptText.orEmpty())
            put("videoWidth", videoWidth)
            put("videoHeight", videoHeight)
            put("aspectRatio", aspectRatio.toDouble())
            put(
                "mentionedUsers",
                JSONArray().apply {
                    mentionedUsers.forEach { u ->
                        put(JSONObject().apply {
                            put("id", u.id)
                            put("username", u.username)
                            put("avatarUrl", u.avatarUrl)
                        })
                    }
                }
            )
            put("isPaidPost", isPaidPost)
            put("postUnlockPrice", postUnlockPrice)
            put("accessType", accessType)
            put("visibility", visibility)
            put("teaserCaption", safeTeaserCaption)
            put("customCoverUri", persistentCover?.toString().orEmpty())
            put("hideLikes", hideLikes)
            put("closeFriendsOnly", closeFriendsOnly)
            put("filterId", filterId)
            put("filterIntensity", filterIntensity.toDouble())
            put("isFilterBaked", isFilterBaked)
            put("locationName", locationName)
            put("latitude", latitude)
            put("longitude", longitude)
            put("monetizationEnabled", monetizationEnabled)
            put("inStreamAdsEnabled", inStreamAdsEnabled)
            put("giftsEnabled", giftsEnabled)
            put("isBrandedContent", isBrandedContent)
            put("brandPartnerName", if (isBrandedContent) brandPartnerName.trim().take(80) else "")
            put("allowComments", allowComments)
            put("allowReuse", allowReuse)
            put("visualSearch", visualSearch)
            put("highQualityUpload", highQualityUpload)
            put("saveCopyToDevice", saveCopyToDevice)
            put("aiGeneratedLabel", aiGeneratedLabel)
            put("includeWatermark", includeWatermark)
            put("postOnlyToProfile", postOnlyToProfile)
            put("hideShareCounts", hideShareCounts)
            put("altText", altText.trim().take(500))
        }
        getSpecFile(appContext, uploadId).writeText(specJson.toString())

        _currentUpload.value = ActiveUpload(
            id = uploadId,
            thumbnailUri = firstUri,
            caption = safeCaption,
            isVideo = isVideo,
            progress = 0.05f,
            statusText = "Uploading in background...",
            status = UploadStatus.PREPARING,
            canRetry = false,
            itemCount = mediaUris.size
        )

        enqueueWorkRequest(appContext, uploadId)
    }

    fun startStoryUpload(
        context: Context,
        mediaUri: Uri?,
        isVideo: Boolean,
        textOverlay: String,
        userId: String,
        musicTrackUrl: String? = null,
        musicTrackName: String? = null,
        musicTrackArtist: String? = null,
        mentionedUserId: String? = null,
        mentionedUsername: String? = null,
        isReback: Boolean = false,
        repostedPostId: String? = null,
        isCloseFriendsOnly: Boolean = false,
        stickersJson: String = "",
        isExclusiveContent: Boolean = false,
        exclusivePrice: Double = 0.0,
        teaserCaption: String = "",
        filterId: String = "normal",
        filterIntensity: Float = 1f,
        isFilterBaked: Boolean = false
    ) {
        val appContext = context.applicationContext
        val uploadId = UUID.randomUUID().toString()
        lastUploadId = uploadId
        val persistentUri = mediaUri?.let { copyUriToPersistentUploadCache(appContext, it, uploadId, 0, isVideo) }

        val specJson = JSONObject().apply {
            put("uploadId", uploadId)
            put("postId", UUID.randomUUID().toString())
            put("isStory", true)
            put("mediaUris", JSONArray().apply { if (persistentUri != null) put(persistentUri.toString()) })
            put("caption", InputGuard.sanitizeCaption(textOverlay))
            put("textOverlay", InputGuard.sanitizeCaption(textOverlay))
            put("userId", userId)
            put("musicTrack", musicTrackName.orEmpty())
            put("musicTrackUrl", musicTrackUrl.orEmpty())
            put("musicTrackArtist", musicTrackArtist.orEmpty())
            put("mentionedUserId", mentionedUserId.orEmpty())
            put("mentionedUsername", mentionedUsername.orEmpty())
            put("isReback", isReback)
            put("repostedPostId", repostedPostId.orEmpty())
            put("closeFriendsOnly", isCloseFriendsOnly)
            put("stickersJson", stickersJson)
            put("isVideo", isVideo)
            put("isPaidPost", isExclusiveContent)
            put("postUnlockPrice", exclusivePrice)
            put("teaserCaption", InputGuard.sanitizeCaption(teaserCaption))
            put("filterId", filterId)
            put("filterIntensity", filterIntensity.toDouble())
            put("isFilterBaked", isFilterBaked)
        }
        getSpecFile(appContext, uploadId).writeText(specJson.toString())

        _currentUpload.value = ActiveUpload(
            id = uploadId,
            thumbnailUri = persistentUri ?: mediaUri,
            caption = teaserCaption.ifBlank { textOverlay }.ifBlank { "Story" },
            isVideo = isVideo,
            progress = 0.08f,
            statusText = "Publishing story...",
            status = UploadStatus.PREPARING,
            canRetry = false,
            itemCount = 1
        )
        enqueueWorkRequest(appContext, uploadId)
    }

    private fun enqueueWorkRequest(appContext: Context, uploadId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<MediaUploadWorker>()
            .setInputData(workDataOf(MediaUploadWorker.KEY_UPLOAD_ID to uploadId))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag("social_india_upload")
            .build()

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "upload_$uploadId",
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun retryUploadById(context: Context, uploadId: String) {
        val appContext = context.applicationContext
        val spec = getSpecFile(appContext, uploadId)
        if (!spec.exists()) return
        lastUploadId = uploadId
        _currentUpload.value = (_currentUpload.value ?: ActiveUpload(id = uploadId)).copy(
            id = uploadId,
            progress = 0.08f,
            statusText = "Retrying background upload...",
            status = UploadStatus.PREPARING,
            errorMessage = null,
            canRetry = false
        )
        enqueueWorkRequest(appContext, uploadId)
    }

    fun retryLastUpload(context: Context) {
        val id = lastUploadId ?: _currentUpload.value?.id ?: return
        retryUploadById(context, id)
    }

    fun markCancelledByUser(context: Context, uploadId: String) {
        runCatching { getSpecFile(context, uploadId).delete() }
        if (_currentUpload.value?.id == uploadId) {
            _currentUpload.value = null
        }
    }

    fun updateWorkerProgress(
        uploadId: String,
        thumbnailUri: Uri?,
        caption: String,
        isVideo: Boolean,
        progress: Float,
        statusText: String,
        status: UploadStatus
    ) {
        _currentUpload.value = ActiveUpload(
            id = uploadId,
            thumbnailUri = thumbnailUri,
            caption = caption,
            isVideo = isVideo,
            progress = progress,
            statusText = statusText,
            status = status,
            canRetry = false
        )
    }

    fun updateWorkerSuccess(
        uploadId: String,
        thumbnailUri: Uri?,
        caption: String,
        isVideo: Boolean,
        publishedVideo: Video? = null
    ) {
        _currentUpload.value = ActiveUpload(
            id = uploadId,
            thumbnailUri = thumbnailUri,
            caption = caption,
            isVideo = isVideo,
            progress = 1f,
            statusText = "Shared successfully! 🎉",
            status = UploadStatus.SUCCESS,
            canRetry = false
        )
        if (publishedVideo != null) {
            com.example.ui.GlobalState.latestPublishedVideo.value = publishedVideo
        }
        RepositoryManager.setCachedFeedVideos(emptyList())
        com.example.ui.GlobalState.homeFeedRefreshTrigger.value = System.currentTimeMillis()
        onUploadSuccessCallback?.invoke()
        managerScope.launch {
            delay(2800L)
            if (_currentUpload.value?.id == uploadId && _currentUpload.value?.status == UploadStatus.SUCCESS) {
                _currentUpload.value = null
            }
        }
    }

    fun updateWorkerError(
        uploadId: String,
        thumbnailUri: Uri?,
        caption: String,
        isVideo: Boolean,
        errorMsg: String,
        canRetry: Boolean
    ) {
        _currentUpload.value = ActiveUpload(
            id = uploadId,
            thumbnailUri = thumbnailUri,
            caption = caption,
            isVideo = isVideo,
            progress = 0f,
            statusText = errorMsg,
            status = UploadStatus.ERROR,
            errorMessage = errorMsg,
            canRetry = canRetry
        )
    }

    internal fun dismissIfCurrent(uploadId: String) {
        val current = _currentUpload.value ?: return
        if (current.id == uploadId) _currentUpload.compareAndSet(current, null)
    }

    fun dismissUpload() {
        _currentUpload.value = null
    }
}
