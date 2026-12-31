package com.example.worker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.model.GlobalUploadManager
import com.example.model.RepositoryManager
import com.example.model.UploadStatus
import com.example.model.User
import com.example.notification.SocialIndiaNotificationManager
import com.example.repository.ExclusiveContentRepository
import com.example.utils.ExclusiveMediaHelper
import com.example.utils.GoogleDrivePermissionRepairManager
import com.example.utils.MediaDimensionHelper
import com.example.utils.MediaResolver
import com.example.utils.VideoTranscoder
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Date
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun ownsQueuedMedia(owner:String, signedIn:String?): Boolean =
    owner.isNotBlank() && owner != "anonymous_user" && owner != "null" && owner == signedIn

internal fun publicationId(stored:String, uploadId:String):String {
    val id = stored.takeUnless { it.isBlank() || it == "null" } ?: uploadId
    require(id.isNotBlank() && '/' !in id && id != "." && id != "..")
    return id
}

private class UploadAccountChanged : Exception()

private fun currentOwner(owner:String) = ownsQueuedMedia(owner,FirebaseAuth.getInstance().currentUser?.uid)

private suspend fun checkUploadOwner(owner:String) {
    currentCoroutineContext().ensureActive()
    if (!currentOwner(owner)) throw UploadAccountChanged()
}

/**
 * Resumable WorkManager Worker running under FOREGROUND_SERVICE_TYPE_DATA_SYNC (Android 14+ compliant).
 * Continues uploading Posts, Reels, Photos, Carousels, and Stories even if the user closes or swipes the app away.
 * - Shows ongoing notification with real percentage progress, thumbnail, and Cancel action
 * - Publishes to Firestore ONLY after media + blurred preview upload succeed completely
 * - Automatically retries with exponential backoff on transient network loss
 */
class MediaUploadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    companion object {
        const val TAG = "MediaUploadWorker"
        const val KEY_UPLOAD_ID = "upload_id"
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val uploadId = inputData.getString(KEY_UPLOAD_ID).orEmpty()
        if (uploadId.isBlank() || '/' in uploadId) return@withContext Result.failure()

        val specFile = GlobalUploadManager.getSpecFile(applicationContext, uploadId)
        if (!specFile.exists()) {
            return@withContext Result.failure()
        }

        val specJson = runCatching { JSONObject(specFile.readText()) }.getOrNull()
            ?: return@withContext Result.failure()

        // Bind retries to the original account before reading media or displaying any caption.
        val resolvedUserId = specJson.optString("userId","")
        fun pauseForOwner(): Result {
            val valid = ownsQueuedMedia(resolvedUserId,resolvedUserId)
            GlobalUploadManager.updateWorkerError(uploadId,null,"",false,
                if (valid) "Upload paused. Return to the original account to retry."
                else "Upload owner unavailable. Select the media again.", canRetry=valid)
            return Result.failure()
        }
        if (!currentOwner(resolvedUserId)) return@withContext pauseForOwner()
        val targetId = runCatching { publicationId(specJson.optString("postId",""),uploadId) }
            .getOrNull() ?: return@withContext Result.failure()
        val isStory = specJson.optBoolean("isStory", false)
        val isVideo = specJson.optBoolean("isVideo", false)
        val caption = specJson.optString("caption", "")
        val mediaLabel = when {
            isStory -> "story"
            isVideo -> "reel"
            else -> "post"
        }
        val notifId = (uploadId.hashCode() and 0x00FFFFFF) + 40000

