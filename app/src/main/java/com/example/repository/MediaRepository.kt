package com.example.repository

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.utils.VideoTranscoder
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.TimeUnit

data class UploadedMediaResult(
    val url: String,
    val fileId: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L
)

class MediaRepository(private val context: Context) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun uploadMedia(fileUri: Uri, onProgress: (Int) -> Unit = {}): String? =
        uploadMediaWithMeta(fileUri, onProgress)?.url

    suspend fun uploadMediaWithMeta(fileUri: Uri, onProgress: (Int) -> Unit = {}): UploadedMediaResult? = withContext(Dispatchers.IO) {
        onProgress(3)
        val resolverMime = try { context.contentResolver.getType(fileUri) } catch (_: Exception) { null }
        val uriStr = fileUri.toString().lowercase()
        val extFromUrl = android.webkit.MimeTypeMap.getFileExtensionFromUrl(uriStr)?.lowercase().orEmpty()
        val mimeFromExt = if (extFromUrl.isNotEmpty()) {
            android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extFromUrl)
        } else null
        val initialMime = resolverMime?.takeIf { it != "application/octet-stream" }
            ?: mimeFromExt
            ?: "application/octet-stream"

        var isGif = initialMime.contains("gif") || uriStr.endsWith(".gif")
        var isImage = isGif || initialMime.startsWith("image/") ||
                uriStr.endsWith(".jpg") || uriStr.endsWith(".png") ||
                uriStr.endsWith(".jpeg") || uriStr.endsWith(".webp") ||
                uriStr.contains(".jpg") || uriStr.contains(".png") ||
                uriStr.contains(".jpeg") || uriStr.contains(".webp")
        var isVideo = if (isImage) false else (initialMime.contains("video") ||
                uriStr.endsWith(".mp4") || uriStr.endsWith(".mov") ||
                uriStr.endsWith(".mkv") || uriStr.endsWith(".webm") ||
                uriStr.contains(".mp4") || uriStr.contains(".mov") || uriStr.contains(".mkv"))
        val isAudio = if (isImage || isVideo) false else (initialMime.contains("audio") || uriStr.endsWith(".mp3") || uriStr.endsWith(".m4a") || uriStr.endsWith(".wav"))
        var ext = if (isGif) ".gif" else if (isVideo) ".mp4" else if (isAudio) ".mp3" else if (initialMime.contains("png") || uriStr.endsWith(".png")) ".png" else if (initialMime.contains("webp") || uriStr.endsWith(".webp")) ".webp" else ".jpg"

        val tempFile = VideoTranscoder.copyUriToTempFile(context, fileUri, ext)
        if (tempFile == null || !tempFile.exists() || tempFile.length() == 0L) {
            Log.e("MediaRepository", "Failed to prepare temp media file")
            return@withContext null
        }

        // Verify actual image header so photos are never misclassified as video
        var detectedBitmapMime: String? = null
        if (!isAudio) {
            try {
                val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(tempFile.absolutePath, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0 && !opts.outMimeType.isNullOrBlank()) {
                    detectedBitmapMime = opts.outMimeType
                    isImage = true
                    isVideo = false
                    isGif = detectedBitmapMime.contains("gif", ignoreCase = true)
                    ext = when {
                        isGif -> ".gif"
                        detectedBitmapMime.contains("png", ignoreCase = true) -> ".png"
                        detectedBitmapMime.contains("webp", ignoreCase = true) -> ".webp"
                        else -> ".jpg"
                    }
                }
            } catch (_: Exception) {}
        }

        var activeUploadFile: File = tempFile
        if (isImage && !isGif) {
            val webpFile = compressImageToWebP(tempFile, context.cacheDir)
            if (webpFile != null && webpFile.exists() && webpFile.length() > 0L) {
                if (webpFile.absolutePath != tempFile.absolutePath) {
                    try { tempFile.delete() } catch (_: Exception) {}
                }
                activeUploadFile = webpFile
                detectedBitmapMime = "image/webp"
                ext = ".webp"
            }
            onProgress(35)
        } else if (isVideo) {
            // Transcode & compress any video to standard H.264 + AAC MP4 before upload
            val transcoded = VideoTranscoder.transcodeToMp4(context, tempFile, context.cacheDir) { p ->
                onProgress(p)
            }
            if (transcoded.absolutePath != tempFile.absolutePath && transcoded.exists() && transcoded.length() > 0L) {
                try { tempFile.delete() } catch (_: Exception) {}
                activeUploadFile = transcoded
            }
            ext = ".mp4"
        }

        val fileSizeBytes = activeUploadFile.length()
        val uploadMime = when {
            isGif -> "image/gif"
            isVideo -> "video/mp4"
            isAudio -> "audio/mpeg"
            detectedBitmapMime != null -> detectedBitmapMime
            initialMime.contains("png") || ext == ".png" -> "image/png"
            initialMime.contains("webp") || ext == ".webp" -> "image/webp"
            else -> "image/jpeg"
        }
        val mediaType = uploadMime.toMediaTypeOrNull()

        fun cleanupAndValidate(
            candidateUrl: String?,
            fileId: String = "",
            verifyBytes: Boolean = false
        ): UploadedMediaResult? {
            if (!VideoTranscoder.isValidRemoteMediaUrl(candidateUrl)) return null
            val trimmed = candidateUrl!!.trim()
            if (verifyBytes && !verifyRemoteMediaReachable(trimmed, isImage)) {
                Log.w("MediaRepository", "Rejected unreadable/0-byte remote upload URL: $trimmed")
                return null
            }
            try { activeUploadFile.delete() } catch (_: Exception) {}
            onProgress(100)
            return UploadedMediaResult(
                url = trimmed,
                fileId = fileId,
                mimeType = uploadMime,
                sizeBytes = fileSizeBytes
            )
        }

        val driveFileName = "SocialIndia_${System.currentTimeMillis()}$ext"

        // =========================================================================
        // PRIMARY TIER: 5 TB Admin Google Drive via Server-Minted Resumable Session
        // (Zero secrets on client; supports >100 MB videos & 3-retry public permission)
        // =========================================================================
        try {
            val serverDriveMeta = ServerDriveUploadClient.uploadTo5TbAdminPool(
                file = activeUploadFile,
                fileName = driveFileName,
                mimeType = uploadMime
            ) { pct -> onProgress(pct) }
            if (serverDriveMeta != null) {
                cleanupAndValidate(
                    candidateUrl = serverDriveMeta.mediaUrl,
                    fileId = serverDriveMeta.fileId,
                    verifyBytes = false
                )?.let { valid ->
                    com.example.utils.AdminDriveStoragePoolManager.recordMediaUploadInPool(fileSizeBytes)
                    Log.d("MediaRepository", "Uploaded to 5 TB Server Drive Pool: fileId=${valid.fileId}")
                    return@withContext valid
                }
            }
        } catch (e: Exception) {
            Log.w("MediaRepository", "Server 5 TB Drive session skipped: ${e.message}")
        }

        // =========================================================================
        // TIER 2: Direct Admin Drive Pool (when Admin has live OAuth token locally)
        // =========================================================================
        try {
            val adminPoolMeta = com.example.utils.AdminDriveStoragePoolManager.uploadToAdminDrivePoolWithMeta(
                context, Uri.fromFile(activeUploadFile), uploadMime
            ) { p -> onProgress(50 + (p / 2)) }
            if (adminPoolMeta != null) {
                cleanupAndValidate(
                    candidateUrl = adminPoolMeta.mediaUrl,
                    fileId = adminPoolMeta.fileId
                )?.let { valid ->
                    Log.d("MediaRepository", "Uploaded to Admin Drive Storage Pool: fileId=${valid.fileId}")
                    return@withContext valid
                }
            }
        } catch (e: Exception) {
            Log.w("MediaRepository", "Admin Drive pool upload skipped: ${e.message}")
        }

        // =========================================================================
        // TIER 3: Firebase Cloud Storage (Permanent, Range-capable, CORS/Rules backed)
        // =========================================================================
        if (System.currentTimeMillis() >= firebaseBucketMissingUntilMs) {
            val storageCandidates = listOfNotNull(
                runCatching { FirebaseStorage.getInstance() }.getOrNull(),
                runCatching { FirebaseStorage.getInstance("gs://socialindia-2cdf0.firebasestorage.app") }.getOrNull()
            ).distinctBy { it.reference.bucket }

            var hitMissingBucket = false
            for (storage in storageCandidates) {
                for (attempt in 1..2) {
                    try {
                        onProgress(42)
                        val fileName = "${UUID.randomUUID()}_${System.currentTimeMillis()}$ext"
                        val mediaRef = storage.reference.child("media/$fileName")
                        val metadata = StorageMetadata.Builder()
                            .setContentType(uploadMime)
                            .setCacheControl("public, max-age=31536000")
                            .build()

                        val uploadTask = mediaRef.putFile(Uri.fromFile(activeUploadFile), metadata)
                        uploadTask.addOnProgressListener { snap ->
                            val total = snap.totalByteCount.coerceAtLeast(1L)
                            val pct = 42 + ((snap.bytesTransferred * 53) / total).toInt().coerceIn(0, 53)
                            onProgress(pct)
                        }
                        uploadTask.await()
                        val downloadUrl = mediaRef.downloadUrl.await().toString()
                        cleanupAndValidate(downloadUrl, verifyBytes = !isVideo)?.let { valid ->
                            com.example.utils.AdminDriveStoragePoolManager.recordMediaUploadInPool(fileSizeBytes)
                            Log.d("MediaRepository", "Uploaded to Firebase Storage (${storage.reference.bucket}): ${valid.url}")
                            return@withContext valid
                        }
                    } catch (e: Exception) {
                        val msg = e.message.orEmpty()
                        Log.w("MediaRepository", "Firebase Storage upload attempt $attempt failed (${storage.reference.bucket}): $msg")
                        if (msg.contains("404") || msg.contains("does not exist", ignoreCase = true) || msg.contains("Not Found", ignoreCase = true)) {
                            hitMissingBucket = true
                            firebaseBucketMissingUntilMs = System.currentTimeMillis() + 10L * 60L * 1000L
                            break
                        }
                        if (attempt == 1) kotlinx.coroutines.delay(400L)
                    }
                }
                if (hitMissingBucket) break
            }
        }

        // =========================================================================
        // TIER 4: Creator's Own Google Drive (Permanent, Shared Folder + 3-retry anyone:reader)
        // =========================================================================
        try {
            val googleAccount = com.google.android.gms.auth.api.signin.GoogleSignIn.getLastSignedInAccount(context)
            val driveScope = com.google.android.gms.common.api.Scope("https://www.googleapis.com/auth/drive.file")
            if (googleAccount != null && com.google.android.gms.auth.api.signin.GoogleSignIn.hasPermissions(googleAccount, driveScope)) {
                val driveMeta = com.example.utils.GoogleDriveManager.uploadUriWithMeta(
                    context,
                    Uri.fromFile(activeUploadFile),
                    uploadMime,
                    onProgress = onProgress
                )
                if (driveMeta != null) {
                    cleanupAndValidate(
                        candidateUrl = driveMeta.mediaUrl,
                        fileId = driveMeta.fileId,
                        verifyBytes = false
                    )?.let { valid ->
                        Log.d("MediaRepository", "Uploaded to User Google Drive: fileId=${valid.fileId}")
                        return@withContext valid
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("MediaRepository", "User Google Drive upload skipped: ${e.message}")
        }

        // =========================================================================
        // TIER 5: Zero-Config Permanent & Multi-Month Public CDN Fallbacks
        // Ensures avatars, photos, posters & videos ALWAYS upload for every account
        // even when Firebase Storage / Cloud Functions Drive Sessions are not provisioned.
        // =========================================================================
        fun uploadToFreeimage(fileToUpload: File, mime: okhttp3.MediaType?): UploadedMediaResult? {
            if (!isImage || fileToUpload.length() > 32L * 1024L * 1024L) return null
            return try {
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("key", "6d207e02198a847aa98d0a2a901485a5")
                    .addFormDataPart("action", "upload")
                    .addFormDataPart("format", "json")
                    .addFormDataPart("source", fileToUpload.name, fileToUpload.asRequestBody(mime))
                    .build()
                val req = Request.Builder()
                    .url("https://freeimage.host/api/1/upload")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                    .post(requestBody)
                    .build()
                httpClient.newBuilder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .writeTimeout(30, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .build()
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful || body.isBlank()) return null
                        val directUrl = parseFreeimageResponseUrl(body)
                        cleanupAndValidate(directUrl, verifyBytes = true)
                    }
            } catch (e: Exception) {
                Log.w("MediaRepository", "Freeimage CDN upload failed: ${e.message}")
                null
            }
        }

        fun uploadToCatbox(fileToUpload: File, mime: okhttp3.MediaType?): UploadedMediaResult? {
            if (fileToUpload.length() > 200L * 1024L * 1024L) return null
            return try {
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("reqtype", "fileupload")
                    .addFormDataPart("fileToUpload", fileToUpload.name, fileToUpload.asRequestBody(mime))
                    .build()
                val req = Request.Builder()
                    .url("https://catbox.moe/user/api.php")
                    .header("User-Agent", "SocialIndia/2.0")
                    .post(requestBody)
                    .build()
                httpClient.newBuilder()
                    .connectTimeout(12, TimeUnit.SECONDS)
                    .writeTimeout(if (isVideo) 90L else 25L, TimeUnit.SECONDS)
                    .readTimeout(25, TimeUnit.SECONDS)
                    .build()
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        val url = resp.body?.string()?.trim()
                        if (resp.isSuccessful) {
                            cleanupAndValidate(url, verifyBytes = true)
                        } else null
                    }
            } catch (e: Exception) {
                Log.w("MediaRepository", "Catbox CDN upload failed: ${e.message}")
                null
            }
        }

        fun uploadToQuAx(fileToUpload: File, targetExt: String, mime: okhttp3.MediaType?): UploadedMediaResult? {
            if (fileToUpload.length() > 256L * 1024L * 1024L) return null
            return try {
                val safeName = if (fileToUpload.name.endsWith(targetExt, ignoreCase = true)) fileToUpload.name else "media_${System.currentTimeMillis()}$targetExt"
                val requestBody = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("files[]", safeName, fileToUpload.asRequestBody(mime))
                    .build()
                val req = Request.Builder()
                    .url("https://qu.ax/upload.php")
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
                    .post(requestBody)
                    .build()
                httpClient.newBuilder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .writeTimeout(if (isVideo) 120L else 30L, TimeUnit.SECONDS)
                    .readTimeout(30, TimeUnit.SECONDS)
                    .build()
                    .newCall(req)
                    .execute()
                    .use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful || body.isBlank()) return null
                        val directUrl = parseQuAxResponseUrl(body, targetExt) ?: return null
                        cleanupAndValidate(directUrl, verifyBytes = true)
                    }
            } catch (e: Exception) {
                Log.w("MediaRepository", "Qu.ax CDN upload failed: ${e.message}")
                null
            }
        }

        // 5a. Images / Avatars / Thumbnails -> Freeimage permanent CDN first, then Catbox, then Qu.ax
        if (isImage) {
            onProgress(68)
            uploadToFreeimage(activeUploadFile, mediaType)?.let { valid ->
                Log.d("MediaRepository", "Uploaded image to Freeimage CDN: ${valid.url}")
                return@withContext valid
            }
        }

        // 5b. Catbox permanent CDN (works for both images & videos up to 200 MB)
        onProgress(76)
        uploadToCatbox(activeUploadFile, mediaType)?.let { valid ->
            Log.d("MediaRepository", "Uploaded to Catbox CDN: ${valid.url}")
            return@withContext valid
        }

        // If WebP failed on Catbox / Freeimage, try JPEG fallback once
        if (isImage && !isGif && ext.equals(".webp", ignoreCase = true)) {
            val jpgFallback = compressImageToJpeg(activeUploadFile, context.cacheDir)
            if (jpgFallback != null && jpgFallback.exists() && jpgFallback.length() > 0L) {
                val jpgMime = "image/jpeg".toMediaTypeOrNull()
                val jpgRes = uploadToFreeimage(jpgFallback, jpgMime)
                    ?: uploadToCatbox(jpgFallback, jpgMime)
                    ?: uploadToQuAx(jpgFallback, ".jpg", jpgMime)
                try { jpgFallback.delete() } catch (_: Exception) {}
                if (jpgRes != null) {
                    try { activeUploadFile.delete() } catch (_: Exception) {}
                    Log.d("MediaRepository", "Uploaded JPEG fallback to CDN: ${jpgRes.url}")
                    return@withContext jpgRes
                }
            }
        }

        // 5c. Qu.ax direct streaming CDN (30-day multi-month retention, Range 206 MP4/WebP/MP3 verified)
        onProgress(86)
        uploadToQuAx(activeUploadFile, ext, mediaType)?.let { valid ->
            Log.d("MediaRepository", "Uploaded to Qu.ax streaming CDN: ${valid.url}")
            return@withContext valid
        }

        // Ephemeral 1-hour hosts (tmpfiles.org / uguu.se) remain disabled so links never turn black after 1 hour.
        try { activeUploadFile.delete() } catch (_: Exception) {}
        Log.e("MediaRepository", "All upload tiers failed. Returning null so caller retries.")
        return@withContext null
    }

    private fun resolveTmpfilesDirectUrl(pageUrl: String): String {
        return try {
            val request = Request.Builder().url(pageUrl).get().build()
            httpClient.newCall(request).execute().use { response ->
                val html = response.body?.string() ?: ""
                val pattern = Regex("href=\"(https://tmpfiles\\.org/dl/[^\"]+)\"")
                val match = pattern.find(html)
                if (match != null) {
                    match.groupValues[1]
                } else {
                    pageUrl.replace("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
                }
            }
        } catch (_: Exception) {
            pageUrl.replace("https://tmpfiles.org/", "https://tmpfiles.org/dl/")
        }
    }

    private fun verifyRemoteMediaReachable(url: String, expectImage: Boolean): Boolean {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Range", "bytes=0-511")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/124.0 Mobile Safari/537.36")
            if (url.contains("qu.ax/", ignoreCase = true)) {
                reqBuilder.header("Referer", "https://qu.ax/")
            }
            val req = reqBuilder.get().build()
            httpClient.newBuilder()
                .readTimeout(12, TimeUnit.SECONDS)
                .build()
                .newCall(req)
                .execute()
                .use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) return false
                    val cType = resp.header("Content-Type")?.lowercase().orEmpty()
                    if (cType.contains("text/html") || cType.contains("application/json")) return false
                    val bytes = resp.body?.bytes() ?: return false
                    if (bytes.isEmpty()) return false
                    val head = String(bytes.copyOfRange(0, minOf(bytes.size, 64)), Charsets.US_ASCII).lowercase().trimStart()
                    if (head.startsWith("<!doctype") || head.startsWith("<html") || head.startsWith("{")) return false
                    if (expectImage && head.contains("error")) return false
                    true
                }
        } catch (e: Exception) {
            Log.w("MediaRepository", "Verify remote URL failed for $url: ${e.message}")
            false
        }
    }

    companion object {
        @Volatile
        private var firebaseBucketMissingUntilMs: Long = 0L
        private val compressSeq = java.util.concurrent.atomic.AtomicInteger(0)

        internal fun parseFreeimageResponseUrl(body: String): String {
            return try {
                if (body.isBlank()) return ""
                val json = JSONObject(body)
                json.optJSONObject("image")?.optString("url").orEmpty().trim()
            } catch (_: Exception) {
                ""
            }
        }

        internal fun parseQuAxResponseUrl(body: String, targetExt: String): String? {
            return try {
                if (body.isBlank()) return null
                val json = JSONObject(body)
                val filesArr = json.optJSONArray("files") ?: return null
                if (filesArr.length() == 0) return null
                val fileObj = filesArr.optJSONObject(0) ?: return null
                val rawName = fileObj.optString("file_name").trim()
                val pageUrl = fileObj.optString("url").trim()
                val fileCode = rawName.ifBlank { pageUrl.substringAfterLast("/").trim() }
                if (fileCode.isBlank()) return null
                val cleanExt = if (targetExt.startsWith(".")) targetExt else ".$targetExt"
                "https://qu.ax/x/$fileCode$cleanExt"
            } catch (_: Exception) {
                null
            }
        }

        fun compressImageToJpeg(
            sourceFile: File,
            cacheDir: File,
            quality: Int = 90,
            maxDimension: Int = 1920
        ): File? {
            return try {
                val boundsOpts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOpts)
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW <= 0 || srcH <= 0) return null

                var sampleSize = 1
                while ((srcW / sampleSize) > maxDimension * 2 || (srcH / sampleSize) > maxDimension * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                }
                val rawBmp = android.graphics.BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return null
                val maxSide = maxOf(rawBmp.width, rawBmp.height)
                val finalBmp = if (maxSide > maxDimension) {
                    val scale = maxDimension.toFloat() / maxSide.toFloat()
                    val scaled = android.graphics.Bitmap.createScaledBitmap(
                        rawBmp,
                        (rawBmp.width * scale).toInt().coerceAtLeast(1),
                        (rawBmp.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                    if (scaled !== rawBmp) rawBmp.recycle()
                    scaled
                } else rawBmp

                val outFile = File(cacheDir, "fallback_${System.currentTimeMillis()}_${compressSeq.incrementAndGet()}.jpg")
                FileOutputStream(outFile).use { fos ->
                    finalBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, quality.coerceIn(70, 96), fos)
                    fos.flush()
                }
                finalBmp.recycle()
                if (outFile.exists() && outFile.length() > 0L) outFile else null
            } catch (_: Exception) {
                null
            }
        }
        fun compressImageToWebP(
            sourceFile: File,
            cacheDir: File,
            maxDimension: Int = 1440,
            quality: Int = 82
        ): File? {
            return try {
                val boundsOpts = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                android.graphics.BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOpts)
                val srcW = boundsOpts.outWidth
                val srcH = boundsOpts.outHeight
                if (srcW <= 0 || srcH <= 0) return null

                var sampleSize = 1
                while ((srcW / sampleSize) > maxDimension * 2 || (srcH / sampleSize) > maxDimension * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                }
                val rawBitmap = android.graphics.BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts) ?: return null
                val orientedBitmap = try {
                    val exif = android.media.ExifInterface(sourceFile.absolutePath)
                    val orientation = exif.getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        android.media.ExifInterface.ORIENTATION_NORMAL
                    )
                    val matrix = android.graphics.Matrix()
                    when (orientation) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                        android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                        android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
                        android.media.ExifInterface.ORIENTATION_TRANSPOSE -> {
                            matrix.postRotate(90f)
                            matrix.preScale(-1f, 1f)
                        }
                        android.media.ExifInterface.ORIENTATION_TRANSVERSE -> {
                            matrix.postRotate(270f)
                            matrix.preScale(-1f, 1f)
                        }
                    }
                    if (!matrix.isIdentity) {
                        val rotated = android.graphics.Bitmap.createBitmap(
                            rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true
                        )
                        if (rotated !== rawBitmap) rawBitmap.recycle()
                        rotated
                    } else {
                        rawBitmap
                    }
                } catch (_: Exception) {
                    rawBitmap
                }

                val maxSide = maxOf(orientedBitmap.width, orientedBitmap.height)
                val finalBitmap = if (maxSide > maxDimension) {
                    val scale = maxDimension.toFloat() / maxSide.toFloat()
                    val targetW = (orientedBitmap.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (orientedBitmap.height * scale).toInt().coerceAtLeast(1)
                    val scaled = android.graphics.Bitmap.createScaledBitmap(orientedBitmap, targetW, targetH, true)
                    if (scaled !== orientedBitmap) orientedBitmap.recycle()
                    scaled
                } else {
                    orientedBitmap
                }

                val outFile = File(cacheDir, "compressed_${System.currentTimeMillis()}_${compressSeq.incrementAndGet()}.webp")
                FileOutputStream(outFile).use { fos ->
                    @Suppress("DEPRECATION")
                    val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                        android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        android.graphics.Bitmap.CompressFormat.WEBP
                    }
                    finalBitmap.compress(format, quality.coerceIn(50, 95), fos)
                    fos.flush()
                }
                finalBitmap.recycle()
                if (outFile.exists() && outFile.length() > 0L) outFile else null
            } catch (e: Exception) {
                Log.w("MediaRepository", "WebP compression skipped, using original: ${e.message}")
                null
            }
        }
    }
}
