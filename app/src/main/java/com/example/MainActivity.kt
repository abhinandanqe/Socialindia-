package com.example
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import com.example.ui.ShortsApp
import com.example.ui.theme.MyApplicationTheme

class MainActivity : androidx.fragment.app.FragmentActivity() {

  private val requestPermissionLauncher = registerForActivityResult(
      androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
  ) { _ -> }

  @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    try {
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    } catch (_: Exception) {}

    // Enable Peak Display Refresh Rate (90Hz / 120Hz / 144Hz) only at the current physical resolution
    try {
        val currentDisplay = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            display
        } else {
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay
        }
        val activeMode = currentDisplay?.mode
        val maxMode = currentDisplay?.supportedModes
            ?.filter { mode ->
                activeMode == null || (mode.physicalWidth == activeMode.physicalWidth && mode.physicalHeight == activeMode.physicalHeight)
            }
            ?.maxByOrNull { it.refreshRate }
        if (maxMode != null && maxMode.refreshRate > 60f && maxMode.modeId != activeMode?.modeId) {
            val params = window.attributes
            params.preferredDisplayModeId = maxMode.modeId
            window.attributes = params
        }
    } catch (_: Exception) {}

    // RepositoryManager, SoundManager, and ThemePreference are already initialized in MyApplication
    androidx.media3.common.util.Log.setLogLevel(androidx.media3.common.util.Log.LOG_LEVEL_ERROR)
    
    try {
        com.example.notification.SocialIndiaNotificationManager.setupNotificationChannels(this)
        val uid = com.example.model.RepositoryManager.getCurrentUserId()
        if (uid.isNotEmpty()) {
            com.example.model.RepositoryManager.attachCurrentUserRealtimeListener(uid)
            com.example.notification.SocialIndiaNotificationManager.attachUserListener(this, uid)
        }
    } catch(e: Exception) {
        android.util.Log.w("MainActivity", "Notification setup error: ${e.message}")
    }
    
    // Handle initial intent if app is cold started from notification action click
    intent?.let { handleNotificationIntent(it) }
    
    // Dynamic request for notifications on Android 13+
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            try { 
                requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            } catch (e: Exception) { e.printStackTrace() }
        }
    }
    
    
    enableEdgeToEdge(
        statusBarStyle = androidx.activity.SystemBarStyle.auto(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT
        ),
        navigationBarStyle = androidx.activity.SystemBarStyle.auto(
            android.graphics.Color.TRANSPARENT,
            android.graphics.Color.TRANSPARENT
        )
    )
    setContent {
      val isDarkTheme by com.example.utils.ThemePreference.isDarkTheme.collectAsStateWithLifecycle()
      val largeTextMode by com.example.utils.AccessibilityPreferences.largeTextMode.collectAsStateWithLifecycle()
      val highContrastMode by com.example.utils.AccessibilityPreferences.highContrastMode.collectAsStateWithLifecycle()
      val baseDensity = androidx.compose.ui.platform.LocalDensity.current
      val adjustedDensity = androidx.compose.runtime.remember(baseDensity, largeTextMode) {
          androidx.compose.ui.unit.Density(
              density = baseDensity.density,
              fontScale = com.example.utils.AccessibilityPreferences.computeFontScale(baseDensity.fontScale, largeTextMode)
          )
      }
      
      val view = androidx.compose.ui.platform.LocalView.current
      if (!view.isInEditMode) {
          androidx.compose.runtime.SideEffect {
              try {
                  val win = this@MainActivity.window
                  androidx.core.view.WindowCompat.setDecorFitsSystemWindows(win, false)
                  win.statusBarColor = android.graphics.Color.TRANSPARENT
                  win.navigationBarColor = android.graphics.Color.TRANSPARENT
                  if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                      win.isStatusBarContrastEnforced = false
                      win.isNavigationBarContrastEnforced = false
                  }
                  val insetsController = androidx.core.view.WindowCompat.getInsetsController(win, view)
                  insetsController.isAppearanceLightStatusBars = !isDarkTheme
                  insetsController.isAppearanceLightNavigationBars = !isDarkTheme
              } catch (_: Exception) {}
          }
      }

      androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides adjustedDensity) {
      MyApplicationTheme(darkTheme = isDarkTheme, highContrast = highContrastMode) {
        Surface(modifier = Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
            var showSplash by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            if (showSplash) {
                com.example.ui.SplashScreen(onSplashFinished = { showSplash = false })
            } else {
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    com.example.utils.InstagramFeaturesManager.ensureInitialized(this@MainActivity)
                    while (true) {
                        kotlinx.coroutines.delay(15_000L)
                        com.example.utils.InstagramFeaturesManager.onSessionTick(this@MainActivity, 15L)
                    }
                }
                ShortsApp()
                com.example.ui.ExclusiveRealtimeUnlockNotificationHost()
                com.example.ui.BreakReminderOverlayDialog()
            }
        }
      }
      }
    }
  }
  private var pausedOnceForMediaRecovery = false

  override fun onResume() {
    super.onResume()
    val uid = com.example.model.RepositoryManager.getCurrentUserId()
    com.example.security.FaceLockManager.onAppResumed(this, uid)
    com.example.utils.MediaResolver.clearAllDeadUrls()
    com.example.utils.ExoPlayerUtils.clearFailedPosters()
    if (pausedOnceForMediaRecovery) {
      pausedOnceForMediaRecovery = false
      com.example.utils.NetworkMonitor.recheck(this)
      com.example.utils.GlobalFeedAudioState.notifyMediaRecovery()
    }
  }

  override fun onPause() {
    super.onPause()
    pausedOnceForMediaRecovery = true
    com.example.security.FaceLockManager.onAppPaused()
    try {
      com.example.utils.VideoCacheManager.cancelPrefetches()
      com.example.utils.MediaPreloadManager.cancelPrefetches()
    } catch (_: Throwable) {}
  }

  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE ||
        level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
    ) {
      com.example.utils.DevicePerformanceManager.trimCachesSafely(
        this,
        aggressive = level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
          level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
      )
    }
  }

  override fun onNewIntent(intent: android.content.Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleNotificationIntent(intent)
  }
  private fun handleNotificationIntent(intent: android.content.Intent) {
    if (intent.action == "com.example.ACTION_DECLINE_INCOMING_CALL") {
        val notifId = intent.getIntExtra("decline_notif_id", 101)
        val nm = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
        nm?.cancel(notifId)
        com.example.ui.GlobalCallManager.declineCall()
        android.widget.Toast.makeText(this, "Call declined", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    // 1. Parse incoming App Links & Deep Links (https://socialindia-2cdf0.web.app/... or socialindia://...)
    val uri = intent.data
    if (uri != null) {
        val videoParam = uri.getQueryParameter("video") ?: uri.getQueryParameter("reel")
        val postParam = uri.getQueryParameter("post")
        val userParam = uri.getQueryParameter("u") ?: uri.getQueryParameter("profile")
        val segs = uri.pathSegments.orEmpty()
        when {
            !videoParam.isNullOrBlank() -> {
                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = videoParam
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "reels"
                return
            }
            !postParam.isNullOrBlank() -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "post_detail/$postParam"
                return
            }
            !userParam.isNullOrBlank() -> {
                val clean = userParam.removePrefix("@").trim()
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "profile_username/$clean"
                return
            }
            segs.size >= 2 && (segs[0] == "reel" || segs[0] == "video") -> {
                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = segs[1]
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "reels"
                return
            }
            segs.size >= 2 && (segs[0] == "post" || segs[0] == "p") -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "post_detail/${segs[1]}"
                return
            }
            segs.size >= 2 && (segs[0] == "u" || segs[0] == "profile") -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "profile_username/${segs[1].removePrefix("@")}"
                return
            }
            uri.scheme == "socialindia" && uri.host == "reel" && !segs.firstOrNull().isNullOrBlank() -> {
                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = segs.first()
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "reels"
                return
            }
            uri.scheme == "socialindia" && uri.host == "post" && !segs.firstOrNull().isNullOrBlank() -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "post_detail/${segs.first()}"
                return
            }
            uri.scheme == "socialindia" && uri.host == "profile" && !segs.firstOrNull().isNullOrBlank() -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "profile/${segs.first()}"
                return
            }
        }
    }

    val deepLinkRoute = intent.getStringExtra("deep_link_route")
    if (!deepLinkRoute.isNullOrEmpty()) {
        com.example.ui.GlobalState.pendingDeepLinkRoute.value = deepLinkRoute
    }
    val targetId = intent.getStringExtra("target_id")
    val senderId = intent.getStringExtra("sender_id") ?: intent.getStringExtra("chat_user_id")
    com.example.notification.SocialIndiaNotificationManager.clearNotificationsForTarget(this, targetId?.ifBlank { senderId } ?: senderId)
    val action = intent.getStringExtra("notification_action")
    val type = intent.getStringExtra("notification_type")
    val senderUsername = intent.getStringExtra("sender_username") ?: "User"

    if (action != null) {
        when (action) {
            "view_analytics" -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = "professional_dashboard"
                android.widget.Toast.makeText(this, "📊 Opening Reel Analytics...", android.widget.Toast.LENGTH_SHORT).show()
            }
            "like_back" -> {
                if (!targetId.isNullOrEmpty()) {
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = "post_detail/$targetId"
                } else {
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = "inbox/notifications"
                }
                android.widget.Toast.makeText(this, "❤️ Liked video back!", android.widget.Toast.LENGTH_SHORT).show()
            }
            "reply_now" -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = if (!senderId.isNullOrEmpty()) "inbox_chat/$senderId" else "inbox/messages"
            }
            "accept_call" -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value = if (!senderId.isNullOrEmpty()) "inbox_chat/$senderId" else "inbox/messages"
            }
            "decline_call" -> {
                com.example.ui.GlobalCallManager.declineCall()
                android.widget.Toast.makeText(this, "Call declined", android.widget.Toast.LENGTH_SHORT).show()
            }
        }
    } else if (type != null) {
        when (type) {
            "photo", "video", "voice", "chat" -> {
                if (deepLinkRoute.isNullOrEmpty()) {
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = if (!senderId.isNullOrEmpty()) "inbox_chat/$senderId" else "inbox/messages"
                }
            }
            "reel" -> {
                if (deepLinkRoute.isNullOrEmpty()) {
                    if (!targetId.isNullOrEmpty()) {
                        com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = targetId
                    }
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = "reels"
                }
            }
            "post_like", "post_comment" -> {
                if (deepLinkRoute.isNullOrEmpty()) {
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = if (!targetId.isNullOrEmpty()) "post_detail/$targetId" else "inbox/notifications"
                }
            }
            "story_like" -> {
                if (deepLinkRoute.isNullOrEmpty()) {
                    if (!targetId.isNullOrEmpty()) {
                        com.example.ui.GlobalState.targetStoryId.value = targetId
                    }
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = "home"
                }
            }
            "creator_studio" -> com.example.ui.GlobalState.pendingDeepLinkRoute.value = com.example.studio.studioRoute(targetId)
            "live_started", "live_start", "live_invite" -> {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value =
                    com.example.model.liveViewerRoute(targetId) ?: "home"
            }
            "incoming_call" -> {
                if (deepLinkRoute.isNullOrEmpty()) {
                    com.example.ui.GlobalState.pendingDeepLinkRoute.value = if (!senderId.isNullOrEmpty()) "inbox_chat/$senderId" else "inbox/messages"
                }
            }
        }
    }
  }
  override fun onStart() {
    super.onStart()
    updateUserStatus("online")
    val uid = com.example.model.RepositoryManager.getCurrentUserId()
    if (uid.isNotBlank() && uid != "anonymous_user") {
        com.example.notification.SocialIndiaNotificationManager.attachUserListener(this, uid)
    }
  }
  override fun onStop() {
    super.onStop()
    updateUserStatus("offline")
  }
  private fun updateUserStatus(status: String) {
    try {
      val userId = com.example.model.RepositoryManager.getCurrentUserId()
      if (userId.isNotEmpty() && userId != "anonymous_user") {
          val nowMs = System.currentTimeMillis()
          com.example.model.RepositoryManager.firestore.collection("users").document(userId)
              .set(
                  mapOf(
                      "status" to status,
                      "isOnline" to (status == "online"),
                      "lastSeen" to nowMs,
                      "last_seen" to nowMs
                  ),
                  com.google.firebase.firestore.SetOptions.merge()
              )
              .addOnFailureListener { }
      }
    } catch (e: Exception) {
      // Ignore network/status update errors
    }
  }
}