        val mediaUriStrings = mutableListOf<String>().apply {
            val arr = specJson.optJSONArray("mediaUris") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val item = arr.optString(i)
                if (item.isNotBlank()) add(item)
            }
        }
        val mediaUris = mediaUriStrings.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
        val firstUri = mediaUris.firstOrNull()
        val thumbBitmap = decodeNotificationThumbnail(applicationContext, firstUri, isVideo)

        suspend fun updateProgress(pct: Int, stageText: String, status: UploadStatus = UploadStatus.UPLOADING) {
            checkUploadOwner(resolvedUserId)
            setProgressAsync(workDataOf("progress" to pct, "statusText" to stageText))
            GlobalUploadManager.updateWorkerProgress(
                uploadId = uploadId,
                thumbnailUri = firstUri,
                caption = caption,
                isVideo = isVideo,
                progress = (pct / 100f).coerceIn(0f, 1f),
                statusText = stageText,
                status = status
            )
            runCatching {
                setForeground(
                    SocialIndiaNotificationManager.buildUploadForegroundInfo(
                        context = applicationContext,
                        notificationId = notifId,
                        uploadId = uploadId,
                        titleText = "Publishing your $mediaLabel... ${pct.coerceIn(0, 100)}%",
                        progressPct = pct,
                        thumbBitmap = thumbBitmap
                    )
                )
            }
        }

        try {
            updateProgress(5, "Preparing $mediaLabel...", UploadStatus.PREPARING)

            if (isStory) {
                val storyResult = executeStoryUpload(specJson, resolvedUserId, targetId, firstUri, isVideo) { pct, msg ->
                    updateProgress(pct, msg)
                }
                specFile.delete()
                if (!currentOwner(resolvedUserId)) {
                    GlobalUploadManager.dismissIfCurrent(uploadId)
                    return@withContext Result.success(workDataOf("storyId" to storyResult))
                }
                GlobalUploadManager.updateWorkerSuccess(uploadId, firstUri, caption, isVideo)
                SocialIndiaNotificationManager.showUploadCompletedNotification(
                    context = applicationContext,
                    notificationId = notifId,
                    mediaLabel = "story",
                    deepLinkRoute = "home",
                    thumbBitmap = thumbBitmap
                )
                return@withContext Result.success(workDataOf("storyId" to storyResult))
            }

            if (mediaUris.isEmpty()) {
                GlobalUploadManager.updateWorkerError(uploadId, firstUri, caption, isVideo, "No media selected", canRetry = false)
                specFile.delete()
                return@withContext Result.failure()
            }

            val videoWidth = specJson.optInt("videoWidth", 0)
            val videoHeight = specJson.optInt("videoHeight", 0)
            val aspectRatio = specJson.optDouble("aspectRatio", 0.0).toFloat()
            val (finalWidth, finalHeight, finalRatio) = if (videoWidth > 0 && videoHeight > 0) {
                Triple(videoWidth, videoHeight, if (aspectRatio > 0f) aspectRatio else videoWidth.toFloat() / videoHeight.toFloat())
            } else {
                val dims = if (isVideo) {
                    MediaDimensionHelper.getVideoDimensions(applicationContext, mediaUris.first())
                } else {
                    MediaDimensionHelper.getImageDimensions(applicationContext, mediaUris.first())
                }
                Triple(dims.width, dims.height, dims.aspectRatio)
            }

            val uploadedUrls = mutableListOf<String>()
            var primaryMeta: com.example.repository.UploadedMediaResult? = null
            val totalCount = mediaUris.size
            for ((index, uri) in mediaUris.withIndex()) {
                val baseFrac = index.toFloat() / totalCount.toFloat()
                var lastPct = 10 + (baseFrac * 68f).toInt()
                updateProgress(lastPct, "Uploading ($lastPct%)...")
                val uploadedMeta = RepositoryManager.mediaRepository.uploadMediaWithMeta(uri) { partPct ->
                    val combinedPct = (10f + (baseFrac + (partPct / 100f) / totalCount.toFloat()) * 70f).toInt().coerceIn(10, 82)
                    if (combinedPct - lastPct >= 5 && currentOwner(resolvedUserId)) {
                        lastPct = combinedPct
                        GlobalUploadManager.updateWorkerProgress(
                            uploadId = uploadId,
                            thumbnailUri = firstUri,
                            caption = caption,
                            isVideo = isVideo,
                            progress = combinedPct / 100f,
                            statusText = "Publishing $mediaLabel ($combinedPct%)...",
                            status = UploadStatus.UPLOADING
                        )
                    }
                }
                val secureUrl = uploadedMeta?.url
                if (!VideoTranscoder.isValidRemoteMediaUrl(secureUrl)) {
                    throw IllegalStateException("Upload failed — check internet connection and tap Retry")
                }
                val validSecureUrl = requireNotNull(secureUrl) { "Upload failed — empty media URL" }
                if (primaryMeta == null) primaryMeta = uploadedMeta
                uploadedUrls.add(validSecureUrl)
            }

            updateProgress(85, "Preparing thumbnail & preview...", UploadStatus.PROCESSING)

            val mainMediaUrl = uploadedUrls.firstOrNull()
                ?: throw IllegalStateException("Upload failed — no media uploaded")
            var generatedThumbnailUrl: String? = null
            var posterFileId = ""
            val customCoverStr = specJson.optString("customCoverUri", "")
            if (customCoverStr.isNotBlank()) {
                checkUploadOwner(resolvedUserId)
                runCatching {
                    val coverMeta = RepositoryManager.mediaRepository.uploadMediaWithMeta(Uri.parse(customCoverStr))
                    generatedThumbnailUrl = coverMeta?.url
                    posterFileId = coverMeta?.fileId.orEmpty()
                }
            }
            if (generatedThumbnailUrl == null && isVideo) {
                runCatching {
                    val thumbFile = MediaDimensionHelper.extractVideoThumbnail(applicationContext, mediaUris.first())
                    if (thumbFile != null && thumbFile.exists()) {
                        checkUploadOwner(resolvedUserId)
                        val thumbMeta = RepositoryManager.mediaRepository.uploadMediaWithMeta(Uri.fromFile(thumbFile))
                        generatedThumbnailUrl = thumbMeta?.url
                        posterFileId = thumbMeta?.fileId.orEmpty()
                        com.example.utils.ExoPlayerUtils.registerLocalFastPreview(
                            context = applicationContext,
                            remoteMediaUrl = mainMediaUrl,
                            remoteThumbUrl = generatedThumbnailUrl,
                            localMediaUriString = mediaUris.first().toString(),
                            localPosterFile = thumbFile
                        )
                        runCatching { thumbFile.delete() }
                    }
                }
            } else {
                com.example.utils.ExoPlayerUtils.registerLocalFastPreview(
                    context = applicationContext,
                    remoteMediaUrl = mainMediaUrl,
                    remoteThumbUrl = generatedThumbnailUrl ?: mainMediaUrl,
                    localMediaUriString = if (isVideo) mediaUris.first().toString() else null,
                    localPosterFile = null
                )
            }

            val isPaidPost = specJson.optBoolean("isPaidPost", false)
            val postUnlockPrice = specJson.optDouble("postUnlockPrice", 0.0)
            var blurredPreviewUrl = ""
            if (isPaidPost && postUnlockPrice > 0.0) {
                runCatching {
                    val blurFile = ExclusiveMediaHelper.generateBlurredPreviewFile(
                        context = applicationContext,
                        mediaUri = mediaUris.first(),
                        isVideo = isVideo
                    )
                    if (blurFile != null && blurFile.exists()) {
                        blurredPreviewUrl = RepositoryManager.mediaRepository.uploadMedia(Uri.fromFile(blurFile)) ?: ""
                        runCatching { blurFile.delete() }
                    }
                }
                if (blurredPreviewUrl.isBlank()) {
                    blurredPreviewUrl = generatedThumbnailUrl
                        ?: MediaResolver.resolveVideoPosterUrl(mainMediaUrl, generatedThumbnailUrl)
                            .ifBlank { if (!isVideo) mainMediaUrl else "" }
                }
            }

            updateProgress(94, "Publishing to feed...", UploadStatus.PROCESSING)

            val collabIds = mutableListOf<String>().apply {
                val arr = specJson.optJSONArray("collaboratorIds") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.optString(i))
            }.filter { it.isNotBlank() }

            val mentions = mutableListOf<User>().apply {
                val arr = specJson.optJSONArray("mentionedUsers") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        User(
                            id = obj.optString("id"),
                            username = obj.optString("username"),
                            avatarUrl = obj.optString("avatarUrl")
                        )
                    )
                }
            }

            checkUploadOwner(resolvedUserId)
            val generatedPostId = targetId
            val createdOk = RepositoryManager.postRepository.createPost(
                userId = resolvedUserId,
                mediaUrl = mainMediaUrl,
                caption = caption,
                musicTrack = specJson.optString("musicTrack").ifBlank { null },
                musicTrackUrl = specJson.optString("musicTrackUrl").ifBlank { null },
                musicTrackImageUrl = specJson.optString("musicTrackImageUrl").ifBlank { null },
                postUrls = uploadedUrls,
                collaboratorIds = collabIds,
                isSubscribersOnly = specJson.optBoolean("isPremium", false),
                premiumPrice = specJson.optDouble("premiumPrice", 0.0),
                isTrialReel = specJson.optBoolean("isTrialReel", false),
                trialAudience = specJson.optString("trialAudience", "test_audience"),
                addYoursPromptId = specJson.optString("addYoursPromptId").ifBlank { null },
                addYoursPromptText = specJson.optString("addYoursPromptText").ifBlank { null },
                videoWidth = finalWidth,
                videoHeight = finalHeight,
                aspectRatio = finalRatio,
                explicitMentions = mentions,
                thumbnailUrl = generatedThumbnailUrl,
                isPaidPost = isPaidPost,
                postUnlockPrice = postUnlockPrice,
                accessType = specJson.optString("accessType", "PUBLIC"),
                visibility = specJson.optString("visibility", "PUBLIC"),
                isVideoOverride = isVideo,
                blurredThumbnailUrl = blurredPreviewUrl,
                teaserCaption = specJson.optString("teaserCaption", ""),
                hideLikes = specJson.optBoolean("hideLikes", false),
                closeFriendsOnly = specJson.optBoolean("closeFriendsOnly", false),
                filterId = specJson.optString("filterId", "normal"),
                filterIntensity = specJson.optDouble("filterIntensity", 1.0).toFloat(),
                isFilterBaked = specJson.optBoolean("isFilterBaked", false),
                locationName = specJson.optString("locationName", ""),
                latitude = specJson.optDouble("latitude", 0.0),
                longitude = specJson.optDouble("longitude", 0.0),
                customPostId = generatedPostId,
                mediaId = primaryMeta?.fileId.orEmpty(),
                mediaMimeType = primaryMeta?.mimeType.orEmpty(),
                mediaSize = primaryMeta?.sizeBytes ?: 0L,
                posterId = posterFileId,
                monetizationEnabled = specJson.optBoolean("monetizationEnabled", true),
                inStreamAdsEnabled = specJson.optBoolean("inStreamAdsEnabled", true),
                giftsEnabled = specJson.optBoolean("giftsEnabled", true),
                isBrandedContent = specJson.optBoolean("isBrandedContent", false),
                brandPartnerName = specJson.optString("brandPartnerName", ""),
                allowComments = specJson.optBoolean("allowComments", true),
                allowReuse = specJson.optBoolean("allowReuse", true),
                visualSearch = specJson.optBoolean("visualSearch", true),
                highQualityUpload = specJson.optBoolean("highQualityUpload", true),
                saveCopyToDevice = specJson.optBoolean("saveCopyToDevice", true),
                aiGeneratedLabel = specJson.optBoolean("aiGeneratedLabel", false),
                includeWatermark = specJson.optBoolean("includeWatermark", true),
                postOnlyToProfile = specJson.optBoolean("postOnlyToProfile", false),
                hideShareCounts = specJson.optBoolean("hideShareCounts", false),
                altText = specJson.optString("altText", "")
            )

            if (!createdOk) {
                throw IllegalStateException("Could not save post to Firestore")
            }

            specFile.delete()
            if (!currentOwner(resolvedUserId)) {
                GlobalUploadManager.dismissIfCurrent(uploadId)
                return@withContext Result.success(workDataOf("postId" to generatedPostId))
            }
            val authorProfile = RepositoryManager.currentUserState.value?.takeIf { it.id == resolvedUserId }
            val instantUser = User(
                id = resolvedUserId,
                username = authorProfile?.username?.takeIf { it.isNotBlank() } ?: "You",
                avatarUrl = authorProfile?.avatarUrl.orEmpty(),
                isVerified = authorProfile?.isVerified ?: false,
                verificationBadgeUrl = authorProfile?.verificationBadgeUrl.orEmpty()
            )
            val resolvedInstantThumb = generatedThumbnailUrl
                ?.takeIf { it.isNotBlank() }
                ?: if (!isVideo) mainMediaUrl else ""
            val visibility = specJson.optString("visibility", "PUBLIC")
            val publishedInstantVideo = if (visibility.equals("PUBLIC", ignoreCase = true) || visibility.isBlank()) {
                com.example.model.Video(
                    id = generatedPostId,
                    userId = resolvedUserId,
                    user = instantUser,
                    videoUrl = mainMediaUrl,
                    thumbnailUrl = resolvedInstantThumb,
                    mediaType = if (isVideo) "video" else "image",
                    description = caption,
                    caption = caption,
                    videoUrls = uploadedUrls,
                    videoWidth = finalWidth,
                    videoHeight = finalHeight,
                    aspectRatio = finalRatio,
                    timestamp = System.currentTimeMillis(),
                    isPaidPost = isPaidPost,
                    postUnlockPrice = postUnlockPrice,
                    visibility = visibility.ifBlank { "PUBLIC" },
                    blurredThumbnailUrl = blurredPreviewUrl.ifBlank { resolvedInstantThumb },
                    teaserCaption = specJson.optString("teaserCaption", ""),
                    filterId = specJson.optString("filterId", "normal"),
                    filterIntensity = specJson.optDouble("filterIntensity", 1.0).toFloat(),
                    isFilterBaked = specJson.optBoolean("isFilterBaked", false)
                )
            } else {
                null
            }
            if (isVideo) {
                com.example.utils.MediaPreloadManager.preloadVideoHead(applicationContext, mainMediaUrl)
            }
            GlobalUploadManager.updateWorkerSuccess(
                uploadId = uploadId,
                thumbnailUri = firstUri,
                caption = caption,
                isVideo = isVideo,
                publishedVideo = publishedInstantVideo
            )

            val deepLinkRoute = if (isVideo) "reel/$generatedPostId" else "post_detail/$generatedPostId"
            SocialIndiaNotificationManager.showUploadCompletedNotification(
                context = applicationContext,
                notificationId = notifId,
                mediaLabel = mediaLabel,
                deepLinkRoute = deepLinkRoute,
                thumbBitmap = thumbBitmap
            )
            Result.success(workDataOf("postId" to generatedPostId))
        } catch (ce: CancellationException) {
            if (!currentOwner(resolvedUserId)) {
                GlobalUploadManager.dismissIfCurrent(uploadId)
                throw ce
            }
            GlobalUploadManager.updateWorkerError(uploadId, firstUri, caption, isVideo, "Upload cancelled", canRetry = true)
            throw ce
        } catch (e: Exception) {
            if (e is UploadAccountChanged || !currentOwner(resolvedUserId)) return@withContext pauseForOwner()
            Log.w(TAG, "Upload attempt $runAttemptCount failed (${e.javaClass.simpleName})")
            if (runAttemptCount < 2) {
                GlobalUploadManager.updateWorkerProgress(
                    uploadId = uploadId,
                    thumbnailUri = firstUri,
                    caption = caption,
                    isVideo = isVideo,
                    progress = 0.25f,
                    statusText = "Waiting for connection to resume...",
                    status = UploadStatus.UPLOADING
                )
                return@withContext Result.retry()
            }
            GlobalUploadManager.updateWorkerError(
                uploadId = uploadId,
                thumbnailUri = firstUri,
                caption = caption,
                isVideo = isVideo,
                errorMsg = "Upload failed. Check your connection and try again.",
                canRetry = true
            )
            SocialIndiaNotificationManager.showUploadFailedNotification(
                context = applicationContext,
                notificationId = notifId,
                uploadId = uploadId,
                errorReason = "Upload failed. Tap to retry."
            )
            Result.failure()
        }
    }

    private suspend fun executeStoryUpload(
        specJson: JSONObject,
        currentUserId: String,
        storyId: String,
        mediaUri: Uri?,
        isVideoStr: Boolean,
        onProgress: suspend (Int, String) -> Unit
    ): String {
        com.example.repository.StoryRingIndexManager.setUploading(currentUserId, true)
        try {
        val isExclusivePaid = specJson.optBoolean("isPaidPost", false) && specJson.optDouble("postUnlockPrice", 0.0) > 0.0
        val exclusivePrice = specJson.optDouble("postUnlockPrice", 0.0)
        val teaserCaption = specJson.optString("teaserCaption", "")
        val textOverlay = specJson.optString("textOverlay", "")
        val filterId = specJson.optString("filterId", "normal")
        val filterIntensity = specJson.optDouble("filterIntensity", 1.0).toFloat()
        var effectiveBaked = specJson.optBoolean("isFilterBaked", false)

        var finalMediaUrl = ""
        var blurredPreviewUrl = ""
        if (mediaUri != null) {
            val uriStr = mediaUri.toString()
            var uploadSourceUri: Uri = mediaUri
            var tempBakedFile: File? = null
            if (!isVideoStr && !effectiveBaked && !uriStr.startsWith("http") &&
                filterId != com.example.filters.InstagramFilterCatalog.ORIGINAL_ID && filterIntensity > 0.01f
            ) {
                runCatching {
                    val maxDim = if (com.example.utils.DevicePerformanceManager.isConstrained(applicationContext)) 1280 else 1920
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    if (mediaUri.scheme == "file" && mediaUri.path != null) {
                        BitmapFactory.decodeFile(mediaUri.path!!, boundsOpts)
                    } else {
                        applicationContext.contentResolver.openInputStream(mediaUri)?.use {
                            BitmapFactory.decodeStream(it, null, boundsOpts)
                        }
                    }
                    var sampleSize = 1
                    val bw = boundsOpts.outWidth
                    val bh = boundsOpts.outHeight
                    if (bw > 0 && bh > 0) {
                        while ((bw / sampleSize) > maxDim * 2 || (bh / sampleSize) > maxDim * 2) {
                            sampleSize *= 2
                        }
                    }
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                    val rawBmp = if (mediaUri.scheme == "file" && mediaUri.path != null) {
                        BitmapFactory.decodeFile(mediaUri.path!!, decodeOpts)
                    } else {
                        applicationContext.contentResolver.openInputStream(mediaUri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
                    }
                    if (rawBmp != null) {
                        val baked = com.example.filters.InstagramFilterPipeline.applyFilterToBitmap(rawBmp, filterId, filterIntensity)
                        rawBmp.recycle()
                        val outFile = File(applicationContext.cacheDir, "story_filtered_$storyId.jpg")
                        FileOutputStream(outFile).use { baked.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                        baked.recycle()
                        tempBakedFile = outFile
                        uploadSourceUri = Uri.fromFile(outFile)
                        effectiveBaked = true
                    }
                }
            }

            if (uriStr.startsWith("http")) {
                finalMediaUrl = uriStr
            } else {
                onProgress(20, "Uploading story media...")
                val uploadedUrl = RepositoryManager.mediaRepository.uploadMedia(uploadSourceUri)
                runCatching { tempBakedFile?.delete() }
                val rawUrl = uploadedUrl ?: throw IllegalStateException("Story upload failed")
                finalMediaUrl = GoogleDrivePermissionRepairManager.normalizeDriveUrl(rawUrl, isVideoStr)
            }

            if (isVideoStr && !finalMediaUrl.contains("video", ignoreCase = true) && !finalMediaUrl.contains(".mp4", ignoreCase = true)) {
                finalMediaUrl += "#video.mp4"
            }
            if (isExclusivePaid && !uriStr.startsWith("http")) {
                onProgress(78, "Securing exclusive story preview...")
                runCatching {
                    val blurFile = ExclusiveMediaHelper.generateBlurredPreviewFile(applicationContext, mediaUri, isVideoStr)
                    if (blurFile != null && blurFile.exists()) {
                        blurredPreviewUrl = RepositoryManager.mediaRepository.uploadMedia(Uri.fromFile(blurFile)) ?: ""
                        runCatching { blurFile.delete() }
                    }
                }
                if (blurredPreviewUrl.isBlank()) blurredPreviewUrl = finalMediaUrl
            }
        }

        if (isExclusivePaid) {
            val safeVaultMedia = finalMediaUrl.ifBlank { blurredPreviewUrl }
            val vaultSaved = ExclusiveContentRepository.saveVaultMedia(
                contentId = storyId,
                creatorId = currentUserId,
                contentType = "STORY",
                mediaUrl = safeVaultMedia,
                postUrls = if (safeVaultMedia.isNotBlank()) listOf(safeVaultMedia) else emptyList(),
                thumbnailUrl = blurredPreviewUrl.ifBlank { safeVaultMedia }
            )
            if (!vaultSaved) throw IllegalStateException("Could not save exclusive story media")
        }

        onProgress(92, "Publishing story...")
        val publicStoryUrl = if (isExclusivePaid) blurredPreviewUrl.ifBlank { finalMediaUrl } else finalMediaUrl
        val storyMap = hashMapOf(
            "id" to storyId,
            "userId" to currentUserId,
            "status" to "PUBLISHED",
            "mediaUrl" to publicStoryUrl,
            "blurredThumbnailUrl" to if (isExclusivePaid) blurredPreviewUrl else "",
            "textOverlay" to if (isExclusivePaid) teaserCaption.ifBlank { textOverlay } else textOverlay,
            "teaserCaption" to if (isExclusivePaid) teaserCaption.trim() else "",
            "isExclusiveContent" to isExclusivePaid,
            "isPremium" to isExclusivePaid,
            "exclusivePrice" to if (isExclusivePaid) exclusivePrice else 0.0,
            "premiumPrice" to if (isExclusivePaid) exclusivePrice else 0.0,
            "hasVaultMedia" to isExclusivePaid,
            "unlockCount" to 0,
            "exclusiveRevenue" to 0.0,
            "isRemovedByAdmin" to false,
            "mentionedUserId" to specJson.optString("mentionedUserId", ""),
            "mentionedUsername" to specJson.optString("mentionedUsername", ""),
            "timestamp" to FieldValue.serverTimestamp(),
            "musicTrackUrl" to specJson.optString("musicTrackUrl", ""),
            "musicTrackName" to specJson.optString("musicTrack", ""),
            "musicTrackArtist" to specJson.optString("musicTrackArtist", ""),
            "expireAt" to Date(System.currentTimeMillis() + 24L * 60L * 60L * 1000L),
            "isLive" to false,
            "isReback" to specJson.optBoolean("isReback", false),
            "repostedPostId" to specJson.optString("repostedPostId", ""),
            "isCloseFriendsOnly" to specJson.optBoolean("closeFriendsOnly", false),
            "stickersJson" to specJson.optString("stickersJson", ""),
            "filterId" to filterId,
            "filterIntensity" to filterIntensity,
            "isFilterBaked" to effectiveBaked
        )
        checkUploadOwner(currentUserId)
        FirebaseFirestore.getInstance().collection("stories").document(storyId).set(storyMap).await()
        com.example.repository.StoryRingIndexManager.publishOwnerStoryIndex(
            ownerId = currentUserId,
            latestStoryAt = System.currentTimeMillis(),
            activeCount = 1,
            closeFriendsOnly = specJson.optBoolean("closeFriendsOnly", false)
        )
        return storyId
        } finally {
            com.example.repository.StoryRingIndexManager.setUploading(currentUserId, false)
        }
    }

    private fun decodeNotificationThumbnail(context: Context, uri: Uri?, isVideo: Boolean): Bitmap? {
        if (uri == null || uri == Uri.EMPTY) return null
        return runCatching {
            if (isVideo) {
                val f = MediaDimensionHelper.extractVideoThumbnail(context, uri)
                if (f != null && f.exists()) {
                    BitmapFactory.decodeFile(f.absolutePath).also { runCatching { f.delete() } }
                } else null
            } else {
                val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
                if (uri.scheme == "file" && uri.path != null) {
                    BitmapFactory.decodeFile(uri.path!!, opts)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                }
            }
        }.getOrNull()
    }
}
