package com.example
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

import android.app.Application
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache

class MyApplication : Application(), ImageLoaderFactory {
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        myAppInstance = this
        com.example.crash.CrashHandler.appVersionLabel =
            "${com.example.BuildConfig.VERSION_NAME} (Build ${com.example.BuildConfig.VERSION_CODE})"

        if (com.example.crash.CrashHandler.isCrashProcess(this)) {
            return
        }
        
        try {
            androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_ERROR)
        } catch (e: Exception) {}

        // Safe crash guard to log and safely suppress non-fatal background crashes without freezing the main looper
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            android.util.Log.e("MyApplication", "Safe guard caught uncaught exception on thread: ${thread.name}", throwable)
            val isMainThread = android.os.Looper.getMainLooper().thread == thread
            val msg = throwable.message ?: ""
            val isOom = throwable is OutOfMemoryError || msg.contains("OutOfMemory", ignoreCase = true)
            if (isOom) {
                try {
                    com.example.utils.DevicePerformanceManager.trimCachesSafely(this, aggressive = true)
                } catch (_: Throwable) {}
            }
            val isRecoverable = msg.contains("Codec", ignoreCase = true) ||
                    msg.contains("Media", ignoreCase = true) ||
                    msg.contains("Zego", ignoreCase = true) ||
                    msg.contains("Surface", ignoreCase = true) ||
                    msg.contains("OpenGL", ignoreCase = true) ||
                    msg.contains("IndexOutOfBounds", ignoreCase = true) ||
                    msg.contains("NullPointerException", ignoreCase = true) ||
                    msg.contains("AudioTrack", ignoreCase = true) ||
                    throwable is IllegalStateException ||
                    throwable.stackTrace.any { 
                        it.className.contains("media", ignoreCase = true) || 
                        it.className.contains("zego", ignoreCase = true) ||
                        it.className.contains("exo", ignoreCase = true) ||
                        it.className.contains("compose", ignoreCase = true)
                    }

            if (!isMainThread && (isRecoverable || isOom)) {
                try {
                    com.example.utils.ProSuiteStore.recordCrash(thread.name, throwable, fatal = false)
                } catch (_: Throwable) {}
                // Ignore recoverable background thread exceptions & clear caches on OOM so app remains stable
                return@setDefaultUncaughtExceptionHandler
            }
            try {
                com.example.utils.ProSuiteStore.recordCrash(thread.name, throwable, fatal = true)
            } catch (_: Throwable) {}
            if (!com.example.crash.CrashHandler.launchCrashScreen(this, thread, throwable)) {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
        
        try {
            com.example.utils.ThemePreference.init(this)
            com.example.utils.AccessibilityPreferences.init(this)
            com.example.utils.ReelsPreferencesManager.init(this)
            com.example.utils.SoundManager.init(this)
            com.example.utils.NetworkMonitor.init(this)
            com.example.utils.ProSuiteStore.init(this)
            com.example.utils.UltimateSuiteStore.init(this)
            com.example.utils.CreatorCommerce20Store.init(this)
        } catch (e: Exception) {
            android.util.Log.e("MyApplication", "Utils init error", e)
        }
        
        try {
            com.google.firebase.FirebaseApp.initializeApp(this)
            if (com.example.BuildConfig.STUDIO_API_HOST.isNotBlank()) {
                com.google.firebase.appcheck.FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                    com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory.getInstance()
                )
            }
        } catch (e: Exception) {
            android.util.Log.e("MyApplication", "Firebase init error", e)
        }
        
        try {
            com.example.model.RepositoryManager.init(this)
            com.example.repository.AppSoundConfigRepository.startListening(this)
            com.example.notification.SocialIndiaNotificationManager.setupNotificationChannels(this)
        } catch (e: Exception) {
            android.util.Log.e("MyApplication", "Core init error", e)
        }

        // Fast startup path: initialize video cache immediately, warm Drive tokens async,
        // and stagger heavy secondary SDKs so initial Home Feed loading gets 100% bandwidth & CPU.
        kotlinx.coroutines.CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            val appCtx = applicationContext
            try {
                com.example.utils.VideoCacheManager.init(appCtx)
                com.example.utils.MediaPreloadManager.warmUp(appCtx)
            } catch (e: Exception) {
                android.util.Log.e("MyApplication", "VideoCacheManager async init error", e)
            }
            try {
                com.example.auth.MultiAccountManager.init(appCtx)
            } catch (e: Exception) {
                android.util.Log.e("MyApplication", "MultiAccountManager async init error", e)
            }
            try {
                com.example.utils.GoogleDrivePermissionRepairManager.warmBearerTokensAsync()
            } catch (_: Exception) {}

            // Stagger secondary services so first feed render and initial posts load at peak speed
            kotlinx.coroutines.delay(900)
            try {
                com.example.security.FaceLockManager.init(appCtx)
            } catch (e: Exception) {
                android.util.Log.e("MyApplication", "FaceLockManager async init error", e)
            }
            try {
                com.example.zego.SocialIndiaZegoConfig.startObserving()
                com.example.model.LivePresenceManager.init()
            } catch (e: Exception) {
                android.util.Log.e("MyApplication", "LivePresenceManager async init error", e)
            }
            try {
                val currentUid = com.example.model.RepositoryManager.getCurrentUserId()
                if (currentUid.isNotEmpty()) {
                    com.example.model.DatabaseInitializer.initializeUserSchemaSafe(currentUid)
                }
            } catch (e: Exception) {
                android.util.Log.e("MyApplication", "DatabaseInitializer async init error", e)
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        val perfTier = com.example.utils.DevicePerformanceManager.getTier(this)
        val coilClient = com.example.utils.VideoCacheManager.getSharedDriveOkHttpClient()
            .newBuilder()
            .connectTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .connectionPool(okhttp3.ConnectionPool(5, 3, java.util.concurrent.TimeUnit.MINUTES))
            .build()
        return ImageLoader.Builder(this)
            .okHttpClient(coilClient)
            .components {
                add(coil.map.Mapper<String, String> { data, _ ->
                    val isExplicitDriveImage = data.contains("lh3.googleusercontent.com/d/") ||
                        data.contains("export=view") ||
                        (data.contains("drive.google.com/thumbnail") && data.contains("id="))
                    if (!isExplicitDriveImage && (
                        com.example.utils.MediaResolver.isBareDriveFileId(data) ||
                        data.contains("drive.google.com") ||
                        data.contains("googleapis.com/drive") ||
                        data.contains("drive.usercontent.google.com")
                    )) {
                        com.example.utils.MediaResolver.resolveImageUrl(data).ifEmpty { null }
                    } else {
                        null
                    }
                })
                add(coil.map.Mapper<Int, android.net.Uri> { data, _ ->
                    val pkg = data ushr 24
                    if (pkg == 0x7f || pkg == 0x01) null else android.net.Uri.EMPTY
                })
                // Only decode video frames for local file/content URIs (never stream remote HTTP videos via MediaMetadataRetriever)
                add(coil.decode.Decoder.Factory { result, options, imageLoader ->
                    val mime = result.mimeType.orEmpty()
                    val isLocalSource = result.source.fileOrNull() != null &&
                            result.dataSource != coil.decode.DataSource.NETWORK
                    if (isLocalSource && mime.startsWith("video/", ignoreCase = true)) {
                        VideoFrameDecoder.Factory().create(result, options, imageLoader)
                    } else {
                        null
                    }
                })
                if (Build.VERSION.SDK_INT >= 28) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(com.example.utils.DevicePerformanceManager.coilMemoryCachePercent(this))
                    .strongReferencesEnabled(true)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(com.example.utils.DevicePerformanceManager.coilDiskCacheBytes(this))
                    .build()
            }
            .bitmapFactoryMaxParallelism(com.example.utils.DevicePerformanceManager.coilMaxParallelism(this))
            .crossfade(180)
            .allowRgb565(true) // Safely uses RGB_565 only for opaque images (halves RAM & speeds GPU upload)
            .allowHardware(perfTier != com.example.utils.DevicePerformanceManager.Tier.LOW)
            .respectCacheHeaders(false) // Aggressively cache social media avatars & post media
            .build()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                com.example.utils.DevicePerformanceManager.trimCachesSafely(this, aggressive = true)
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
                level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> {
                com.example.utils.DevicePerformanceManager.trimCachesSafely(this, aggressive = false)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        com.example.utils.DevicePerformanceManager.trimCachesSafely(this, aggressive = true)
    }
}

lateinit var myAppInstance: MyApplication
